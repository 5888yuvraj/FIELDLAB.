package com.example.physics.math

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.sin
import kotlin.math.sqrt

class ComplexAndPhasorTest {

  private fun assertExactBits(expected: Double, actual: Double, label: String = "") {
    assertEquals(
      "$label expected $expected (bits=${expected.toRawBits()}) but got $actual (bits=${actual.toRawBits()})",
      expected.toRawBits(),
      actual.toRawBits(),
    )
  }

  private fun assertComplexApprox(expected: Complex, actual: Complex, absTol: Double = 1e-12, relTol: Double = 1e-12) {
    assertTrue(
      "Expected $expected ≈ $actual (diff=${(expected - actual).abs()})",
      expected.isApproxEqual(actual, absTol, relTol),
    )
  }

  @Test
  fun arithmeticIdentities_conjugation_andClassification() {
    val a = Complex(2.5, -1.75)
    val b = Complex(-0.8, 3.2)
    val c = Complex(1.2, 0.4)

    assertComplexApprox(a + b, b + a)
    assertComplexApprox((a * b) * c, a * (b * c))
    assertComplexApprox(a * (b + c), a * b + a * c)
    assertComplexApprox((a * b).conj(), a.conj() * b.conj())
    assertComplexApprox(a * a.conj(), Complex.ofReal(a.absSquared()))
    assertComplexApprox(2.0 * a, a * 2.0)
    assertComplexApprox((3.0 - a) + a, Complex.ofReal(3.0))
    assertComplexApprox(6.0 / a, Complex.ofReal(6.0) / a)

    assertEquals(ComplexKind.FINITE, a.kind)
    assertEquals(ComplexKind.INFINITE, Complex(Double.POSITIVE_INFINITY, 0.0).kind)
    assertEquals(ComplexKind.NAN, Complex(Double.POSITIVE_INFINITY, Double.NaN).kind)
    assertTrue(Complex(-0.0, 0.0).isZero)
    assertFalse(Complex(-0.0, 0.0).canonicalizeZero().re.toRawBits() < 0L)
    assertEquals(Complex.NAN, Complex.fromPolar(-1.0, 0.0))
    assertTrue(ComplexFunctions.tryFromPolar(-1.0, 0.0) is ComplexResult.Err)
    assertTrue(ComplexFunctions.tryFromPolar(Double.NaN, 0.0) is ComplexResult.Err)
  }

  @Test
  fun division_reciprocal_zeroDivisors_andNonFiniteRules() {
    val a = Complex(3.5, -2.25)
    val b = Complex(-1.25, 4.0)
    assertComplexApprox((a / b) * b, a)
    assertComplexApprox(b.reciprocal() * b, Complex.ONE)

    // Signed-zero divisors: unchecked -> NAN, checked -> DivisionByZero.
    for (z0 in listOf(Complex(0.0, 0.0), Complex(0.0, -0.0), Complex(-0.0, 0.0), Complex(-0.0, -0.0))) {
      assertTrue((a / z0).isNaN)
      assertTrue(z0.reciprocal().isNaN)
      val err = ComplexFunctions.tryDivide(a, z0)
      assertTrue(err is ComplexResult.Err && err.failure is ComplexFailure.DivisionByZero)
      val rErr = ComplexFunctions.tryReciprocal(z0)
      assertTrue(rErr is ComplexResult.Err && rErr.failure is ComplexFailure.DivisionByZero)
    }

    // Infinite & NaN division rules.
    assertEquals(Complex.ZERO, a / Complex(Double.POSITIVE_INFINITY, 1.0))
    assertTrue((Complex(Double.POSITIVE_INFINITY, 0.0) / Complex(Double.POSITIVE_INFINITY, 0.0)).isNaN)
    val singleAxis = Complex(Double.POSITIVE_INFINITY, 0.0) / Complex(0.0, 2.0)
    assertEquals(0.0, singleAxis.re, 0.0)
    assertEquals(Double.NEGATIVE_INFINITY, singleAxis.im, 0.0)
    assertTrue((Complex(Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY) / Complex(1.0, 1.0)).isNaN)
    assertTrue((Complex.NAN / b).isNaN)
    assertTrue((a / Complex.NAN).isNaN)
  }

