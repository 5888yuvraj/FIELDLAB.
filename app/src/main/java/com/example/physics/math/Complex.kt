package com.example.physics.math

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.cosh
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.ln1p
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sinh
import kotlin.math.sqrt

/** Mutually exclusive classification of a [Complex] value (`NAN` takes precedence over `INFINITE`). */
enum class ComplexKind {
  FINITE,
  INFINITE,
  NAN,
}

/** Typed failure taxonomy for checked complex arithmetic and buffer operations. */
sealed interface ComplexFailure {
  data class InvalidInput(val detail: String) : ComplexFailure
  data class DimensionMismatch(val detail: String) : ComplexFailure
  data class DivisionByZero(val detail: String) : ComplexFailure
  data class Singularity(val detail: String) : ComplexFailure
  data class NonFiniteInput(val detail: String) : ComplexFailure
}

/** Result wrapper returned by checked complex operations (`try*` and [ComplexArray] factories). */
sealed interface ComplexResult<out T> {
  data class Ok<T>(val value: T) : ComplexResult<T>
  data class Err(val failure: ComplexFailure) : ComplexResult<Nothing>
}

/**
 * Immutable, convention-neutral complex number `(re + i * im)` using IEEE-754 binary64 components.
 *
 * Equality uses Kotlin `data class` component semantics (`Double.compare`), intentionally preserving
 * signed-zero distinctions (`-0.0 != +0.0`) along principal branch cuts. Use [canonicalizeZero] or
 * [isApproxEqual] when signed-zero canonicalization or tolerance-based comparison is desired.
 *
 * This type coexists independently with `com.example.physics.acoustics.ComplexNumber` and
 * `RealSchurSolver.SchurComplexValue`; neither existing type is modified or migrated here.
 */
