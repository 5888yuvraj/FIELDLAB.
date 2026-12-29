package com.example.physics.foundations

import com.example.physics.math.Complex
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.cosh
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sinh
import kotlin.math.sqrt

/**
 * Pure-Kotlin library of special mathematical functions used across classical mechanics,
 * electrodynamics, acoustics, optics, thermodynamics, and quantum physics.
 *
 * Design & numerical contracts:
 * - Zero Android, Compose, or external library dependencies; reuses [Complex] from `physics.math`.
 * - Every function validates its domain explicitly and throws [IllegalArgumentException] for
 *   non-finite inputs, poles, or out-of-domain arguments rather than returning silent placeholders.
 * - Target accuracy: near IEEE-754 binary64 precision (`~1e-13` to `1e-15` relative error away
 *   from zeros; comparable absolute error scaled by local magnitude near zeros).
 * - Conventions documented on each family (e.g., Condon–Shortley phase for `P_l^m` and `Y_l^m`;
 *   physicists' vs. probabilists' Hermite polynomials).
 *
 * Scope & limitations:
 * - Integer-order Bessel functions `J_n, Y_n, I_n, K_n` only (non-integer real order `ν` and complex
 *   arguments are deferred until required by a domain engine).
 * - Real arguments only for `erf`, `erfc`, `gamma`, `logGamma`, Laguerre, and Hermite.
 */
object SpecialFunctions {
  /** Euler–Mascheroni constant `γ = lim (H_n - ln n)`. */
  const val EULER_MASCHERONI: Double = 0.577_215_664_901_532_9

  private const val SQRT_PI = 1.772_453_850_905_516
  private const val TWO_OVER_SQRT_PI = 1.128_379_167_095_512_6
  private const val INV_SQRT_PI = 0.564_189_583_547_756_3
  private const val LN_SQRT_TWO_PI = 0.918_938_533_204_672_7
  private const val LN_PI = 1.144_729_885_849_400_2
  private const val TWO_OVER_PI = 2.0 / PI

  // Lanczos approximation (g = 7, 9-term Godfrey coefficients) accurate to ~1e-15 for Re(z) > 0.
  private const val LANCZOS_G = 7.0
  private val LANCZOS_COEFFS = doubleArrayOf(
    0.999_999_999_999_809_9,
    676.520_368_121_885_1,
    -1_259.139_216_722_402_8,
    771.323_428_777_653_1,
    -176.615_029_162_140_6,
    12.507_343_278_686_905,
    -0.138_571_095_265_720_12,
    9.984_369_578_019_572e-6,
    1.505_632_735_149_311_6e-7,
  )

  // Precomputed log(n!) for exact small integers 0..20 (n! is exact in binary64 up to n = 22).
  private val LOG_FACTORIAL_TABLE = DoubleArray(21) { n ->
    var prod = 1.0
    for (k in 2..n) prod *= k.toDouble()
    ln(prod)
  }

  // ---------------------------------------------------------------------------
  // 1. Gamma, log-Gamma, factorials, and binomials
  // ---------------------------------------------------------------------------

  /**
   * Natural logarithm of `|Γ(x)|` using the Lanczos approximation (`g = 7`, 9 terms) for `x >= 0.5`
   * and Euler's reflection formula `Γ(x)Γ(1 - x) = π / sin(πx)` for `x < 0.5`.
   *
   * Rejects non-finite inputs and poles at non-positive integers (`0, -1, -2, ...`).
   */
  fun logGamma(x: Double): Double {
    require(x.isFinite()) { "logGamma input must be finite, got $x" }
    if (x < 0.5) {
      val s = sinPi(x)
      require(s != 0.0) { "logGamma pole at non-positive integer x = $x" }
      return LN_PI - ln(abs(s)) - logGamma(1.0 - x)
    }
    val z = x - 1.0
    var sum = LANCZOS_COEFFS[0]
    for (i in 1 until LANCZOS_COEFFS.size) {
      sum += LANCZOS_COEFFS[i] / (z + i.toDouble())
    }
    val t = z + LANCZOS_G + 0.5
    return LN_SQRT_TWO_PI + (z + 0.5) * ln(t) - t + ln(sum)
  }

  /**
   * Gamma function `Γ(x)` for real `x` away from non-positive integer poles.
   *
   * Throws [IllegalArgumentException] at poles (`x ∈ {0, -1, -2, ...}`) or for non-finite inputs.
   * Overflows to `±Infinity` when `x > ~171.624`.
   */
  fun gamma(x: Double): Double {
    require(x.isFinite()) { "gamma input must be finite, got $x" }
    if (x <= 0.0) {
      val s = sinPi(x)
      require(s != 0.0) { "gamma pole at non-positive integer x = $x" }
      val mag = exp(LN_PI - ln(abs(s)) - logGamma(1.0 - x))
      return if (s > 0.0) mag else -mag
    }
    if (x > 171.624_376_956_302_7) return Double.POSITIVE_INFINITY
    val lg = logGamma(x)
    return exp(lg)
  }