  @Test
  fun extremeScaling_similarAndMixedScaleMultiplicationAndDivision() {
    // Similar-scale overflow cancellation: (1e200 + 1e200i)^2 -> (0, +Inf) instead of (NaN, +Inf).
    val big = Complex(1e200, 1e200)
    val sq = big * big
    assertEquals(0.0, sq.re, 0.0)
    assertEquals(Double.POSITIVE_INFINITY, sq.im, 0.0)

    // Extreme finite division recovery.
    val maxPair = Complex(1e308, 1e308)
    assertComplexApprox(Complex.ONE, maxPair / maxPair, absTol = 1e-14, relTol = 1e-14)
    val tinyPair = Complex(Double.MIN_VALUE, Double.MIN_VALUE)
    assertComplexApprox(Complex.ONE, tinyPair / tinyPair, absTol = 1e-14, relTol = 1e-14)

    // Mixed-scale finite multiplication (assert components separately so large im cannot mask re).
    val m1 = Complex(1e200, 1e-100)
    val m2 = Complex(2e-200, 1e100)
    val mp = m1 * m2
    assertEquals(1.0, mp.re, 1e-12)
    assertEquals(1e300, mp.im, 1e300 * 1e-12)
    val mCancel = m1 * Complex(1e-200, 1e100)
    assertEquals(0.0, mCancel.re, 1e-12)
    assertEquals(1e300, mCancel.im, 1e300 * 1e-12)

    // Infinite multiplication recovery vs indeterminate Inf * 0.
    val infOne = Complex(Double.POSITIVE_INFINITY, 0.0) * Complex(1.0, 0.0)
    assertEquals(Double.POSITIVE_INFINITY, infOne.re, 0.0)
    assertEquals(0.0, infOne.im, 0.0)
    assertTrue((Complex(Double.POSITIVE_INFINITY, 0.0) * Complex.ZERO).isNaN)
    assertTrue((Complex(Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY) * Complex(1.0, 1.0)).isNaN)
  }

  @Test
  fun integerPowers_intMinValue_zeroBase_andPrincipalBranchPowers() {
    val z = Complex(1.0, 2.0)
    assertEquals(Complex.ONE, ComplexFunctions.pow(Complex.ZERO, 0))
    assertEquals(Complex.ONE, ComplexFunctions.pow(z, 0))
    assertComplexApprox(z * z * z, ComplexFunctions.pow(z, 3))
    assertComplexApprox((z * z).reciprocal(), ComplexFunctions.pow(z, -2))
    assertTrue(ComplexFunctions.pow(Complex.ZERO, -1).isNaN)

    // Int.MIN_VALUE safety: 1^(Int.MIN_VALUE) == 1, i^(Int.MIN_VALUE) == 1 (divisible by 4).
    assertEquals(Complex.ONE, ComplexFunctions.pow(Complex.ONE, Int.MIN_VALUE))
    assertComplexApprox(Complex.ONE, ComplexFunctions.pow(Complex.I, Int.MIN_VALUE), absTol = 1e-14, relTol = 1e-14)

    // General complex power edge cases & principal branch.
    assertEquals(Complex.ONE, ComplexFunctions.pow(Complex.ZERO, Complex.ZERO))
    assertEquals(Complex.ZERO, ComplexFunctions.pow(Complex.ZERO, Complex(2.0, 0.0)))
    assertTrue(ComplexFunctions.pow(Complex.ZERO, Complex(1.0, 1.0)).isNaN)
    assertTrue(ComplexFunctions.pow(Complex.ZERO, Complex(-1.0, 0.0)).isNaN)
    assertTrue(ComplexFunctions.pow(Complex(Double.POSITIVE_INFINITY, 0.0), Complex.ONE).isNaN)

    // (-1)^(1/2) on principal branch = +i.
    assertComplexApprox(Complex.I, ComplexFunctions.pow(Complex.MINUS_ONE, Complex(0.5, 0.0)), absTol = 1e-14, relTol = 1e-14)
  }

