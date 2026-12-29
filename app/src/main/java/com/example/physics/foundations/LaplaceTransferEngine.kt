package com.example.physics.foundations

import com.example.physics.math.AnalysisResult
import com.example.physics.math.Complex
import com.example.physics.math.DenseMatrix
import com.example.physics.math.ExplicitRkMethod
import com.example.physics.math.ExplicitRungeKutta
import com.example.physics.math.LinearAlgebraResult
import com.example.physics.math.OdeStepConfig
import com.example.physics.math.OdeSystem
import com.example.physics.math.RealSchurSolver
import com.example.physics.math.SchurResult
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Status flag reported by numerical polynomial root-finding and partial-fraction routines so
 * callers never mistake ill-conditioned or unsupported results for exact answers.
 */
enum class LaplaceSolverStatus {
  OK,
  DEGRADED_CONDITIONING,
  UNSUPPORTED,
  FAILED,
}

/** Properness classification of a rational transfer function `H(s) = N(s) / D(s)`. */
enum class Properness {
  STRICTLY_PROPER,
  BIPROPER,
  IMPROPER,
}

/** Continuous-time stability classification from poles or Routh–Hurwitz analysis. */
enum class StabilityStatus {
  ASYMPTOTICALLY_STABLE,
  MARGINALLY_STABLE,
  UNSTABLE,
  INDETERMINATE,
}

/** Special Routh–Hurwitz array events encountered during table construction. */
enum class RouthSpecialCase {
  ZERO_FIRST_COLUMN_EPSILON,
  ZERO_ROW_AUXILIARY_POLYNOMIAL,
}

/**
 * Result of polynomial root finding `P(s) = 0`.
 *
 * Roots are sorted by ascending real part, then descending imaginary part.
 */
data class PolynomialRootsResult(
  val status: LaplaceSolverStatus,
  val roots: List<Complex>,
  val maxNormalizedResidual: Double,
  val hasClusteredRoots: Boolean,
  val diagnostic: String,
)

/**
 * Immutable real-coefficient univariate polynomial in **descending powers of `s`**:
 *
 * `P(s) = coeffs[0] * s^n + coeffs[1] * s^(n-1) + ... + coeffs[n]`
 *
 * Leading zeros are stripped automatically (the zero polynomial is represented by `[0.0]`).
 * All coefficients are validated finite.
 */
