package com.example.physics.math

import kotlin.math.abs

/** Explicit out-of-domain query policy for 1D and 2D interpolators. */
enum class ExtrapolationPolicy {
  /** Reject any query strictly outside the data domain with [InterpolationFailure.OutOfDomain]. */
  REJECT,

  /** Clamp out-of-domain coordinates to the nearest domain boundary value (zero slope beyond boundary). */
  CLAMP,

  /** Extrapolate linearly using the boundary interval/tangent slope (bilinear boundary plane in 2D). */
  LINEAR,
}

/** Boundary condition type for [CubicSplineInterpolator1D]. */
enum class CubicSplineBoundary {
  /** Natural spline: zero second derivative `S''(x_0) = S''(x_{n-1}) = 0`. */
  NATURAL,

  /** Clamped spline: prescribed first derivatives `S'(x_0)` and `S'(x_{n-1})`. */
  CLAMPED,
}

/** Typed failure taxonomy for interpolation and resampling operations. */
sealed interface InterpolationFailure {
  data class InvalidInput(val detail: String) : InterpolationFailure
  data class DimensionMismatch(val detail: String) : InterpolationFailure
  data class NonFiniteInput(val detail: String) : InterpolationFailure
  data class NonFiniteOutput(val detail: String) : InterpolationFailure
  data class NonMonotonicCoordinates(val axis: String, val index: Int, val prev: Double, val current: Double) :
    InterpolationFailure
  data class OutOfDomain(val axis: String, val query: Double, val min: Double, val max: Double) :
    InterpolationFailure
  data class SingularSystem(val detail: String) : InterpolationFailure
}

/** Result wrapper returned by all checked interpolation constructors and evaluators. */
sealed interface InterpolationResult<out T> {
  data class Ok<T>(val value: T) : InterpolationResult<T>
  data class Err(val failure: InterpolationFailure) : InterpolationResult<Nothing>
}

/** Partial derivatives returned by [BilinearInterpolator2D.gradient]. */
data class BilinearGradient(
  val dfdx: Double,
  val dfdy: Double,
)

/** Common contract for immutable 1D real-valued interpolators. */
interface ScalarInterpolator1D {
  val domainMin: Double
  val domainMax: Double
  val pointCount: Int

  fun evaluate(x: Double, extrapolation: ExtrapolationPolicy = ExtrapolationPolicy.REJECT): InterpolationResult<Double>
  fun derivative(x: Double, extrapolation: ExtrapolationPolicy = ExtrapolationPolicy.REJECT): InterpolationResult<Double>
  fun secondDerivative(
    x: Double,
    extrapolation: ExtrapolationPolicy = ExtrapolationPolicy.REJECT,
  ): InterpolationResult<Double>
}

private fun validateOrderedAxis(coords: DoubleArray, axisName: String, minCount: Int): InterpolationFailure? {
  if (coords.size < minCount) {
    return InterpolationFailure.InvalidInput("$axisName requires at least $minCount points, got ${coords.size}")
  }
  for (i in coords.indices) {
    val v = coords[i]
    if (!v.isFinite()) {
      return InterpolationFailure.NonFiniteInput("$axisName[$i] is not finite: $v")
    }
    if (i > 0 && v <= coords[i - 1]) {
      return InterpolationFailure.NonMonotonicCoordinates(axisName, i, coords[i - 1], v)
    }
  }
  return null
}

private fun validateFiniteValues(values: DoubleArray, name: String): InterpolationFailure? {
  for (i in values.indices) {
    if (!values[i].isFinite()) {
      return InterpolationFailure.NonFiniteInput("$name[$i] is not finite: ${values[i]}")
    }
  }
  return null
}

private fun findIntervalIndex(x: DoubleArray, query: Double): Int {
  val n = x.size
  if (query <= x[0]) return 0
  if (query >= x[n - 1]) return n - 2
  var lo = 0
  var hi = n - 1
  while (hi - lo > 1) {
    val mid = (lo + hi) ushr 1
    if (x[mid] <= query) lo = mid else hi = mid
  }
  return lo
}

private fun cleanFinite(value: Double, label: String): InterpolationResult<Double> =
  if (value.isFinite()) InterpolationResult.Ok(MathTolerances.canonicalizeZero(value))
  else InterpolationResult.Err(InterpolationFailure.NonFiniteOutput("$label produced non-finite value: $value"))

/**
 * Immutable 1D piecewise-linear interpolator over strictly increasing nodes.
 *
 * Construction: `O(n)`. Query: `O(log n)` binary search, zero allocations.
 */
