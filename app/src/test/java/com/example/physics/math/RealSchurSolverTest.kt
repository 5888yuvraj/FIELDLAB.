package com.example.physics.math

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.nextDown
import kotlin.math.nextUp
import kotlin.math.sin
import kotlin.math.sqrt

class RealSchurSolverTest {
  private fun <T> expectOk(result: SchurResult<T>): T {
    assertTrue("Expected SchurResult.Ok, got $result", result is SchurResult.Ok)
    return (result as SchurResult.Ok).value
  }

  private fun expectErr(result: SchurResult<*>): SchurFailure {
    assertTrue("Expected SchurResult.Err, got $result", result is SchurResult.Err)
    return (result as SchurResult.Err).failure
  }

  private fun <T> expectLaOk(result: LinearAlgebraResult<T>): T {
    assertTrue("Expected LinearAlgebraResult.Ok, got $result", result is LinearAlgebraResult.Ok)
    return (result as LinearAlgebraResult.Ok).value
  }

  private fun mat(vararg rows: DoubleArray): DenseMatrix =
    expectLaOk(DenseMatrix.fromRows(arrayOf(*rows)))

  private fun eye(n: Int): DenseMatrix =
    expectLaOk(DenseMatrix.identity(n))

  private fun applyRef3(ref: Reflector3, v: DoubleArray): DoubleArray {
    val dot = ref.v0 * v[0] + ref.v1 * v[1] + ref.v2 * v[2]
    val s = ref.tauU * dot
    return doubleArrayOf(v[0] - s * ref.v0, v[1] - s * ref.v1, v[2] - s * ref.v2)
  }

  private fun applyRef2(ref: Reflector2, v: DoubleArray): DoubleArray {
    val dot = ref.v0 * v[0] + ref.v1 * v[1]
    val s = ref.tauU * dot
    return doubleArrayOf(v[0] - s * ref.v0, v[1] - s * ref.v1)
  }

  private fun ref3OrthoError(ref: Reflector3): Double {
    val vs = doubleArrayOf(ref.v0, ref.v1, ref.v2)
    var sumSq = 0.0
    for (i in 0 until 3) {
      for (j in 0 until 3) {
        var dot = 0.0
        for (k in 0 until 3) {
          val pik = (if (i == k) 1.0 else 0.0) - ref.tauU * vs[i] * vs[k]
          val pjk = (if (j == k) 1.0 else 0.0) - ref.tauU * vs[j] * vs[k]
          dot += pik * pjk
        }
        val err = if (i == j) dot - 1.0 else dot
        sumSq += err * err
      }
    }
    return sqrt(sumSq)
  }

  private fun sortComplex(values: List<SchurComplexValue>): List<SchurComplexValue> =
    values.sortedWith(compareBy<SchurComplexValue>({ it.real }, { it.imag }))

  private fun assertBackwardStable(a: DenseMatrix, decomp: RealSchurDecomposition, relTol: Double = 1e-12) {
    val diag = expectOk(SchurDiagnostics.diagnose(a, decomp))
    assertTrue("Block partition invalid: $diag", diag.blocksPartitionValid)
    assertTrue("Quasi-upper-triangular invalid: $diag", diag.quasiUpperTriangularValid)
    assertEquals(0.0, diag.maxSubBlockLeak, 0.0)
    assertTrue("2x2 imag mismatch too large: ${diag.maxBlock2x2ImagMismatch}", diag.maxBlock2x2ImagMismatch <= 1e-13 * maxOf(1.0, diag.matrixFrobeniusNorm))
    assertNotNull(diag.orthogonalityErrorFrobenius)
    assertTrue("Ortho error too large: ${diag.orthogonalityErrorFrobenius}", diag.orthogonalityErrorFrobenius!! <= relTol)
    when (val rel = diag.relativeReconstructionError) {
      is RatioValue.Defined -> assertTrue("Relative recon error too large: ${rel.value}", rel.value <= relTol)
      is RatioValue.Undefined -> assertEquals(UndefinedRatioReason.ZERO_REFERENCE, rel.reason)
      null -> error("Expected non-null relative reconstruction error when Q is computed")
    }
  }

  // --- Exact dyadic product comparison & TwoSum conservative bounds ---

