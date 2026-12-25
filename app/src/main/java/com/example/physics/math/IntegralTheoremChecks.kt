package com.example.physics.math

import com.example.physics.Vec2
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max

/** Identifies whether interior derivatives came 100% from a caller override or 100% from finite differences. */
enum class DerivativeSource {
  ANALYTIC_OVERRIDE,
  NUMERICAL_FINITE_DIFFERENCE,
}

/**
 * Sign convention for recovering potential differences from a line integral of a field `F`:
 * - [FORCE_MINUS_GRAD]: `F = -∇U`, so `ΔU = U(b) - U(a) = -∫_a^b F · dr`.
 * - [FIELD_PLUS_GRAD]: `F = +∇φ`, so `Δφ = φ(b) - φ(a) = +∫_a^b F · dr`.
 */
enum class PotentialSignConvention {
  FORCE_MINUS_GRAD,
  FIELD_PLUS_GRAD,
}

/** Residual comparison between boundary and interior sides of a vector calculus theorem check. */
data class TheoremResidual(
  val boundaryIntegral: Double,
  val interiorIntegral: Double,
  val absoluteResidual: Double,
  val relativeResidual: Double,
  val withinTolerance: Boolean,
  val boundaryErrorEstimate: QuadratureErrorEstimate,
  val interiorErrorEstimate: QuadratureErrorEstimate,
  val boundaryFieldEvaluations: Int,
  val interiorOperatorEvaluations: Int,
  val interiorFieldEvaluations: Int,
  val derivativeSource: DerivativeSource,
)

/** Sample-based irrotationality diagnostics (never a proof of global conservativeness with holes). */
data class ConservativeDiagnostics(
  val maxCurlMagnitude: Double,
  val worstSampleIndex: Int,
  val isLocallyIrrotational: Boolean,
  val derivativeSource: DerivativeSource,
  val sampleCount: Int,
  val fieldEvaluationCount: Int,
  val operatorEvaluationCount: Int,
  val note: String,
)

/** Comparison of two oriented line integrals sharing matching endpoints. */
data class PathComparison(
  val pathAIntegral: Double,
  val pathBIntegral: Double,
  val absoluteDifference: Double,
  val relativeDifference: Double,
  val withinTolerance: Boolean,
  val pathAErrorEstimate: QuadratureErrorEstimate,
  val pathBErrorEstimate: QuadratureErrorEstimate,
  val pathAEvaluations: Int,
  val pathBEvaluations: Int,
)

/** Outcome of verifying Green's, Stokes', or Gauss's Divergence theorem. */
sealed interface TheoremCheckResult {
  data class Checked(val residual: TheoremResidual) : TheoremCheckResult
  data class Failed(val side: IntegrationSide, val failure: MathFailure) : TheoremCheckResult
}

/** Outcome of sample-based curl conservativeness diagnostics. */
sealed interface ConservativeCheckResult {
  data class Checked(val diagnostics: ConservativeDiagnostics) : ConservativeCheckResult
  data class Failed(val sampleIndex: Int, val failure: MathFailure) : ConservativeCheckResult
}

/** Outcome of comparing line integrals along two oriented paths. */
sealed interface PathIndependenceResult {
  data class Compared(val comparison: PathComparison) : PathIndependenceResult
  data class EndpointMismatch(val endpoint: String, val distance: Double, val tolerance: Double) : PathIndependenceResult
  data class Failed(val side: IntegrationSide, val failure: MathFailure) : PathIndependenceResult
}

/**
 * Pure-Kotlin integral theorem verification and conservative-field diagnostics built on
 * Stage 2B-1 coordinates, Stage 2B-2 differential operators, and Stage 2B-3 quadrature/integrals.
 *
 * Key contracts:
 * - Analytic derivative overrides (`analyticCurl`, `analyticDivergence`) are all-or-nothing:
 *   when supplied, 100% of interior evaluations use the override ([DerivativeSource.ANALYTIC_OVERRIDE])
 *   and non-finite values fail without falling back to finite differences.
 * - Theorem `withinTolerance` compares only the residual against caller tolerances:
 *   `absoluteResidual <= max(absTol, relTol * max(|boundary|, |interior|))`.
 *   Missing error estimates ([QuadratureErrorEstimate.Unavailable]) are never treated as `0.0`.
 * - Multi-piece aggregation propagates any failure, yields [QuadratureErrorEstimate.Unavailable]
 *   if any piece is unavailable, [QuadratureErrorEstimate.ExactZeroMeasure] only if all pieces are
 *   structurally zero-measure, and otherwise sums [QuadratureErrorEstimate.AdaptiveHeuristic] terms
 *   with Neumaier compensation.
 */
object IntegralTheoremChecks {

  private const val CONSERVATIVE_CAVEAT =
    "Local zero curl at sampled points is necessary but not sufficient for global conservativeness on multiply-connected domains (domains with holes or excluded singularities)."

  /** Samples `(∇ × F)_z` at [samplePoints] to check local irrotationality in 2D. */
  fun checkConservative2D(
    field: VectorField2D,
    samplePoints: List<Vec2>,
    curlTolerance: Double = 1e-6,
    analyticCurl: ScalarField2D? = null,
    stepX: Double? = null,
    stepY: Double? = null,
    scheme: DerivativeScheme = DerivativeScheme.CENTRAL_4,
  ): ConservativeCheckResult {
    if (samplePoints.isEmpty()) {
      return ConservativeCheckResult.Failed(-1, MathFailure.InvalidParameters("samplePoints must not be empty"))
    }
    if (!curlTolerance.isFinite() || curlTolerance < 0.0) {
      return ConservativeCheckResult.Failed(
        -1,
        MathFailure.InvalidParameters("curlTolerance must be finite and >= 0.0, got $curlTolerance"),
      )
    }

    var fieldEvalCount = 0
    var operatorEvalCount = 0
    val countedField = VectorField2D { p ->
      fieldEvalCount++
      field.evaluate(p)
    }
    val source = if (analyticCurl != null) {
      DerivativeSource.ANALYTIC_OVERRIDE
    } else {
      DerivativeSource.NUMERICAL_FINITE_DIFFERENCE
    }

    var maxMag = -1.0
    var worstIndex = 0
    for ((index, point) in samplePoints.withIndex()) {
      if (!point.isFinite()) {
        return ConservativeCheckResult.Failed(
          index,
          MathFailure.NonFiniteEvaluation("Non-finite sample point at index $index: $point"),
        )
      }
      operatorEvalCount++
      val curlZ = if (analyticCurl != null) {
        val value = analyticCurl.evaluate(point)
        if (!value.isFinite()) {
          return ConservativeCheckResult.Failed(
            index,
            MathFailure.NonFiniteEvaluation("Non-finite analytic curl at index $index, point=$point: $value"),
          )
        }
        value
      } else {
        when (val res = VectorDifferentialOperators.curl2DScalar(countedField, point, stepX, stepY, scheme)) {
          is DifferentialResult.Defined -> res.value
          else -> return ConservativeCheckResult.Failed(index, MathFailure.DifferentialFailure(res))
        }
      }
      val mag = abs(curlZ)
      if (!mag.isFinite()) {
        return ConservativeCheckResult.Failed(index, MathFailure.NonFiniteEvaluation("Curl magnitude non-finite at index $index"))
      }
      if (mag > maxMag) {
        maxMag = mag
        worstIndex = index
      }
    }

    val cleanMax = MathTolerances.canonicalizeZero(maxMag)
    return ConservativeCheckResult.Checked(
      ConservativeDiagnostics(
        maxCurlMagnitude = cleanMax,
        worstSampleIndex = worstIndex,
        isLocallyIrrotational = cleanMax <= curlTolerance,
        derivativeSource = source,
        sampleCount = samplePoints.size,
        fieldEvaluationCount = fieldEvalCount,
        operatorEvaluationCount = operatorEvalCount,
        note = CONSERVATIVE_CAVEAT,
      ),
    )
  }