class RealPolynomial private constructor(
  private val coeffs: DoubleArray,
) {
  /** Algebraic degree `n >= 0` (`0` for constants including the zero polynomial). */
  val degree: Int get() = coeffs.size - 1

  val isZero: Boolean get() = coeffs.size == 1 && coeffs[0] == 0.0

  val leadingCoefficient: Double get() = coeffs[0]

  val constantTerm: Double get() = coeffs[coeffs.lastIndex]

  /** Defensive copy of descending-order coefficients `[c_0, c_1, ..., c_n]`. */
  fun copyCoefficients(): DoubleArray = coeffs.copyOf()

  operator fun get(index: Int): Double = coeffs[index]

  /** Returns the monic polynomial `P(s) / c_0` (throws if zero polynomial). */
  fun monic(): RealPolynomial {
    require(!isZero) { "Zero polynomial cannot be normalized to monic form" }
    val lc = leadingCoefficient
    return if (lc == 1.0) this else fromOwned(DoubleArray(coeffs.size) { i -> if (i == 0) 1.0 else coeffs[i] / lc })
  }

  /** Evaluates `P(s)` at real `s` via Horner's method. */
  fun evaluate(s: Double): Double {
    require(s.isFinite()) { "s must be finite" }
    var acc = coeffs[0]
    for (i in 1 until coeffs.size) acc = acc * s + coeffs[i]
    return acc
  }

  /** Evaluates `P(s)` at complex `s` via Horner's method (reusing [Complex]). */
  fun evaluate(s: Complex): Complex {
    require(s.isFinite) { "Complex s must be finite" }
    var acc = Complex(coeffs[0], 0.0)
    for (i in 1 until coeffs.size) {
      acc = acc * s + coeffs[i]
    }
    return acc
  }

  /** Evaluates upper bound `Σ |c_i| |s|^(n-i)` for residual normalization. */
  fun evaluateAbsBound(absS: Double): Double {
    var acc = abs(coeffs[0])
    for (i in 1 until coeffs.size) acc = acc * absS + abs(coeffs[i])
    return acc
  }

  fun derivative(): RealPolynomial {
    if (degree == 0) return ZERO
    val d = degree
    return fromOwned(DoubleArray(d) { i -> coeffs[i] * (d - i).toDouble() })
  }

  fun scale(scalar: Double): RealPolynomial {
    require(scalar.isFinite()) { "scalar must be finite" }
    if (scalar == 0.0 || isZero) return ZERO
    return fromOwned(DoubleArray(coeffs.size) { i -> coeffs[i] * scalar })
  }

  operator fun plus(other: RealPolynomial): RealPolynomial {
    val maxLen = max(coeffs.size, other.coeffs.size)
    val out = DoubleArray(maxLen)
    val offA = maxLen - coeffs.size
    val offB = maxLen - other.coeffs.size
    for (i in 0 until maxLen) {
      val a = if (i >= offA) coeffs[i - offA] else 0.0
      val b = if (i >= offB) other.coeffs[i - offB] else 0.0
      out[i] = a + b
    }
    return fromDescendingArray(out)
  }

  operator fun minus(other: RealPolynomial): RealPolynomial = plus(other.scale(-1.0))

  operator fun times(other: RealPolynomial): RealPolynomial {
    if (isZero || other.isZero) return ZERO
    val out = DoubleArray(coeffs.size + other.coeffs.size - 1)
    for (i in coeffs.indices) {
      val ai = coeffs[i]
      if (ai == 0.0) continue
      for (j in other.coeffs.indices) {
        out[i + j] += ai * other.coeffs[j]
      }
    }
    return fromDescendingArray(out)
  }

  /** Polynomial Euclidean division `this = quotient * divisor + remainder`. */
  fun divideAndRemainder(divisor: RealPolynomial): Pair<RealPolynomial, RealPolynomial> {
    require(!divisor.isZero) { "Polynomial division by zero" }
    if (degree < divisor.degree) return Pair(ZERO, this)
    val work = coeffs.copyOf()
    val dDeg = divisor.degree
    val qLen = degree - dDeg + 1
    val quot = DoubleArray(qLen)
    val lc = divisor.leadingCoefficient
    for (i in 0 until qLen) {
      val q = work[i] / lc
      quot[i] = q
      if (q != 0.0) {
        for (j in 0..dDeg) {
          work[i + j] -= q * divisor.coeffs[j]
        }
      }
    }
    val rem = work.copyOfRange(qLen, work.size)
    return Pair(fromDescendingArray(quot), fromDescendingArray(rem))
  }

  /** Drops leading/near-zero terms smaller than `relTol * max(|coeffs|)`. */
  fun trimNearZero(relTol: Double = 1e-13): RealPolynomial {
    var maxAbs = 0.0
    for (c in coeffs) maxAbs = max(maxAbs, abs(c))
    if (maxAbs == 0.0) return ZERO
    val tol = relTol * maxAbs
    return fromDescendingArray(DoubleArray(coeffs.size) { i -> if (abs(coeffs[i]) <= tol) 0.0 else coeffs[i] })
  }

  /**
   * Computes all complex roots of `P(s) = 0`.
   *
   * - Degrees 0, 1, 2 use exact closed forms (cancellation-safe quadratic).
   * - Degree `>= 3` uses the **existing `RealSchurSolver.decompose`** on the balanced Frobenius
   *   companion matrix, reporting normalized residuals and clustering diagnostics.
   */
  fun roots(clusterTol: Double = 1e-4): PolynomialRootsResult {
    if (isZero) {
      return PolynomialRootsResult(
        LaplaceSolverStatus.FAILED, emptyList(), Double.NaN, false,
        "Zero polynomial has infinitely many roots",
      )
    }
    val d = degree
    if (d == 0) {
      return PolynomialRootsResult(LaplaceSolverStatus.OK, emptyList(), 0.0, false, "Constant polynomial")
    }
    val p = monic()
    val rawRoots: List<Complex> = when (d) {
      1 -> listOf(Complex(-p.coeffs[1], 0.0))
      2 -> solveQuadratic(p.coeffs[1], p.coeffs[2])
      else -> {
        // Frequency-scale s = scale * u so constant term magnitude is O(1) when nonzero.
        val cN = abs(p.coeffs[d])
        val scale = if (cN > 0.0) Math.pow(cN, 1.0 / d.toDouble()).coerceIn(1e-6, 1e6) else 1.0
        val scaled = DoubleArray(d + 1) { i ->
          p.coeffs[i] * Math.pow(scale, (d - i).toDouble()) / Math.pow(scale, d.toDouble())
        }
        // Build upper-Hessenberg companion matrix (monic: scaled[0] == 1.0)
        val compRows = Array(d) { r ->
          DoubleArray(d) { c ->
            when {
              c == d - 1 -> -scaled[d - r]
              r == c + 1 -> 1.0
              else -> 0.0
            }
          }
        }
        val comp = (DenseMatrix.fromRows(compRows) as LinearAlgebraResult.Ok).value
        when (val schur = RealSchurSolver.decompose(comp)) {
          is SchurResult.Err -> {
            return PolynomialRootsResult(
              LaplaceSolverStatus.FAILED, emptyList(), Double.NaN, false,
              "RealSchurSolver failed on companion matrix: ${schur.failure}",
            )
          }
          is SchurResult.Ok -> {
            schur.value.copyExpandedEigenvalues().map { ev ->
              Complex(ev.real * scale, ev.imag * scale)
            }
          }
        }
      }
    }

    val sorted = rawRoots.sortedWith(compareBy<Complex>({ it.re }, { -it.im }))
    var maxRes = 0.0
    for (r in sorted) {
      val valAbs = p.evaluate(r).abs()
      val bound = max(1e-300, p.evaluateAbsBound(r.abs()))
      maxRes = max(maxRes, valAbs / bound)
    }
    var clustered = false
    for (i in sorted.indices) {
      for (j in i + 1 until sorted.size) {
        val scale = max(1.0, max(sorted[i].abs(), sorted[j].abs()))
        if ((sorted[i] - sorted[j]).abs() <= clusterTol * scale) {
          clustered = true
        }
      }
    }
    val status = when {
      maxRes > 1e-4 -> LaplaceSolverStatus.FAILED
      clustered || maxRes > 1e-9 -> LaplaceSolverStatus.DEGRADED_CONDITIONING
      else -> LaplaceSolverStatus.OK
    }
    val msg = buildString {
      append("degree=$d, maxNormalizedResidual=%.3e".format(maxRes))
      if (clustered) append(" [clustered/repeated roots detected; conditioning reduced]")
    }
    return PolynomialRootsResult(status, sorted, maxRes, clustered, msg)
  }

  private fun solveQuadratic(b: Double, c: Double): List<Complex> {
    val disc = b * b - 4.0 * c
    return if (disc >= 0.0) {
      val s = sqrt(disc)
      val r1 = if (b >= 0.0) (-b - s) * 0.5 else (-b + s) * 0.5
      val r2 = if (r1 != 0.0) c / r1 else 0.0
      listOf(Complex(r1, 0.0), Complex(r2, 0.0))
    } else {
      val re = -0.5 * b
      val im = 0.5 * sqrt(-disc)
      listOf(Complex(re, im), Complex(re, -im))
    }
  }

  override fun toString(): String {
    if (isZero) return "0"
    val d = degree
    return buildString {
      for (i in coeffs.indices) {
        val c = coeffs[i]
        if (c == 0.0) continue
        val pow = d - i
        if (isNotEmpty()) append(if (c >= 0.0) " + " else " - ") else if (c < 0.0) append("-")
        val ac = abs(c)
        if (pow == 0 || ac != 1.0) append(ac)
        if (pow >= 1) append("s")
        if (pow >= 2) append("^$pow")
      }
    }
  }

  companion object {
    val ZERO: RealPolynomial = RealPolynomial(doubleArrayOf(0.0))
    val ONE: RealPolynomial = RealPolynomial(doubleArrayOf(1.0))
    val S: RealPolynomial = RealPolynomial(doubleArrayOf(1.0, 0.0))

    private fun fromOwned(arr: DoubleArray): RealPolynomial = RealPolynomial(arr)

    /** Creates a polynomial from descending-power coefficients `[c_0, c_1, ..., c_n]`. */
    fun fromDescending(vararg coeffs: Double): RealPolynomial = fromDescendingArray(coeffs)

    /** Creates a polynomial from descending-power array `[c_0, c_1, ..., c_n]`. */
    fun fromDescendingArray(coeffs: DoubleArray): RealPolynomial {
      require(coeffs.isNotEmpty()) { "Polynomial must have at least one coefficient" }
      for (i in coeffs.indices) {
        require(coeffs[i].isFinite()) { "Polynomial coefficient[$i] must be finite, got ${coeffs[i]}" }
      }
      var start = 0
      while (start < coeffs.size - 1 && coeffs[start] == 0.0) start++
      val clean = DoubleArray(coeffs.size - start) { i ->
        val v = coeffs[start + i]
        if (v == 0.0) 0.0 else v
      }
      return RealPolynomial(clean)
    }

    /** Constructs monic polynomial `Π(s - r_i) Π((s - α)² + β²)` from real & conjugate-pair roots. */
    fun fromRoots(
      realRoots: List<Double> = emptyList(),
      complexConjugatePairs: List<Complex> = emptyList(),
    ): RealPolynomial {
      var p = ONE
      for (r in realRoots) {
        p *= fromDescending(1.0, -r)
      }
      for (z in complexConjugatePairs) {
        // (s - (a+jb))(s - (a-jb)) = s^2 - 2a s + (a^2 + b^2)
        p *= fromDescending(1.0, -2.0 * z.re, z.re * z.re + z.im * z.im)
      }
      return p
    }
  }
}