  @Test
  fun exactProductComparison_handlesAdjacentBinary64SubnormalsExtremesAndSrZero() {
    // Corrected regression: (1 - 2^-52) * (1 + 2^-52) = 1 - 2^-104 < 1.0 (naive Double rounds to 1.0).
    assertEquals(-1, compareProductsExact(1.0.nextDown().nextDown(), 1.0.nextUp(), 1.0, 1.0))
    // (1 - 2^-53) * (1 + 2^-52) = 1 + 2^-53 - 2^-105 > 1.0.
    assertEquals(1, compareProductsExact(1.0.nextDown(), 1.0.nextUp(), 1.0, 1.0))
    assertEquals(1, compareProductsExact(1.0, 1.0.nextUp(), 1.0, 1.0))
    assertEquals(0, compareProductsExact(1.0, 1.0, 1.0, 1.0))

    // Subnormal x normal exact ties and adjacent neighbor.
    assertEquals(0, compareProductsExact(Double.MIN_VALUE, 4.0, Double.MIN_VALUE * 2.0, 2.0))
    assertEquals(-1, compareProductsExact(Double.MIN_VALUE, 4.0, Double.MIN_VALUE.nextUp(), 4.0))

    // sR == 0 shift branch: 1.5 * 1.5 * 2.0 = 4.5 in [4, 8) -> bR == 158, topBit == 30, sR == 0.
    assertEquals(0, compareScaledProductExact(2.0, 2.25, 1.5, 1.5, 2.0))
    assertEquals(1, compareScaledProductExact(2.0.nextUp(), 2.25, 1.5, 1.5, 2.0))
    assertEquals(-1, compareScaledProductExact(2.0.nextDown(), 2.25, 1.5, 1.5, 2.0))
    assertEquals(-1, compareScaledProductExact(1.9, 1.9, 1.9, 1.9, 1.9))
    assertEquals(1, compareScaledProductExact(Double.MAX_VALUE, Double.MAX_VALUE, MathTolerances.MACHINE_EPSILON_DOUBLE, Double.MAX_VALUE, Double.MAX_VALUE))

    // Extreme opposite exponents using exact IEEE-754 binary powers.
    val p500 = scaleByPow2Exact(1.0, 500)
    val pm500 = scaleByPow2Exact(1.0, -500)
    assertEquals(0, compareProductsExact(p500, pm500, 1.0, 1.0))
    assertEquals(-1, compareProductsExact(p500, pm500.nextDown(), 1.0, 1.0))

    // Zero-factor combinations.
    assertEquals(0, compareScaledProductExact(0.0, 1e300, 0.0, 1.0, 1.0))
    assertEquals(-1, compareScaledProductExact(0.0, 1.0, 1.0, Double.MIN_VALUE, 1.0))
    assertEquals(1, compareScaledProductExact(Double.MIN_VALUE, 1.0, 0.0, 1.0, 1.0))

    // TwoSum conservative bounds.
    val lo = addLowerBoundPair(1.0, 1e-20)
    assertEquals(1.0, lo.value, 0.0)
    assertEquals(0L, lo.extraExp)
    val hi = addUpperBoundPair(1.0, 1e-20)
    assertEquals(1.0.nextUp(), hi.value, 0.0)
    assertEquals(0L, hi.extraExp)

    val loMax = addLowerBoundPair(Double.MAX_VALUE, Double.MAX_VALUE)
    assertEquals(2L, loMax.extraExp)
    assertTrue(loMax.value > 0.0 && loMax.value.isFinite())

    val hiMaxMin = addUpperBoundPair(Double.MAX_VALUE, Double.MIN_VALUE)
    assertEquals(2L, hiMaxMin.extraExp)
    assertTrue(hiMaxMin.value > scaleByPow2Exact(Double.MAX_VALUE, -2))

    val diffLo = absDiffLowerBoundPair(1.0, 1e-20)
    assertEquals(1.0.nextDown(), diffLo.value, 0.0)
    assertEquals(0.0, absDiffLowerBoundPair(1.5, 1.5).value, 0.0)
  }

  // --- Deflation criterion adversarial suite ---

  @Test
  fun deflationCriterion_adversarialCasesAndZeroSemantics() {
    val eps = MathTolerances.MACHINE_EPSILON_DOUBLE

    // Adv-A: zero diagonals, extreme superdiagonal -> NO DEFLATE.
    assertFalse(shouldDeflateSubdiagonal(1e-10, 0.0, 0.0, 1e300, 0.0, 0.0, eps, 0.0))
    // Adv-B2: scaled [[1, 1e8], [1e-16, 2]] -> Secondary A blocks deflation.
    val s100 = scaleByPow2Exact(1.0, 100)
    assertFalse(shouldDeflateSubdiagonal(1e-16 * s100, 1.0 * s100, 2.0 * s100, 1e8 * s100, 0.0, 0.0, eps, 0.0))
    // Adv-C: cyclic zero-diagonal -> NO DEFLATE at both k=1 and k=2.
    assertFalse(shouldDeflateSubdiagonal(1e-16, 0.0, 0.0, 0.0, 0.0, 1.0, eps, 0.0))
    assertFalse(shouldDeflateSubdiagonal(1.0, 0.0, 0.0, 0.0, 1e-16, 0.0, eps, 0.0))
    // Adv-D1: same-block superdiagonal leverage.
    assertFalse(shouldDeflateSubdiagonal(1e-16, 1.0, 2.0, 1e8, 0.0, 0.0, eps, 0.0))
    // Adv-D2: repeated diagonal with nonzero h01.
    assertFalse(shouldDeflateSubdiagonal(1e-16, 1.0, 1.0, 1.0, 0.0, 0.0, eps, 0.0))
    // Adv-D3: neighboring subdiagonal leverage (Secondary B blocks deflation).
    assertFalse(shouldDeflateSubdiagonal(1e-16, 2.0, 3.0, 0.0, 1e8, 0.0, eps, 0.0))
    // Adv-E: benign well-separated subdiagonal -> DEFLATE.
    assertTrue(shouldDeflateSubdiagonal(1e-16, 2.0, 1.0, 1.0, 0.0, 0.0, eps, 0.0))
    // Adv-B1: Adv-E scaled by 2^-500 -> identical DEFLATE decision (no SMLNUM floor).
    val sm500 = scaleByPow2Exact(1.0, -500)
    assertTrue(shouldDeflateSubdiagonal(1e-16 * sm500, 2.0 * sm500, 1.0 * sm500, 1.0 * sm500, 0.0, 0.0, eps, 0.0))

    // Zero cases & exact equality boundary.
    assertTrue(shouldDeflateSubdiagonal(0.0, 0.0, 0.0, 1e300, 1e300, 1e300, 0.0, 0.0)) // Rule 0
    assertTrue(shouldDeflateSubdiagonal(eps * 3.0, 1.0, 2.0, 0.0, 0.0, 0.0, eps, 0.0)) // exact equality passes
    assertFalse(shouldDeflateSubdiagonal((eps * 3.0).nextUp(), 1.0, 2.0, 0.0, 0.0, 0.0, eps, 0.0))
    assertFalse(shouldDeflateSubdiagonal(1e-16, 2.0, 1.0, 0.0, 0.0, 0.0, 0.0, 0.0)) // Rule 2 disabled
    assertTrue(shouldDeflateSubdiagonal(1e-10, 0.0, 0.0, 1e300, 0.0, 0.0, 0.0, 1e-10)) // Opt-in Rule 1
  }

  // --- Scale-safe Householder reflector tests ---