  /** Samples `∇ × F` at [samplePoints] to check local irrotationality in 3D. */
  fun checkConservative3D(
    field: VectorField3D,
    samplePoints: List<Vec3>,
    curlTolerance: Double = 1e-6,
    analyticCurl: VectorField3D? = null,
    stepX: Double? = null,
    stepY: Double? = null,
    stepZ: Double? = null,
    scheme: DerivativeScheme = DerivativeScheme.CENTRAL_4,
  ): ConservativeCheckResult {
    if (samplePoints.isEmpty()) {
      return ConservativeCheckResult.Failed(-1, MathFailure.InvalidParameters("samplePoints must not be empty"))
    }
    if (!curlTolerance.isFinite() || curlTolerance < 0.0) {
      return ConservativeCheckResult.Failed(
        -1,
        MathFailure.InvalidParameters("curlTolerance must be finite and >= 0.0, got $curlTolerance"),
      )
    }

    var fieldEvalCount = 0
    var operatorEvalCount = 0
    val countedField = VectorField3D { p ->
      fieldEvalCount++
      field.evaluate(p)
    }
    val source = if (analyticCurl != null) {
      DerivativeSource.ANALYTIC_OVERRIDE
    } else {
      DerivativeSource.NUMERICAL_FINITE_DIFFERENCE
    }

    var maxMag = -1.0
    var worstIndex = 0
    for ((index, point) in samplePoints.withIndex()) {
      if (!point.isFinite()) {
        return ConservativeCheckResult.Failed(
          index,
          MathFailure.NonFiniteEvaluation("Non-finite sample point at index $index: $point"),
        )
      }
      operatorEvalCount++
      val curlVec = if (analyticCurl != null) {
        val value = analyticCurl.evaluate(point)
        if (!value.isFinite()) {
          return ConservativeCheckResult.Failed(
            index,
            MathFailure.NonFiniteEvaluation("Non-finite analytic curl at index $index, point=$point: $value"),
          )
        }
        value
      } else {
        when (val res = VectorDifferentialOperators.curl3D(countedField, point, stepX, stepY, stepZ, scheme)) {
          is DifferentialResult.Defined -> res.value
          else -> return ConservativeCheckResult.Failed(index, MathFailure.DifferentialFailure(res))
        }
      }
      val mag = curlVec.magnitude()
      if (!mag.isFinite()) {
        return ConservativeCheckResult.Failed(index, MathFailure.NonFiniteEvaluation("Curl magnitude non-finite at index $index"))
      }
      if (mag > maxMag) {
        maxMag = mag
        worstIndex = index
      }
    }

    val cleanMax = MathTolerances.canonicalizeZero(maxMag)
    return ConservativeCheckResult.Checked(
      ConservativeDiagnostics(
        maxCurlMagnitude = cleanMax,
        worstSampleIndex = worstIndex,
        isLocallyIrrotational = cleanMax <= curlTolerance,
        derivativeSource = source,
        sampleCount = samplePoints.size,
        fieldEvaluationCount = fieldEvalCount,
        operatorEvaluationCount = operatorEvalCount,
        note = CONSERVATIVE_CAVEAT,
      ),
    )
  }

  /** Compares `∫_pathA F · dr` and `∫_pathB F · dr` in 2D after verifying oriented endpoints match. */
  fun checkPathIndependence2D(
    field: VectorField2D,
    pathA: ParametricCurve2D,
    pathB: ParametricCurve2D,
    order: GaussLegendreOrder = GaussLegendreOrder.N8,
    subintervals: Int = 1,
    endpointTol: Double = 1e-9,
    absTol: Double = 1e-8,
    relTol: Double = 1e-8,
    step: Double? = null,
    scheme: DerivativeScheme = DerivativeScheme.CENTRAL_4,
  ): PathIndependenceResult {
    validateTolerances(absTol, relTol)?.let { return PathIndependenceResult.Failed(IntegrationSide.PATH_A, it) }
    if (!endpointTol.isFinite() || endpointTol < 0.0) {
      return PathIndependenceResult.Failed(
        IntegrationSide.PATH_A,
        MathFailure.InvalidParameters("endpointTol must be finite and >= 0.0, got $endpointTol"),
      )
    }
    if (subintervals < 1) {
      return PathIndependenceResult.Failed(
        IntegrationSide.PATH_A,
        MathFailure.InvalidParameters("subintervals must be >= 1, got $subintervals"),
      )
    }

    val startA = orientedStart2D(pathA)
    val endA = orientedEnd2D(pathA)
    if (!startA.isFinite() || !endA.isFinite()) {
      return PathIndependenceResult.Failed(
        IntegrationSide.PATH_A,
        MathFailure.NonFiniteEvaluation("Path A has non-finite endpoints: start=$startA, end=$endA"),
      )
    }
    val startB = orientedStart2D(pathB)
    val endB = orientedEnd2D(pathB)
    if (!startB.isFinite() || !endB.isFinite()) {
      return PathIndependenceResult.Failed(
        IntegrationSide.PATH_B,
        MathFailure.NonFiniteEvaluation("Path B has non-finite endpoints: start=$startB, end=$endB"),
      )
    }

    val startDist = startA.distanceTo(startB)
    if (!startDist.isFinite()) {
      return PathIndependenceResult.Failed(IntegrationSide.PATH_A, MathFailure.NonFiniteEvaluation("Start distance overflowed"))
    }
    if (startDist > endpointTol) {
      return PathIndependenceResult.EndpointMismatch("start", startDist, endpointTol)
    }
    val endDist = endA.distanceTo(endB)
    if (!endDist.isFinite()) {
      return PathIndependenceResult.Failed(IntegrationSide.PATH_A, MathFailure.NonFiniteEvaluation("End distance overflowed"))
    }
    if (endDist > endpointTol) {
      return PathIndependenceResult.EndpointMismatch("end", endDist, endpointTol)
    }

    val resA = VectorIntegrals.vectorLineIntegral2D(field, pathA, order, subintervals, step, scheme)
    if (resA !is QuadratureResult.Succeeded) {
      return PathIndependenceResult.Failed(IntegrationSide.PATH_A, (resA as QuadratureResult.Failed).failure)
    }
    val resB = VectorIntegrals.vectorLineIntegral2D(field, pathB, order, subintervals, step, scheme)
    if (resB !is QuadratureResult.Succeeded) {
      return PathIndependenceResult.Failed(IntegrationSide.PATH_B, (resB as QuadratureResult.Failed).failure)
    }

    return buildPathComparison(resA, resB, absTol, relTol)
  }