  /** Natural logarithm of `n!` for `n >= 0`. Overflow-free for all non-negative `Int`. */
  fun logFactorial(n: Int): Double {
    require(n >= 0) { "logFactorial requires n >= 0, got $n" }
    return if (n < LOG_FACTORIAL_TABLE.size) LOG_FACTORIAL_TABLE[n] else logGamma(n.toDouble() + 1.0)
  }

  /** Factorial `n!` for `0 <= n <= 170` (largest value representable in finite binary64). */
  fun factorial(n: Int): Double {
    require(n in 0..170) { "factorial requires 0 <= n <= 170, got $n" }
    var acc = 1.0
    for (k in 2..n) acc *= k.toDouble()
    return acc
  }

  /** Double factorial `n!!` for `n >= -1` (`(-1)!! = 0!! = 1`). Throws on overflow. */
  fun doubleFactorial(n: Int): Double {
    require(n >= -1) { "doubleFactorial requires n >= -1, got $n" }
    if (n <= 1) return 1.0
    var acc = 1.0
    var k = n
    while (k > 1) {
      acc *= k.toDouble()
      require(acc.isFinite()) { "doubleFactorial overflowed for n = $n" }
      k -= 2
    }
    return acc
  }

  /** Natural logarithm of binomial coefficient `C(n, k)` for `0 <= k <= n`. */
  fun logBinomial(n: Int, k: Int): Double {
    require(n >= 0 && k in 0..n) { "logBinomial requires 0 <= k <= n, got n=$n, k=$k" }
    if (k == 0 || k == n) return 0.0
    return logFactorial(n) - logFactorial(k) - logFactorial(n - k)
  }

  /** Binomial coefficient `C(n, k)` using symmetry and multiplicative accumulation. */
  fun binomial(n: Int, k: Int): Double {
    require(n >= 0 && k in 0..n) { "binomial requires 0 <= k <= n, got n=$n, k=$k" }
    val kk = minOf(k, n - k)
    if (kk == 0) return 1.0
    var acc = 1.0
    for (i in 1..kk) {
      acc = (acc * (n - kk + i).toDouble()) / i.toDouble()
    }
    return acc
  }

  /** Accurate `sin(π x)` returning exact `0.0` at integer values of `x`. */
  private fun sinPi(x: Double): Double {
    val rem = x - 2.0 * kotlin.math.floor(x * 0.5) // rem in [0, 2)
    return when {
      rem == 0.0 || rem == 1.0 -> 0.0
      rem < 0.5 -> sin(PI * rem)
      rem < 1.0 -> sin(PI * (1.0 - rem))
      rem < 1.5 -> -sin(PI * (rem - 1.0))
      else -> -sin(PI * (2.0 - rem))
    }
  }

  // ---------------------------------------------------------------------------
  // 2. Error functions: erf, erfc, erfcx
  // ---------------------------------------------------------------------------

  /**
   * Gauss error function `erf(x) = (2/√π) ∫₀ˣ exp(-t²) dt`.
   *
   * - `|x| <= 1.5`: Maclaurin series (converges to `~1e-15` in ≤ 28 terms).
   * - `|x| > 1.5`: `1 - erfc(x)` via Legendre continued fraction (zero cancellation).
   */
  fun erf(x: Double): Double {
    require(!x.isNaN()) { "erf input must not be NaN" }
    if (x.isInfinite()) return if (x > 0.0) 1.0 else -1.0
    if (x == 0.0) return 0.0
    val ax = abs(x)
    val mag = if (ax <= 1.5) erfSeries(ax) else 1.0 - erfcContinuedFraction(ax)
    return if (x < 0.0) -mag else mag
  }

  /**
   * Complementary error function `erfc(x) = 1 - erf(x)`.
   *
   * Maintains full relative precision for large positive `x` without subtracting near `1.0`.
   * Underflows smoothly to `0.0` for `x > ~27.2`.
   */
  fun erfc(x: Double): Double {
    require(!x.isNaN()) { "erfc input must not be NaN" }
    if (x.isInfinite()) return if (x > 0.0) 0.0 else 2.0
    if (x == 0.0) return 1.0
    return if (x > 0.0) {
      if (x <= 1.5) 1.0 - erfSeries(x) else erfcContinuedFraction(x)
    } else {
      val ax = -x
      if (ax <= 1.5) 1.0 + erfSeries(ax) else 2.0 - erfcContinuedFraction(ax)
    }
  }

  /**
   * Scaled complementary error function `erfcx(x) = exp(x²) · erfc(x)`.
   *
   * Remains finite and accurate for arbitrarily large positive `x` (avoids `exp(-x²)` underflow).
   */
  fun erfcx(x: Double): Double {
    require(!x.isNaN()) { "erfcx input must not be NaN" }
    if (x == Double.POSITIVE_INFINITY) return 0.0
    if (x == Double.NEGATIVE_INFINITY) return Double.POSITIVE_INFINITY
    val ax = abs(x)
    return if (x >= 0.0) {
      if (x <= 1.5) exp(x * x) * (1.0 - erfSeries(x)) else erfcxContinuedFraction(x)
    } else {
      val x2 = x * x
      if (x2 > 709.0) Double.POSITIVE_INFINITY
      else 2.0 * exp(x2) - erfcx(ax)
    }
  }