data class Complex(
  val re: Double,
  val im: Double,
) {
  /** Mutually exclusive classification (`NAN` takes precedence if either component is `NaN`). */
  val kind: ComplexKind
    get() = when {
      re.isNaN() || im.isNaN() -> ComplexKind.NAN
      re.isInfinite() || im.isInfinite() -> ComplexKind.INFINITE
      else -> ComplexKind.FINITE
    }

  /** `true` iff both components are finite. */
  val isFinite: Boolean get() = re.isFinite() && im.isFinite()

  /** `true` iff either component is `NaN`. */
  val isNaN: Boolean get() = re.isNaN() || im.isNaN()

  /** `true` iff neither component is `NaN` and at least one component is `±Infinity`. */
  val isInfinite: Boolean get() = !isNaN && (re.isInfinite() || im.isInfinite())

  /** `true` iff both components equal zero (`+0.0` or `-0.0`). */
  val isZero: Boolean get() = re == 0.0 && im == 0.0

  /** `true` iff the imaginary component equals zero (`+0.0` or `-0.0`). */
  val isReal: Boolean get() = im == 0.0

  /** `true` iff the real component equals zero (`+0.0` or `-0.0`). */
  val isImaginary: Boolean get() = re == 0.0

  operator fun unaryPlus(): Complex = this

  operator fun unaryMinus(): Complex = Complex(-re, -im)

  /** Complex conjugate `(re, -im)`. */
  fun conj(): Complex = Complex(re, -im)

  /** Canonicalizes `-0.0` components to `+0.0`. */
  fun canonicalizeZero(): Complex =
    Complex(MathTolerances.canonicalizeZero(re), MathTolerances.canonicalizeZero(im))

  operator fun plus(other: Complex): Complex = Complex(re + other.re, im + other.im)
  operator fun plus(scalar: Double): Complex = Complex(re + scalar, im)

  operator fun minus(other: Complex): Complex = Complex(re - other.re, im - other.im)
  operator fun minus(scalar: Double): Complex = Complex(re - scalar, im)

  /**
   * Complex multiplication with exponent-scaled recovery on finite intermediate overflow/underflow
   * and directional C99-style handling for single-axis infinite operands.
   *
   * Honest v1 limitation: uses standard 53-bit binary64 arithmetic after exact power-of-two
   * scaling (no double-double/FMA), so catastrophic cancellation across mixed extreme exponents
   * within an operand can still lose precision, and mathematically out-of-range outputs return `±Inf`.
   */
  operator fun times(other: Complex): Complex = ComplexFunctions.multiply(this, other)
  operator fun times(scalar: Double): Complex = Complex(re * scalar, im * scalar)

  /**
   * Complex division using Smith's formula with exact power-of-two scaling recovery when naive
   * Smith hits intermediate overflow/underflow.
   *
   * Returns [NAN] for `NaN` inputs, any signed-zero divisor `(±0, ±0)`, `Inf / Inf`, and dual-axis
   * infinite numerators `(±Inf, ±Inf) / finite`. Returns [ZERO] for finite / pure infinite.
   */
  operator fun div(other: Complex): Complex = ComplexFunctions.divide(this, other)
  operator fun div(scalar: Double): Complex = divide(this, Complex(scalar, 0.0))

  /** Multiplicative inverse `1 / this` using the same contract as [div]. */
  fun reciprocal(): Complex = ComplexFunctions.divide(ONE, this)

  /**
   * Euclidean modulus `|z|`, delegated to overflow/underflow-safe [hypot].
   * Note JVM `hypot(±Inf, NaN)` returns `+Inf`.
   */
  fun abs(): Double = hypot(re, im)

  /**
   * Squared modulus `re² + im²` (fast direct value).
   * Explicitly overflows for `|z| > ~1.34e154` and underflows for `|z| < ~1.49e-154`.
   */
  fun absSquared(): Double = re * re + im * im

  /**
   * Overflow/underflow-safe natural logarithm of the modulus `ln|z|`.
   *
   * - If either component is `±Inf` → `+Inf` (checked before `NaN` for parity with `hypot`).
   * - Else if either component is `NaN` → `NaN`.
   * - Else if `(±0, ±0)` → `-Inf` (never evaluates `0.0 / 0.0`).
   * - Else → `ln(m) + 0.5 * ln1p((s / m)²)` where `m = max(|re|, |im|)` and `s = min(|re|, |im|)`.
   */
  fun logAbs(): Double {
    val a = abs(re)
    val b = abs(im)
    if (a.isInfinite() || b.isInfinite()) return Double.POSITIVE_INFINITY
    if (re.isNaN() || im.isNaN()) return Double.NaN
    val m = max(a, b)
    if (m == 0.0) return Double.NEGATIVE_INFINITY
    val s = min(a, b)
    val r = s / m
    return if (r == 0.0) ln(m) else ln(m) + 0.5 * ln1p(r * r)
  }

  /**
   * Principal argument `atan2(im, re)` in the **closed interval `[-π, +π]`** (radians).
   *
   * Preserves all four IEEE-754 signed-zero origin cases:
   * `arg(+0, +0) = +0.0`, `arg(+0, -0) = -0.0`, `arg(-0, +0) = +π`, `arg(-0, -0) = -π`.
   */
  fun arg(): Double = atan2(im, re)

  /**
   * Norm-based approximate equality: `|this - other| <= max(absTol, relTol * max(|this|, |other|))`.
   * Returns `false` if either operand is non-finite. Throws [IllegalArgumentException] if either
   * tolerance is negative or non-finite.
   */
  fun isApproxEqual(
    other: Complex,
    absTol: Double = MathTolerances.DEFAULT_APPROX_ZERO_TOLERANCE,
    relTol: Double = MathTolerances.DEFAULT_RELATIVE_TOLERANCE,
  ): Boolean {
    MathTolerances.requireNonNegative(absTol, "absTol")
    MathTolerances.requireNonNegative(relTol, "relTol")
    if (!isFinite || !other.isFinite) return false
    if (re == other.re && im == other.im) return true
    val diff = (this - other).abs()
    if (!diff.isFinite()) return false
    val scale = max(abs(), other.abs())
    val tol = max(absTol, relTol * scale)
    return diff <= tol
  }

  companion object {
    val ZERO: Complex = Complex(0.0, 0.0)
    val ONE: Complex = Complex(1.0, 0.0)
    val MINUS_ONE: Complex = Complex(-1.0, 0.0)
    val I: Complex = Complex(0.0, 1.0)
    val NAN: Complex = Complex(Double.NaN, Double.NaN)

    /** Constructs a purely real complex number `(re, 0.0)`. */
    fun ofReal(re: Double): Complex = Complex(re, 0.0)

    /** Constructs a purely imaginary complex number `(0.0, im)`. */
    fun ofImag(im: Double): Complex = Complex(0.0, im)

    /**
     * Constructs `magnitude * exp(i * phaseRad)`. Returns [NAN] if `magnitude < 0.0` or either
     * argument is non-finite.
     */
    fun fromPolar(magnitude: Double, phaseRad: Double): Complex {
      if (!magnitude.isFinite() || !phaseRad.isFinite() || magnitude < 0.0) return NAN
      if (magnitude == 0.0) return ZERO
      return Complex(magnitude * cos(phaseRad), magnitude * sin(phaseRad))
    }

    private fun divide(a: Complex, b: Complex): Complex = ComplexFunctions.divide(a, b)
  }
}