  /** Compares `∫_pathA F · dr` and `∫_pathB F · dr` in 3D after verifying oriented endpoints match. */
  fun checkPathIndependence3D(
    field: VectorField3D,
    pathA: ParametricCurve3D,
    pathB: ParametricCurve3D,
    order: GaussLegendreOrder = GaussLegendreOrder.N8,
    subintervals: Int = 1,
    endpointTol: Double = 1e-9,
    absTol: Double = 1e-8,
    relTol: Double = 1e-8,
    step: Double? = null,
    scheme: DerivativeScheme = DerivativeScheme.CENTRAL_4,
  ): PathIndependenceResult {
    validateTolerances(absTol, relTol)?.let { return PathIndependenceResult.Failed(IntegrationSide.PATH_A, it) }
    if (!endpointTol.isFinite() || endpointTol < 0.0) {
      return PathIndependenceResult.Failed(
        IntegrationSide.PATH_A,
        MathFailure.InvalidParameters("endpointTol must be finite and >= 0.0, got $endpointTol"),
      )
    }
    if (subintervals < 1) {
      return PathIndependenceResult.Failed(
        IntegrationSide.PATH_A,
        MathFailure.InvalidParameters("subintervals must be >= 1, got $subintervals"),
      )
    }

    val startA = orientedStart3D(pathA)
    val endA = orientedEnd3D(pathA)
    if (!startA.isFinite() || !endA.isFinite()) {
      return PathIndependenceResult.Failed(
        IntegrationSide.PATH_A,
        MathFailure.NonFiniteEvaluation("Path A has non-finite endpoints: start=$startA, end=$endA"),
      )
    }
    val startB = orientedStart3D(pathB)
    val endB = orientedEnd3D(pathB)
    if (!startB.isFinite() || !endB.isFinite()) {
      return PathIndependenceResult.Failed(
        IntegrationSide.PATH_B,
        MathFailure.NonFiniteEvaluation("Path B has non-finite endpoints: start=$startB, end=$endB"),
      )
    }

    val startDist = startA.distanceTo(startB)
    if (!startDist.isFinite()) {
      return PathIndependenceResult.Failed(IntegrationSide.PATH_A, MathFailure.NonFiniteEvaluation("Start distance overflowed"))
    }
    if (startDist > endpointTol) {
      return PathIndependenceResult.EndpointMismatch("start", startDist, endpointTol)
    }
    val endDist = endA.distanceTo(endB)
    if (!endDist.isFinite()) {
      return PathIndependenceResult.Failed(IntegrationSide.PATH_A, MathFailure.NonFiniteEvaluation("End distance overflowed"))
    }
    if (endDist > endpointTol) {
      return PathIndependenceResult.EndpointMismatch("end", endDist, endpointTol)
    }

    val resA = VectorIntegrals.vectorLineIntegral3D(field, pathA, order, subintervals, step, scheme)
    if (resA !is QuadratureResult.Succeeded) {
      return PathIndependenceResult.Failed(IntegrationSide.PATH_A, (resA as QuadratureResult.Failed).failure)
    }
    val resB = VectorIntegrals.vectorLineIntegral3D(field, pathB, order, subintervals, step, scheme)
    if (resB !is QuadratureResult.Succeeded) {
      return PathIndependenceResult.Failed(IntegrationSide.PATH_B, (resB as QuadratureResult.Failed).failure)
    }

    return buildPathComparison(resA, resB, absTol, relTol)
  }

  /**
   * Recovers potential difference along a 2D path according to [signConvention],
   * preserving `errorEstimate` and `evaluationCount` verbatim.
   */
  fun recoverPotentialDifference2D(
    field: VectorField2D,
    path: ParametricCurve2D,
    signConvention: PotentialSignConvention = PotentialSignConvention.FORCE_MINUS_GRAD,
    order: GaussLegendreOrder = GaussLegendreOrder.N8,
    subintervals: Int = 1,
    step: Double? = null,
    scheme: DerivativeScheme = DerivativeScheme.CENTRAL_4,
  ): QuadratureResult<Double> {
    val lineRes = VectorIntegrals.vectorLineIntegral2D(field, path, order, subintervals, step, scheme)
    return applyPotentialSign(lineRes, signConvention)
  }

  /**
   * Recovers potential difference along a 3D path according to [signConvention],
   * preserving `errorEstimate` and `evaluationCount` verbatim.
   */
  fun recoverPotentialDifference3D(
    field: VectorField3D,
    path: ParametricCurve3D,
    signConvention: PotentialSignConvention = PotentialSignConvention.FORCE_MINUS_GRAD,
    order: GaussLegendreOrder = GaussLegendreOrder.N8,
    subintervals: Int = 1,
    step: Double? = null,
    scheme: DerivativeScheme = DerivativeScheme.CENTRAL_4,
  ): QuadratureResult<Double> {
    val lineRes = VectorIntegrals.vectorLineIntegral3D(field, path, order, subintervals, step, scheme)
    return applyPotentialSign(lineRes, signConvention)
  }