  private fun erfSeries(ax: Double): Double {
    val x2 = ax * ax
    var term = ax
    var sum = term
    var k = 1
    while (k < 100) {
      term *= -x2 / k.toDouble()
      val delta = term / (2 * k + 1).toDouble()
      sum += delta
      if (abs(delta) <= 1e-16 * abs(sum)) break
      k++
    }
    return (TWO_OVER_SQRT_PI * sum).coerceIn(0.0, 1.0)
  }

  private fun erfcContinuedFraction(z: Double): Double {
    val z2 = z * z
    if (z2 > 745.0) return 0.0
    return exp(-z2) * erfcxContinuedFraction(z)
  }

  /**
   * Modified Lentz evaluation of DLMF 7.9.3:
   * `erfcx(z) = (1 / √π) / (z + (1/2)/(z + 1/(z + (3/2)/(z + ...))))` for `z > 0`.
   */
  private fun erfcxContinuedFraction(z: Double): Double {
    val tiny = 1e-300
    var f = z
    var c = f
    var d = 0.0
    var k = 1
    while (k <= 200) {
      val a = 0.5 * k.toDouble()
      d = z + a * d
      if (abs(d) < tiny) d = tiny
      c = z + a / c
      if (abs(c) < tiny) c = tiny
      d = 1.0 / d
      val delta = c * d
      f *= delta
      if (abs(delta - 1.0) <= 1e-15) break
      k++
    }
    return INV_SQRT_PI / f
  }

  // ---------------------------------------------------------------------------
  // 3. Bessel functions of integer order: J_n, Y_n, I_n, K_n
  // ---------------------------------------------------------------------------

  /**
   * Bessel function of the first kind `J_n(x)` for integer order `n` and finite real `x`.
   *
   * Algorithms:
   * - Negative order: `J_{-n}(x) = (-1)^n J_n(x)`.
   * - Negative argument: `J_n(-x) = (-1)^n J_n(x)`.
   * - `x <= 8.0`: alternating power series.
   * - `8.0 < x <= 25.0` (or `n >= 2` when `x > 0` is not asymptotic): Miller's backward recurrence.
   * - `x > max(25.0, n + 15.0)`: Hankel asymptotic expansion.
   */
  fun besselJ(n: Int, x: Double): Double {
    require(x.isFinite()) { "besselJ x must be finite, got $x" }
    val order = abs(n)
    val orderSign = if (n < 0 && order % 2 == 1) -1.0 else 1.0
    if (x == 0.0) return if (order == 0) 1.0 else 0.0
    val argSign = if (x < 0.0 && order % 2 == 1) -1.0 else 1.0
    val ax = abs(x)
    val value = when {
      ax <= 8.0 && order <= 12 -> besselJSeries(order, ax)
      ax > max(25.0, order.toDouble() * 1.5 + 15.0) -> besselJHankel(order, ax)
      else -> besselJMillerArray(order, ax)[order]
    }
    return orderSign * argSign * value
  }

  /** Convenience `J₀(x)`. */
  fun besselJ0(x: Double): Double = besselJ(0, x)

  /** Convenience `J₁(x)`. */
  fun besselJ1(x: Double): Double = besselJ(1, x)

  /**
   * Bessel function of the second kind (Neumann function) `Y_n(x)` for integer `n` and `x > 0`.
   *
   * Algorithms:
   * - Negative order: `Y_{-n}(x) = (-1)^n Y_n(x)`.
   * - `0 < x <= 8.0`: power series for `Y₀, Y₁` with Euler–Mascheroni constant and harmonic numbers.
   * - `8.0 < x <= 22.0`: exact Neumann series for `Y₀` and its analytically differentiated series
   *   for `Y₁`, using a single Miller backward pass for `J_k(x)`.
   * - `x > 22.0`: Hankel asymptotic expansion for `Y₀, Y₁`.
   * - `n >= 2`: stable upward recurrence `Y_{k+1} = (2k/x) Y_k - Y_{k-1}`.
   */
  fun besselY(n: Int, x: Double): Double {
    require(x.isFinite() && x > 0.0) { "besselY requires finite x > 0, got $x" }
    val order = abs(n)
    val orderSign = if (n < 0 && order % 2 == 1) -1.0 else 1.0
    val y0: Double
    val y1: Double
    when {
      x <= 8.0 -> {
        y0 = besselY0Series(x)
        y1 = besselY1Series(x)
      }
      x <= 22.0 -> {
        val pair = besselY0Y1Neumann(x)
        y0 = pair.first
        y1 = pair.second
      }
      else -> {
        y0 = besselYHankel(0, x)
        y1 = besselYHankel(1, x)
      }
    }
    val value = when (order) {
      0 -> y0
      1 -> y1
      else -> {
        var ym1 = y0
        var yk = y1
        for (k in 1 until order) {
          val yp1 = (2.0 * k.toDouble() / x) * yk - ym1
          ym1 = yk
          yk = yp1
        }
        yk
      }
    }
    return orderSign * value
  }