/** Scalar-on-left convenience operators keeping arithmetic convention-neutral. */
operator fun Double.plus(z: Complex): Complex = Complex(this + z.re, z.im)
operator fun Double.minus(z: Complex): Complex = Complex(this - z.re, -z.im)
operator fun Double.times(z: Complex): Complex = Complex(this * z.re, this * z.im)
operator fun Double.div(z: Complex): Complex = ComplexFunctions.divide(Complex(this, 0.0), z)

/**
 * Pure-Kotlin complex arithmetic helpers, checked operations, and elementary transcendental
 * functions implementing the Stage 2B-11A/R1 principal-branch and numerical contracts.
 *
 * Inverse trigonometric and hyperbolic functions (`asin`, `acos`, `atan`, `asinh`, `acosh`,
 * `atanh`) are intentionally deferred out of v1.
 */
object ComplexFunctions {
  /** Threshold beyond which `tan` (`|im| > 20`) and `tanh` (`|re| > 20`) saturate in binary64. */
  private const val HYPERBOLIC_SATURATION_THRESHOLD: Double = 20.0

  internal fun multiply(z: Complex, w: Complex): Complex {
    val a = z.re
    val b = z.im
    val c = w.re
    val d = w.im

    if (z.isFinite && w.isFinite) {
      val p = a * c - b * d
      val q = a * d + b * c
      if (p.isFinite() && q.isFinite()) {
        return Complex(p, q)
      }
      // Recover finite cross-cancelled components or exact zero terms when intermediate products overflow.
      val maxA = max(abs(a), abs(b))
      val maxC = max(abs(c), abs(d))
      if (maxA == 0.0 || maxC == 0.0) return Complex.ZERO
      val ea = Math.getExponent(maxA)
      val ec = Math.getExponent(maxC)
      val sa = Math.scalb(a, -ea)
      val sb = Math.scalb(b, -ea)
      val sc = Math.scalb(c, -ec)
      val sd = Math.scalb(d, -ec)
      val sp = sa * sc - sb * sd
      val sq = sa * sd + sb * sc
      val eTotal = ea + ec
      val re = if (sp == 0.0) 0.0 else Math.scalb(sp, eTotal)
      val im = if (sq == 0.0) 0.0 else Math.scalb(sq, eTotal)
      return Complex(re, im)
    }

    if (z.isNaN || w.isNaN) return Complex.NAN
    val infZ = z.isInfinite
    val infW = w.isInfinite
    if ((infZ && w.isZero) || (infW && z.isZero)) return Complex.NAN

    // Directional recovery for infinite operands (C99-style unit projection on infinite axes).
    val ua = if (infZ) unitInfiniteAxis(a) else a
    val ub = if (infZ) unitInfiniteAxis(b) else b
    val uc = if (infW) unitInfiniteAxis(c) else c
    val ud = if (infW) unitInfiniteAxis(d) else d
    val sp = ua * uc - ub * ud
    val sq = ua * ud + ub * uc
    // Dual-axis infinite cancellation (or two infinite operands cancelling) yields indeterminate zero components.
    val dualInfZ = a.isInfinite() && b.isInfinite()
    val dualInfW = c.isInfinite() && d.isInfinite()
    if ((dualInfZ || dualInfW || (infZ && infW)) && (sp == 0.0 || sq == 0.0)) return Complex.NAN
    val re = infOrSignedZero(sp)
    val im = infOrSignedZero(sq)
    return Complex(re, im)
  }