  /**
   * Verifies Green's theorem `∮_∂R F · dr = ∬_R (∂Fy/∂x - ∂Fx/∂y) dA` over an axis-aligned [Box2D].
   *
   * On a thin segment (`xMin == xMax, yMin < yMax` or vice versa), the interior is structurally
   * zero-measure while nonzero boundary edges are integrated normally.
   */
  fun verifyGreensTheorem(
    field: VectorField2D,
    region: Box2D,
    order: GaussLegendreOrder = GaussLegendreOrder.N8,
    panels: Int = 1,
    analyticCurl: ScalarField2D? = null,
    absTol: Double = 1e-8,
    relTol: Double = 1e-8,
    stepX: Double? = null,
    stepY: Double? = null,
    scheme: DerivativeScheme = DerivativeScheme.CENTRAL_4,
  ): TheoremCheckResult {
    validateTolerances(absTol, relTol)?.let { return TheoremCheckResult.Failed(IntegrationSide.BOUNDARY, it) }
    if (panels < 1) {
      return TheoremCheckResult.Failed(
        IntegrationSide.BOUNDARY,
        MathFailure.InvalidParameters("panels must be >= 1, got $panels"),
      )
    }

    var boundaryFieldEvals = 0
    val countedBoundaryField = VectorField2D { p ->
      boundaryFieldEvals++
      field.evaluate(p)
    }
    val edgeResults = region.boundaryCurves().map { edge ->
      VectorIntegrals.vectorLineIntegral2D(countedBoundaryField, edge, order, panels)
    }
    val boundaryAgg = when (val agg = aggregateResults(edgeResults)) {
      is QuadratureResult.Succeeded -> agg
      is QuadratureResult.Failed -> return TheoremCheckResult.Failed(IntegrationSide.BOUNDARY, agg.failure)
    }

    val source = if (analyticCurl != null) {
      DerivativeSource.ANALYTIC_OVERRIDE
    } else {
      DerivativeSource.NUMERICAL_FINITE_DIFFERENCE
    }
    var interiorOpEvals = 0
    var interiorFieldEvals = 0

    val interiorAgg = if (region.xMin == region.xMax || region.yMin == region.yMax) {
      QuadratureResult.Succeeded(0.0, QuadratureErrorEstimate.ExactZeroMeasure, 0)
    } else {
      val countedInteriorField = VectorField2D { p ->
        interiorFieldEvals++
        field.evaluate(p)
      }
      var diffFailure: DifferentialResult<*>? = null
      var failureDetail: String? = null
      val res = Quadrature.integrate2D(
        f = { x, y ->
          interiorOpEvals++
          val point = Vec2(x, y)
          if (analyticCurl != null) {
            val value = analyticCurl.evaluate(point)
            if (!value.isFinite()) {
              if (failureDetail == null) failureDetail = "Non-finite analytic curl at $point: $value"
              Double.NaN
            } else {
              value
            }
          } else {
            when (val curlRes = VectorDifferentialOperators.curl2DScalar(countedInteriorField, point, stepX, stepY, scheme)) {
              is DifferentialResult.Defined -> curlRes.value
              else -> {
                if (diffFailure == null) diffFailure = curlRes
                Double.NaN
              }
            }
          }
        },
        xMin = region.xMin,
        xMax = region.xMax,
        yMin = region.yMin,
        yMax = region.yMax,
        order = order,
        xPanels = panels,
        yPanels = panels,
      )
      resolveInteriorResult(res, diffFailure, failureDetail)
    }

    val interiorOk = when (interiorAgg) {
      is QuadratureResult.Succeeded -> interiorAgg
      is QuadratureResult.Failed -> return TheoremCheckResult.Failed(IntegrationSide.INTERIOR, interiorAgg.failure)
    }
    return buildTheoremResult(
      boundary = boundaryAgg,
      interior = interiorOk,
      absTol = absTol,
      relTol = relTol,
      boundaryFieldEvaluations = boundaryFieldEvals,
      interiorOperatorEvaluations = interiorOpEvals,
      interiorFieldEvaluations = interiorFieldEvals,
      derivativeSource = source,
    )
  }

  /**
   * Verifies Green's theorem `∮_∂D F · dr = ∬_D (∂Fy/∂x - ∂Fx/∂y) dA` over a [Disk2D] using
   * exact polar pullback `r dr dθ` on the interior.
   */
  fun verifyGreensTheorem(
    field: VectorField2D,
    region: Disk2D,
    order: GaussLegendreOrder = GaussLegendreOrder.N8,
    panels: Int = 1,
    analyticCurl: ScalarField2D? = null,
    absTol: Double = 1e-8,
    relTol: Double = 1e-8,
    stepX: Double? = null,
    stepY: Double? = null,
    scheme: DerivativeScheme = DerivativeScheme.CENTRAL_4,
  ): TheoremCheckResult {
    validateTolerances(absTol, relTol)?.let { return TheoremCheckResult.Failed(IntegrationSide.BOUNDARY, it) }
    if (panels < 1) {
      return TheoremCheckResult.Failed(
        IntegrationSide.BOUNDARY,
        MathFailure.InvalidParameters("panels must be >= 1, got $panels"),
      )
    }
    val source = if (analyticCurl != null) {
      DerivativeSource.ANALYTIC_OVERRIDE
    } else {
      DerivativeSource.NUMERICAL_FINITE_DIFFERENCE
    }
    if (region.radius == 0.0) {
      return TheoremCheckResult.Checked(
        TheoremResidual(
          boundaryIntegral = 0.0,
          interiorIntegral = 0.0,
          absoluteResidual = 0.0,
          relativeResidual = 0.0,
          withinTolerance = true,
          boundaryErrorEstimate = QuadratureErrorEstimate.ExactZeroMeasure,
          interiorErrorEstimate = QuadratureErrorEstimate.ExactZeroMeasure,
          boundaryFieldEvaluations = 0,
          interiorOperatorEvaluations = 0,
          interiorFieldEvaluations = 0,
          derivativeSource = source,
        ),
      )
    }

    var boundaryFieldEvals = 0
    val countedBoundaryField = VectorField2D { p ->
      boundaryFieldEvals++
      field.evaluate(p)
    }
    val boundaryRes = VectorIntegrals.vectorLineIntegral2D(
      field = countedBoundaryField,
      curve = region.boundaryCurve(),
      order = order,
      subintervals = panels,
    )
    val boundaryOk = when (boundaryRes) {
      is QuadratureResult.Succeeded -> boundaryRes
      is QuadratureResult.Failed -> return TheoremCheckResult.Failed(IntegrationSide.BOUNDARY, boundaryRes.failure)
    }

    var interiorOpEvals = 0
    var interiorFieldEvals = 0
    val countedInteriorField = VectorField2D { p ->
      interiorFieldEvals++
      field.evaluate(p)
    }
    var diffFailure: DifferentialResult<*>? = null
    var failureDetail: String? = null
    val interiorRes = Quadrature.integrate2D(
      f = { r, theta ->
        val offset = CoordinateTransforms.polarToCartesian(PolarCoord(r, MathTolerances.normalizeAzimuthRad(theta)))
        val point = region.center + offset
        val jacobian = CoordinateTransforms.polarScaleFactors(r).jacobianMagnitude
        interiorOpEvals++
        val curlVal = if (analyticCurl != null) {
          val value = analyticCurl.evaluate(point)
          if (!value.isFinite()) {
            if (failureDetail == null) failureDetail = "Non-finite analytic curl at $point: $value"
            return@integrate2D Double.NaN
          }
          value
        } else {
          when (val curlRes = VectorDifferentialOperators.curl2DScalar(countedInteriorField, point, stepX, stepY, scheme)) {
            is DifferentialResult.Defined -> curlRes.value
            else -> {
              if (diffFailure == null) diffFailure = curlRes
              return@integrate2D Double.NaN
            }
          }
        }
        val prod = curlVal * jacobian
        if (!prod.isFinite()) {
          if (failureDetail == null) failureDetail = "Green disk integrand overflowed at $point"
          Double.NaN
        } else {
          prod
        }
      },
      xMin = 0.0,
      xMax = region.radius,
      yMin = 0.0,
      yMax = MathTolerances.TWO_PI,
      order = order,
      xPanels = panels,
      yPanels = panels,
    )
    val interiorOk = when (val resolved = resolveInteriorResult(interiorRes, diffFailure, failureDetail)) {
      is QuadratureResult.Succeeded -> resolved
      is QuadratureResult.Failed -> return TheoremCheckResult.Failed(IntegrationSide.INTERIOR, resolved.failure)
    }

    return buildTheoremResult(
      boundary = boundaryOk,
      interior = interiorOk,
      absTol = absTol,
      relTol = relTol,
      boundaryFieldEvaluations = boundaryFieldEvals,
      interiorOperatorEvaluations = interiorOpEvals,
      interiorFieldEvaluations = interiorFieldEvals,
      derivativeSource = source,
    )
  }