  /** Convenience `Y₀(x)` for `x > 0`. */
  fun besselY0(x: Double): Double = besselY(0, x)

  /** Convenience `Y₁(x)` for `x > 0`. */
  fun besselY1(x: Double): Double = besselY(1, x)

  /**
   * Exponentially scaled modified Bessel function of the first kind `exp(-|x|) · I_n(x)`.
   *
   * Remains finite and accurate for arbitrarily large `|x|`.
   */
  fun besselIScaled(n: Int, x: Double): Double {
    require(x.isFinite()) { "besselIScaled x must be finite, got $x" }
    val order = abs(n)
    if (x == 0.0) return if (order == 0) 1.0 else 0.0
    val argSign = if (x < 0.0 && order % 2 == 1) -1.0 else 1.0
    val ax = abs(x)
    val mag = when {
      ax <= 12.0 -> exp(-ax) * besselISeries(order, ax)
      ax > max(40.0, order.toDouble() * 1.5 + 20.0) -> besselIScaledAsymptotic(order, ax)
      else -> besselIScaledMiller(order, ax)
    }
    return argSign * mag
  }

  /** Modified Bessel function of the first kind `I_n(x)` for integer `n` and finite real `x`. */
  fun besselI(n: Int, x: Double): Double {
    require(x.isFinite()) { "besselI x must be finite, got $x" }
    val ax = abs(x)
    if (ax <= 12.0) {
      val order = abs(n)
      if (x == 0.0) return if (order == 0) 1.0 else 0.0
      val argSign = if (x < 0.0 && order % 2 == 1) -1.0 else 1.0
      return argSign * besselISeries(order, ax)
    }
    return besselIScaled(n, x) * exp(ax)
  }

  /** Convenience `I₀(x)`. */
  fun besselI0(x: Double): Double = besselI(0, x)

  /** Convenience `I₁(x)`. */
  fun besselI1(x: Double): Double = besselI(1, x)

  /**
   * Exponentially scaled modified Bessel function of the second kind `exp(x) · K_n(x)` for `x > 0`.
   *
   * Uses exact power series for `0 < x <= 2.0`, the exponentially-convergent integral
   * `∫₀^∞ exp(-2x sinh²(u/2)) du` (composite trapezoidal rule) for `2.0 < x <= 100.0`,
   * asymptotic series for `x > 100.0`, and stable upward recurrence for `n >= 2`.
   */
  fun besselKScaled(n: Int, x: Double): Double {
    require(x.isFinite() && x > 0.0) { "besselKScaled requires finite x > 0, got $x" }
    val order = abs(n)
    val k0e: Double
    val k1e: Double
    when {
      x <= 2.0 -> {
        val ex = exp(x)
        k0e = ex * besselK0Series(x)
        k1e = ex * besselK1Series(x)
      }
      x <= 100.0 -> {
        val pair = besselK0K1ScaledIntegral(x)
        k0e = pair.first
        k1e = pair.second
      }
      else -> {
        k0e = besselKScaledAsymptotic(0, x)
        k1e = besselKScaledAsymptotic(1, x)
      }
    }
    return when (order) {
      0 -> k0e
      1 -> k1e
      else -> {
        var km1 = k0e
        var kk = k1e
        for (k in 1 until order) {
          val kp1 = (2.0 * k.toDouble() / x) * kk + km1
          km1 = kk
          kk = kp1
        }
        kk
      }
    }
  }

  /** Modified Bessel function of the second kind `K_n(x)` for integer `n` and `x > 0`. */
  fun besselK(n: Int, x: Double): Double {
    require(x.isFinite() && x > 0.0) { "besselK requires finite x > 0, got $x" }
    if (x <= 2.0) {
      val order = abs(n)
      val k0 = besselK0Series(x)
      if (order == 0) return k0
      val k1 = besselK1Series(x)
      if (order == 1) return k1
      var km1 = k0
      var kk = k1
      for (k in 1 until order) {
        val kp1 = (2.0 * k.toDouble() / x) * kk + km1
        km1 = kk
        kk = kp1
      }
      return kk
    }
    return besselKScaled(n, x) * exp(-x)
  }

  /** Convenience `K₀(x)` for `x > 0`. */
  fun besselK0(x: Double): Double = besselK(0, x)

  /** Convenience `K₁(x)` for `x > 0`. */
  fun besselK1(x: Double): Double = besselK(1, x)

  // --- Internal Bessel helpers ---

  private fun besselJSeries(n: Int, x: Double): Double {
    val halfX = 0.5 * x
    val negQuarterX2 = -halfX * halfX
    var term = if (n == 0) 1.0 else exp(n.toDouble() * ln(halfX) - logFactorial(n))
    var sum = term
    var k = 1
    while (k <= 120) {
      term *= negQuarterX2 / (k.toDouble() * (k + n).toDouble())
      sum += term
      if (abs(term) <= 1e-16 * (abs(sum) + 1e-300)) break
      k++
    }
    return sum
  }