  @Test
  fun householder3_handlesTinySubnormalNegativeAndZeroXCases() {
    val ref = Reflector3()

    // (1, 0, 0) -> exact identity.
    computeHouseholder3Into(1.0, 0.0, 0.0, ref)
    assertEquals(0.0, ref.tauU, 0.0)

    val nonIdentityCases = listOf(
      doubleArrayOf(1.0, 1e-200, 0.0),
      doubleArrayOf(1.0, Double.MIN_VALUE, 0.0),
      doubleArrayOf(1.0, 1e-200, 1e-200),
      doubleArrayOf(1e-200, 1.0, 0.0),
      doubleArrayOf(1.0, 1e-160, 1e-160),
      doubleArrayOf(-1.0, 1e-200, 0.0),
      doubleArrayOf(0.0, 1e-200, 1e-200),
      doubleArrayOf(0.0, Double.MIN_VALUE, 0.0),
    )
    for (vec in nonIdentityCases) {
      computeHouseholder3Into(vec[0], vec[1], vec[2], ref)
      assertTrue("Expected non-identity tauU > 0 for ${vec.contentToString()}", ref.tauU > 0.0)
      assertTrue("Expected finite reflector for ${vec.contentToString()}", ref.tauU.isFinite() && ref.v0.isFinite() && ref.v1.isFinite() && ref.v2.isFinite())
      assertTrue("Ortho error too high for ${vec.contentToString()}", ref3OrthoError(ref) <= 8.0 * MathTolerances.MACHINE_EPSILON_DOUBLE)
      val out = applyRef3(ref, vec)
      assertEquals("y not annihilated for ${vec.contentToString()}", 0.0, out[1], 0.0)
      assertEquals("z not annihilated for ${vec.contentToString()}", 0.0, out[2], 0.0)
    }

    // Extreme dynamic range (2^100, 2^-1000, 0): orthogonal with residual <= eps * ||v||_2.
    val big = scaleByPow2Exact(1.0, 100)
    val tiny = scaleByPow2Exact(1.0, -1000)
    computeHouseholder3Into(big, tiny, 0.0, ref)
    assertTrue(ref.tauU > 0.0)
    assertTrue(ref3OrthoError(ref) <= 8.0 * MathTolerances.MACHINE_EPSILON_DOUBLE)
    val outExtreme = applyRef3(ref, doubleArrayOf(big, tiny, 0.0))
    assertTrue(hypot(outExtreme[1], outExtreme[2]) <= MathTolerances.MACHINE_EPSILON_DOUBLE * big)

    // Length-2 version.
    val ref2 = Reflector2()
    computeHouseholder2Into(1.0, 0.0, ref2)
    assertEquals(0.0, ref2.tauU, 0.0)
    computeHouseholder2Into(1.0, Double.MIN_VALUE, ref2)
    assertTrue(ref2.tauU > 0.0)
    val out2 = applyRef2(ref2, doubleArrayOf(1.0, Double.MIN_VALUE))
    assertEquals(-1.0, out2[0], 0.0)
    assertEquals(0.0, out2[1], 0.0)
  }

  // --- Scale-safe h10-factored Francis bulge vector ---

  @Test
  fun francisBulgeVector_avoidsUnderflowWhenH10AndH21Are1eMinus170() {
    val out = DoubleArray(3)

    // Case 1: t_num == 0, mY == 0, mZ == h21 -> (0, 0, 1) exact.
    computeFrancisBulgeVectorInto(
      w00 = 1.0, w01 = 0.0, w10 = 0.0, w11 = 2.0,
      h00 = 1.0, h01 = 0.0, h10 = 1e-170, h11 = 2.0, h21 = 1e-170,
      out = out,
    )
    assertEquals(0.0, out[0], 0.0)
    assertEquals(0.0, out[1], 0.0)
    assertTrue("Expected out[2] in [1.0, 2.0), got ${out[2]}", out[2] >= 1.0 && out[2] < 2.0)
    val expectedZ = scaleByPow2Exact(1e-170, -extractBinaryExponent(1e-170))
    assertEquals(expectedZ, out[2], 0.0)

    // Case 2: t_num = -1e-340, h10 = h21 = 1e-170 -> (-1, 0, 1) exact.
    computeFrancisBulgeVectorInto(
      w00 = 1.0, w01 = 1e-170, w10 = 1e-170, w11 = 1.0,
      h00 = 1.0, h01 = 0.0, h10 = 1e-170, h11 = 1.0, h21 = 1e-170,
      out = out,
    )
    assertEquals(0.0, out[1], 0.0)
    assertTrue("Expected out[2] in [1.0, 2.0), got ${out[2]}", out[2] >= 1.0 && out[2] < 2.0)
    assertEquals(-out[2], out[0], 1e-14)
  }

  // --- 2x2 standardization ---

  @Test
  fun standardize2x2_handlesFastPathsExtremeImbalancesAndNearRealFallback() {
    // Bit-for-bit preservation of extreme complex imbalance with a == d.
    val f3 = standardize2x2Block(1.0, 1e300, -1e-100, 1.0)
    assertTrue(f3.isComplex)
    assertEquals(1.0, f3.a, 0.0)
    assertEquals(1.0, f3.d, 0.0)
    assertEquals(1e300, f3.b, 0.0)
    assertEquals(-1e-100, f3.c, 0.0)
    assertEquals(1e100, f3.imagAbs, 1e86)

    // Extreme complex imbalance with a != d.
    val cExt = standardize2x2Block(1.0, 1e300, -1e-100, 0.5)
    assertTrue(cExt.isComplex)
    assertEquals(cExt.a, cExt.d, 0.0)
    assertEquals(0.75, cExt.a, 1e-14)
    assertEquals(1e100, cExt.imagAbs, 1e86)

    // v = b + c == 0 complex case: [[2, 1], [-1, 1]].
    val cZeroV = standardize2x2Block(2.0, 1.0, -1.0, 1.0)
    assertTrue(cZeroV.isComplex)
    assertEquals(1.5, cZeroV.a, 1e-15)
    assertEquals(sqrt(0.75), cZeroV.imagAbs, 1e-15)

    // Extreme real imbalance: [[1, 1e300], [1e-100, 0.5]] -> ±1e100.
    val rExt1 = standardize2x2Block(1.0, 1e300, 1e-100, 0.5)
    assertFalse(rExt1.isComplex)
    assertEquals(0.0, rExt1.c, 0.0)
    assertEquals(1e100, rExt1.a, 1e86)
    assertEquals(-1e100, rExt1.d, 1e86)

    // Opposite extreme real imbalance: [[1, 1e-300], [1e300, 0.5]].
    val rExt2 = standardize2x2Block(1.0, 1e-300, 1e300, 0.5)
    assertFalse(rExt2.isComplex)
    assertEquals(0.0, rExt2.c, 0.0)
    assertEquals(0.75 + sqrt(1.0625), rExt2.a, 1e-14)
    assertEquals(0.75 - sqrt(1.0625), rExt2.d, 1e-14)

    // Lower triangular fast path.
    val lower = standardize2x2Block(2.0, 0.0, 5.0, 7.0)
    assertFalse(lower.isComplex)
    assertEquals(7.0, lower.a, 0.0)
    assertEquals(2.0, lower.d, 0.0)
    assertEquals(0.0, lower.c, 0.0)

    // Near-real complex pair (discriminant barely negative) never produces imagAbs == 0.
    val nearReal = standardize2x2Block(1.0, 1.0, -1e-32, 1.0 + 2e-16)
    if (nearReal.isComplex) {
      assertTrue(nearReal.imagAbs > 0.0)
      assertEquals(nearReal.a, nearReal.d, 0.0)
    } else {
      assertEquals(0.0, nearReal.c, 0.0)
    }
  }