  /**
   * Verifies Stokes' theorem `∮_∂S F · dr = ∬_S (∇ × F) · dS` over a [ParametricSurface3D] and its
   * ordered, piecewise-continuous closed [boundaryCurves] (orientation respected via [CurveOrientation]).
   */
  fun verifyStokesTheorem(
    field: VectorField3D,
    surface: ParametricSurface3D,
    boundaryCurves: List<ParametricCurve3D>,
    order: GaussLegendreOrder = GaussLegendreOrder.N8,
    panels: Int = 1,
    analyticCurl: VectorField3D? = null,
    closureTol: Double = 1e-8,
    absTol: Double = 1e-8,
    relTol: Double = 1e-8,
    stepX: Double? = null,
    stepY: Double? = null,
    stepZ: Double? = null,
    scheme: DerivativeScheme = DerivativeScheme.CENTRAL_4,
  ): TheoremCheckResult {
    validateTolerances(absTol, relTol)?.let { return TheoremCheckResult.Failed(IntegrationSide.BOUNDARY, it) }
    if (panels < 1) {
      return TheoremCheckResult.Failed(
        IntegrationSide.BOUNDARY,
        MathFailure.InvalidParameters("panels must be >= 1, got $panels"),
      )
    }
    if (!closureTol.isFinite() || closureTol < 0.0) {
      return TheoremCheckResult.Failed(
        IntegrationSide.BOUNDARY,
        MathFailure.InvalidParameters("closureTol must be finite and >= 0.0, got $closureTol"),
      )
    }
    if (boundaryCurves.isEmpty()) {
      return TheoremCheckResult.Failed(
        IntegrationSide.BOUNDARY,
        MathFailure.InvalidParameters("boundaryCurves must not be empty"),
      )
    }

    // Validate oriented piecewise continuity and closure.
    for (i in boundaryCurves.indices) {
      val currStart = orientedStart3D(boundaryCurves[i])
      val currEnd = orientedEnd3D(boundaryCurves[i])
      if (!currStart.isFinite() || !currEnd.isFinite()) {
        return TheoremCheckResult.Failed(
          IntegrationSide.BOUNDARY,
          MathFailure.NonFiniteEvaluation("Boundary curve $i has non-finite endpoints"),
        )
      }
      val nextIdx = (i + 1) % boundaryCurves.size
      val nextStart = orientedStart3D(boundaryCurves[nextIdx])
      if (!nextStart.isFinite()) {
        return TheoremCheckResult.Failed(
          IntegrationSide.BOUNDARY,
          MathFailure.NonFiniteEvaluation("Boundary curve $nextIdx has non-finite start endpoint"),
        )
      }
      val gap = currEnd.distanceTo(nextStart)
      if (!gap.isFinite()) {
        return TheoremCheckResult.Failed(
          IntegrationSide.BOUNDARY,
          MathFailure.NonFiniteEvaluation("Boundary closure gap overflowed between curve $i and $nextIdx"),
        )
      }
      if (gap > closureTol) {
        val kind = if (i == boundaryCurves.lastIndex) "not closed" else "discontinuous"
        return TheoremCheckResult.Failed(
          IntegrationSide.BOUNDARY,
          MathFailure.InvalidParameters(
            "Boundary curves $kind between curve $i end and curve $nextIdx start (gap=$gap > closureTol=$closureTol)",
          ),
        )
      }
    }

    var boundaryFieldEvals = 0
    val countedBoundaryField = VectorField3D { p ->
      boundaryFieldEvals++
      field.evaluate(p)
    }
    val curveResults = boundaryCurves.map { curve ->
      VectorIntegrals.vectorLineIntegral3D(countedBoundaryField, curve, order, panels)
    }
    val boundaryAgg = when (val agg = aggregateResults(curveResults)) {
      is QuadratureResult.Succeeded -> agg
      is QuadratureResult.Failed -> return TheoremCheckResult.Failed(IntegrationSide.BOUNDARY, agg.failure)
    }

    val source = if (analyticCurl != null) {
      DerivativeSource.ANALYTIC_OVERRIDE
    } else {
      DerivativeSource.NUMERICAL_FINITE_DIFFERENCE
    }
    var interiorOpEvals = 0
    var interiorFieldEvals = 0

    val interiorAgg = if (surface.uStart == surface.uEnd || surface.vStart == surface.vEnd) {
      QuadratureResult.Succeeded(0.0, QuadratureErrorEstimate.ExactZeroMeasure, 0)
    } else {
      val countedInteriorField = VectorField3D { p ->
        interiorFieldEvals++
        field.evaluate(p)
      }
      var diffFailure: DifferentialResult<*>? = null
      var failureDetail: String? = null
      val res = Quadrature.integrate2D(
        f = { u, v ->
          val areaVec = surface.evaluateAreaVectorOrNull(u, v)
          if (areaVec == null) {
            if (failureDetail == null) failureDetail = "Surface area vector undefined/non-finite at (u=$u, v=$v)"
            return@integrate2D Double.NaN
          }
          val point = surface.evaluatePosition(u, v)
          if (!point.isFinite()) {
            if (failureDetail == null) failureDetail = "Surface position non-finite at (u=$u, v=$v): $point"
            return@integrate2D Double.NaN
          }
          interiorOpEvals++
          val curlVec = if (analyticCurl != null) {
            val value = analyticCurl.evaluate(point)
            if (!value.isFinite()) {
              if (failureDetail == null) failureDetail = "Non-finite analytic curl at $point: $value"
              return@integrate2D Double.NaN
            }
            value
          } else {
            when (val curlRes = VectorDifferentialOperators.curl3D(countedInteriorField, point, stepX, stepY, stepZ, scheme)) {
              is DifferentialResult.Defined -> curlRes.value
              else -> {
                if (diffFailure == null) diffFailure = curlRes
                return@integrate2D Double.NaN
              }
            }
          }
          val dot = curlVec.dot(areaVec)
          if (!dot.isFinite()) {
            if (failureDetail == null) failureDetail = "Stokes curl flux dot product overflowed at (u=$u, v=$v)"
            Double.NaN
          } else {
            dot
          }
        },
        xMin = surface.uStart,
        xMax = surface.uEnd,
        yMin = surface.vStart,
        yMax = surface.vEnd,
        order = order,
        xPanels = panels,
        yPanels = panels,
      )
      resolveInteriorResult(res, diffFailure, failureDetail)
    }

    val interiorOk = when (interiorAgg) {
      is QuadratureResult.Succeeded -> interiorAgg
      is QuadratureResult.Failed -> return TheoremCheckResult.Failed(IntegrationSide.INTERIOR, interiorAgg.failure)
    }
    return buildTheoremResult(
      boundary = boundaryAgg,
      interior = interiorOk,
      absTol = absTol,
      relTol = relTol,
      boundaryFieldEvaluations = boundaryFieldEvals,
      interiorOperatorEvaluations = interiorOpEvals,
      interiorFieldEvaluations = interiorFieldEvals,
      derivativeSource = source,
    )
  }