  /**
   * Miller's backward recurrence returning `[J_0(x), J_1(x), ..., J_maxOrder(x)]`.
   * Normalized using Neumann's identity `J_0(x) + 2 Σ_{k=1}^∞ J_{2k}(x) = 1`.
   */
  private fun besselJMillerArray(maxOrder: Int, x: Double): DoubleArray {
    var start = max(maxOrder, x.toInt()) + max(28, (3.2 * sqrt(max(1.0, x))).toInt() + 14)
    if (start % 2 == 1) start++
    val out = DoubleArray(maxOrder + 1)
    var jNext = 0.0
    var jCurr = 1.0e-30
    var normSum = 0.0
    val invX = 2.0 / x

    for (k in start downTo 1) {
      if (k <= maxOrder) out[k] = jCurr
      if (k % 2 == 0) normSum += 2.0 * jCurr
      val jPrev = invX * k.toDouble() * jCurr - jNext
      jNext = jCurr
      jCurr = jPrev
      if (abs(jCurr) > 1.0e100) {
        val scale = 1.0e-100
        jCurr *= scale
        jNext *= scale
        normSum *= scale
        for (m in 1..maxOrder) out[m] *= scale
      }
    }
    out[0] = jCurr
    normSum += jCurr
    val invNorm = 1.0 / normSum
    for (m in 0..maxOrder) out[m] *= invNorm
    return out
  }

  private fun besselHankelPQ(n: Int, x: Double): Pair<Double, Double> {
    val mu = 4.0 * n.toDouble() * n.toDouble()
    val inv8x = 1.0 / (8.0 * x)
    var p = 1.0
    var q = 0.0
    var coeff = 1.0
    var prevAbs = Double.POSITIVE_INFINITY
    var k = 1
    while (k <= 40) {
      val odd = (2 * k - 1).toDouble()
      val factor = (mu - odd * odd) * inv8x / k.toDouble()
      coeff *= factor
      val curAbs = abs(coeff)
      if (curAbs > prevAbs) break // Optimal asymptotic truncation
      prevAbs = curAbs
      if (k % 2 == 1) {
        val s = if (((k - 1) / 2) % 2 == 0) 1.0 else -1.0
        q += s * coeff
      } else {
        val s = if ((k / 2) % 2 == 0) 1.0 else -1.0
        p += s * coeff
      }
      if (curAbs <= 1e-16 * (abs(p) + abs(q))) break
      k++
    }
    return Pair(p, q)
  }

  private fun besselJHankel(n: Int, x: Double): Double {
    val (p, q) = besselHankelPQ(n, x)
    val chi = x - (0.5 * n.toDouble() + 0.25) * PI
    return sqrt(TWO_OVER_PI / x) * (p * cos(chi) - q * sin(chi))
  }

  private fun besselYHankel(n: Int, x: Double): Double {
    val (p, q) = besselHankelPQ(n, x)
    val chi = x - (0.5 * n.toDouble() + 0.25) * PI
    return sqrt(TWO_OVER_PI / x) * (p * sin(chi) + q * cos(chi))
  }

  private fun besselY0Series(x: Double): Double {
    val j0 = besselJSeries(0, x)
    val z = 0.25 * x * x
    var term = -z
    var hk = 1.0
    var sum = hk * term
    var k = 2
    while (k <= 120) {
      term *= -z / (k.toDouble() * k.toDouble())
      hk += 1.0 / k.toDouble()
      val delta = hk * term
      sum += delta
      if (abs(delta) <= 1e-16 * (abs(sum) + 1e-300)) break
      k++
    }
    return TWO_OVER_PI * ((ln(0.5 * x) + EULER_MASCHERONI) * j0 - sum)
  }

  private fun besselY1Series(x: Double): Double {
    val j1 = besselJSeries(1, x)
    val z = 0.25 * x * x
    var term = 1.0 // (-z)^0 / (0! 1!)
    var h0 = 0.0
    var h1 = 1.0
    var sum = (h0 + h1) * term
    var k = 1
    while (k <= 120) {
      term *= -z / (k.toDouble() * (k + 1).toDouble())
      h0 = h1
      h1 += 1.0 / (k + 1).toDouble()
      val delta = (h0 + h1) * term
      sum += delta
      if (abs(delta) <= 1e-16 * (abs(sum) + 1e-300)) break
      k++
    }
    return TWO_OVER_PI * (ln(0.5 * x) + EULER_MASCHERONI) * j1 - TWO_OVER_PI / x - (x / (2.0 * PI)) * sum
  }

  /**
   * Computes `(Y₀(x), Y₁(x))` via a single Miller backward pass using Neumann's series for `Y₀`
   * and its exact term-by-term negative derivative for `Y₁ = -Y₀'`.
   */
  private fun besselY0Y1Neumann(x: Double): Pair<Double, Double> {
    val maxOrder = max(60, x.toInt() + 48)
    val j = besselJMillerArray(maxOrder, x)
    val logTerm = ln(0.5 * x) + EULER_MASCHERONI

    var s0 = 0.0
    var k = 1
    while (2 * k <= maxOrder) {
      val sgn = if (k % 2 == 0) 1.0 else -1.0
      val delta = (sgn / k.toDouble()) * j[2 * k]
      s0 += delta
      if (k > x && abs(delta) <= 1e-16 * (abs(s0) + 1e-300)) break
      k++
    }
    val y0 = TWO_OVER_PI * (logTerm * j[0] - 2.0 * s0)

    var s1 = -j[1]
    var m = 2
    while (2 * m - 1 <= maxOrder) {
      val sgn = if (m % 2 == 0) 1.0 else -1.0
      val coeff = sgn * (2 * m - 1).toDouble() / (m.toDouble() * (m - 1).toDouble())
      val delta = coeff * j[2 * m - 1]
      s1 += delta
      if (m > x && abs(delta) <= 1e-16 * (abs(s1) + 1e-300)) break
      m++
    }
    val y1 = TWO_OVER_PI * (logTerm * j[1] - j[0] / x + s1)
    return Pair(y0, y1)
  }