  // --- Full solver structural, spectral, and robustness tests ---

  @Test
  fun decompose_structuralFastPathsAndNoQMode() {
    // Zero matrix.
    val zero = expectLaOk(DenseMatrix.zeros(3, 3))
    val dZero = expectOk(RealSchurSolver.decompose(zero))
    assertTrue(dZero.stats.usedFastPath)
    assertEquals(3, dZero.stats.block1x1Count)
    assertEquals(0, dZero.stats.block2x2Count)
    assertBackwardStable(zero, dZero)

    // 1x1 matrix.
    val one = mat(doubleArrayOf(-4.5))
    val dOne = expectOk(RealSchurSolver.decompose(one))
    assertTrue(dOne.stats.usedFastPath)
    assertEquals(-4.5, dOne.copyExpandedEigenvalues()[0].real, 0.0)
    assertBackwardStable(one, dOne)

    // Already upper-triangular.
    val upper = mat(
      doubleArrayOf(2.0, 5.0, -1.0),
      doubleArrayOf(0.0, -3.0, 4.0),
      doubleArrayOf(0.0, 0.0, 7.0),
    )
    val dUpper = expectOk(RealSchurSolver.decompose(upper))
    assertTrue(dUpper.stats.usedFastPath)
    assertEquals(listOf(2.0, -3.0, 7.0), dUpper.copyExpandedEigenvalues().map { it.real })
    assertBackwardStable(upper, dUpper)

    // Already quasi-upper-triangular with no-Q option.
    val quasi = mat(
      doubleArrayOf(3.0, 1.0, 2.0),
      doubleArrayOf(-4.0, 3.0, -1.0),
      doubleArrayOf(0.0, 0.0, 5.0),
    )
    val dQuasi = expectOk(RealSchurSolver.decompose(quasi, RealSchurConfig(computeSchurVectors = false)))
    assertTrue(dQuasi.stats.usedFastPath)
    assertFalse(dQuasi.hasSchurVectors)
    assertNull(dQuasi.copyQ())
    assertEquals(1, dQuasi.stats.block2x2Count)
    assertEquals(1, dQuasi.stats.block1x1Count)
    val diagNoQ = expectOk(SchurDiagnostics.diagnose(quasi, dQuasi))
    assertNull(diagNoQ.orthogonalityErrorFrobenius)
    assertNull(diagNoQ.reconstructionErrorFrobenius)
    assertNull(diagNoQ.relativeReconstructionError)
    assertTrue(diagNoQ.blocksPartitionValid)
  }

  @Test
  fun decompose_recoversExactSpectraForRotationsCompanionCyclicAndNonsymmetricMatrices() {
    // 3x3 cyclic permutation matrix P_3: eigenvalues 1, exp(±2πi/3).
    val p3 = mat(
      doubleArrayOf(0.0, 0.0, 1.0),
      doubleArrayOf(1.0, 0.0, 0.0),
      doubleArrayOf(0.0, 1.0, 0.0),
    )
    val dP3 = expectOk(RealSchurSolver.decompose(p3))
    assertBackwardStable(p3, dP3)
    val eigsP3 = sortComplex(dP3.copyExpandedEigenvalues())
    assertEquals(-0.5, eigsP3[0].real, 1e-13)
    assertEquals(-sqrt(3.0) / 2.0, eigsP3[0].imag, 1e-13)
    assertEquals(-0.5, eigsP3[1].real, 1e-13)
    assertEquals(sqrt(3.0) / 2.0, eigsP3[1].imag, 1e-13)
    assertEquals(1.0, eigsP3[2].real, 1e-13)
    assertEquals(0.0, eigsP3[2].imag, 1e-13)

    // 4x4 companion matrix for (z-1)(z-2)(z-3)(z-4).
    val comp = mat(
      doubleArrayOf(0.0, 0.0, 0.0, -24.0),
      doubleArrayOf(1.0, 0.0, 0.0, 50.0),
      doubleArrayOf(0.0, 1.0, 0.0, -35.0),
      doubleArrayOf(0.0, 0.0, 1.0, 10.0),
    )
    val dComp = expectOk(RealSchurSolver.decompose(comp))
    assertBackwardStable(comp, dComp)
    val roots = dComp.copyExpandedEigenvalues().map { it.real }.sorted()
    val expectedRoots = listOf(1.0, 2.0, 3.0, 4.0)
    for (i in roots.indices) {
      assertEquals(expectedRoots[i], roots[i], 1e-11)
    }

    // 4x4 block rotation matrix with complex pairs (2±3i) and (-1±4i) mixed by similarity.
    val base = mat(
      doubleArrayOf(2.0, 3.0, 0.5, -0.2),
      doubleArrayOf(-3.0, 2.0, 0.4, 0.7),
      doubleArrayOf(0.0, 0.0, -1.0, 4.0),
      doubleArrayOf(0.0, 0.0, -4.0, -1.0),
    )
    val theta = PI / 5.0
    val c = cos(theta)
    val s = sin(theta)
    val g = mat(
      doubleArrayOf(c, 0.0, -s, 0.0),
      doubleArrayOf(0.0, c, 0.0, -s),
      doubleArrayOf(s, 0.0, c, 0.0),
      doubleArrayOf(0.0, s, 0.0, c),
    )
    val mixed = expectLaOk(expectLaOk(g.multiply(base)).multiply(g.transpose()))
    val dMixed = expectOk(RealSchurSolver.decompose(mixed))
    assertBackwardStable(mixed, dMixed)
    assertEquals(2, dMixed.stats.block2x2Count)
    val eMixed = sortComplex(dMixed.copyExpandedEigenvalues())
    assertEquals(-1.0, eMixed[0].real, 1e-12)
    assertEquals(-4.0, eMixed[0].imag, 1e-12)
    assertEquals(-1.0, eMixed[1].real, 1e-12)
    assertEquals(4.0, eMixed[1].imag, 1e-12)
    assertEquals(2.0, eMixed[2].real, 1e-12)
    assertEquals(-3.0, eMixed[2].imag, 1e-12)
    assertEquals(2.0, eMixed[3].real, 1e-12)
    assertEquals(3.0, eMixed[3].imag, 1e-12)
  }