class PiecewiseLinearInterpolator1D private constructor(
  private val xData: DoubleArray,
  private val yData: DoubleArray,
  private val slopes: DoubleArray,
) : ScalarInterpolator1D {

  override val domainMin: Double get() = xData[0]
  override val domainMax: Double get() = xData[xData.size - 1]
  override val pointCount: Int get() = xData.size

  fun copyX(): DoubleArray = xData.copyOf()
  fun copyY(): DoubleArray = yData.copyOf()

  override fun evaluate(
    x: Double,
    extrapolation: ExtrapolationPolicy,
  ): InterpolationResult<Double> {
    if (!x.isFinite()) return InterpolationResult.Err(InterpolationFailure.NonFiniteInput("query x is not finite: $x"))
    val n = xData.size
    if (x < xData[0]) {
      return when (extrapolation) {
        ExtrapolationPolicy.REJECT -> InterpolationResult.Err(
          InterpolationFailure.OutOfDomain("x", x, domainMin, domainMax),
        )
        ExtrapolationPolicy.CLAMP -> InterpolationResult.Ok(yData[0])
        ExtrapolationPolicy.LINEAR -> cleanFinite(yData[0] + slopes[0] * (x - xData[0]), "linear extrapolation")
      }
    }
    if (x > xData[n - 1]) {
      return when (extrapolation) {
        ExtrapolationPolicy.REJECT -> InterpolationResult.Err(
          InterpolationFailure.OutOfDomain("x", x, domainMin, domainMax),
        )
        ExtrapolationPolicy.CLAMP -> InterpolationResult.Ok(yData[n - 1])
        ExtrapolationPolicy.LINEAR ->
          cleanFinite(yData[n - 1] + slopes[n - 2] * (x - xData[n - 1]), "linear extrapolation")
      }
    }
    val i = findIntervalIndex(xData, x)
    return cleanFinite(yData[i] + slopes[i] * (x - xData[i]), "linear evaluation")
  }

  override fun derivative(
    x: Double,
    extrapolation: ExtrapolationPolicy,
  ): InterpolationResult<Double> {
    if (!x.isFinite()) return InterpolationResult.Err(InterpolationFailure.NonFiniteInput("query x is not finite: $x"))
    val n = xData.size
    if (x < xData[0]) {
      return when (extrapolation) {
        ExtrapolationPolicy.REJECT -> InterpolationResult.Err(
          InterpolationFailure.OutOfDomain("x", x, domainMin, domainMax),
        )
        ExtrapolationPolicy.CLAMP -> InterpolationResult.Ok(0.0)
        ExtrapolationPolicy.LINEAR -> InterpolationResult.Ok(slopes[0])
      }
    }
    if (x > xData[n - 1]) {
      return when (extrapolation) {
        ExtrapolationPolicy.REJECT -> InterpolationResult.Err(
          InterpolationFailure.OutOfDomain("x", x, domainMin, domainMax),
        )
        ExtrapolationPolicy.CLAMP -> InterpolationResult.Ok(0.0)
        ExtrapolationPolicy.LINEAR -> InterpolationResult.Ok(slopes[n - 2])
      }
    }
    return InterpolationResult.Ok(slopes[findIntervalIndex(xData, x)])
  }

  override fun secondDerivative(
    x: Double,
    extrapolation: ExtrapolationPolicy,
  ): InterpolationResult<Double> {
    if (!x.isFinite()) return InterpolationResult.Err(InterpolationFailure.NonFiniteInput("query x is not finite: $x"))
    if ((x < domainMin || x > domainMax) && extrapolation == ExtrapolationPolicy.REJECT) {
      return InterpolationResult.Err(InterpolationFailure.OutOfDomain("x", x, domainMin, domainMax))
    }
    return InterpolationResult.Ok(0.0)
  }

  companion object {
    fun create(x: DoubleArray, y: DoubleArray): InterpolationResult<PiecewiseLinearInterpolator1D> {
      validateOrderedAxis(x, "x", minCount = 2)?.let { return InterpolationResult.Err(it) }
      if (y.size != x.size) {
        return InterpolationResult.Err(
          InterpolationFailure.DimensionMismatch("y length (${y.size}) must match x length (${x.size})"),
        )
      }
      validateFiniteValues(y, "y")?.let { return InterpolationResult.Err(it) }
      val xc = DoubleArray(x.size) { MathTolerances.canonicalizeZero(x[it]) }
      val yc = DoubleArray(y.size) { MathTolerances.canonicalizeZero(y[it]) }
      val slopes = DoubleArray(x.size - 1)
      for (i in 0 until x.size - 1) {
        val dx = xc[i + 1] - xc[i]
        if (dx <= 0.0 || !dx.isFinite()) {
          return InterpolationResult.Err(InterpolationFailure.InvalidInput("Degenerate interval at index $i: dx=$dx"))
        }
        val m = (yc[i + 1] - yc[i]) / dx
        if (!m.isFinite()) {
          return InterpolationResult.Err(InterpolationFailure.NonFiniteOutput("Slope overflow at interval $i"))
        }
        slopes[i] = MathTolerances.canonicalizeZero(m)
      }
      return InterpolationResult.Ok(PiecewiseLinearInterpolator1D(xc, yc, slopes))
    }
  }
}