/** DC gain evaluation result for `H(0)`. */
sealed interface DcGainResult {
  data class Finite(val gain: Double) : DcGainResult
  data object PoleAtOrigin : DcGainResult
}

/** Single frequency point in a Bode sweep. */
data class BodePoint(
  val omegaRadPerS: Double,
  val frequencyHz: Double,
  val response: Complex,
  val magnitudeLinear: Double,
  val magnitudeDb: Double,
  val phaseDeg: Double,
)

/** Pole–zero analysis report with conditioning and near-cancellation diagnostics. */
data class PoleZeroReport(
  val poles: PolynomialRootsResult,
  val zeros: PolynomialRootsResult,
  val stability: StabilityStatus,
  val nearCancelledPairs: List<Pair<Complex, Complex>>,
  val warnings: List<String>,
)

/** Routh–Hurwitz stability table and classification result. */
data class RouthHurwitzResult(
  val table: List<DoubleArray>,
  val firstColumn: DoubleArray,
  val rightHalfPlanePoles: Int,
  val status: StabilityStatus,
  val specialCases: Set<RouthSpecialCase>,
  val diagnostic: String,
)

/** Individual term in a partial-fraction expansion of a strictly proper rational part. */
sealed interface PartialFractionTerm {
  /** Real pole term `residue / (s - pole)^multiplicity`. */
  data class RealPole(val pole: Double, val multiplicity: Int, val residue: Double) : PartialFractionTerm

  /**
   * Simple complex-conjugate pair `A / (s - p) + A* / (s - p*)` expressed in real form:
   * `(linearCoeff * s + constCoeff) / (s² - 2·p.re·s + |p|²)`.
   */
  data class ComplexConjugatePair(
    val poleWithPositiveImag: Complex,
    val complexResidue: Complex,
    val linearCoeff: Double,
    val constCoeff: Double,
  ) : PartialFractionTerm
}

/** Partial-fraction expansion `H(s) = quotient(s) + Σ terms`. */
data class PartialFractionResult(
  val status: LaplaceSolverStatus,
  val quotient: RealPolynomial,
  val terms: List<PartialFractionTerm>,
  val reconstructionMaxError: Double,
  val diagnostic: String,
)

/** Time-domain sample series produced by step or impulse simulation. */
data class TimeResponseData(
  val timeS: DoubleArray,
  val output: DoubleArray,
  val finalValueEstimate: Double?,
  val peakValue: Double,
  val peakTimeS: Double,
  val warning: String? = null,
)