  @Test
  fun logAbs_handlesZero_subnormal_maxFinite_inf_andNaN() {
    for (z0 in listOf(Complex(0.0, 0.0), Complex(0.0, -0.0), Complex(-0.0, 0.0), Complex(-0.0, -0.0))) {
      assertEquals(Double.NEGATIVE_INFINITY, z0.logAbs(), 0.0)
    }
    assertEquals(Double.POSITIVE_INFINITY, Complex(Double.POSITIVE_INFINITY, Double.NaN).logAbs(), 0.0)
    assertTrue(Complex(Double.NaN, 1.0).logAbs().isNaN())

    val sub = Complex(Double.MIN_VALUE, Double.MIN_VALUE).logAbs()
    assertTrue(sub.isFinite())
    assertEquals(ln(Double.MIN_VALUE) + 0.5 * ln(2.0), sub, 1e-12)

    val maxLog = Complex(Double.MAX_VALUE, Double.MAX_VALUE).logAbs()
    assertTrue(maxLog.isFinite())
    assertEquals(ln(Double.MAX_VALUE) + 0.5 * ln(2.0), maxLog, 1e-12)
  }

  @Test
  fun signedZero_arg_ln_andSqrt_branchCuts() {
    // Closed [-pi, +pi] range at all four signed-zero origins.
    assertExactBits(+0.0, Complex(+0.0, +0.0).arg(), "arg(+0,+0)")
    assertExactBits(-0.0, Complex(+0.0, -0.0).arg(), "arg(+0,-0)")
    assertEquals(PI, Complex(-0.0, +0.0).arg(), 0.0)
    assertEquals(-PI, Complex(-0.0, -0.0).arg(), 0.0)

    // Negative real axis upper/lower branch cut.
    assertEquals(PI, Complex(-1.0, +0.0).arg(), 0.0)
    assertEquals(-PI, Complex(-1.0, -0.0).arg(), 0.0)

    // ln at zero & branch cut.
    val lnNegZero = ComplexFunctions.ln(Complex(-0.0, -0.0))
    assertEquals(Double.NEGATIVE_INFINITY, lnNegZero.re, 0.0)
    assertEquals(-PI, lnNegZero.im, 0.0)
    assertTrue(ComplexFunctions.tryLn(Complex.ZERO) is ComplexResult.Err)
    val lnCut = ComplexFunctions.ln(Complex(-1.0, -0.0))
    assertEquals(0.0, lnCut.re, 1e-15)
    assertEquals(-PI, lnCut.im, 0.0)

    // sqrt continuous at zero preserving imag sign, branch cut on (-inf, 0), and extreme scaling.
    assertExactBits(+0.0, ComplexFunctions.sqrt(Complex(-0.0, +0.0)).re, "sqrt(-0,+0).re")
    assertExactBits(+0.0, ComplexFunctions.sqrt(Complex(-0.0, +0.0)).im, "sqrt(-0,+0).im")
    assertExactBits(+0.0, ComplexFunctions.sqrt(Complex(+0.0, -0.0)).re, "sqrt(+0,-0).re")
    assertExactBits(-0.0, ComplexFunctions.sqrt(Complex(+0.0, -0.0)).im, "sqrt(+0,-0).im")

    assertEquals(Complex(0.0, 1.0), ComplexFunctions.sqrt(Complex(-1.0, +0.0)))
    assertEquals(Complex(0.0, -1.0), ComplexFunctions.sqrt(Complex(-1.0, -0.0)))

    val sample = Complex(-2.3, 4.7)
    val rt = ComplexFunctions.sqrt(sample)
    assertTrue(rt.re >= 0.0)
    assertComplexApprox(sample, rt * rt, absTol = 1e-13, relTol = 1e-13)

    val bigRt = ComplexFunctions.sqrt(Complex(Double.MAX_VALUE, 0.0))
    assertTrue(bigRt.isFinite)
    assertEquals(sqrt(Double.MAX_VALUE), bigRt.re, sqrt(Double.MAX_VALUE) * 1e-14)
    val tinyRt = ComplexFunctions.sqrt(Complex(Double.MIN_VALUE, 0.0))
    assertTrue(tinyRt.isFinite && tinyRt.re > 0.0)
  }