  private fun besselISeries(n: Int, x: Double): Double {
    val halfX = 0.5 * x
    val quarterX2 = halfX * halfX
    var term = if (n == 0) 1.0 else exp(n.toDouble() * ln(halfX) - logFactorial(n))
    var sum = term
    var k = 1
    while (k <= 120) {
      term *= quarterX2 / (k.toDouble() * (k + n).toDouble())
      sum += term
      if (term <= 1e-16 * sum) break
      k++
    }
    return sum
  }

  private fun besselIScaledMiller(n: Int, x: Double): Double {
    var start = max(n, x.toInt()) + max(32, (3.5 * sqrt(max(1.0, x))).toInt() + 16)
    if (start % 2 == 1) start++
    var iNext = 0.0
    var iCurr = 1.0e-30
    var target = 0.0
    var normSum = 0.0
    val invX = 2.0 / x

    for (k in start downTo 1) {
      if (k == n) target = iCurr
      // Exact generating-function identity: I_0(x) + 2 * Σ_{k=1}^∞ I_k(x) = exp(x)
      normSum += 2.0 * iCurr
      val iPrev = invX * k.toDouble() * iCurr + iNext
      iNext = iCurr
      iCurr = iPrev
      if (abs(iCurr) > 1.0e100) {
        val scale = 1.0e-100
        iCurr *= scale
        iNext *= scale
        target *= scale
        normSum *= scale
      }
    }
    if (n == 0) target = iCurr
    normSum += iCurr
    return target / normSum
  }

  private fun besselIScaledAsymptotic(n: Int, x: Double): Double {
    val mu = 4.0 * n.toDouble() * n.toDouble()
    val inv8x = 1.0 / (8.0 * x)
    var sum = 1.0
    var term = 1.0
    var prevAbs = Double.POSITIVE_INFINITY
    var k = 1
    while (k <= 40) {
      val odd = (2 * k - 1).toDouble()
      term *= -(mu - odd * odd) * inv8x / k.toDouble()
      val curAbs = abs(term)
      if (curAbs > prevAbs) break
      prevAbs = curAbs
      sum += term
      if (curAbs <= 1e-16 * abs(sum)) break
      k++
    }
    return sum / sqrt(2.0 * PI * x)
  }

  private fun besselK0Series(x: Double): Double {
    val i0 = besselISeries(0, x)
    val z = 0.25 * x * x
    var term = z
    var hk = 1.0
    var sum = hk * term
    var k = 2
    while (k <= 120) {
      term *= z / (k.toDouble() * k.toDouble())
      hk += 1.0 / k.toDouble()
      val delta = hk * term
      sum += delta
      if (delta <= 1e-16 * sum) break
      k++
    }
    return -(ln(0.5 * x) + EULER_MASCHERONI) * i0 + sum
  }

  private fun besselK1Series(x: Double): Double {
    val i1 = besselISeries(1, x)
    val z = 0.25 * x * x
    var term = 1.0
    var h0 = 0.0
    var h1 = 1.0
    var sum = (h0 + h1) * term
    var k = 1
    while (k <= 120) {
      term *= z / (k.toDouble() * (k + 1).toDouble())
      h0 = h1
      h1 += 1.0 / (k + 1).toDouble()
      val delta = (h0 + h1) * term
      sum += delta
      if (delta <= 1e-16 * sum) break
      k++
    }
    return (ln(0.5 * x) + EULER_MASCHERONI) * i1 + 1.0 / x - 0.25 * x * sum
  }

  /**
   * Exponentially-convergent composite trapezoidal rule on the even analytic integrands:
   * - `exp(x) K₀(x) = ∫₀^∞ exp(-2x sinh²(u/2)) du`
   * - `exp(x) K₁(x) = ∫₀^∞ cosh(u) exp(-2x sinh²(u/2)) du`
   */
  private fun besselK0K1ScaledIntegral(x: Double): Pair<Double, Double> {
    val h = minOf(0.2, 0.7 / sqrt(x))
    var s0 = 0.5
    var s1 = 0.5
    var j = 1
    while (j <= 400) {
      val u = j.toDouble() * h
      val sh = sinh(0.5 * u)
      val arg = 2.0 * x * sh * sh
      if (arg > 44.0) break
      val w = exp(-arg)
      s0 += w
      s1 += cosh(u) * w
      j++
    }
    return Pair(h * s0, h * s1)
  }