sealed interface TimeResponseResult {
  data class Ok(val data: TimeResponseData) : TimeResponseResult
  data class Err(val status: LaplaceSolverStatus, val reason: String) : TimeResponseResult
}

/**
 * Continuous-time rational Laplace transfer function `H(s) = N(s) / D(s)`.
 *
 * Conventions:
 * - Descending powers of Laplace variable `s = σ + j ω` (`ω` in `rad/s`, `t` in `s`).
 * - Normalized internally so `D(s)` is monic (`D.leadingCoefficient == 1.0`).
 * - Bode magnitude uses `20 log₁₀ |H(jω)|` (amplitude ratio dB); phase is in degrees.
 * - Time-domain responses reuse [ExplicitRungeKutta] (`RK4`) on controllable canonical state space.
 */
class TransferFunction private constructor(
  val numerator: RealPolynomial,
  val denominator: RealPolynomial,
) {
  val relativeDegree: Int get() = denominator.degree - numerator.degree

  val properness: Properness
    get() = when {
      relativeDegree > 0 -> Properness.STRICTLY_PROPER
      relativeDegree == 0 -> Properness.BIPROPER
      else -> Properness.IMPROPER
    }

  /** Evaluates `H(s) = N(s) / D(s)` at complex `s`. */
  fun evaluate(s: Complex): Complex {
    val d = denominator.evaluate(s)
    require(!d.isZero) { "TransferFunction evaluated exactly at a pole s = $s" }
    return numerator.evaluate(s) / d
  }

  /** Evaluates steady-state frequency response `H(j ω)` at angular frequency [omegaRadPerS]. */
  fun frequencyResponse(omegaRadPerS: Double): Complex {
    require(omegaRadPerS.isFinite()) { "omegaRadPerS must be finite" }
    return evaluate(Complex(0.0, omegaRadPerS))
  }

  /** Evaluates DC gain `H(0)`, returning [DcGainResult.PoleAtOrigin] if `D(0) == 0`. */
  fun dcGain(): DcGainResult {
    val d0 = denominator.constantTerm
    return if (abs(d0) == 0.0) DcGainResult.PoleAtOrigin else DcGainResult.Finite(numerator.constantTerm / d0)
  }

  /**
   * Computes Bode magnitude (linear & dB) and phase (degrees) over [omegaValuesRadPerS].
   * Phase is wrapped to `(-180°, +180°]` unless [unwrapPhase] is `true`.
   */
  fun bodeSweep(
    omegaValuesRadPerS: DoubleArray,
    unwrapPhase: Boolean = true,
  ): List<BodePoint> {
    val points = ArrayList<BodePoint>(omegaValuesRadPerS.size)
    var prevWrappedDeg = 0.0
    var offsetDeg = 0.0
    for (i in omegaValuesRadPerS.indices) {
      val w = omegaValuesRadPerS[i]
      require(w.isFinite() && w >= 0.0) { "omega[$i] must be finite and >= 0, got $w" }
      val h = frequencyResponse(w)
      val mag = h.abs()
      val magDb = if (mag > 0.0) UnitsConverter.decibelsFromAmplitudeRatio(mag) else Double.NEGATIVE_INFINITY
      val wrappedDeg = h.arg() * (180.0 / PI)
      val phaseDeg = if (unwrapPhase && i > 0) {
        val diff = wrappedDeg - prevWrappedDeg
        if (diff > 180.0) offsetDeg -= 360.0 else if (diff < -180.0) offsetDeg += 360.0
        prevWrappedDeg = wrappedDeg
        wrappedDeg + offsetDeg
      } else {
        prevWrappedDeg = wrappedDeg
        wrappedDeg
      }
      points.add(BodePoint(w, w / (2.0 * PI), h, mag, magDb, phaseDeg))
    }
    return points
  }

  /** Series (cascade) connection `H₁(s) · H₂(s)`. */
  fun series(other: TransferFunction): TransferFunction =
    of(numerator * other.numerator, denominator * other.denominator)

  /** Parallel connection `H₁(s) + H₂(s)`. */
  fun parallel(other: TransferFunction): TransferFunction =
    of(
      numerator * other.denominator + other.numerator * denominator,
      denominator * other.denominator,
    )

  /**
   * Closed-loop feedback connection:
   * `G / (1 + G H)` when [negativeFeedback] is `true`, else `G / (1 - G H)`.
   */
  fun feedback(
    feedbackPath: TransferFunction = UNITY,
    negativeFeedback: Boolean = true,
  ): TransferFunction {
    val num = numerator * feedbackPath.denominator
    val gh = numerator * feedbackPath.numerator
    val denBase = denominator * feedbackPath.denominator
    val den = if (negativeFeedback) denBase + gh else denBase - gh
    return of(num, den)
  }

  /** Computes poles, zeros, stability classification, and near pole-zero cancellations. */
  fun analyzePolesAndZeros(
    cancellationRelTol: Double = 1e-6,
    imagAxisTol: Double = 1e-9,
  ): PoleZeroReport {
    val polesRes = denominator.roots()
    val zerosRes = numerator.roots()
    val warnings = mutableListOf<String>()

    if (polesRes.status != LaplaceSolverStatus.OK) warnings.add("Poles: ${polesRes.diagnostic}")
    if (zerosRes.status != LaplaceSolverStatus.OK) warnings.add("Zeros: ${zerosRes.diagnostic}")

    val nearPairs = mutableListOf<Pair<Complex, Complex>>()
    if (polesRes.status != LaplaceSolverStatus.FAILED && zerosRes.status != LaplaceSolverStatus.FAILED) {
      val usedZeros = BooleanArray(zerosRes.roots.size)
      for (p in polesRes.roots) {
        val scale = max(1.0, p.abs())
        for (zi in zerosRes.roots.indices) {
          if (usedZeros[zi]) continue
          val z = zerosRes.roots[zi]
          if ((p - z).abs() <= cancellationRelTol * scale) {
            nearPairs.add(p to z)
            usedZeros[zi] = true
            break
          }
        }
      }
      if (nearPairs.isNotEmpty()) {
        warnings.add("Detected ${nearPairs.size} near pole-zero cancellation pair(s)")
      }
    }

    val stability = when {
      polesRes.status == LaplaceSolverStatus.FAILED -> StabilityStatus.INDETERMINATE
      polesRes.roots.any { it.re > imagAxisTol } -> StabilityStatus.UNSTABLE
      polesRes.roots.any { abs(it.re) <= imagAxisTol } -> StabilityStatus.MARGINALLY_STABLE
      else -> StabilityStatus.ASYMPTOTICALLY_STABLE
    }
    return PoleZeroReport(polesRes, zerosRes, stability, nearPairs, warnings)
  }

  /**
   * Routh–Hurwitz stability analysis on the monic denominator `D(s)`.
   *
   * Handles special cases explicitly:
   * - Zero in first column (with nonzero rest of row): substitutes small positive `ε`.
   * - Entire row of zeros: differentiates the auxiliary polynomial from the preceding row.
   */
  fun routhHurwitzAnalysis(
    zeroTol: Double = 1e-12,
    epsilon: Double = 1e-9,
  ): RouthHurwitzResult {
    val d = denominator.degree
    if (d == 0) {
      return RouthHurwitzResult(
        table = listOf(doubleArrayOf(denominator[0])),
        firstColumn = doubleArrayOf(denominator[0]),
        rightHalfPlanePoles = 0,
        status = StabilityStatus.ASYMPTOTICALLY_STABLE,
        specialCases = emptySet(),
        diagnostic = "Degree-0 denominator has no poles.",
      )
    }

    val coeffs = denominator.copyCoefficients()
    val cols = (d + 2) / 2
    val table = Array(d + 1) { DoubleArray(cols) }
    for (j in 0 until cols) {
      if (2 * j < coeffs.size) table[0][j] = coeffs[2 * j]
      if (2 * j + 1 < coeffs.size) table[1][j] = coeffs[2 * j + 1]
    }

    val specials = mutableSetOf<RouthSpecialCase>()
    val scale = coeffs.maxOf { abs(it) }.coerceAtLeast(1.0)
    val tol = zeroTol * scale

    for (r in 2..d) {
      val prev = table[r - 1]
      val prev2 = table[r - 2]

      // Check if previous row is all zeros -> auxiliary polynomial derivative
      val prevRowZero = prev.all { abs(it) <= tol }
      if (prevRowZero) {
        specials.add(RouthSpecialCase.ZERO_ROW_AUXILIARY_POLYNOMIAL)
        val auxDeg = d - (r - 2)
        for (j in 0 until cols) {
          val power = auxDeg - 2 * j
          prev[j] = if (power > 0) prev2[j] * power.toDouble() else 0.0
        }
      }

      // Check zero first-column pivot with nonzero remainder
      var pivot = prev[0]
      if (abs(pivot) <= tol) {
        specials.add(RouthSpecialCase.ZERO_FIRST_COLUMN_EPSILON)
        pivot = epsilon
        prev[0] = epsilon
      }

      for (c in 0 until cols - 1) {
        table[r][c] = (pivot * prev2[c + 1] - prev2[0] * prev[c + 1]) / pivot
      }
    }

    // Handle trailing row-of-zeros check at last row
    val firstCol = DoubleArray(d + 1) { r -> table[r][0] }
    var signChanges = 0
    var lastSign = if (firstCol[0] >= 0.0) 1 else -1
    for (r in 1..d) {
      val v = firstCol[r]
      val s = if (v >= 0.0) 1 else -1
      if (s != lastSign) signChanges++
      lastSign = s
    }

    val status = when {
      signChanges > 0 -> StabilityStatus.UNSTABLE
      specials.contains(RouthSpecialCase.ZERO_ROW_AUXILIARY_POLYNOMIAL) ->
        StabilityStatus.MARGINALLY_STABLE
      specials.contains(RouthSpecialCase.ZERO_FIRST_COLUMN_EPSILON) ->
        StabilityStatus.INDETERMINATE
      else -> StabilityStatus.ASYMPTOTICALLY_STABLE
    }
    val diag = buildString {
      append("RHP poles=$signChanges, status=$status")
      if (specials.isNotEmpty()) append(", specialCases=$specials")
    }
    return RouthHurwitzResult(table.toList(), firstCol, signChanges, status, specials, diag)
  }

  /**
   * Partial-fraction expansion `H(s) = quotient(s) + Σ terms`.
   *
   * Supports:
   * - Arbitrary distinct real poles and distinct complex-conjugate pole pairs (exact Heaviside).
   * - Repeated **real** poles via algebraic division by `(s - p)^m` and Taylor expansion.
   * - Explicitly reports `UNSUPPORTED` for repeated complex-conjugate poles and `DEGRADED_CONDITIONING`
   *   when residual reconstruction error exceeds `1e-6`.
   */
  fun partialFractions(clusterRelTol: Double = 1e-5): PartialFractionResult {
    val (quot, rem) = numerator.divideAndRemainder(denominator)
    if (rem.isZero || denominator.degree == 0) {
      return PartialFractionResult(LaplaceSolverStatus.OK, quot, emptyList(), 0.0, "Exact polynomial quotient")
    }
    val polesRes = denominator.roots(clusterRelTol)
    if (polesRes.status == LaplaceSolverStatus.FAILED) {
      return PartialFractionResult(
        LaplaceSolverStatus.FAILED, quot, emptyList(), Double.NaN,
        "Denominator root finding failed: ${polesRes.diagnostic}",
      )
    }

    val roots = polesRes.roots
    // Group real roots & positive-imaginary complex conjugate pairs
    val realRoots = mutableListOf<Double>()
    val complexPos = mutableListOf<Complex>()
    for (r in roots) {
      val imagTol = 1e-7 * max(1.0, r.abs())
      if (abs(r.im) <= imagTol) {
        realRoots.add(r.re)
      } else if (r.im > imagTol) {
        complexPos.add(r)
      }
    }

    // Check for repeated complex poles (explicitly marked unsupported)
    for (i in complexPos.indices) {
      for (j in i + 1 until complexPos.size) {
        val sc = max(1.0, max(complexPos[i].abs(), complexPos[j].abs()))
        if ((complexPos[i] - complexPos[j]).abs() <= clusterRelTol * sc) {
          return PartialFractionResult(
            LaplaceSolverStatus.UNSUPPORTED, quot, emptyList(), Double.NaN,
            "Repeated complex-conjugate poles are not supported in exact partial fractions",
          )
        }
      }
    }

    // Cluster real roots by proximity into (poleMean, multiplicity)
    realRoots.sort()
    val realClusters = mutableListOf<Pair<Double, Int>>()
    var idx = 0
    while (idx < realRoots.size) {
      var sum = realRoots[idx]
      var count = 1
      while (idx + count < realRoots.size) {
        val sc = max(1.0, abs(sum / count))
        if (abs(realRoots[idx + count] - sum / count) <= clusterRelTol * sc) {
          sum += realRoots[idx + count]
          count++
        } else {
          break
        }
      }
      realClusters.add((sum / count) to count)
      idx += count
    }

    val terms = mutableListOf<PartialFractionTerm>()
    val denomDer = denominator.derivative()

    // Exact residues for real poles (supports multiplicity >= 1 via shifted polynomial quotient)
    for ((pole, mult) in realClusters) {
      if (mult == 1) {
        val res = rem.evaluate(pole) / denomDer.evaluate(pole)
        terms.add(PartialFractionTerm.RealPole(pole, 1, res))
      } else {
        // Divide out (s - p)^mult cleanly from D(s) to get G(s) = rem(s) / Q(s)
        var factor = RealPolynomial.ONE
        val lin = RealPolynomial.fromDescending(1.0, -pole)
        for (m in 0 until mult) factor *= lin
        val (qPoly, _) = denominator.divideAndRemainder(factor)
        // Compute Taylor coefficients of rem(p + u) / qPoly(p + u) up to u^{mult - 1}
        val numTaylor = DoubleArray(mult) { k -> nthTaylorCoeffAt(rem, pole, k) }
        val denTaylor = DoubleArray(mult) { k -> nthTaylorCoeffAt(qPoly, pole, k) }
        if (abs(denTaylor[0]) < 1e-14) {
          return PartialFractionResult(
            LaplaceSolverStatus.FAILED, quot, emptyList(), Double.NaN,
            "Ill-conditioned repeated pole factor at s = $pole",
          )
        }
        val c = DoubleArray(mult)
        for (k in 0 until mult) {
          var acc = numTaylor[k]
          for (j in 0 until k) acc -= c[j] * denTaylor[k - j]
          c[k] = acc / denTaylor[0]
        }
        for (k in 0 until mult) {
          terms.add(PartialFractionTerm.RealPole(pole, mult - k, c[k]))
        }
      }
    }

    // Simple complex conjugate pairs
    for (p in complexPos) {
      val a = rem.evaluate(p) / denomDer.evaluate(p)
      val linearCoeff = 2.0 * a.re
      val constCoeff = -2.0 * (a.re * p.re + a.im * p.im)
      terms.add(PartialFractionTerm.ComplexConjugatePair(p, a, linearCoeff, constCoeff))
    }

    // Independently verify expansion at non-pole probe points along imaginary/shifted line
    val testPoints = arrayOf(
      Complex(0.37, 0.91),
      Complex(-1.13, 2.41),
      Complex(2.17, -0.53),
    )
    var maxErr = 0.0
    for (s in testPoints) {
      val dVal = denominator.evaluate(s)
      if (dVal.abs() < 1e-8) continue
      val exact = evaluate(s)
      var approx = quot.evaluate(s)
      for (term in terms) {
        approx += when (term) {
          is PartialFractionTerm.RealPole -> {
            val diff = s - term.pole
            var powDiff = Complex.ONE
            for (k in 0 until term.multiplicity) powDiff *= diff
            Complex(term.residue, 0.0) / powDiff
          }
          is PartialFractionTerm.ComplexConjugatePair -> {
            val p = term.poleWithPositiveImag
            val numVal = s * term.linearCoeff + term.constCoeff
            val denVal = s * s - s * (2.0 * p.re) + (p.re * p.re + p.im * p.im)
            numVal / denVal
          }
        }
      }
      val rel = (exact - approx).abs() / max(1.0, exact.abs())
      maxErr = max(maxErr, rel)
    }

    val status = when {
      !maxErr.isFinite() || maxErr > 1e-3 -> LaplaceSolverStatus.FAILED
      polesRes.status == LaplaceSolverStatus.DEGRADED_CONDITIONING || maxErr > 1e-6 ->
        LaplaceSolverStatus.DEGRADED_CONDITIONING
      else -> LaplaceSolverStatus.OK
    }
    return PartialFractionResult(
      status = status,
      quotient = quot,
      terms = terms,
      reconstructionMaxError = maxErr,
      diagnostic = "terms=${terms.size}, reconstructionMaxError=%.3e".format(maxErr),
    )
  }

  private fun nthTaylorCoeffAt(poly: RealPolynomial, center: Double, order: Int): Double {
    var d = poly
    for (i in 0 until order) d = d.derivative()
    return d.evaluate(center) / SpecialFunctions.factorial(order)
  }

  /**
   * Simulates the unit **step** response `y(t)` for `t ∈ [0, tEndS]` using controllable canonical
   * state-space integrated by existing [ExplicitRungeKutta] (`RK4`).
   */
  fun stepResponse(tEndS: Double, stepCount: Int = 400): TimeResponseResult =
    simulateStateSpace(tEndS, stepCount, isStep = true)

  /**
   * Simulates the unit **impulse** response `h(t)` for `t ∈ [0, tEndS]` using controllable canonical
   * state-space integrated by existing [ExplicitRungeKutta] (`RK4`).
   *
   * Strictly proper systems only (returns [TimeResponseResult.Err] if `relativeDegree <= 0`).
   */
  fun impulseResponse(tEndS: Double, stepCount: Int = 400): TimeResponseResult {
    if (relativeDegree <= 0) {
      return TimeResponseResult.Err(
        LaplaceSolverStatus.UNSUPPORTED,
        "Biproper or improper impulse response contains a Dirac delta term d·δ(t)",
      )
    }
    return simulateStateSpace(tEndS, stepCount, isStep = false)
  }

  private fun simulateStateSpace(tEndS: Double, stepCount: Int, isStep: Boolean): TimeResponseResult {
    if (!tEndS.isFinite() || tEndS <= 0.0 || stepCount < 2) {
      return TimeResponseResult.Err(
        LaplaceSolverStatus.FAILED,
        "tEndS must be finite > 0 and stepCount >= 2",
      )
    }
    if (properness == Properness.IMPROPER) {
      return TimeResponseResult.Err(
        LaplaceSolverStatus.UNSUPPORTED,
        "Improper transfer function (deg N=${numerator.degree} > deg D=${denominator.degree}) has no causal state-space form",
      )
    }
    val n = denominator.degree
    if (n == 0) {
      val gain = numerator.constantTerm / denominator.constantTerm
      val ts = DoubleArray(stepCount + 1) { i -> tEndS * i.toDouble() / stepCount.toDouble() }
      val ys = DoubleArray(stepCount + 1) { gain }
      return TimeResponseResult.Ok(TimeResponseData(ts, ys, gain, gain, 0.0))
    }

    // Check RK4 stability step bound h * max|pole| <= 2.5
    val polesRes = denominator.roots()
    val maxPoleAbs = polesRes.roots.maxOfOrNull { it.abs() } ?: 1.0
    val dt = tEndS / stepCount.toDouble()
    val rkStability = dt * maxPoleAbs
    val warning = if (rkStability > 2.2) {
      "Large RK4 step factor dt*max|pole|=%.2f; increase stepCount for accuracy".format(rkStability)
    } else null

    val aCoeffs = denominator.copyCoefficients() // monic: a[0] = 1
    // Pad numerator to length n + 1 (descending)
    val bFull = DoubleArray(n + 1)
    val numCoeffs = numerator.copyCoefficients()
    val offset = (n + 1) - numCoeffs.size
    for (i in numCoeffs.indices) bFull[offset + i] = numCoeffs[i]
    val dFeed = bFull[0]
    val cVec = DoubleArray(n) { i -> bFull[n - i] - dFeed * aCoeffs[n - i] }

    // Controllable canonical: x'_i = x_{i+1}, x'_{n-1} = -Σ a_{n-i} x_i + u
    // For impulse response, equivalent homogeneous IC is x(0+) = e_{n-1} = [0, ..., 0, 1]
    val x0 = DoubleArray(n)
    if (!isStep) x0[n - 1] = 1.0
    val uVal = if (isStep) 1.0 else 0.0

    val ode = OdeSystem { _, x, dx ->
      for (i in 0 until n - 1) dx[i] = x[i + 1]
      var last = uVal
      for (i in 0 until n) last -= aCoeffs[n - i] * x[i]
      dx[n - 1] = last
    }

    val sol = ExplicitRungeKutta.solve(
      system = ode,
      t0 = 0.0,
      y0 = x0,
      tEnd = tEndS,
      method = ExplicitRkMethod.RK4,
      config = OdeStepConfig(stepCount = stepCount, recordTrajectory = true),
    )
    return when (sol) {
      is AnalysisResult.Err -> TimeResponseResult.Err(
        LaplaceSolverStatus.FAILED,
        "RK4 integration failed: ${sol.failure}",
      )
      is AnalysisResult.Ok -> {
        val traj = sol.value.trajectory!!
        val len = traj.sampleCount
        val outputs = DoubleArray(len)
        val stateBuf = DoubleArray(n)
        var peakVal = Double.NEGATIVE_INFINITY
        var peakT = 0.0
        for (k in 0 until len) {
          traj.copyStateInto(k, stateBuf)
          var y = if (isStep) dFeed else 0.0
          for (i in 0 until n) y += cVec[i] * stateBuf[i]
          outputs[k] = y
          if (y > peakVal) {
            peakVal = y
            peakT = traj.timeAt(k)
          }
        }
        val finalEst = if (isStep) {
          when (val g = dcGain()) {
            is DcGainResult.Finite -> g.gain
            is DcGainResult.PoleAtOrigin -> null
          }
        } else 0.0
        TimeResponseResult.Ok(TimeResponseData(traj.copyTimes(), outputs, finalEst, peakVal, peakT, warning))
      }
    }
  }

  override fun toString(): String = "($numerator) / ($denominator)"

  companion object {
    val UNITY: TransferFunction = TransferFunction(RealPolynomial.ONE, RealPolynomial.ONE)

    /** Creates a canonically monic-denominator transfer function `N(s) / D(s)`. */
    fun of(numerator: RealPolynomial, denominator: RealPolynomial): TransferFunction {
      require(!denominator.isZero) { "TransferFunction denominator cannot be zero" }
      val lc = denominator.leadingCoefficient
      return if (lc == 1.0) {
        TransferFunction(numerator, denominator)
      } else {
        TransferFunction(numerator.scale(1.0 / lc), denominator.monic())
      }
    }

    /** Creates `H(s)` from descending-order numerator and denominator arrays. */
    fun of(numerator: DoubleArray, denominator: DoubleArray): TransferFunction =
      of(RealPolynomial.fromDescendingArray(numerator), RealPolynomial.fromDescendingArray(denominator))

    /** First-order low-pass / lag system `K / (τ s + 1)`. */
    fun firstOrder(gain: Double, tauS: Double): TransferFunction {
      require(gain.isFinite() && tauS.isFinite() && tauS > 0.0) {
        "firstOrder requires finite gain and tauS > 0"
      }
      return of(doubleArrayOf(gain), doubleArrayOf(tauS, 1.0))
    }

    /** Canonical second-order system `K ω_n² / (s² + 2 ζ ω_n s + ω_n²)`. */
    fun secondOrder(gain: Double, omegaNRadPerS: Double, dampingRatio: Double): TransferFunction {
      require(gain.isFinite() && omegaNRadPerS.isFinite() && omegaNRadPerS > 0.0 && dampingRatio.isFinite()) {
        "secondOrder requires finite gain, omegaN > 0, and finite dampingRatio"
      }
      val wn2 = omegaNRadPerS * omegaNRadPerS
      return of(doubleArrayOf(gain * wn2), doubleArrayOf(1.0, 2.0 * dampingRatio * omegaNRadPerS, wn2))
    }
  }
}