  @Test
  fun exp_identities_overflowContract_andNonFiniteInputs() {
    val theta = 1.2345
    assertComplexApprox(Complex(cos(theta), sin(theta)), ComplexFunctions.exp(Complex(0.0, theta)))

    val z = Complex(1.4, -2.1)
    assertComplexApprox(z, ComplexFunctions.exp(ComplexFunctions.ln(z)), absTol = 1e-13, relTol = 1e-13)

    // Real-axis overflow avoids Inf * 0 = NaN.
    val expBigReal = ComplexFunctions.exp(Complex(710.0, 0.0))
    assertEquals(Double.POSITIVE_INFINITY, expBigReal.re, 0.0)
    assertExactBits(+0.0, expBigReal.im, "exp(710,+0).im")

    // Documented v1 limitation: exp(710, 0.5) overflows to +Inf components.
    val expLim = ComplexFunctions.exp(Complex(710.0, 0.5))
    assertEquals(Double.POSITIVE_INFINITY, expLim.re, 0.0)
    assertEquals(Double.POSITIVE_INFINITY, expLim.im, 0.0)

    // Non-finite contracts.
    val negInf = ComplexFunctions.exp(Complex(Double.NEGATIVE_INFINITY, 1.0))
    assertExactBits(+0.0, negInf.re, "exp(-Inf,1).re")
    assertExactBits(+0.0, negInf.im, "exp(-Inf,1).im")
    assertTrue(ComplexFunctions.exp(Complex(1.0, Double.POSITIVE_INFINITY)).isNaN)
    assertTrue(ComplexFunctions.exp(Complex(Double.NaN, -0.0)).re.isNaN())
    assertExactBits(-0.0, ComplexFunctions.exp(Complex(Double.NaN, -0.0)).im, "exp(NaN,-0).im")
  }

  @Test
  fun trigAndHyperbolic_identities_saturation_andPoles() {
    val z = Complex(0.7, -0.9)
    val s = ComplexFunctions.sin(z)
    val c = ComplexFunctions.cos(z)
    assertComplexApprox(Complex.ONE, s * s + c * c, absTol = 1e-13, relTol = 1e-13)
    assertComplexApprox(s / c, ComplexFunctions.tan(z), absTol = 1e-13, relTol = 1e-13)

    val sh = ComplexFunctions.sinh(z)
    val ch = ComplexFunctions.cosh(z)
    assertComplexApprox(Complex.ONE, ch * ch - sh * sh, absTol = 1e-13, relTol = 1e-13)
    assertComplexApprox(sh / ch, ComplexFunctions.tanh(z), absTol = 1e-13, relTol = 1e-13)

    // Large-argument saturation contract (norm error < 1e-15, not exact zero real/imag).
    assertComplexApprox(Complex(0.0, 1.0), ComplexFunctions.tan(Complex(1.3, 25.0)), absTol = 1e-15, relTol = 1e-15)
    assertComplexApprox(Complex(0.0, -1.0), ComplexFunctions.tan(Complex(1.3, -25.0)), absTol = 1e-15, relTol = 1e-15)
    assertComplexApprox(Complex(1.0, 0.0), ComplexFunctions.tanh(Complex(25.0, 1.3)), absTol = 1e-15, relTol = 1e-15)
    assertComplexApprox(Complex(-1.0, 0.0), ComplexFunctions.tanh(Complex(-25.0, 1.3)), absTol = 1e-15, relTol = 1e-15)

    // Huge orthogonal component does not overflow 2*x / 2*y.
    assertTrue(ComplexFunctions.tan(Complex(1e308, 1.0)).isFinite)
    assertTrue(ComplexFunctions.tanh(Complex(1.0, 1e308)).isFinite)

    // Real-axis tan & imaginary-axis tanh parity.
    assertEquals(kotlin.math.tan(PI / 2.0), ComplexFunctions.tan(Complex(PI / 2.0, 0.0)).re, 0.0)
    assertEquals(kotlin.math.tan(0.5), ComplexFunctions.tanh(Complex(0.0, 0.5)).im, 0.0)

    // Non-finite boundaries.
    assertEquals(Complex(0.0, 1.0), ComplexFunctions.tan(Complex(0.5, Double.POSITIVE_INFINITY)))
    assertTrue(ComplexFunctions.tan(Complex(Double.POSITIVE_INFINITY, 0.5)).isNaN)
    assertEquals(Complex(1.0, 0.0), ComplexFunctions.tanh(Complex(Double.POSITIVE_INFINITY, 0.5)))
    assertTrue(ComplexFunctions.tanh(Complex(0.5, Double.POSITIVE_INFINITY)).isNaN)
  }