  /**
   * Verifies Gauss's divergence theorem `∯_∂V F · dS = ∭_V (∇ · F) dV` over an axis-aligned [Box3D].
   *
   * On a flat plate (`xMin == xMax` with nonzero `y`/`z` spans), the interior volume is structurally
   * zero-measure while nonzero boundary faces are integrated normally.
   */
  fun verifyDivergenceTheorem(
    field: VectorField3D,
    region: Box3D,
    order: GaussLegendreOrder = GaussLegendreOrder.N8,
    panels: Int = 1,
    analyticDivergence: ScalarField3D? = null,
    absTol: Double = 1e-8,
    relTol: Double = 1e-8,
    stepX: Double? = null,
    stepY: Double? = null,
    stepZ: Double? = null,
    scheme: DerivativeScheme = DerivativeScheme.CENTRAL_4,
  ): TheoremCheckResult {
    validateTolerances(absTol, relTol)?.let { return TheoremCheckResult.Failed(IntegrationSide.BOUNDARY, it) }
    if (panels < 1) {
      return TheoremCheckResult.Failed(
        IntegrationSide.BOUNDARY,
        MathFailure.InvalidParameters("panels must be >= 1, got $panels"),
      )
    }

    var boundaryFieldEvals = 0
    val countedBoundaryField = VectorField3D { p ->
      boundaryFieldEvals++
      field.evaluate(p)
    }
    val faceResults = region.outwardBoundarySurfaces().map { face ->
      VectorIntegrals.fluxIntegral3D(countedBoundaryField, face, order, panels, panels)
    }
    val boundaryAgg = when (val agg = aggregateResults(faceResults)) {
      is QuadratureResult.Succeeded -> agg
      is QuadratureResult.Failed -> return TheoremCheckResult.Failed(IntegrationSide.BOUNDARY, agg.failure)
    }

    val source = if (analyticDivergence != null) {
      DerivativeSource.ANALYTIC_OVERRIDE
    } else {
      DerivativeSource.NUMERICAL_FINITE_DIFFERENCE
    }
    var interiorOpEvals = 0
    var interiorFieldEvals = 0

    val interiorAgg = if (region.xMin == region.xMax || region.yMin == region.yMax || region.zMin == region.zMax) {
      QuadratureResult.Succeeded(0.0, QuadratureErrorEstimate.ExactZeroMeasure, 0)
    } else {
      val countedInteriorField = VectorField3D { p ->
        interiorFieldEvals++
        field.evaluate(p)
      }
      var diffFailure: DifferentialResult<*>? = null
      var failureDetail: String? = null
      val res = Quadrature.integrate3D(
        f = { x, y, z ->
          interiorOpEvals++
          val point = Vec3(x, y, z)
          if (analyticDivergence != null) {
            val value = analyticDivergence.evaluate(point)
            if (!value.isFinite()) {
              if (failureDetail == null) failureDetail = "Non-finite analytic divergence at $point: $value"
              Double.NaN
            } else {
              value
            }
          } else {
            when (val divRes = VectorDifferentialOperators.divergence3D(countedInteriorField, point, stepX, stepY, stepZ, scheme)) {
              is DifferentialResult.Defined -> divRes.value
              else -> {
                if (diffFailure == null) diffFailure = divRes
                Double.NaN
              }
            }
          }
        },
        xMin = region.xMin,
        xMax = region.xMax,
        yMin = region.yMin,
        yMax = region.yMax,
        zMin = region.zMin,
        zMax = region.zMax,
        order = order,
        xPanels = panels,
        yPanels = panels,
        zPanels = panels,
      )
      resolveInteriorResult(res, diffFailure, failureDetail)
    }

    val interiorOk = when (interiorAgg) {
      is QuadratureResult.Succeeded -> interiorAgg
      is QuadratureResult.Failed -> return TheoremCheckResult.Failed(IntegrationSide.INTERIOR, interiorAgg.failure)
    }
    return buildTheoremResult(
      boundary = boundaryAgg,
      interior = interiorOk,
      absTol = absTol,
      relTol = relTol,
      boundaryFieldEvaluations = boundaryFieldEvals,
      interiorOperatorEvaluations = interiorOpEvals,
      interiorFieldEvaluations = interiorFieldEvals,
      derivativeSource = source,
    )
  }