  internal fun divide(num: Complex, den: Complex): Complex {
    if (num.isNaN || den.isNaN) return Complex.NAN
    if (den.isZero) return Complex.NAN
    if (den.isInfinite) return if (num.isFinite) Complex.ZERO else Complex.NAN

    if (num.isInfinite) {
      // Dual-axis infinite numerators have growth-rate-dependent ratios.
      if (num.re.isInfinite() && num.im.isInfinite()) return Complex.NAN
      val u = Complex(unitInfiniteAxis(num.re), unitInfiniteAxis(num.im))
      val v = smithDivFinite(u, den)
      return Complex(infOrSignedZero(v.re), infOrSignedZero(v.im))
    }

    if (num.isZero) return Complex.ZERO

    val direct = smithDivFinite(num, den)
    if (direct.isFinite) return direct

    val eNum = Math.getExponent(max(abs(num.re), abs(num.im)))
    val eDen = Math.getExponent(max(abs(den.re), abs(den.im)))
    val sNum = Complex(Math.scalb(num.re, -eNum), Math.scalb(num.im, -eNum))
    val sDen = Complex(Math.scalb(den.re, -eDen), Math.scalb(den.im, -eDen))
    val scaled = smithDivFinite(sNum, sDen)
    val shift = eNum - eDen
    val re = if (scaled.re == 0.0) 0.0 else Math.scalb(scaled.re, shift)
    val im = if (scaled.im == 0.0) 0.0 else Math.scalb(scaled.im, shift)
    return Complex(re, im)
  }

  private fun smithDivFinite(num: Complex, den: Complex): Complex {
    val a = num.re
    val b = num.im
    val c = den.re
    val d = den.im
    return if (abs(c) >= abs(d)) {
      val r = d / c
      val denom = c + d * r
      Complex((a + b * r) / denom, (b - a * r) / denom)
    } else {
      val r = c / d
      val denom = c * r + d
      Complex((a * r + b) / denom, (b * r - a) / denom)
    }
  }

  /** Checked division returning [ComplexFailure.DivisionByZero] for any signed-zero divisor. */
  fun tryDivide(num: Complex, den: Complex): ComplexResult<Complex> {
    if (den.isZero) {
      return ComplexResult.Err(ComplexFailure.DivisionByZero("Cannot divide by zero: $den"))
    }
    return ComplexResult.Ok(divide(num, den))
  }

  /** Checked reciprocal returning [ComplexFailure.DivisionByZero] for any signed-zero operand. */
  fun tryReciprocal(z: Complex): ComplexResult<Complex> = tryDivide(Complex.ONE, z)

  /** Checked polar construction rejecting negative or non-finite magnitude and non-finite phase. */
  fun tryFromPolar(magnitude: Double, phaseRad: Double): ComplexResult<Complex> {
    if (!magnitude.isFinite() || !phaseRad.isFinite()) {
      return ComplexResult.Err(
        ComplexFailure.NonFiniteInput("magnitude ($magnitude) and phaseRad ($phaseRad) must be finite"),
      )
    }
    if (magnitude < 0.0) {
      return ComplexResult.Err(
        ComplexFailure.InvalidInput("magnitude must be >= 0.0, got $magnitude"),
      )
    }
    return ComplexResult.Ok(Complex.fromPolar(magnitude, phaseRad))
  }