  @Test
  fun decompose_jordanBlocksAndInteriorActiveBlockAreBackwardStable() {
    // Defective Jordan J_3 and J_4: assert backward stability only (NOT O(eps) forward eigenvalues).
    val j3 = mat(
      doubleArrayOf(2.0, 1.0, 0.0),
      doubleArrayOf(0.0, 2.0, 1.0),
      doubleArrayOf(0.0, 0.0, 2.0),
    )
    val dJ3 = expectOk(RealSchurSolver.decompose(j3))
    assertBackwardStable(j3, dJ3)

    // Perturbed J_4 (forces full Francis QR).
    val j4 = mat(
      doubleArrayOf(2.0, 1.0, 0.0, 0.0),
      doubleArrayOf(0.0, 2.0, 1.0, 0.0),
      doubleArrayOf(0.0, 0.0, 2.0, 1.0),
      doubleArrayOf(1e-12, 0.0, 0.0, 2.0),
    )
    val dJ4 = expectOk(RealSchurSolver.decompose(j4))
    assertBackwardStable(j4, dJ4)

    // 5x5 matrix with decoupled leading 1x1, interior 3x3 cyclic block, and trailing 1x1.
    val block5 = mat(
      doubleArrayOf(9.0, 0.3, -0.2, 0.1, 0.4),
      doubleArrayOf(0.0, 0.0, 0.0, 1.0, 0.5),
      doubleArrayOf(0.0, 1.0, 0.0, 0.0, -0.3),
      doubleArrayOf(0.0, 0.0, 1.0, 0.0, 0.2),
      doubleArrayOf(0.0, 0.0, 0.0, 0.0, -7.0),
    )
    val d5 = expectOk(RealSchurSolver.decompose(block5))
    assertBackwardStable(block5, d5)

    // Zero-diagonal nilpotent 3x3 with tiny subdiagonals (exceptional shift breaks symmetry).
    val eps = MathTolerances.MACHINE_EPSILON_DOUBLE
    val nil3 = mat(
      doubleArrayOf(0.0, 0.0, 0.0),
      doubleArrayOf(eps, 0.0, 0.0),
      doubleArrayOf(0.0, eps, 0.0),
    )
    val dNil = expectOk(RealSchurSolver.decompose(nil3))
    assertBackwardStable(nil3, dNil)
  }

  @Test
  fun decompose_extremeScalingSubnormalsAndStructuralUnscaleUnderflow() {
    val base = mat(
      doubleArrayOf(0.0, 0.0, 1.0),
      doubleArrayOf(1.0, 0.0, 0.0),
      doubleArrayOf(0.0, 1.0, 0.0),
    )

    // Extreme power-of-two scaling 2^-500 and 2^+500.
    val sm = scaleByPow2Exact(1.0, -500)
    val aLow = mat(
      doubleArrayOf(0.0, 0.0, sm),
      doubleArrayOf(sm, 0.0, 0.0),
      doubleArrayOf(0.0, sm, 0.0),
    )
    val dLow = expectOk(RealSchurSolver.decompose(aLow))
    assertEquals(500, dLow.stats.scalingExponent)
    assertNotNull(dLow.stats.scalingFactor)
    assertBackwardStable(aLow, dLow)

    val bg = scaleByPow2Exact(1.0, 500)
    val aHigh = mat(
      doubleArrayOf(0.0, 0.0, bg),
      doubleArrayOf(bg, 0.0, 0.0),
      doubleArrayOf(0.0, bg, 0.0),
    )
    val dHigh = expectOk(RealSchurSolver.decompose(aHigh))
    assertEquals(-500, dHigh.stats.scalingExponent)
    assertBackwardStable(aHigh, dHigh)

    // Subnormal input matrix: scalingExponent > 1023 so scalingFactor must be null.
    val sub = 1e-316
    val aSub = mat(
      doubleArrayOf(sub, sub),
      doubleArrayOf(0.0, 2.0 * sub),
    )
    val dSub = expectOk(RealSchurSolver.decompose(aSub))
    assertTrue(dSub.stats.hasSubnormalInputs)
    assertTrue(dSub.stats.scalingExponent > 1023)
    assertNull(dSub.stats.scalingFactor)
    assertBackwardStable(aSub, dSub)

    // Dynamic range input: 1e308 with tiny 1e-320 entry -> records hasUnderflowedInputEntries.
    val aDyn = mat(
      doubleArrayOf(1e308, 1e-320),
      doubleArrayOf(0.0, 2e307),
    )
    val dDyn = expectOk(RealSchurSolver.decompose(aDyn))
    assertTrue(dDyn.stats.hasUnderflowedInputEntries)

    // Verify extreme unbalanced 2x2 scaling stays consistent or reports unrepresentable cleanly.
    val bVal = scaleByPow2Exact(1e200, -500)
    assertTrue(bVal > 0.0)
    assertEquals(0.0, scaleByPow2Exact(-1e-200, -500), 0.0)
    // Subnormal 2x2 where |a| = 1e-320, |b| = 1e-320, |c| = -1e-320 stays exact (no underflow).
    val aSub2x2 = mat(
      doubleArrayOf(1e-316, 1e-316),
      doubleArrayOf(-1e-316, 1e-316),
    )
    val dSub2x2 = expectOk(RealSchurSolver.decompose(aSub2x2))
    assertEquals(1, dSub2x2.stats.block2x2Count)
    assertBackwardStable(aSub2x2, dSub2x2)
    // Confirm base P_3 unscaled values match.
    assertBackwardStable(base, expectOk(RealSchurSolver.decompose(base)))
  }