  private fun besselKScaledAsymptotic(n: Int, x: Double): Double {
    val mu = 4.0 * n.toDouble() * n.toDouble()
    val inv8x = 1.0 / (8.0 * x)
    var sum = 1.0
    var term = 1.0
    var prevAbs = Double.POSITIVE_INFINITY
    var k = 1
    while (k <= 40) {
      val odd = (2 * k - 1).toDouble()
      term *= (mu - odd * odd) * inv8x / k.toDouble()
      val curAbs = abs(term)
      if (curAbs > prevAbs) break
      prevAbs = curAbs
      sum += term
      if (curAbs <= 1e-16 * abs(sum)) break
      k++
    }
    return sqrt(PI / (2.0 * x)) * sum
  }

  // ---------------------------------------------------------------------------
  // 4. Legendre polynomials, Associated Legendre functions & Spherical harmonics
  // ---------------------------------------------------------------------------

  /**
   * Ordinary Legendre polynomial `P_l(x)` for `l >= 0` and `x ∈ [-1, 1]`.
   * Evaluated by Bonnet's stable three-term recurrence.
   */
  fun legendreP(l: Int, x: Double): Double {
    require(l >= 0) { "legendreP requires l >= 0, got $l" }
    require(x.isFinite() && x in -1.0..1.0) { "legendreP requires x in [-1, 1], got $x" }
    if (l == 0) return 1.0
    if (l == 1) return x
    var pm2 = 1.0
    var pm1 = x
    for (k in 1 until l) {
      val p = ((2 * k + 1).toDouble() * x * pm1 - k.toDouble() * pm2) / (k + 1).toDouble()
      pm2 = pm1
      pm1 = p
    }
    return pm1
  }

  /**
   * Associated Legendre function `P_l^m(x)` for `l >= 0`, `|m| <= l`, `x ∈ [-1, 1]`.
   *
   * Convention: by default [includeCondonShortley] is `true`, matching quantum mechanics and
   * DLMF 14.3.1:
   * `P_l^m(x) = (-1)^m (1 - x²)^{m/2} d^m/dx^m P_l(x)` for `m >= 0`,
   * and `P_l^{-m}(x) = (-1)^m ((l - m)! / (l + m)!) P_l^m(x)`.
   */
  fun associatedLegendreP(
    l: Int,
    m: Int,
    x: Double,
    includeCondonShortley: Boolean = true,
  ): Double {
    require(l >= 0) { "associatedLegendreP requires l >= 0, got $l" }
    require(abs(m) <= l) { "associatedLegendreP requires |m| <= l, got l=$l, m=$m" }
    require(x.isFinite() && x in -1.0..1.0) { "associatedLegendreP requires x in [-1, 1], got $x" }

    val am = abs(m)
    val somx2 = sqrt(max(0.0, (1.0 - x) * (1.0 + x)))
    var pmm = 1.0
    if (am > 0) {
      var fact = 1.0
      for (i in 1..am) {
        pmm *= if (includeCondonShortley) -fact * somx2 else fact * somx2
        fact += 2.0
      }
    }
    val positiveVal = when (l) {
      am -> pmm
      am + 1 -> x * (2 * am + 1).toDouble() * pmm
      else -> {
        var pm2 = pmm
        var pm1 = x * (2 * am + 1).toDouble() * pmm
        for (ll in (am + 2)..l) {
          val pll = (x * (2 * ll - 1).toDouble() * pm1 - (ll + am - 1).toDouble() * pm2) / (ll - am).toDouble()
          pm2 = pm1
          pm1 = pll
        }
        pm1
      }
    }
    if (m >= 0) return positiveVal
    val sign = if (am % 2 == 1) -1.0 else 1.0
    val ratio = exp(logFactorial(l - am) - logFactorial(l + am))
    return sign * ratio * positiveVal
  }

  /**
   * Orthonormal spherical harmonic `Y_l^m(θ, φ)` with the Condon–Shortley phase convention.
   *
   * Normalized over the unit sphere: `∫₀^{2π} ∫₀^π |Y_l^m(θ, φ)|² sin(θ) dθ dφ = 1`.
   * Negative orders satisfy `Y_l^{-m}(θ, φ) = (-1)^m conj(Y_l^m(θ, φ))`.
   *
   * @param thetaRad Polar angle in `[0, π]` (ISO 80000-2).
   * @param phiRad Azimuthal angle in radians (any finite value).
   */
  fun sphericalHarmonic(l: Int, m: Int, thetaRad: Double, phiRad: Double): Complex {
    require(l >= 0) { "sphericalHarmonic requires l >= 0, got $l" }
    require(abs(m) <= l) { "sphericalHarmonic requires |m| <= l, got l=$l, m=$m" }
    require(thetaRad.isFinite() && thetaRad in 0.0..PI) {
      "sphericalHarmonic requires thetaRad in [0, π], got $thetaRad"
    }
    require(phiRad.isFinite()) { "sphericalHarmonic requires finite phiRad, got $phiRad" }

    val am = abs(m)
    val logNorm = 0.5 * (
      ln((2 * l + 1).toDouble() / (4.0 * PI)) +
        logFactorial(l - am) - logFactorial(l + am)
      )
    val plm = associatedLegendreP(l, am, kotlin.math.cos(thetaRad), includeCondonShortley = true)
    val amp = exp(logNorm) * plm
    val mPhi = am.toDouble() * phiRad
    val polar = Complex.fromPolar(abs(amp), mPhi)
    val positiveY = if (amp < 0.0) -polar else polar
    return if (m >= 0) {
      positiveY
    } else {
      val s = if (am % 2 == 1) -1.0 else 1.0
      Complex(s * positiveY.re, -s * positiveY.im)
    }
  }