  /**
   * Complex exponential `exp(re + i * im)`.
   *
   * Deliberate v1 limitation: for finite `re > ln(Double.MAX_VALUE) ≈ 709.7827` with `im != ±0.0`,
   * `exp(re)` overflows to `+Inf` prior to multiplying by `cos(im)` / `sin(im)`.
   */
  fun exp(z: Complex): Complex {
    val x = z.re
    val y = z.im
    if (x.isNaN()) {
      return if (y == 0.0) Complex(Double.NaN, y) else Complex.NAN
    }
    if (y.isNaN()) return Complex.NAN
    if (y == 0.0) return Complex(exp(x), y)
    if (y.isInfinite()) {
      return if (x == Double.NEGATIVE_INFINITY) Complex.ZERO else Complex.NAN
    }
    if (x == Double.NEGATIVE_INFINITY) {
      return Complex(copySignZero(cos(y)), copySignZero(sin(y)))
    }
    val ex = exp(x)
    return Complex(ex * cos(y), ex * sin(y))
  }

  /**
   * Principal natural logarithm `ln(z) = logAbs(z) + i * arg(z)` with branch cut `(-∞, 0]` and
   * `Im(ln(z)) ∈ [-π, +π]`. At `(±0, ±0)`, returns `Complex(-Inf, arg(z))`.
   */
  fun ln(z: Complex): Complex = Complex(z.logAbs(), z.arg())

  /** Checked principal logarithm returning [ComplexFailure.Singularity] at `(±0, ±0)`. */
  fun tryLn(z: Complex): ComplexResult<Complex> {
    if (z.isZero) {
      return ComplexResult.Err(ComplexFailure.Singularity("Complex logarithm is singular at zero"))
    }
    return ComplexResult.Ok(ln(z))
  }

  /**
   * Principal square root with branch cut `(-∞, 0)` and `Re(sqrt(z)) >= 0.0`.
   *
   * Continuous at `0`: `sqrt(±0, ±0) = (+0.0, ±0.0)` preserving the sign of `im`. Uses even
   * power-of-two scaling so extreme finite and subnormal operands avoid intermediate overflow/underflow.
   */
  fun sqrt(z: Complex): Complex {
    val x = z.re
    val y = z.im
    if (z.isNaN) return Complex.NAN
    if (z.isInfinite) {
      return when {
        y.isInfinite() -> Complex(Double.POSITIVE_INFINITY, y)
        x == Double.POSITIVE_INFINITY -> Complex(Double.POSITIVE_INFINITY, copySignZero(y))
        else -> Complex(0.0, if (y < 0.0 || isNegativeZero(y)) Double.NEGATIVE_INFINITY else Double.POSITIVE_INFINITY)
      }
    }
    if (z.isZero) return Complex(0.0, y)

    val k = Math.getExponent(max(abs(x), abs(y)))
    val m = if (k >= 0) k / 2 else (k - 1) / 2
    val shift = -2 * m
    val xs = Math.scalb(x, shift)
    val ys = Math.scalb(y, shift)
    val r = hypot(xs, ys)
    val ts = sqrt(0.5 * (r + abs(xs)))
    val t = Math.scalb(ts, m)
    return if (xs >= 0.0) {
      val im = if (ys == 0.0) ys else Math.scalb(ys / (2.0 * ts), m)
      Complex(t, im)
    } else {
      val re = if (ys == 0.0) 0.0 else Math.scalb(abs(ys) / (2.0 * ts), m)
      val im = if (ys < 0.0 || isNegativeZero(ys)) -t else t
      Complex(re, im)
    }
  }

  /**
   * Integer power via binary exponentiation. Handles `n == 0` (`ONE`) and `Int.MIN_VALUE` safely
   * by converting the magnitude to `Long`.
   */
  fun pow(z: Complex, n: Int): Complex {
    if (n == 0) return Complex.ONE
    var expLong = if (n < 0) -n.toLong() else n.toLong()
    var base = if (n < 0) z.reciprocal() else z
    if (base.isNaN) return Complex.NAN
    var acc = Complex.ONE
    while (expLong > 0L) {
      if ((expLong and 1L) != 0L) acc *= base
      expLong = expLong ushr 1
      if (expLong > 0L) base *= base
    }
    return acc
  }