  @Test
  fun decompose_validationLimitsFailureSeamImmutabilityAndDeterminism() {
    val nonSquare = expectLaOk(DenseMatrix.zeros(2, 3))
    assertTrue(expectErr(RealSchurSolver.decompose(nonSquare)) is SchurFailure.DimensionMismatch)

    val sq = mat(
      doubleArrayOf(1.0, 2.0, 3.0),
      doubleArrayOf(4.0, 5.0, 6.0),
      doubleArrayOf(7.0, 8.0, 9.0),
    )
    assertTrue(
      expectErr(RealSchurSolver.decompose(sq, RealSchurConfig(deflationRelTol = -1.0))) is SchurFailure.InvalidTolerance,
    )
    assertTrue(
      expectErr(RealSchurSolver.decompose(sq, RealSchurConfig(maxMatrixOrder = 2))) is SchurFailure.LimitExceeded,
    )
    assertTrue(
      expectErr(RealSchurSolver.decompose(sq, RealSchurConfig(maxMatrixOrder = 513))) is SchurFailure.InvalidInput,
    )

    // Bulge step limit failure.
    val p3 = mat(
      doubleArrayOf(0.0, 0.0, 1.0),
      doubleArrayOf(1.0, 0.0, 0.0),
      doubleArrayOf(0.0, 1.0, 0.0),
    )
    val bulgeErr = expectErr(RealSchurSolver.decompose(p3, RealSchurConfig(maxBulgeSteps = 1L)))
    assertTrue("Expected LimitExceeded(bulge_steps), got $bulgeErr", bulgeErr is SchurFailure.LimitExceeded && bulgeErr.limitKind == "bulge_steps")

    // Failure seam: NonFiniteOutput reports exact consumed step count and beats LimitExceeded.
    val seamErr = expectErr(
      RealSchurSolver.decomposeInternal(
        a = p3,
        config = RealSchurConfig(maxBulgeSteps = 1L),
        applier = BulgeStepApplier { step, iter, _, _ ->
          if (step == 1L) SchurFailure.NonFiniteOutput("seam", "injected", iter, step) else null
        },
      ),
    )
    assertTrue(seamErr is SchurFailure.NonFiniteOutput)
    assertEquals(1L, (seamErr as SchurFailure.NonFiniteOutput).bulgeChasingSteps)

    // Defensive copies, immutability, and deterministic repeated execution.
    val snap = sq.copyData()
    val d1 = expectOk(RealSchurSolver.decompose(sq))
    val d2 = expectOk(RealSchurSolver.decompose(sq))
    assertTrue(sq.copyData().contentEquals(snap))
    assertTrue(d1.copyT().copyData().contentEquals(d2.copyT().copyData()))
    assertTrue(d1.copyQ()!!.copyData().contentEquals(d2.copyQ()!!.copyData()))

    val tCopy = d1.copyT().copyData()
    tCopy[0] = -999999.0
    assertTrue(d1.copyT()[0, 0] != -999999.0)
    assertBackwardStable(eye(4), expectOk(RealSchurSolver.decompose(eye(4))))
  }

  // --- End-to-end unscale_t underflow & QR stagnation regressions ---

  @Test
  fun decompose_endToEndUnscaleTUnderflowOnStructural2x2Entry() {
    // Numerical derivation (IEEE-754 binary64, exact powers of two):
    //   scale = 2^-1000 (normal, < 1e-150), delta = 7 * 2^-39 = 0.875 * 2^-36.
    //   A = [[2^-1000, 2^-1000], [-2^-1074, (1 + delta) * 2^-1000]]
    //   where -2^-1074 == -Double.MIN_VALUE is representable in binary64.
    //   1. prescale_input: maxAbsA = (1 + delta) * 2^-1000 => scaleExp = +1000.
    //      H_s = 2^1000 * A = [[1, 1], [-2^-74, 1 + delta]] exactly (zero entries underflow).
    //   2. standardize2x2Block: (b_s > 0) != (c_s > 0) and
    //      (a_s - d_s)^2 = (7/8)^2 * 2^-72 < 2^-72 = 4 * |b_s| * |c_s|,
    //      so the block is strictly complex conjugate (isComplex == true).
    //      The proper Givens rotation G^T H_s G produces nonzero structural entry
    //      cRaw ~= -(1 - (7/8)^2) * 2^-74 = -0.234375 * 2^-74 < 0.0.
    //   3. unscale_t: scaleByPow2Exact(cRaw, -1000) ~= -0.234375 * 2^-1074,
    //      which rounds to 0.0 under IEEE-754 round-to-nearest-even.
    //      Because (1, 0) belongs to the 2x2 complex Schur block (isStructural == true
    //      and c <= r), finalizeDecomposition fails at "unscale_t" with UNDERFLOW_TO_ZERO.
    //   Meanwhile imagScaled ~= sqrt(0.234375) * 2^-37 unscales to ~0.484 * 2^-1037 > 0,
    //   confirming the failure occurs at "unscale_t" rather than "unscale_eigenvalues".
    val scale = scaleByPow2Exact(1.0, -1000)
    val delta = 7.0 * scaleByPow2Exact(1.0, -39)
    val cScaled = -scaleByPow2Exact(1.0, -74)
    val a = mat(
      doubleArrayOf(scale, scale),
      doubleArrayOf(-Double.MIN_VALUE, (1.0 + delta) * scale),
    )
    val snap = a.copyData()

    // Independently verify the internal scaled Schur entry is nonzero and underflows on unscale.
    val std = standardize2x2Block(1.0, 1.0, cScaled, 1.0 + delta)
    assertTrue("Expected strictly complex 2x2 block", std.isComplex)
    assertTrue("Expected strictly negative structural entry cRaw", std.c < 0.0)
    assertEquals(0.0, scaleByPow2Exact(std.c, -1000), 0.0)
    assertTrue("Expected unscaled imagAbs > 0", scaleByPow2Exact(std.imagAbs, -1000) > 0.0)

    // Exercise the public API directly (no internal failure-injection seam).
    val failure = expectErr(RealSchurSolver.decompose(a))
    assertTrue(a.copyData().contentEquals(snap))
    assertTrue("Expected UnrepresentableResult, got $failure", failure is SchurFailure.UnrepresentableResult)
    val unrep = failure as SchurFailure.UnrepresentableResult
    assertEquals(SchurUnrepresentableKind.UNDERFLOW_TO_ZERO, unrep.kind)
    assertEquals("unscale_t", unrep.stage)
    assertTrue(
      "Expected structural (1, 0) unscale_t detail, got: ${unrep.detail}",
      unrep.detail.contains("(1, 0)") && unrep.detail.contains("2^-1000"),
    )
  }