/**
 * Immutable 1D `C²` cubic spline interpolator supporting [CubicSplineBoundary.NATURAL] and
 * [CubicSplineBoundary.CLAMPED] endpoint conditions.
 *
 * Solves the strictly diagonally dominant tridiagonal system for nodal second derivatives `M_i`
 * using existing [TridiagonalMatrix.solveThomas] (`O(n)` time and memory).
 * Query complexity: `O(log n)` binary search, zero allocations.
 */
class CubicSplineInterpolator1D private constructor(
  private val xData: DoubleArray,
  private val yData: DoubleArray,
  private val aCoeff: DoubleArray,
  private val bCoeff: DoubleArray,
  private val cCoeff: DoubleArray,
  private val dCoeff: DoubleArray,
  val boundaryType: CubicSplineBoundary,
  private val leftEndpointSlope: Double,
  private val rightEndpointSlope: Double,
) : ScalarInterpolator1D {

  override val domainMin: Double get() = xData[0]
  override val domainMax: Double get() = xData[xData.size - 1]
  override val pointCount: Int get() = xData.size

  fun copyX(): DoubleArray = xData.copyOf()
  fun copyY(): DoubleArray = yData.copyOf()

  override fun evaluate(
    x: Double,
    extrapolation: ExtrapolationPolicy,
  ): InterpolationResult<Double> {
    if (!x.isFinite()) return InterpolationResult.Err(InterpolationFailure.NonFiniteInput("query x is not finite: $x"))
    val n = xData.size
    if (x < domainMin) {
      return when (extrapolation) {
        ExtrapolationPolicy.REJECT -> InterpolationResult.Err(
          InterpolationFailure.OutOfDomain("x", x, domainMin, domainMax),
        )
        ExtrapolationPolicy.CLAMP -> InterpolationResult.Ok(yData[0])
        ExtrapolationPolicy.LINEAR ->
          cleanFinite(yData[0] + leftEndpointSlope * (x - domainMin), "cubic spline linear extrapolation")
      }
    }
    if (x > domainMax) {
      return when (extrapolation) {
        ExtrapolationPolicy.REJECT -> InterpolationResult.Err(
          InterpolationFailure.OutOfDomain("x", x, domainMin, domainMax),
        )
        ExtrapolationPolicy.CLAMP -> InterpolationResult.Ok(yData[n - 1])
        ExtrapolationPolicy.LINEAR ->
          cleanFinite(yData[n - 1] + rightEndpointSlope * (x - domainMax), "cubic spline linear extrapolation")
      }
    }
    val i = findIntervalIndex(xData, x)
    val dx = x - xData[i]
    val value = ((dCoeff[i] * dx + cCoeff[i]) * dx + bCoeff[i]) * dx + aCoeff[i]
    return cleanFinite(value, "cubic spline evaluation")
  }

  override fun derivative(
    x: Double,
    extrapolation: ExtrapolationPolicy,
  ): InterpolationResult<Double> {
    if (!x.isFinite()) return InterpolationResult.Err(InterpolationFailure.NonFiniteInput("query x is not finite: $x"))
    if (x < domainMin) {
      return when (extrapolation) {
        ExtrapolationPolicy.REJECT -> InterpolationResult.Err(
          InterpolationFailure.OutOfDomain("x", x, domainMin, domainMax),
        )
        ExtrapolationPolicy.CLAMP -> InterpolationResult.Ok(0.0)
        ExtrapolationPolicy.LINEAR -> InterpolationResult.Ok(leftEndpointSlope)
      }
    }
    if (x > domainMax) {
      return when (extrapolation) {
        ExtrapolationPolicy.REJECT -> InterpolationResult.Err(
          InterpolationFailure.OutOfDomain("x", x, domainMin, domainMax),
        )
        ExtrapolationPolicy.CLAMP -> InterpolationResult.Ok(0.0)
        ExtrapolationPolicy.LINEAR -> InterpolationResult.Ok(rightEndpointSlope)
      }
    }
    val i = findIntervalIndex(xData, x)
    val dx = x - xData[i]
    val slope = (3.0 * dCoeff[i] * dx + 2.0 * cCoeff[i]) * dx + bCoeff[i]
    return cleanFinite(slope, "cubic spline derivative")
  }

  override fun secondDerivative(
    x: Double,
    extrapolation: ExtrapolationPolicy,
  ): InterpolationResult<Double> {
    if (!x.isFinite()) return InterpolationResult.Err(InterpolationFailure.NonFiniteInput("query x is not finite: $x"))
    if ((x < domainMin || x > domainMax) && extrapolation == ExtrapolationPolicy.REJECT) {
      return InterpolationResult.Err(InterpolationFailure.OutOfDomain("x", x, domainMin, domainMax))
    }
    if (x < domainMin || x > domainMax) return InterpolationResult.Ok(0.0)
    val i = findIntervalIndex(xData, x)
    val dx = x - xData[i]
    val curvature = 6.0 * dCoeff[i] * dx + 2.0 * cCoeff[i]
    return cleanFinite(curvature, "cubic spline second derivative")
  }

  companion object {
    /** Builds a natural (`S''(x_0) = S''(x_{n-1}) = 0`) cubic spline (`n >= 2`). */
    fun natural(x: DoubleArray, y: DoubleArray): InterpolationResult<CubicSplineInterpolator1D> =
      build(x, y, CubicSplineBoundary.NATURAL, leftSlope = 0.0, rightSlope = 0.0)

    /** Builds a clamped cubic spline with prescribed endpoint derivatives (`n >= 2`). */
    fun clamped(
      x: DoubleArray,
      y: DoubleArray,
      leftSlope: Double,
      rightSlope: Double,
    ): InterpolationResult<CubicSplineInterpolator1D> {
      if (!leftSlope.isFinite() || !rightSlope.isFinite()) {
        return InterpolationResult.Err(
          InterpolationFailure.NonFiniteInput("Clamped endpoint slopes must be finite"),
        )
      }
      return build(x, y, CubicSplineBoundary.CLAMPED, leftSlope, rightSlope)
    }

    private fun build(
      x: DoubleArray,
      y: DoubleArray,
      boundary: CubicSplineBoundary,
      leftSlope: Double,
      rightSlope: Double,
    ): InterpolationResult<CubicSplineInterpolator1D> {
      validateOrderedAxis(x, "x", minCount = 2)?.let { return InterpolationResult.Err(it) }
      if (y.size != x.size) {
        return InterpolationResult.Err(
          InterpolationFailure.DimensionMismatch("y length (${y.size}) must match x length (${x.size})"),
        )
      }
      validateFiniteValues(y, "y")?.let { return InterpolationResult.Err(it) }

      val n = x.size
      val xc = DoubleArray(n) { MathTolerances.canonicalizeZero(x[it]) }
      val yc = DoubleArray(n) { MathTolerances.canonicalizeZero(y[it]) }
      val h = DoubleArray(n - 1)
      val delta = DoubleArray(n - 1)
      for (i in 0 until n - 1) {
        val hi = xc[i + 1] - xc[i]
        if (hi <= 0.0 || !hi.isFinite()) {
          return InterpolationResult.Err(InterpolationFailure.InvalidInput("Degenerate interval at index $i: h=$hi"))
        }
        val di = (yc[i + 1] - yc[i]) / hi
        if (!di.isFinite()) {
          return InterpolationResult.Err(InterpolationFailure.NonFiniteOutput("Secant slope overflow at index $i"))
        }
        h[i] = hi
        delta[i] = di
      }

      // Solve for nodal second derivatives M_i (0..n-1)
      val m: DoubleArray = if (boundary == CubicSplineBoundary.NATURAL && n == 2) {
        DoubleArray(2)
      } else {
        val lower = DoubleArray(n - 1)
        val main = DoubleArray(n)
        val upper = DoubleArray(n - 1)
        val rhs = DoubleArray(n)

        when (boundary) {
          CubicSplineBoundary.NATURAL -> {
            main[0] = 1.0
            upper[0] = 0.0
            rhs[0] = 0.0
            lower[n - 2] = 0.0
            main[n - 1] = 1.0
            rhs[n - 1] = 0.0
          }
          CubicSplineBoundary.CLAMPED -> {
            main[0] = 2.0 * h[0]
            upper[0] = h[0]
            rhs[0] = 6.0 * (delta[0] - leftSlope)
            lower[n - 2] = h[n - 2]
            main[n - 1] = 2.0 * h[n - 2]
            rhs[n - 1] = 6.0 * (rightSlope - delta[n - 2])
          }
        }
        for (i in 1 until n - 1) {
          lower[i - 1] = h[i - 1]
          main[i] = 2.0 * (h[i - 1] + h[i])
          upper[i] = h[i]
          rhs[i] = 6.0 * (delta[i] - delta[i - 1])
        }
        if (lower.any { !it.isFinite() } || main.any { !it.isFinite() } ||
          upper.any { !it.isFinite() } || rhs.any { !it.isFinite() }
        ) {
          return InterpolationResult.Err(InterpolationFailure.NonFiniteOutput("Spline linear system overflowed"))
        }
        val tri = when (val tRes = TridiagonalMatrix.create(lower, main, upper)) {
          is LinearAlgebraResult.Ok -> tRes.value
          is LinearAlgebraResult.Err ->
            return InterpolationResult.Err(InterpolationFailure.SingularSystem("Invalid tridiagonal matrix: ${tRes.failure}"))
        }
        when (val sRes = tri.solveThomas(rhs)) {
          is LinearAlgebraResult.Ok -> sRes.value
          is LinearAlgebraResult.Err ->
            return InterpolationResult.Err(InterpolationFailure.SingularSystem("Spline tridiagonal solve failed: ${sRes.failure}"))
        }
      }

      val a = DoubleArray(n - 1)
      val b = DoubleArray(n - 1)
      val c = DoubleArray(n - 1)
      val d = DoubleArray(n - 1)
      for (i in 0 until n - 1) {
        a[i] = yc[i]
        b[i] = MathTolerances.canonicalizeZero(delta[i] - h[i] * (2.0 * m[i] + m[i + 1]) / 6.0)
        c[i] = MathTolerances.canonicalizeZero(0.5 * m[i])
        d[i] = MathTolerances.canonicalizeZero((m[i + 1] - m[i]) / (6.0 * h[i]))
        if (!b[i].isFinite() || !c[i].isFinite() || !d[i].isFinite()) {
          return InterpolationResult.Err(InterpolationFailure.NonFiniteOutput("Spline coefficients overflowed at interval $i"))
        }
      }

      val endSlopeLeft = if (boundary == CubicSplineBoundary.CLAMPED) leftSlope else b[0]
      val lastDx = h[n - 2]
      val endSlopeRight = if (boundary == CubicSplineBoundary.CLAMPED) {
        rightSlope
      } else {
        MathTolerances.canonicalizeZero((3.0 * d[n - 2] * lastDx + 2.0 * c[n - 2]) * lastDx + b[n - 2])
      }
      return InterpolationResult.Ok(
        CubicSplineInterpolator1D(xc, yc, a, b, c, d, boundary, endSlopeLeft, endSlopeRight),
      )
    }
  }
}