  // ---------------------------------------------------------------------------
  // 5. Laguerre & Hermite polynomials
  // ---------------------------------------------------------------------------

  /** Ordinary Laguerre polynomial `L_n(x) = L_n^0(x)` for `n >= 0`. */
  fun laguerreL(n: Int, x: Double): Double = associatedLaguerreL(n, 0.0, x)

  /**
   * Generalized (associated) Laguerre polynomial `L_n^α(x)` for integer `n >= 0` and real `α > -1`.
   *
   * Used in hydrogen radial wavefunctions (`α = 2l + 1`) and 2D harmonic oscillator eigenstates.
   * Evaluated by the standard three-term recurrence.
   */
  fun associatedLaguerreL(n: Int, alpha: Double, x: Double): Double {
    require(n >= 0) { "associatedLaguerreL requires n >= 0, got $n" }
    require(alpha.isFinite() && alpha > -1.0) {
      "associatedLaguerreL requires finite alpha > -1, got $alpha"
    }
    require(x.isFinite()) { "associatedLaguerreL requires finite x, got $x" }
    if (n == 0) return 1.0
    if (n == 1) return 1.0 + alpha - x
    var lm2 = 1.0
    var lm1 = 1.0 + alpha - x
    for (k in 1 until n) {
      val lNext = ((2 * k + 1 + alpha - x) * lm1 - (k + alpha) * lm2) / (k + 1).toDouble()
      lm2 = lm1
      lm1 = lNext
    }
    return lm1
  }

  /**
   * Physicists' Hermite polynomial `H_n(x)` orthogonal with weight `exp(-x²)` on `(-∞, ∞)`.
   * First terms: `H_0 = 1`, `H_1 = 2x`, `H_2 = 4x² - 2`, `H_3 = 8x³ - 12x`.
   */
  fun hermiteH(n: Int, x: Double): Double {
    require(n >= 0) { "hermiteH requires n >= 0, got $n" }
    require(x.isFinite()) { "hermiteH requires finite x, got $x" }
    if (n == 0) return 1.0
    if (n == 1) return 2.0 * x
    var hm2 = 1.0
    var hm1 = 2.0 * x
    for (k in 1 until n) {
      val hNext = 2.0 * x * hm1 - 2.0 * k.toDouble() * hm2
      hm2 = hm1
      hm1 = hNext
    }
    return hm1
  }

  /**
   * Probabilists' Hermite polynomial `He_n(x)` orthogonal with weight `exp(-x²/2)` on `(-∞, ∞)`.
   * First terms: `He_0 = 1`, `He_1 = x`, `He_2 = x² - 1`, `He_3 = x³ - 3x`.
   */
  fun hermiteHe(n: Int, x: Double): Double {
    require(n >= 0) { "hermiteHe requires n >= 0, got $n" }
    require(x.isFinite()) { "hermiteHe requires finite x, got $x" }
    if (n == 0) return 1.0
    if (n == 1) return x
    var hm2 = 1.0
    var hm1 = x
    for (k in 1 until n) {
      val hNext = x * hm1 - k.toDouble() * hm2
      hm2 = hm1
      hm1 = hNext
    }
    return hm1
  }

  /**
   * Orthonormal quantum harmonic oscillator eigenfunction
   * `ψ_n(x) = (2^n n! √π)^{-1/2} exp(-x²/2) H_n(x)` satisfying `∫_{-∞}^∞ |ψ_n(x)|² dx = 1`.
   *
   * Uses the directly normalized recurrence `ψ_{k+1} = √(2/(k+1)) x ψ_k - √(k/(k+1)) ψ_{k-1}`
   * so high quantum numbers (e.g., `n = 150`) remain completely free of overflow.
   */
  fun normalizedHermiteFunction(n: Int, x: Double): Double {
    require(n >= 0) { "normalizedHermiteFunction requires n >= 0, got $n" }
    require(x.isFinite()) { "normalizedHermiteFunction requires finite x, got $x" }
    val psi0 = exp(-0.5 * x * x) / sqrt(SQRT_PI)
    if (n == 0) return psi0
    val psi1 = sqrt(2.0) * x * psi0
    if (n == 1) return psi1
    var pm2 = psi0
    var pm1 = psi1
    for (k in 1 until n) {
      val invKp1 = 1.0 / (k + 1).toDouble()
      val next = sqrt(2.0 * invKp1) * x * pm1 - sqrt(k.toDouble() * invKp1) * pm2
      pm2 = pm1
      pm1 = next
    }
    return pm1
  }
}