/** Closed-form analytical reference formulas for standard 1st- and 2nd-order step/impulse responses. */
object AnalyticalLaplaceResponses {
  /** Exact step response `y(t) = K (1 - e^{-t/τ})` of `K / (τ s + 1)`. */
  fun firstOrderStep(tS: Double, gain: Double, tauS: Double): Double =
    gain * (1.0 - exp(-tS / tauS))

  /** Exact impulse response `h(t) = (K / τ) e^{-t/τ}` of `K / (τ s + 1)`. */
  fun firstOrderImpulse(tS: Double, gain: Double, tauS: Double): Double =
    (gain / tauS) * exp(-tS / tauS)

  /**
   * Exact unit step response of `K ω_n² / (s² + 2 ζ ω_n s + ω_n²)` for `t >= 0` across
   * undamped (`ζ = 0`), underdamped (`0 < ζ < 1`), critically damped (`ζ = 1`), and overdamped
   * (`ζ > 1`) regimes.
   */
  fun secondOrderStep(tS: Double, gain: Double, omegaN: Double, zeta: Double): Double {
    require(tS >= 0.0 && omegaN > 0.0 && zeta >= 0.0)
    return when {
      zeta == 0.0 -> gain * (1.0 - cos(omegaN * tS))
      zeta < 1.0 -> {
        val wd = omegaN * sqrt(1.0 - zeta * zeta)
        val env = exp(-zeta * omegaN * tS)
        gain * (1.0 - env * (cos(wd * tS) + (zeta / sqrt(1.0 - zeta * zeta)) * sin(wd * tS)))
      }
      abs(zeta - 1.0) <= 1e-12 -> {
        val wnT = omegaN * tS
        gain * (1.0 - (1.0 + wnT) * exp(-wnT))
      }
      else -> {
        val beta = sqrt(zeta * zeta - 1.0)
        val r1 = omegaN * (zeta - beta)
        val r2 = omegaN * (zeta + beta)
        gain * (1.0 - (r2 * exp(-r1 * tS) - r1 * exp(-r2 * tS)) / (r2 - r1))
      }
    }
  }
}

/** Convenience namespace grouping Laplace/transfer operations. */
object LaplaceTransferEngine {
  fun polynomial(vararg coeffsDescending: Double): RealPolynomial =
    RealPolynomial.fromDescending(*coeffsDescending)

  fun transferFunction(numDescending: DoubleArray, denDescending: DoubleArray): TransferFunction =
    TransferFunction.of(numDescending, denDescending)

  /** Formats a Bode magnitude ratio cleanly (guards `|H| == 0`). */
  fun magnitudeDb(response: Complex): Double {
    val mag = response.abs()
    return if (mag > 0.0) UnitsConverter.decibelsFromAmplitudeRatio(mag) else Double.NEGATIVE_INFINITY
  }

  /** Helper wrapping phase in radians to `(-π, π]` via `hypot`-safe `Complex.arg()`. */
  fun phaseRad(response: Complex): Double = response.arg()
}