/**
 * Immutable 1D shape-preserving monotone piecewise cubic Hermite interpolator (PCHIP /
 * Fritsch–Carlson–Butland formulation).
 *
 * Guarantees local monotonicity preservation and avoids overshoot on monotone datasets (`n >= 2`).
 * Construction: `O(n)`. Query: `O(log n)` binary search, zero allocations.
 */
class MonotoneCubicHermiteInterpolator1D private constructor(
  private val xData: DoubleArray,
  private val yData: DoubleArray,
  private val slopes: DoubleArray,
  private val intervalWidths: DoubleArray,
) : ScalarInterpolator1D {

  override val domainMin: Double get() = xData[0]
  override val domainMax: Double get() = xData[xData.size - 1]
  override val pointCount: Int get() = xData.size

  fun copyX(): DoubleArray = xData.copyOf()
  fun copyY(): DoubleArray = yData.copyOf()
  fun copyNodalSlopes(): DoubleArray = slopes.copyOf()

  override fun evaluate(
    x: Double,
    extrapolation: ExtrapolationPolicy,
  ): InterpolationResult<Double> {
    if (!x.isFinite()) return InterpolationResult.Err(InterpolationFailure.NonFiniteInput("query x is not finite: $x"))
    val n = xData.size
    if (x < domainMin) {
      return when (extrapolation) {
        ExtrapolationPolicy.REJECT -> InterpolationResult.Err(
          InterpolationFailure.OutOfDomain("x", x, domainMin, domainMax),
        )
        ExtrapolationPolicy.CLAMP -> InterpolationResult.Ok(yData[0])
        ExtrapolationPolicy.LINEAR ->
          cleanFinite(yData[0] + slopes[0] * (x - domainMin), "PCHIP linear extrapolation")
      }
    }
    if (x > domainMax) {
      return when (extrapolation) {
        ExtrapolationPolicy.REJECT -> InterpolationResult.Err(
          InterpolationFailure.OutOfDomain("x", x, domainMin, domainMax),
        )
        ExtrapolationPolicy.CLAMP -> InterpolationResult.Ok(yData[n - 1])
        ExtrapolationPolicy.LINEAR ->
          cleanFinite(yData[n - 1] + slopes[n - 1] * (x - domainMax), "PCHIP linear extrapolation")
      }
    }
    val i = findIntervalIndex(xData, x)
    val h = intervalWidths[i]
    val t = (x - xData[i]) / h
    val t2 = t * t
    val t3 = t2 * t
    val h00 = 2.0 * t3 - 3.0 * t2 + 1.0
    val h10 = t3 - 2.0 * t2 + t
    val h01 = -2.0 * t3 + 3.0 * t2
    val h11 = t3 - t2
    val value = h00 * yData[i] + h10 * h * slopes[i] + h01 * yData[i + 1] + h11 * h * slopes[i + 1]
    return cleanFinite(value, "PCHIP evaluation")
  }

  override fun derivative(
    x: Double,
    extrapolation: ExtrapolationPolicy,
  ): InterpolationResult<Double> {
    if (!x.isFinite()) return InterpolationResult.Err(InterpolationFailure.NonFiniteInput("query x is not finite: $x"))
    val n = xData.size
    if (x < domainMin) {
      return when (extrapolation) {
        ExtrapolationPolicy.REJECT -> InterpolationResult.Err(
          InterpolationFailure.OutOfDomain("x", x, domainMin, domainMax),
        )
        ExtrapolationPolicy.CLAMP -> InterpolationResult.Ok(0.0)
        ExtrapolationPolicy.LINEAR -> InterpolationResult.Ok(slopes[0])
      }
    }
    if (x > domainMax) {
      return when (extrapolation) {
        ExtrapolationPolicy.REJECT -> InterpolationResult.Err(
          InterpolationFailure.OutOfDomain("x", x, domainMin, domainMax),
        )
        ExtrapolationPolicy.CLAMP -> InterpolationResult.Ok(0.0)
        ExtrapolationPolicy.LINEAR -> InterpolationResult.Ok(slopes[n - 1])
      }
    }
    val i = findIntervalIndex(xData, x)
    val h = intervalWidths[i]
    val t = (x - xData[i]) / h
    val t2 = t * t
    val dh00 = 6.0 * t2 - 6.0 * t
    val dh10 = 3.0 * t2 - 4.0 * t + 1.0
    val dh01 = -6.0 * t2 + 6.0 * t
    val dh11 = 3.0 * t2 - 2.0 * t
    val slope = (dh00 * yData[i] + dh01 * yData[i + 1]) / h + dh10 * slopes[i] + dh11 * slopes[i + 1]
    return cleanFinite(slope, "PCHIP derivative")
  }

  override fun secondDerivative(
    x: Double,
    extrapolation: ExtrapolationPolicy,
  ): InterpolationResult<Double> {
    if (!x.isFinite()) return InterpolationResult.Err(InterpolationFailure.NonFiniteInput("query x is not finite: $x"))
    if ((x < domainMin || x > domainMax) && extrapolation == ExtrapolationPolicy.REJECT) {
      return InterpolationResult.Err(InterpolationFailure.OutOfDomain("x", x, domainMin, domainMax))
    }
    if (x < domainMin || x > domainMax) return InterpolationResult.Ok(0.0)
    val i = findIntervalIndex(xData, x)
    val h = intervalWidths[i]
    val t = (x - xData[i]) / h
    val d2h00 = 12.0 * t - 6.0
    val d2h10 = 6.0 * t - 4.0
    val d2h01 = -12.0 * t + 6.0
    val d2h11 = 6.0 * t - 2.0
    val d2 = ((d2h00 * yData[i] + d2h01 * yData[i + 1]) / h + d2h10 * slopes[i] + d2h11 * slopes[i + 1]) / h
    return cleanFinite(d2, "PCHIP second derivative")
  }

  companion object {
    fun create(x: DoubleArray, y: DoubleArray): InterpolationResult<MonotoneCubicHermiteInterpolator1D> {
      validateOrderedAxis(x, "x", minCount = 2)?.let { return InterpolationResult.Err(it) }
      if (y.size != x.size) {
        return InterpolationResult.Err(
          InterpolationFailure.DimensionMismatch("y length (${y.size}) must match x length (${x.size})"),
        )
      }
      validateFiniteValues(y, "y")?.let { return InterpolationResult.Err(it) }

      val n = x.size
      val xc = DoubleArray(n) { MathTolerances.canonicalizeZero(x[it]) }
      val yc = DoubleArray(n) { MathTolerances.canonicalizeZero(y[it]) }
      val h = DoubleArray(n - 1)
      val delta = DoubleArray(n - 1)
      for (i in 0 until n - 1) {
        val hi = xc[i + 1] - xc[i]
        if (hi <= 0.0 || !hi.isFinite()) {
          return InterpolationResult.Err(InterpolationFailure.InvalidInput("Degenerate interval at index $i: h=$hi"))
        }
        val di = (yc[i + 1] - yc[i]) / hi
        if (!di.isFinite()) {
          return InterpolationResult.Err(InterpolationFailure.NonFiniteOutput("Secant slope overflow at index $i"))
        }
        h[i] = hi
        delta[i] = di
      }

      val d = DoubleArray(n)
      if (n == 2) {
        d[0] = delta[0]
        d[1] = delta[0]
      } else {
        // Interior nodes: weighted harmonic mean (Fritsch–Butland) where adjacent secants share sign.
        for (k in 1 until n - 1) {
          val dkPrev = delta[k - 1]
          val dkNext = delta[k]
          if (dkPrev == 0.0 || dkNext == 0.0 || (dkPrev > 0.0) != (dkNext > 0.0)) {
            d[k] = 0.0
          } else {
            val w1 = 2.0 * h[k] + h[k - 1]
            val w2 = h[k] + 2.0 * h[k - 1]
            d[k] = (w1 + w2) / (w1 / dkPrev + w2 / dkNext)
          }
        }
        // Shape-preserving non-centered three-point endpoint derivatives (Fritsch–Carlson / SciPy PCHIP).
        d[0] = pchipEndpointSlope(h[0], h[1], delta[0], delta[1])
        d[n - 1] = pchipEndpointSlope(h[n - 2], h[n - 3], delta[n - 2], delta[n - 3])
      }
      for (i in 0 until n) {
        if (!d[i].isFinite()) {
          return InterpolationResult.Err(InterpolationFailure.NonFiniteOutput("PCHIP slope overflow at index $i"))
        }
        d[i] = MathTolerances.canonicalizeZero(d[i])
      }
      return InterpolationResult.Ok(MonotoneCubicHermiteInterpolator1D(xc, yc, d, h))
    }

    private fun pchipEndpointSlope(h1: Double, h2: Double, d1: Double, d2: Double): Double {
      var m = ((2.0 * h1 + h2) * d1 - h1 * d2) / (h1 + h2)
      if (d1 == 0.0) return 0.0
      if ((m > 0.0) != (d1 > 0.0)) {
        m = 0.0
      } else if ((d1 > 0.0) != (d2 > 0.0) && abs(m) > abs(3.0 * d1)) {
        m = 3.0 * d1
      }
      return m
    }
  }
}