  /**
   * Verifies Gauss's divergence theorem `∯_∂B F · dS = ∭_B (∇ · F) dV` over a [Ball3D] using
   * outward spherical boundary flux and ISO 80000-2 spherical volume integration centered at `region.center`.
   */
  fun verifyDivergenceTheorem(
    field: VectorField3D,
    region: Ball3D,
    order: GaussLegendreOrder = GaussLegendreOrder.N8,
    panels: Int = 1,
    analyticDivergence: ScalarField3D? = null,
    absTol: Double = 1e-8,
    relTol: Double = 1e-8,
    stepX: Double? = null,
    stepY: Double? = null,
    stepZ: Double? = null,
    scheme: DerivativeScheme = DerivativeScheme.CENTRAL_4,
  ): TheoremCheckResult {
    validateTolerances(absTol, relTol)?.let { return TheoremCheckResult.Failed(IntegrationSide.BOUNDARY, it) }
    if (panels < 1) {
      return TheoremCheckResult.Failed(
        IntegrationSide.BOUNDARY,
        MathFailure.InvalidParameters("panels must be >= 1, got $panels"),
      )
    }
    val source = if (analyticDivergence != null) {
      DerivativeSource.ANALYTIC_OVERRIDE
    } else {
      DerivativeSource.NUMERICAL_FINITE_DIFFERENCE
    }
    if (region.radius == 0.0) {
      return TheoremCheckResult.Checked(
        TheoremResidual(
          boundaryIntegral = 0.0,
          interiorIntegral = 0.0,
          absoluteResidual = 0.0,
          relativeResidual = 0.0,
          withinTolerance = true,
          boundaryErrorEstimate = QuadratureErrorEstimate.ExactZeroMeasure,
          interiorErrorEstimate = QuadratureErrorEstimate.ExactZeroMeasure,
          boundaryFieldEvaluations = 0,
          interiorOperatorEvaluations = 0,
          interiorFieldEvaluations = 0,
          derivativeSource = source,
        ),
      )
    }

    var boundaryFieldEvals = 0
    val countedBoundaryField = VectorField3D { p ->
      boundaryFieldEvals++
      field.evaluate(p)
    }
    val boundaryRes = VectorIntegrals.fluxIntegral3D(
      field = countedBoundaryField,
      surface = region.outwardBoundarySurface(),
      order = order,
      uPanels = panels,
      vPanels = panels,
    )
    val boundaryOk = when (boundaryRes) {
      is QuadratureResult.Succeeded -> boundaryRes
      is QuadratureResult.Failed -> return TheoremCheckResult.Failed(IntegrationSide.BOUNDARY, boundaryRes.failure)
    }

    var interiorOpEvals = 0
    var interiorFieldEvals = 0
    val countedInteriorField = VectorField3D { p ->
      interiorFieldEvals++
      field.evaluate(p)
    }
    var diffFailure: DifferentialResult<*>? = null
    var failureDetail: String? = null
    val interiorRes = Quadrature.integrate3D(
      f = { r, theta, phi ->
        val jacobian = try {
          CoordinateTransforms.sphericalScaleFactors(r, theta).jacobianMagnitude
        } catch (e: IllegalArgumentException) {
          if (failureDetail == null) failureDetail = "Spherical Jacobian overflowed at (r=$r, theta=$theta): ${e.message}"
          return@integrate3D Double.NaN
        }
        val offset = CoordinateTransforms.sphericalToCartesian(
          SphericalCoord(r = r, thetaRad = theta, phiRad = MathTolerances.normalizeAzimuthRad(phi)),
        )
        val point = region.center + offset
        interiorOpEvals++
        val divVal = if (analyticDivergence != null) {
          val value = analyticDivergence.evaluate(point)
          if (!value.isFinite()) {
            if (failureDetail == null) failureDetail = "Non-finite analytic divergence at $point: $value"
            return@integrate3D Double.NaN
          }
          value
        } else {
          when (val divRes = VectorDifferentialOperators.divergence3D(countedInteriorField, point, stepX, stepY, stepZ, scheme)) {
            is DifferentialResult.Defined -> divRes.value
            else -> {
              if (diffFailure == null) diffFailure = divRes
              return@integrate3D Double.NaN
            }
          }
        }
        val prod = divVal * jacobian
        if (!prod.isFinite()) {
          if (failureDetail == null) failureDetail = "Divergence ball integrand overflowed at $point"
          Double.NaN
        } else {
          prod
        }
      },
      xMin = 0.0,
      xMax = region.radius,
      yMin = 0.0,
      yMax = PI,
      zMin = 0.0,
      zMax = MathTolerances.TWO_PI,
      order = order,
      xPanels = panels,
      yPanels = panels,
      zPanels = panels,
    )
    val interiorOk = when (val resolved = resolveInteriorResult(interiorRes, diffFailure, failureDetail)) {
      is QuadratureResult.Succeeded -> resolved
      is QuadratureResult.Failed -> return TheoremCheckResult.Failed(IntegrationSide.INTERIOR, resolved.failure)
    }

    return buildTheoremResult(
      boundary = boundaryOk,
      interior = interiorOk,
      absTol = absTol,
      relTol = relTol,
      boundaryFieldEvaluations = boundaryFieldEvals,
      interiorOperatorEvaluations = interiorOpEvals,
      interiorFieldEvaluations = interiorFieldEvals,
      derivativeSource = source,
    )
  }

  /**
   * Aggregates piece-level quadrature results with strict error-estimate rules:
   * - Any [QuadratureResult.Failed] propagates immediately.
   * - Any [QuadratureErrorEstimate.Unavailable] yields [QuadratureErrorEstimate.Unavailable].
   * - All [QuadratureErrorEstimate.ExactZeroMeasure] yields [QuadratureErrorEstimate.ExactZeroMeasure].
   * - Otherwise sums [QuadratureErrorEstimate.AdaptiveHeuristic] terms via Neumaier compensation.
   */
  internal fun aggregateResults(results: List<QuadratureResult<Double>>): QuadratureResult<Double> {
    val valAcc = NeumaierAccumulator()
    val errAcc = NeumaierAccumulator()
    var hasUnavailable = false
    var allExactZero = true
    var totalEvals = 0L

    for (res in results) {
      when (res) {
        is QuadratureResult.Failed -> return res
        is QuadratureResult.Succeeded -> {
          if (!valAcc.add(res.value)) {
            return QuadratureResult.Failed(MathFailure.NonFiniteEvaluation("Aggregated integral value overflowed"))
          }
          totalEvals += res.evaluationCount.toLong()
          if (totalEvals > Int.MAX_VALUE) {
            return QuadratureResult.Failed(MathFailure.NonFiniteEvaluation("Aggregated evaluation count overflowed"))
          }
          when (val est = res.errorEstimate) {
            QuadratureErrorEstimate.Unavailable -> {
              hasUnavailable = true
              allExactZero = false
            }
            QuadratureErrorEstimate.ExactZeroMeasure -> {
              // Contributes 0.0 structurally.
            }
            is QuadratureErrorEstimate.AdaptiveHeuristic -> {
              allExactZero = false
              if (!errAcc.add(est.value)) {
                return QuadratureResult.Failed(MathFailure.NonFiniteEvaluation("Aggregated error estimate overflowed"))
              }
            }
          }
        }
      }
    }

    val totalVal = valAcc.resultOrNull()
      ?: return QuadratureResult.Failed(MathFailure.NonFiniteEvaluation("Aggregated integral value overflowed"))
    val finalEstimate = when {
      hasUnavailable -> QuadratureErrorEstimate.Unavailable
      allExactZero -> QuadratureErrorEstimate.ExactZeroMeasure
      else -> {
        val totalErr = errAcc.resultOrNull()
          ?: return QuadratureResult.Failed(MathFailure.NonFiniteEvaluation("Aggregated error estimate overflowed"))
        QuadratureErrorEstimate.AdaptiveHeuristic(totalErr)
      }
    }
    return QuadratureResult.Succeeded(totalVal, finalEstimate, totalEvals.toInt())
  }

