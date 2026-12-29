package com.example.physics.foundations

import com.example.physics.math.Complex
import com.example.physics.math.GaussLegendreOrder
import com.example.physics.math.Quadrature
import com.example.physics.math.QuadratureResult
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.sin
import kotlin.math.sqrt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SpecialFunctionsTest {

  private fun assertThrowsIae(block: () -> Unit) {
    try {
      block()
      throw AssertionError("Expected IllegalArgumentException but none was thrown")
    } catch (_: IllegalArgumentException) {
      // Expected
    }
  }

  private fun assertRelClose(expected: Double, actual: Double, relTol: Double, msg: String = "") {
    val tol = maxOf(relTol * abs(expected), relTol)
    assertEquals(msg, expected, actual, if (expected == 0.0) relTol else maxOf(relTol * abs(expected), 1e-15))
  }

  private fun glIntegrate(
    a: Double,
    b: Double,
    subintervals: Int = 1,
    f: (Double) -> Double,
  ): Double {
    val res = Quadrature.gaussLegendre(f, a, b, GaussLegendreOrder.N16, subintervals)
    return (res as QuadratureResult.Succeeded).value
  }

  @Test
  fun gammaAndFactorials_matchAnalyticalValuesAndRejectPoles() {
    assertRelClose(sqrt(PI), SpecialFunctions.gamma(0.5), 1e-14, "Gamma(1/2)")
    assertRelClose(0.5 * sqrt(PI), SpecialFunctions.gamma(1.5), 1e-14, "Gamma(3/2)")
    assertRelClose(-2.0 * sqrt(PI), SpecialFunctions.gamma(-0.5), 1e-14, "Gamma(-1/2)")
    assertRelClose(24.0, SpecialFunctions.gamma(5.0), 1e-14, "Gamma(5)=4!")
    assertRelClose(1.0, SpecialFunctions.gamma(1.0), 1e-14, "Gamma(1)")
    assertRelClose(SpecialFunctions.factorial(10), SpecialFunctions.gamma(11.0), 1e-13, "Gamma(11)=10!")

    // Stirling check for large logFactorial(1000)
    // Exact ln(1000!) ≈ 5912.128178488163
    assertRelClose(5912.128_178_488_163, SpecialFunctions.logFactorial(1000), 1e-12, "ln(1000!)")

    // Euler reflection identity Γ(z)Γ(1-z) = π / sin(πz)
    for (z in doubleArrayOf(0.15, 0.25, 0.37, 0.72, -1.35)) {
      val lhs = SpecialFunctions.gamma(z) * SpecialFunctions.gamma(1.0 - z)
      val rhs = PI / sin(PI * z)
      assertRelClose(rhs, lhs, 1e-13, "Reflection z=$z")
    }

    assertEquals(1.0, SpecialFunctions.doubleFactorial(-1), 0.0)
    assertEquals(1.0, SpecialFunctions.doubleFactorial(0), 0.0)
    assertEquals(945.0, SpecialFunctions.doubleFactorial(9), 0.0)
    assertEquals(3840.0, SpecialFunctions.doubleFactorial(10), 0.0)
    assertEquals(252.0, SpecialFunctions.binomial(10, 5), 1e-12)
    assertRelClose(ln(252.0), SpecialFunctions.logBinomial(10, 5), 1e-13)

    // Poles & overflow guards
    assertThrowsIae { SpecialFunctions.gamma(0.0) }
    assertThrowsIae { SpecialFunctions.gamma(-1.0) }
    assertThrowsIae { SpecialFunctions.gamma(-4.0) }
    assertThrowsIae { SpecialFunctions.logGamma(0.0) }
    assertThrowsIae { SpecialFunctions.logGamma(-3.0) }
    assertThrowsIae { SpecialFunctions.factorial(171) }
    assertThrowsIae { SpecialFunctions.factorial(-1) }
    assertThrowsIae { SpecialFunctions.logFactorial(-1) }
  }

  @Test
  fun errorFunctions_matchReferenceValuesAndLargeTailAsymptotics() {
    assertEquals(0.0, SpecialFunctions.erf(0.0), 0.0)
    assertEquals(1.0, SpecialFunctions.erfc(0.0), 0.0)
    assertEquals(1.0, SpecialFunctions.erf(Double.POSITIVE_INFINITY), 0.0)
    assertEquals(-1.0, SpecialFunctions.erf(Double.NEGATIVE_INFINITY), 0.0)
    assertEquals(0.0, SpecialFunctions.erfc(Double.POSITIVE_INFINITY), 0.0)
    assertEquals(2.0, SpecialFunctions.erfc(Double.NEGATIVE_INFINITY), 0.0)

    // Independent NIST DLMF reference values
    assertRelClose(0.520_499_877_813_046_5, SpecialFunctions.erf(0.5), 1e-14, "erf(0.5)")
    assertRelClose(0.842_700_792_949_714_9, SpecialFunctions.erf(1.0), 1e-14, "erf(1)")
    assertRelClose(0.966_105_146_475_310_8, SpecialFunctions.erf(1.5), 1e-14, "erf(1.5)")
    assertRelClose(0.995_322_265_018_952_7, SpecialFunctions.erf(2.0), 1e-14, "erf(2)")
    assertRelClose(0.999_977_909_503_001_4, SpecialFunctions.erf(3.0), 1e-14, "erf(3)")
    assertRelClose(-SpecialFunctions.erf(2.0), SpecialFunctions.erf(-2.0), 1e-15, "odd symmetry")

    assertRelClose(1.537_459_794_428_035e-12, SpecialFunctions.erfc(5.0), 1e-13, "erfc(5)")
    assertRelClose(2.088_487_583_762_545e-45, SpecialFunctions.erfc(10.0), 1e-12, "erfc(10)")

    // Seam continuity around x = 1.5
    assertRelClose(SpecialFunctions.erfc(1.499_999), SpecialFunctions.erfc(1.500_001), 1e-5)

    // Scaled erfcx(100) stays finite and matches 1/(z*sqrt(pi))*(1 - 1/(2z^2) + 3/(4z^4))
    val z = 100.0
    val asym = (1.0 / (z * sqrt(PI))) * (1.0 - 1.0 / (2.0 * z * z) + 3.0 / (4.0 * z * z * z * z))
    assertRelClose(asym, SpecialFunctions.erfcx(z), 1e-10, "erfcx(100)")
    assertThrowsIae { SpecialFunctions.erf(Double.NaN) }
  }

  @Test
  fun besselJAndY_matchDlmfValuesZerosAndWronskianAcrossAllRegimes() {
    // DLMF reference values for J_0, J_1, J_2
    assertEquals(1.0, SpecialFunctions.besselJ0(0.0), 0.0)
    assertEquals(0.0, SpecialFunctions.besselJ1(0.0), 0.0)
    assertRelClose(0.765_197_686_557_966_6, SpecialFunctions.besselJ0(1.0), 1e-14, "J0(1)")
    assertRelClose(0.223_890_779_141_235_7, SpecialFunctions.besselJ0(2.0), 1e-14, "J0(2)")
    assertRelClose(-0.245_935_764_451_348_3, SpecialFunctions.besselJ0(10.0), 1e-13, "J0(10)")
    assertRelClose(0.096_266_783_275_958_12, SpecialFunctions.besselJ0(25.0), 1e-13, "J0(25)")

    assertRelClose(0.440_050_585_744_933_5, SpecialFunctions.besselJ1(1.0), 1e-14, "J1(1)")
    assertRelClose(0.576_724_807_756_873_4, SpecialFunctions.besselJ1(2.0), 1e-14, "J1(2)")
    assertRelClose(0.043_472_746_168_861_4, SpecialFunctions.besselJ1(10.0), 1e-13, "J1(10)")
    assertRelClose(0.114_903_484_931_900_48, SpecialFunctions.besselJ(2, 1.0), 1e-14, "J2(1)")

    // First zeros of J0 and J1
    assertEquals(0.0, SpecialFunctions.besselJ0(2.404_825_557_695_773), 1e-13)
    assertEquals(0.0, SpecialFunctions.besselJ1(3.831_705_970_207_512_5), 1e-13)

    // Parity and negative-order symmetry
    assertRelClose(-SpecialFunctions.besselJ(1, 3.2), SpecialFunctions.besselJ(-1, 3.2), 1e-14)
    assertRelClose(SpecialFunctions.besselJ(2, 3.2), SpecialFunctions.besselJ(-2, 3.2), 1e-14)
    assertRelClose(-SpecialFunctions.besselJ(3, 3.2), SpecialFunctions.besselJ(3, -3.2), 1e-14)

    // DLMF reference values for Y_0, Y_1 across series (x<=8), Neumann (8<x<=22), Hankel (x>22)
    assertRelClose(0.088_256_964_215_676_96, SpecialFunctions.besselY0(1.0), 1e-13, "Y0(1)")
    assertRelClose(0.510_375_672_649_745_1, SpecialFunctions.besselY0(2.0), 1e-13, "Y0(2)")
    assertRelClose(-0.781_212_821_300_288_7, SpecialFunctions.besselY1(1.0), 1e-13, "Y1(1)")
    assertRelClose(-0.107_032_431_540_937_54, SpecialFunctions.besselY1(2.0), 1e-13, "Y1(2)")
    assertRelClose(0.055_671_167_283_599_39, SpecialFunctions.besselY0(10.0), 1e-12, "Y0(10)")
    assertRelClose(0.249_015_424_206_953_9, SpecialFunctions.besselY1(10.0), 1e-12, "Y1(10)")

    // Seam continuity at x = 8 and x = 22
    assertEquals(SpecialFunctions.besselY0(7.9999), SpecialFunctions.besselY0(8.0001), 1e-4)
    assertEquals(SpecialFunctions.besselY1(21.9999), SpecialFunctions.besselY1(22.0001), 1e-4)

    // Independent Wronskian check: J_n(x) Y_{n+1}(x) - J_{n+1}(x) Y_n(x) = -2 / (π x)
    val xs = doubleArrayOf(0.2, 1.0, 2.5, 7.9, 8.1, 12.0, 18.5, 21.9, 22.1, 35.0, 60.0)
    for (x in xs) {
      val expected = -2.0 / (PI * x)
      for (n in 0..3) {
        val w = SpecialFunctions.besselJ(n, x) * SpecialFunctions.besselY(n + 1, x) -
          SpecialFunctions.besselJ(n + 1, x) * SpecialFunctions.besselY(n, x)
        assertRelClose(expected, w, 1e-11, "Wronskian(J,Y) n=$n x=$x")
      }
    }

    assertThrowsIae { SpecialFunctions.besselY0(0.0) }
    assertThrowsIae { SpecialFunctions.besselY0(-1.0) }
  }

  @Test
  fun modifiedBesselIAndK_matchReferenceValuesAndWronskianAcrossAllRegimes() {
    assertEquals(1.0, SpecialFunctions.besselI0(0.0), 0.0)
    assertEquals(0.0, SpecialFunctions.besselI1(0.0), 0.0)

    // Independent DLMF reference values
    assertRelClose(1.266_065_877_752_008_4, SpecialFunctions.besselI0(1.0), 1e-13, "I0(1)")
    assertRelClose(0.565_159_103_992_485_0, SpecialFunctions.besselI1(1.0), 1e-13, "I1(1)")
    assertRelClose(0.421_024_438_240_708_3, SpecialFunctions.besselK0(1.0), 1e-13, "K0(1)")
    assertRelClose(0.601_907_230_197_234_6, SpecialFunctions.besselK1(1.0), 1e-13, "K1(1)")
    assertRelClose(0.113_893_872_749_533_4, SpecialFunctions.besselK0(2.0), 1e-13, "K0(2)")
    assertRelClose(0.139_865_881_816_522_4, SpecialFunctions.besselK1(2.0), 1e-13, "K1(2)")

    // Negative order symmetry
    assertRelClose(SpecialFunctions.besselI(2, 3.0), SpecialFunctions.besselI(-2, 3.0), 1e-14)
    assertRelClose(SpecialFunctions.besselK(3, 2.5), SpecialFunctions.besselK(-3, 2.5), 1e-14)

    // Scaled modified Wronskian: I_n^e(x) K_{n+1}^e(x) + I_{n+1}^e(x) K_n^e(x) = 1 / x
    // Works overflow-free even at x = 200 where I_0(200) ~ 10^85!
    val xs = doubleArrayOf(0.2, 1.0, 1.99, 2.01, 5.0, 12.0, 12.5, 25.0, 45.0, 100.0, 200.0)
    for (x in xs) {
      val expected = 1.0 / x
      for (n in 0..3) {
        val w = SpecialFunctions.besselIScaled(n, x) * SpecialFunctions.besselKScaled(n + 1, x) +
          SpecialFunctions.besselIScaled(n + 1, x) * SpecialFunctions.besselKScaled(n, x)
        assertRelClose(expected, w, 1e-12, "Scaled Wronskian(I,K) n=$n x=$x")
      }
    }

    assertTrue(SpecialFunctions.besselIScaled(0, 500.0).isFinite())
    assertTrue(SpecialFunctions.besselKScaled(0, 500.0).isFinite())
    assertThrowsIae { SpecialFunctions.besselK0(0.0) }
    assertThrowsIae { SpecialFunctions.besselK1(-2.0) }
  }

  @Test
  fun legendreAndSphericalHarmonics_matchExactFormulasAndOrthogonality() {
    // Explicit polynomials P_0..P_4
    for (x in doubleArrayOf(-1.0, -0.7, -0.25, 0.0, 0.4, 0.85, 1.0)) {
      assertRelClose(1.0, SpecialFunctions.legendreP(0, x), 1e-14)
      assertRelClose(x, SpecialFunctions.legendreP(1, x), 1e-14)
      assertRelClose(0.5 * (3.0 * x * x - 1.0), SpecialFunctions.legendreP(2, x), 1e-14)
      assertRelClose(0.5 * (5.0 * x * x * x - 3.0 * x), SpecialFunctions.legendreP(3, x), 1e-14)
      assertRelClose(0.125 * (35.0 * x * x * x * x - 30.0 * x * x + 3.0), SpecialFunctions.legendreP(4, x), 1e-14)
    }

    // Condon-Shortley phase check on P_1^1(x) = -sqrt(1 - x^2)
    assertRelClose(-sqrt(1.0 - 0.36), SpecialFunctions.associatedLegendreP(1, 1, 0.6, true), 1e-14)
    assertRelClose(sqrt(1.0 - 0.36), SpecialFunctions.associatedLegendreP(1, 1, 0.6, false), 1e-14)
    assertRelClose(
      -0.5 * SpecialFunctions.associatedLegendreP(1, 1, 0.6, true),
      SpecialFunctions.associatedLegendreP(1, -1, 0.6, true),
      1e-14,
    )

    // Legendre orthogonality ∫_{-1}^{1} P_2(x) P_3(x) dx = 0, ∫ P_2(x)^2 dx = 2/5
    val ortho = glIntegrate(-1.0, 1.0) { x ->
      SpecialFunctions.legendreP(2, x) * SpecialFunctions.legendreP(3, x)
    }
    val norm2 = glIntegrate(-1.0, 1.0) { x ->
      val p = SpecialFunctions.legendreP(2, x)
      p * p
    }
    assertEquals(0.0, ortho, 1e-14)
    assertRelClose(0.4, norm2, 1e-14)

    // Spherical harmonics explicit checks
    val theta = 0.8
    val phi = 1.3
    val y00 = SpecialFunctions.sphericalHarmonic(0, 0, theta, phi)
    assertRelClose(0.5 / sqrt(PI), y00.re, 1e-14)
    assertEquals(0.0, y00.im, 1e-14)

    val y11 = SpecialFunctions.sphericalHarmonic(1, 1, theta, phi)
    val expectedY11Amp = -0.5 * sqrt(3.0 / (2.0 * PI)) * sin(theta)
    val expectedY11 = Complex(expectedY11Amp * cos(phi), expectedY11Amp * sin(phi))
    assertRelClose(expectedY11.re, y11.re, 1e-14)
    assertRelClose(expectedY11.im, y11.im, 1e-14)

    val y1m1 = SpecialFunctions.sphericalHarmonic(1, -1, theta, phi)
    assertRelClose(-y11.re, y1m1.re, 1e-14)
    assertRelClose(y11.im, y1m1.im, 1e-14)

    // Normalization of Y_3^2 over θ: 2π ∫_0^π |Y_3^2(θ,0)|² sinθ dθ = 1
    val normY32 = 2.0 * PI * glIntegrate(0.0, PI, subintervals = 2) { th ->
      val y = SpecialFunctions.sphericalHarmonic(3, 2, th, 0.0)
      y.absSquared() * sin(th)
    }
    assertRelClose(1.0, normY32, 1e-12, "Y_3^2 normalization")

    assertThrowsIae { SpecialFunctions.associatedLegendreP(2, 3, 0.0) }
    assertThrowsIae { SpecialFunctions.legendreP(1, 1.5) }
    assertThrowsIae { SpecialFunctions.sphericalHarmonic(2, 0, -0.1, 0.0) }
  }

  @Test
  fun laguerreAndHermite_matchExplicitFormulasAndHighOrderNormalization() {
    val x = 1.7
    assertRelClose(1.0, SpecialFunctions.laguerreL(0, x), 1e-14)
    assertRelClose(1.0 - x, SpecialFunctions.laguerreL(1, x), 1e-14)
    assertRelClose(0.5 * (x * x - 4.0 * x + 2.0), SpecialFunctions.laguerreL(2, x), 1e-14)
    assertRelClose((-x * x * x + 9.0 * x * x - 18.0 * x + 6.0) / 6.0, SpecialFunctions.laguerreL(3, x), 1e-14)

    // Hydrogen 2s radial polynomial L_1^1(x) = 2 - x, L_2^3(x) = 0.5*(x^2 - 10x + 20)
    assertRelClose(2.0 - x, SpecialFunctions.associatedLaguerreL(1, 1.0, x), 1e-14)
    assertRelClose(0.5 * (x * x - 10.0 * x + 20.0), SpecialFunctions.associatedLaguerreL(2, 3.0, x), 1e-14)

    // Physicists' Hermite vs probabilists' Hermite: H_n(x) = 2^{n/2} He_n(sqrt(2) * x)
    assertRelClose(4.0 * x * x - 2.0, SpecialFunctions.hermiteH(2, x), 1e-14)
    assertRelClose(8.0 * x * x * x - 12.0 * x, SpecialFunctions.hermiteH(3, x), 1e-14)
    assertRelClose(x * x * x - 3.0 * x, SpecialFunctions.hermiteHe(3, x), 1e-14)
    for (n in 0..8) {
      val scale = Math.pow(2.0, n * 0.5)
      assertRelClose(
        SpecialFunctions.hermiteH(n, x),
        scale * SpecialFunctions.hermiteHe(n, sqrt(2.0) * x),
        1e-11,
        "H_$n vs He_$n",
      )
    }

    // Quantum harmonic oscillator eigenfunction orthonormality ∫ ψ_2(x)^2 dx = 1, ∫ ψ_2 ψ_3 dx = 0
    val normPsi2 = glIntegrate(-8.0, 8.0, subintervals = 4) { t ->
      val p = SpecialFunctions.normalizedHermiteFunction(2, t)
      p * p
    }
    assertRelClose(1.0, normPsi2, 1e-10, "QHO psi_2 norm")
    // High-order normalized eigenfunction stays finite (no factorial/power overflow!)
    val psi120 = SpecialFunctions.normalizedHermiteFunction(120, 0.5)
    assertTrue("psi_120 must be finite and non-zero scale", psi120.isFinite() && abs(psi120) < 1.0)
  }
}