/**
 * Immutable 2D bilinear interpolator on a rectangular grid `(x, y)` with row-major values
 * `z[iy * nx + ix]`.
 *
 * Construction: `O(nx * ny)`. Query: `O(log nx + log ny)`, zero allocations.
 */
class BilinearInterpolator2D private constructor(
  private val xData: DoubleArray,
  private val yData: DoubleArray,
  private val zData: DoubleArray,
) {
  val nx: Int get() = xData.size
  val ny: Int get() = yData.size
  val xMin: Double get() = xData[0]
  val xMax: Double get() = xData[nx - 1]
  val yMin: Double get() = yData[0]
  val yMax: Double get() = yData[ny - 1]

  fun copyX(): DoubleArray = xData.copyOf()
  fun copyY(): DoubleArray = yData.copyOf()
  fun copyZ(): DoubleArray = zData.copyOf()

  private fun zAt(ix: Int, iy: Int): Double = zData[iy * nx + ix]

  private fun resolveCoordinate(
    q: Double,
    axis: DoubleArray,
    axisName: String,
    extrapolation: ExtrapolationPolicy,
  ): InterpolationResult<Pair<Int, Double>> {
    if (!q.isFinite()) {
      return InterpolationResult.Err(InterpolationFailure.NonFiniteInput("query $axisName is not finite: $q"))
    }
    val min = axis[0]
    val max = axis[axis.size - 1]
    if ((q < min || q > max) && extrapolation == ExtrapolationPolicy.REJECT) {
      return InterpolationResult.Err(InterpolationFailure.OutOfDomain(axisName, q, min, max))
    }
    val eff = if (extrapolation == ExtrapolationPolicy.CLAMP) q.coerceIn(min, max) else q
    val i = findIntervalIndex(axis, eff)
    val t = (eff - axis[i]) / (axis[i + 1] - axis[i])
    return if (t.isFinite()) InterpolationResult.Ok(i to t)
    else InterpolationResult.Err(InterpolationFailure.NonFiniteOutput("Normalized $axisName coordinate overflowed"))
  }

  fun evaluate(
    x: Double,
    y: Double,
    extrapolation: ExtrapolationPolicy = ExtrapolationPolicy.REJECT,
  ): InterpolationResult<Double> {
    val (ix, tx) = when (val r = resolveCoordinate(x, xData, "x", extrapolation)) {
      is InterpolationResult.Ok -> r.value
      is InterpolationResult.Err -> return r
    }
    val (iy, ty) = when (val r = resolveCoordinate(y, yData, "y", extrapolation)) {
      is InterpolationResult.Ok -> r.value
      is InterpolationResult.Err -> return r
    }
    val z00 = zAt(ix, iy)
    val z10 = zAt(ix + 1, iy)
    val z01 = zAt(ix, iy + 1)
    val z11 = zAt(ix + 1, iy + 1)
    val zBottom = z00 + tx * (z10 - z00)
    val zTop = z01 + tx * (z11 - z01)
    return cleanFinite(zBottom + ty * (zTop - zBottom), "bilinear evaluation")
  }

  /**
   * Computes piecewise partial derivatives `(∂z/∂x, ∂z/∂y)` at `(x, y)`.
   * Under [ExtrapolationPolicy.CLAMP], the derivative along any clamped out-of-domain axis is `0.0`.
   */
  fun gradient(
    x: Double,
    y: Double,
    extrapolation: ExtrapolationPolicy = ExtrapolationPolicy.REJECT,
  ): InterpolationResult<BilinearGradient> {
    val (ix, tx) = when (val r = resolveCoordinate(x, xData, "x", extrapolation)) {
      is InterpolationResult.Ok -> r.value
      is InterpolationResult.Err -> return r
    }
    val (iy, ty) = when (val r = resolveCoordinate(y, yData, "y", extrapolation)) {
      is InterpolationResult.Ok -> r.value
      is InterpolationResult.Err -> return r
    }
    val dx = xData[ix + 1] - xData[ix]
    val dy = yData[iy + 1] - yData[iy]
    val z00 = zAt(ix, iy)
    val z10 = zAt(ix + 1, iy)
    val z01 = zAt(ix, iy + 1)
    val z11 = zAt(ix + 1, iy + 1)
    val xClamped = extrapolation == ExtrapolationPolicy.CLAMP && (x < xMin || x > xMax)
    val yClamped = extrapolation == ExtrapolationPolicy.CLAMP && (y < yMin || y > yMax)
    val dfdx = if (xClamped) 0.0 else ((z10 - z00) * (1.0 - ty) + (z11 - z01) * ty) / dx
    val dfdy = if (yClamped) 0.0 else ((z01 - z00) * (1.0 - tx) + (z11 - z10) * tx) / dy
    if (!dfdx.isFinite() || !dfdy.isFinite()) {
      return InterpolationResult.Err(InterpolationFailure.NonFiniteOutput("Bilinear gradient overflowed"))
    }
    return InterpolationResult.Ok(
      BilinearGradient(MathTolerances.canonicalizeZero(dfdx), MathTolerances.canonicalizeZero(dfdy)),
    )
  }

  companion object {
    fun create(
      x: DoubleArray,
      y: DoubleArray,
      zRowMajor: DoubleArray,
    ): InterpolationResult<BilinearInterpolator2D> {
      validateOrderedAxis(x, "x", minCount = 2)?.let { return InterpolationResult.Err(it) }
      validateOrderedAxis(y, "y", minCount = 2)?.let { return InterpolationResult.Err(it) }
      val expectedCount = x.size.toLong() * y.size.toLong()
      if (zRowMajor.size.toLong() != expectedCount) {
        return InterpolationResult.Err(
          InterpolationFailure.DimensionMismatch(
            "zRowMajor length (${zRowMajor.size}) must equal nx*ny ($expectedCount)",
          ),
        )
      }
      if (expectedCount > DenseMatrix.MAX_ELEMENTS.toLong()) {
        return InterpolationResult.Err(
          InterpolationFailure.InvalidInput("Grid size $expectedCount exceeds limit ${DenseMatrix.MAX_ELEMENTS}"),
        )
      }
      validateFiniteValues(zRowMajor, "zRowMajor")?.let { return InterpolationResult.Err(it) }
      val xc = DoubleArray(x.size) { MathTolerances.canonicalizeZero(x[it]) }
      val yc = DoubleArray(y.size) { MathTolerances.canonicalizeZero(y[it]) }
      val zc = DoubleArray(zRowMajor.size) { MathTolerances.canonicalizeZero(zRowMajor[it]) }
      return InterpolationResult.Ok(BilinearInterpolator2D(xc, yc, zc))
    }
  }
}