  /**
   * General complex power `z^w = exp(w * ln(z))` on the principal branch (`Im(ln(z)) ∈ [-π, +π]`).
   *
   * - `w.isZero` → [Complex.ONE].
   * - `z.isZero` → [Complex.ZERO] iff `w.im == 0.0 && w.re.isFinite() && w.re > 0.0`, else [Complex.NAN].
   * - Non-finite `z` or `w` → [Complex.NAN].
   */
  fun pow(z: Complex, w: Complex): Complex {
    if (w.isZero) return Complex.ONE
    if (z.isZero) {
      return if (w.im == 0.0 && w.re.isFinite() && w.re > 0.0) Complex.ZERO else Complex.NAN
    }
    if (!z.isFinite || !w.isFinite) return Complex.NAN
    return exp(w * ln(z))
  }

  fun sin(z: Complex): Complex {
    if (!z.isFinite) return Complex.NAN
    return Complex(sin(z.re) * cosh(z.im), cos(z.re) * sinh(z.im))
  }

  fun cos(z: Complex): Complex {
    if (!z.isFinite) return Complex.NAN
    return Complex(cos(z.re) * cosh(z.im), -sin(z.re) * sinh(z.im))
  }

  fun sinh(z: Complex): Complex {
    if (!z.isFinite) return Complex.NAN
    return Complex(sinh(z.re) * cos(z.im), cosh(z.re) * sin(z.im))
  }

  fun cosh(z: Complex): Complex {
    if (!z.isFinite) return Complex.NAN
    return Complex(cosh(z.re) * cos(z.im), sinh(z.re) * sin(z.im))
  }

  /**
   * Complex tangent using the cancellation-free identity
   * `(sin(x)cos(x) + i sinh(y)cosh(y)) / (cos²(x) + sinh²(y))`.
   *
   * Real-axis values delegate directly to `kotlin.math.tan(x)`. For finite `|y| > 20.0`, returns
   * `Complex(0.0, ±1.0)` as an explicit binary64 approximation contract (relative norm error
   * `< 1e-15`, neglected real part bounded by `~1e-17`).
   */
  fun tan(z: Complex): Complex {
    val x = z.re
    val y = z.im
    if (z.isNaN) return Complex.NAN
    if (y.isInfinite()) {
      return if (x.isFinite()) Complex(0.0, if (y > 0.0) 1.0 else -1.0) else Complex.NAN
    }
    if (x.isInfinite()) return Complex.NAN
    if (y == 0.0) return Complex(kotlin.math.tan(x), y)
    if (abs(y) > HYPERBOLIC_SATURATION_THRESHOLD) {
      return Complex(0.0, if (y > 0.0) 1.0 else -1.0)
    }
    val sx = sin(x)
    val cx = cos(x)
    val shy = sinh(y)
    val chy = cosh(y)
    val denom = cx * cx + shy * shy
    return Complex((sx * cx) / denom, (shy * chy) / denom)
  }

  /**
   * Complex hyperbolic tangent using the cancellation-free identity
   * `(sinh(x)cosh(x) + i sin(y)cos(y)) / (sinh²(x) + cos²(y))`.
   *
   * Imaginary-axis values delegate directly to `kotlin.math.tan(y)`. For finite `|x| > 20.0`,
   * returns `Complex(±1.0, 0.0)` (preserving signed zero on `y == ±0.0`) as an explicit binary64
   * approximation contract (relative norm error `< 1e-15`).
   */
  fun tanh(z: Complex): Complex {
    val x = z.re
    val y = z.im
    if (z.isNaN) return Complex.NAN
    if (x.isInfinite()) {
      return if (y.isFinite()) Complex(if (x > 0.0) 1.0 else -1.0, if (y == 0.0) y else 0.0) else Complex.NAN
    }
    if (y.isInfinite()) return Complex.NAN
    if (x == 0.0) return Complex(x, kotlin.math.tan(y))
    if (abs(x) > HYPERBOLIC_SATURATION_THRESHOLD) {
      return Complex(if (x > 0.0) 1.0 else -1.0, if (y == 0.0) y else 0.0)
    }
    val shx = sinh(x)
    val chx = cosh(x)
    val sy = sin(y)
    val cy = cos(y)
    val denom = shx * shx + cy * cy
    return Complex((shx * chx) / denom, (sy * cy) / denom)
  }

  private fun isNegativeZero(v: Double): Boolean = v == 0.0 && v.toRawBits() < 0L