  private fun validateTolerances(absTol: Double, relTol: Double): MathFailure? = when {
    !absTol.isFinite() || absTol < 0.0 ->
      MathFailure.InvalidParameters("absTol must be finite and >= 0.0, got $absTol")
    !relTol.isFinite() || relTol < 0.0 ->
      MathFailure.InvalidParameters("relTol must be finite and >= 0.0, got $relTol")
    else -> null
  }

  private fun orientedStart2D(curve: ParametricCurve2D): Vec2 =
    if (curve.orientation == CurveOrientation.FORWARD) curve.evaluatePosition(curve.tStart)
    else curve.evaluatePosition(curve.tEnd)

  private fun orientedEnd2D(curve: ParametricCurve2D): Vec2 =
    if (curve.orientation == CurveOrientation.FORWARD) curve.evaluatePosition(curve.tEnd)
    else curve.evaluatePosition(curve.tStart)

  private fun orientedStart3D(curve: ParametricCurve3D): Vec3 =
    if (curve.orientation == CurveOrientation.FORWARD) curve.evaluatePosition(curve.tStart)
    else curve.evaluatePosition(curve.tEnd)

  private fun orientedEnd3D(curve: ParametricCurve3D): Vec3 =
    if (curve.orientation == CurveOrientation.FORWARD) curve.evaluatePosition(curve.tEnd)
    else curve.evaluatePosition(curve.tStart)

  private fun applyPotentialSign(
    lineResult: QuadratureResult<Double>,
    signConvention: PotentialSignConvention,
  ): QuadratureResult<Double> = when (lineResult) {
    is QuadratureResult.Failed -> lineResult
    is QuadratureResult.Succeeded -> {
      val signed = when (signConvention) {
        PotentialSignConvention.FORCE_MINUS_GRAD -> -lineResult.value
        PotentialSignConvention.FIELD_PLUS_GRAD -> lineResult.value
      }
      QuadratureResult.Succeeded(
        value = MathTolerances.canonicalizeZero(signed),
        errorEstimate = lineResult.errorEstimate,
        evaluationCount = lineResult.evaluationCount,
      )
    }
  }

  private fun buildPathComparison(
    resA: QuadratureResult.Succeeded<Double>,
    resB: QuadratureResult.Succeeded<Double>,
    absTol: Double,
    relTol: Double,
  ): PathIndependenceResult {
    val absDiff = abs(resA.value - resB.value)
    if (!absDiff.isFinite()) {
      return PathIndependenceResult.Failed(IntegrationSide.PATH_A, MathFailure.NonFiniteEvaluation("Path difference overflowed"))
    }
    val scale = max(abs(resA.value), abs(resB.value))
    val relDiff = if (scale == 0.0) 0.0 else absDiff / scale
    if (!relDiff.isFinite()) {
      return PathIndependenceResult.Failed(IntegrationSide.PATH_A, MathFailure.NonFiniteEvaluation("Relative difference overflowed"))
    }
    val withinTol = absDiff <= max(absTol, relTol * scale)
    return PathIndependenceResult.Compared(
      PathComparison(
        pathAIntegral = MathTolerances.canonicalizeZero(resA.value),
        pathBIntegral = MathTolerances.canonicalizeZero(resB.value),
        absoluteDifference = MathTolerances.canonicalizeZero(absDiff),
        relativeDifference = MathTolerances.canonicalizeZero(relDiff),
        withinTolerance = withinTol,
        pathAErrorEstimate = resA.errorEstimate,
        pathBErrorEstimate = resB.errorEstimate,
        pathAEvaluations = resA.evaluationCount,
        pathBEvaluations = resB.evaluationCount,
      ),
    )
  }

  private fun buildTheoremResult(
    boundary: QuadratureResult.Succeeded<Double>,
    interior: QuadratureResult.Succeeded<Double>,
    absTol: Double,
    relTol: Double,
    boundaryFieldEvaluations: Int,
    interiorOperatorEvaluations: Int,
    interiorFieldEvaluations: Int,
    derivativeSource: DerivativeSource,
  ): TheoremCheckResult {
    val absRes = abs(boundary.value - interior.value)
    if (!absRes.isFinite()) {
      return TheoremCheckResult.Failed(IntegrationSide.BOUNDARY, MathFailure.NonFiniteEvaluation("Theorem residual overflowed"))
    }
    val scale = max(abs(boundary.value), abs(interior.value))
    val relRes = if (scale == 0.0) 0.0 else absRes / scale
    if (!relRes.isFinite()) {
      return TheoremCheckResult.Failed(IntegrationSide.BOUNDARY, MathFailure.NonFiniteEvaluation("Relative residual overflowed"))
    }
    val withinTol = absRes <= max(absTol, relTol * scale)
    return TheoremCheckResult.Checked(
      TheoremResidual(
        boundaryIntegral = MathTolerances.canonicalizeZero(boundary.value),
        interiorIntegral = MathTolerances.canonicalizeZero(interior.value),
        absoluteResidual = MathTolerances.canonicalizeZero(absRes),
        relativeResidual = MathTolerances.canonicalizeZero(relRes),
        withinTolerance = withinTol,
        boundaryErrorEstimate = boundary.errorEstimate,
        interiorErrorEstimate = interior.errorEstimate,
        boundaryFieldEvaluations = boundaryFieldEvaluations,
        interiorOperatorEvaluations = interiorOperatorEvaluations,
        interiorFieldEvaluations = interiorFieldEvaluations,
        derivativeSource = derivativeSource,
      ),
    )
  }

  private fun resolveInteriorResult(
    result: QuadratureResult<Double>,
    diffFailure: DifferentialResult<*>?,
    failureDetail: String?,
  ): QuadratureResult<Double> = when {
    diffFailure != null -> QuadratureResult.Failed(MathFailure.DifferentialFailure(diffFailure))
    result is QuadratureResult.Failed &&
      result.failure is MathFailure.NonFiniteEvaluation &&
      failureDetail != null -> QuadratureResult.Failed(MathFailure.NonFiniteEvaluation(failureDetail))
    else -> result
  }
}