  @Test
  fun decompose_ordinaryZeroBitChangeForcesExceptionalShiftOnNextIteration() {
    // On P_3 = [[0, 0, 1], [1, 0, 0], [0, 1, 0]]:
    //   - Sweep 1 (ordinary shift (0,0), steps 1..2): flips subdiagonals to -1 (bits change).
    //   - Sweep 2 (ordinary shift (0,0), steps 3..4): exact zero-bit-change sweep.
    //     Must NOT return Stagnated; must set forceExceptionalNext = true.
    //   - Sweep 3 (steps 5..6): must immediately run an exceptional shift (exceptionalShifts == 1
    //     at qrIterations == 3, well before EXCEPTIONAL_SHIFT_CADENCE == 10).
    val p3 = mat(
      doubleArrayOf(0.0, 0.0, 1.0),
      doubleArrayOf(1.0, 0.0, 0.0),
      doubleArrayOf(0.0, 1.0, 0.0),
    )

    val errIter2 = expectErr(RealSchurSolver.decompose(p3, RealSchurConfig(maxBulgeSteps = 3L)))
    assertTrue("Expected LimitExceeded(bulge_steps), got $errIter2", errIter2 is SchurFailure.LimitExceeded)
    val lim2 = errIter2 as SchurFailure.LimitExceeded
    assertEquals("bulge_steps", lim2.limitKind)
    assertEquals(2, lim2.qrIterations)
    assertEquals(4L, lim2.bulgeChasingSteps)
    assertEquals(0, lim2.exceptionalShifts)

    val errIter3 = expectErr(RealSchurSolver.decompose(p3, RealSchurConfig(maxBulgeSteps = 4L)))
    assertTrue("Expected LimitExceeded(bulge_steps), got $errIter3", errIter3 is SchurFailure.LimitExceeded)
    val lim3 = errIter3 as SchurFailure.LimitExceeded
    assertEquals("bulge_steps", lim3.limitKind)
    assertEquals(3, lim3.qrIterations)
    assertEquals(5L, lim3.bulgeChasingSteps)
    assertEquals(1, lim3.exceptionalShifts)

    // Full public solve completes cleanly via the forced exceptional shift.
    val decomp = expectOk(RealSchurSolver.decompose(p3))
    assertTrue("Expected at least one exceptional shift on P_3", decomp.stats.exceptionalShifts >= 1)
    assertBackwardStable(p3, decomp)
  }

  @Test
  fun decompose_exceptionalZeroBitChangeSweepReturnsStagnated() {
    // An exact IEEE-754 binary64 fixed point under the ad-hoc Wilkinson exceptional shift constants
    // (0.75, -0.4375) is not directly produced by P_3 or P_4. Use the minimal internal ShiftOverride
    // seam solely on sweep 3 (where useExceptionalShift is genuinely true because sweep 2 on P_3
    // hit a real ordinary-shift zero-bit-change sweep and set forceExceptionalNext = true) to
    // supply P_3's fixed-point shift (0, 0, -1, 0) and execute the real stagnation branch.
    val p3 = mat(
      doubleArrayOf(0.0, 0.0, 1.0),
      doubleArrayOf(1.0, 0.0, 0.0),
      doubleArrayOf(0.0, 1.0, 0.0),
    )
    val observedExceptional = ArrayList<Boolean>()
    val failure = expectErr(
      RealSchurSolver.decomposeInternal(
        a = p3,
        config = RealSchurConfig(),
        applier = null,
        shiftOverride = ShiftOverride { qrIter, useExceptional, _, _ ->
          observedExceptional.add(useExceptional)
          if (qrIter == 3) doubleArrayOf(0.0, 0.0, -1.0, 0.0) else null
        },
      ),
    )

    // Sweeps 1 and 2 were ordinary (sweep 2 zero-bit-change did NOT return Stagnated);
    // sweep 3 was genuinely scheduled as exceptional via forceExceptionalNext.
    assertEquals(listOf(false, false, true), observedExceptional)
    assertTrue("Expected Stagnated on zero-bit-change exceptional sweep, got $failure", failure is SchurFailure.Stagnated)
    val stag = failure as SchurFailure.Stagnated
    assertEquals(3, stag.qrIterations)
    assertEquals(6L, stag.bulgeChasingSteps)
    assertEquals(1, stag.exceptionalShifts)
    assertEquals(0, stag.activeStart)
    assertEquals(2, stag.activeEnd)
  }