  private fun copySignZero(v: Double): Double = if (v < 0.0 || isNegativeZero(v)) -0.0 else 0.0

  private fun unitInfiniteAxis(v: Double): Double = when {
    v == Double.POSITIVE_INFINITY -> 1.0
    v == Double.NEGATIVE_INFINITY -> -1.0
    else -> 0.0
  }

  private fun infOrSignedZero(v: Double): Double = when {
    v == 0.0 -> 0.0
    v > 0.0 -> Double.POSITIVE_INFINITY
    else -> Double.NEGATIVE_INFINITY
  }
}

/**
 * Immutable split-array (`re`, `im`) complex buffer designed for safe public interchange and
 * future Stage 2B-12 FFT interoperability.
 *
 * Internal backing arrays are never exposed publicly; all public constructors and copy methods
 * perform defensive copying.
 */
class ComplexArray private constructor(
  private val re: DoubleArray,
  private val im: DoubleArray,
) {
  /** Number of complex elements in this array. */
  val size: Int get() = re.size

  /** Returns the real component at [index]. Throws [IndexOutOfBoundsException] if out of range. */
  fun realAt(index: Int): Double = re[index]

  /** Returns the imaginary component at [index]. Throws [IndexOutOfBoundsException] if out of range. */
  fun imagAt(index: Int): Double = im[index]

  /** Returns the [Complex] element at [index]. Throws [IndexOutOfBoundsException] if out of range. */
  operator fun get(index: Int): Complex = Complex(re[index], im[index])

  /** Returns a defensive copy of the real components. */
  fun copyReal(): DoubleArray = re.copyOf()

  /** Returns a defensive copy of the imaginary components. */
  fun copyImag(): DoubleArray = im.copyOf()

  /** Returns an independent copy of this [ComplexArray]. */
  fun copy(): ComplexArray = ComplexArray(re.copyOf(), im.copyOf())

  override fun equals(other: Any?): Boolean {
    if (this === other) return true
    if (other !is ComplexArray) return false
    return re.contentEquals(other.re) && im.contentEquals(other.im)
  }

  override fun hashCode(): Int = 31 * re.contentHashCode() + im.contentHashCode()

  override fun toString(): String = "ComplexArray(size=${re.size})"

  companion object {
    /** Creates an immutable [ComplexArray] from defensive copies of equal-length [re] and [im]. */
    fun create(re: DoubleArray, im: DoubleArray): ComplexResult<ComplexArray> {
      if (re.size != im.size) {
        return ComplexResult.Err(
          ComplexFailure.DimensionMismatch(
            "Real length (${re.size}) must equal imaginary length (${im.size})",
          ),
        )
      }
      return ComplexResult.Ok(ComplexArray(re.copyOf(), im.copyOf()))
    }

    /** Creates an immutable zero-initialized [ComplexArray] of length [size]. */
    fun zeros(size: Int): ComplexResult<ComplexArray> {
      if (size < 0) {
        return ComplexResult.Err(ComplexFailure.InvalidInput("size must be >= 0, got $size"))
      }
      return ComplexResult.Ok(ComplexArray(DoubleArray(size), DoubleArray(size)))
    }

    /** Creates an immutable [ComplexArray] from a defensive copy of [re] with zero imaginary parts. */
    fun fromReal(re: DoubleArray): ComplexArray =
      ComplexArray(re.copyOf(), DoubleArray(re.size))

    /**
     * Trusted ownership-transfer constructor for module-internal numerical routines (e.g.,
     * Stage 2B-12 FFT) to wrap freshly allocated split arrays without an extra copy.
     *
     * Note: Kotlin `internal` visibility is **module-wide**, not package-private. Callers must
     * never retain or mutate [ownedRe] or [ownedIm] after invoking this method.
     */
    internal fun fromOwned(ownedRe: DoubleArray, ownedIm: DoubleArray): ComplexArray {
      require(ownedRe.size == ownedIm.size) {
        "ownedRe (${ownedRe.size}) and ownedIm (${ownedIm.size}) lengths must match"
      }
      return ComplexArray(ownedRe, ownedIm)
    }
  }
}