  @Test
  fun phasor_conventionConversion_andRealSignalRoundTrip() {
    val amp = 3.5
    val phase = 0.72
    val omega = 2.0 * PI * 50.0
    val pEng = (Phasors.tryFromCosine(amp, phase, HarmonicConvention.ENGINEERING_E_PLUS_J_OMEGA_T) as ComplexResult.Ok).value
    val pPhys = pEng.convertConvention(HarmonicConvention.PHYSICS_E_MINUS_I_OMEGA_T)

    assertEquals(amp, pEng.magnitude, 1e-14)
    assertEquals(amp, pPhys.magnitude, 1e-14)
    assertEquals(phase, pEng.phaseRad, 1e-14)
    assertEquals(-phase, pPhys.phaseRad, 1e-14)
    assertComplexApprox(pEng.value, pPhys.convertConvention(HarmonicConvention.ENGINEERING_E_PLUS_J_OMEGA_T).value, 1e-14, 1e-14)

    for (t in doubleArrayOf(0.0, 0.0023, 0.011, 0.037)) {
      val exact = amp * cos(omega * t + phase)
      assertEquals(exact, pEng.evaluateReal(omega, t), 1e-12)
      assertEquals(exact, pPhys.evaluateReal(omega, t), 1e-12)
    }

    assertTrue(Phasors.tryFromPolar(-1.0, 0.0, HarmonicConvention.ENGINEERING_E_PLUS_J_OMEGA_T) is ComplexResult.Err)
  }

  @Test
  fun complexArray_defensiveCopy_validation_andBounds() {
    val reIn = doubleArrayOf(1.0, 2.0, 3.0)
    val imIn = doubleArrayOf(-1.0, 0.0, 4.0)
    val arr = (ComplexArray.create(reIn, imIn) as ComplexResult.Ok).value

    // Input mutation does not affect ComplexArray.
    reIn[0] = 999.0
    imIn[2] = -999.0
    assertEquals(Complex(1.0, -1.0), arr[0])
    assertEquals(Complex(3.0, 4.0), arr[2])

    // Exported copy mutation does not affect ComplexArray.
    val reOut = arr.copyReal()
    val imOut = arr.copyImag()
    reOut[1] = -888.0
    imOut[1] = 888.0
    assertEquals(2.0, arr.realAt(1), 0.0)
    assertEquals(0.0, arr.imagAt(1), 0.0)

    // fromReal and zeros.
    val realOnly = ComplexArray.fromReal(doubleArrayOf(5.0, 6.0))
    assertEquals(Complex(5.0, 0.0), realOnly[0])
    assertEquals(Complex(6.0, 0.0), realOnly[1])
    val zeros = (ComplexArray.zeros(3) as ComplexResult.Ok).value
    assertEquals(3, zeros.size)
    assertEquals(Complex.ZERO, zeros[2])

    // Dimension mismatch & invalid size.
    val mismatch = ComplexArray.create(doubleArrayOf(1.0, 2.0), doubleArrayOf(1.0))
    assertTrue(mismatch is ComplexResult.Err && mismatch.failure is ComplexFailure.DimensionMismatch)
    val neg = ComplexArray.zeros(-1)
    assertTrue(neg is ComplexResult.Err && neg.failure is ComplexFailure.InvalidInput)

    // Bounds check.
    var threw = false
    try {
      arr[3]
    } catch (_: IndexOutOfBoundsException) {
      threw = true
    }
    assertTrue("Expected IndexOutOfBoundsException", threw)
  }
}