  @Test
  fun decompose_interiorActiveBlockWithExistingZeroSubdiagonalPreservesExceptionalScheduling() {
    // Part A: Interior P_3 active block [1, 3] with existing zeros H[4, 3] == 0 and H[1, 0] == 0.
    // Sweep 2 hits an ordinary-shift zero-bit-change sweep and sets forceExceptionalNext = true;
    // scanning the already-zero H[1, 0] == 0 before sweep 3 must NOT clear forceExceptionalNext.
    val block5P3 = mat(
      doubleArrayOf(9.0, 0.3, -0.2, 0.1, 0.4),
      doubleArrayOf(0.0, 0.0, 0.0, 1.0, 0.5),
      doubleArrayOf(0.0, 1.0, 0.0, 0.0, -0.3),
      doubleArrayOf(0.0, 0.0, 1.0, 0.0, 0.2),
      doubleArrayOf(0.0, 0.0, 0.0, 0.0, -7.0),
    )
    val p3Err = expectErr(RealSchurSolver.decompose(block5P3, RealSchurConfig(maxBulgeSteps = 4L)))
    assertTrue("Expected LimitExceeded(bulge_steps), got $p3Err", p3Err is SchurFailure.LimitExceeded)
    val p3Lim = p3Err as SchurFailure.LimitExceeded
    assertEquals(3, p3Lim.qrIterations)
    assertEquals(5L, p3Lim.bulgeChasingSteps)
    assertEquals(1, p3Lim.exceptionalShifts)

    val d5P3 = expectOk(RealSchurSolver.decompose(block5P3))
    assertTrue("Expected exceptional shift on interior P_3 block", d5P3.stats.exceptionalShifts >= 1)
    assertBackwardStable(block5P3, d5P3)

    // Part B: Interior 3x3 block [1, 3] whose ordinary sweeps 1..10 ALL change bits, with existing
    // zero subdiagonal H[1, 0] == 0 scanned before every iteration. Repeatedly scanning H[1, 0] == 0
    // must NOT reset itersSinceDeflation, so cadence triggers an exceptional shift on iteration 11.
    val block5Cadence = mat(
      doubleArrayOf(9.0, 0.3, -0.2, 0.1, 0.4),
      doubleArrayOf(0.0, 0.0, 0.0, 1.0, 0.5),
      doubleArrayOf(0.0, 1e-20, 0.0, 0.0, -0.3),
      doubleArrayOf(0.0, 0.0, 1e-20, 0.0, 0.2),
      doubleArrayOf(0.0, 0.0, 0.0, 0.0, -7.0),
    )
    val cad10Err = expectErr(RealSchurSolver.decompose(block5Cadence, RealSchurConfig(maxBulgeSteps = 19L)))
    assertTrue("Expected LimitExceeded(bulge_steps), got $cad10Err", cad10Err is SchurFailure.LimitExceeded)
    val cad10 = cad10Err as SchurFailure.LimitExceeded
    assertEquals(10, cad10.qrIterations)
    assertEquals(20L, cad10.bulgeChasingSteps)
    assertEquals(0, cad10.exceptionalShifts)

    val cad11Err = expectErr(RealSchurSolver.decompose(block5Cadence, RealSchurConfig(maxBulgeSteps = 20L)))
    assertTrue("Expected LimitExceeded(bulge_steps), got $cad11Err", cad11Err is SchurFailure.LimitExceeded)
    val cad11 = cad11Err as SchurFailure.LimitExceeded
    assertEquals(11, cad11.qrIterations)
    assertEquals(21L, cad11.bulgeChasingSteps)
    assertEquals(1, cad11.exceptionalShifts)

    // block5Cadence converges cleanly with maxExceptionalShifts == 1 (1 is allowed, not rejected).
    val dCad = expectOk(
      RealSchurSolver.decompose(
        block5Cadence,
        RealSchurConfig(maxExceptionalShifts = 1, maxQrIterationsPerOrder = 10),
      ),
    )
    assertEquals(1, dCad.stats.exceptionalShifts)
    assertBackwardStable(block5Cadence, dCad)

    // Exact QR iteration cap on interior block [1, 3] (5 * 1 = 5 iterations).
    val dncErr = expectErr(
      RealSchurSolver.decompose(block5Cadence, RealSchurConfig(maxQrIterationsPerOrder = 1)),
    )
    assertTrue("Expected DidNotConverge, got $dncErr", dncErr is SchurFailure.DidNotConverge)
    val dnc = dncErr as SchurFailure.DidNotConverge
    assertEquals(5, dnc.qrIterations)
    assertEquals(5, dnc.maxQrIterations)
    assertEquals(0, dnc.exceptionalShifts)
    assertEquals(1, dnc.activeStart)
    assertEquals(3, dnc.activeEnd)

    // Two decoupled P_3 blocks require >= 2 exceptional shifts: limit = 1 must reject the 2nd attempt.
    val twoP3 = mat(
      doubleArrayOf(9.0, 0.2, 0.0, 0.0, 0.1, 0.0, 0.0),
      doubleArrayOf(0.0, 0.0, 0.0, 1.0, 0.3, 0.0, 0.0),
      doubleArrayOf(0.0, 1.0, 0.0, 0.0, 0.0, 0.2, 0.0),
      doubleArrayOf(0.0, 0.0, 1.0, 0.0, 0.0, 0.0, -0.1),
      doubleArrayOf(0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 1.0),
      doubleArrayOf(0.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0),
      doubleArrayOf(0.0, 0.0, 0.0, 0.0, 0.0, 1.0, 0.0),
    )
    val excLimitErr = expectErr(
      RealSchurSolver.decompose(twoP3, RealSchurConfig(maxExceptionalShifts = 1)),
    )
    assertTrue(
      "Expected LimitExceeded(exceptional_shifts), got $excLimitErr",
      excLimitErr is SchurFailure.LimitExceeded && excLimitErr.limitKind == "exceptional_shifts" &&
        excLimitErr.observed == 2L && excLimitErr.limit == 1L && excLimitErr.exceptionalShifts == 2,
    )
  }
}
