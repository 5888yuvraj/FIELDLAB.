package com.example.physics.math

import com.example.physics.Vec2

/**
 * Pure-Kotlin line, surface, flux, and volume integrals built on Stage 2B-3 [Quadrature]
 * and [ParameterizedGeometry] primitives.
 *
 * Conventions:
 * - Parameter bounds on curves, surfaces, and coordinate boxes are always finite and ascending.
 * - Scalar line integrals (`ds = |r'(t)| dt`), scalar surface integrals (`dS = |r_u × r_v| du dv`),
 *   and all volume integrals (`dV = |J| du dv dw`) are unsigned and invariant under orientation reversal.
 * - Vector line integrals (`F · dr`) and surface flux integrals (`F · dS`) negate when the curve or
 *   surface orientation is reversed.
 * - Flux integrals dot directly with the raw area vector `±(r_u × r_v)` so coordinate poles where
 *   `r_u × r_v = 0` contribute smoothly without dividing by zero.
 * - [QuadratureErrorEstimate.ExactZeroMeasure] is returned strictly from structural zero bounds
 *   before invoking any caller lambda, never from sampled zeros.
 * - Non-trivial fixed Gauss–Legendre integrals return [QuadratureErrorEstimate.Unavailable].
 * - Caller-thrown exceptions propagate untouched.
 */
object VectorIntegrals {

  /** Scalar line integral `∫_C f ds = ∫ f(r(t)) |r'(t)| dt` (invariant under orientation reversal). */
  fun scalarLineIntegral2D(
    field: ScalarField2D,
    curve: ParametricCurve2D,
    order: GaussLegendreOrder = GaussLegendreOrder.N8,
    subintervals: Int = 1,
    step: Double? = null,
    scheme: DerivativeScheme = DerivativeScheme.CENTRAL_4,
  ): QuadratureResult<Double> {
    if (subintervals < 1) {
      return QuadratureResult.Failed(MathFailure.InvalidParameters("subintervals must be >= 1, got $subintervals"))
    }
    if (curve.tStart == curve.tEnd) {
      return QuadratureResult.Succeeded(0.0, QuadratureErrorEstimate.ExactZeroMeasure, 0)
    }

    var failureDetail: String? = null
    val result = Quadrature.gaussLegendre(
      f = { t ->
        val speed = curve.evaluateSpeedOrNull(t, step, scheme)
        if (speed == null) {
          if (failureDetail == null) failureDetail = "Curve speed undefined/non-finite at t=$t"
          Double.NaN
        } else {
          val point = curve.evaluatePosition(t)
          if (!point.isFinite()) {
            if (failureDetail == null) failureDetail = "Curve position non-finite at t=$t: $point"
            Double.NaN
          } else {
            val fVal = field.evaluate(point)
            val prod = fVal * speed
            if (!fVal.isFinite() || !prod.isFinite()) {
              if (failureDetail == null) failureDetail = "Scalar line integrand non-finite at t=$t (f=$fVal, speed=$speed)"
              Double.NaN
            } else {
              prod
            }
          }
        }
      },
      a = curve.tStart,
      b = curve.tEnd,
      order = order,
      subintervals = subintervals,
    )
    return propagateFailureDetail(result, failureDetail)
  }

  /** Scalar line integral `∫_C f ds = ∫ f(r(t)) |r'(t)| dt` in 3D (invariant under orientation reversal). */
  fun scalarLineIntegral3D(
    field: ScalarField3D,
    curve: ParametricCurve3D,
    order: GaussLegendreOrder = GaussLegendreOrder.N8,
    subintervals: Int = 1,
    step: Double? = null,
    scheme: DerivativeScheme = DerivativeScheme.CENTRAL_4,
  ): QuadratureResult<Double> {
    if (subintervals < 1) {
      return QuadratureResult.Failed(MathFailure.InvalidParameters("subintervals must be >= 1, got $subintervals"))
    }
    if (curve.tStart == curve.tEnd) {
      return QuadratureResult.Succeeded(0.0, QuadratureErrorEstimate.ExactZeroMeasure, 0)
    }

    var failureDetail: String? = null
    val result = Quadrature.gaussLegendre(
      f = { t ->
        val speed = curve.evaluateSpeedOrNull(t, step, scheme)
        if (speed == null) {
          if (failureDetail == null) failureDetail = "Curve speed undefined/non-finite at t=$t"
          Double.NaN
        } else {
          val point = curve.evaluatePosition(t)
          if (!point.isFinite()) {
            if (failureDetail == null) failureDetail = "Curve position non-finite at t=$t: $point"
            Double.NaN
          } else {
            val fVal = field.evaluate(point)
            val prod = fVal * speed
            if (!fVal.isFinite() || !prod.isFinite()) {
              if (failureDetail == null) failureDetail = "Scalar line integrand non-finite at t=$t (f=$fVal, speed=$speed)"
              Double.NaN
            } else {
              prod
            }
          }
        }
      },
      a = curve.tStart,
      b = curve.tEnd,
      order = order,
      subintervals = subintervals,
    )
    return propagateFailureDetail(result, failureDetail)
  }

  /** Oriented vector line integral `∫_C F · dr = ∫ F(r(t)) · (±r'(t)) dt` in 2D. */
  fun vectorLineIntegral2D(
    field: VectorField2D,
    curve: ParametricCurve2D,
    order: GaussLegendreOrder = GaussLegendreOrder.N8,
    subintervals: Int = 1,
    step: Double? = null,
    scheme: DerivativeScheme = DerivativeScheme.CENTRAL_4,
  ): QuadratureResult<Double> {
    if (subintervals < 1) {
      return QuadratureResult.Failed(MathFailure.InvalidParameters("subintervals must be >= 1, got $subintervals"))
    }
    if (curve.tStart == curve.tEnd) {
      return QuadratureResult.Succeeded(0.0, QuadratureErrorEstimate.ExactZeroMeasure, 0)
    }

    var failureDetail: String? = null
    val result = Quadrature.gaussLegendre(
      f = { t ->
        val tangent = curve.evaluateTangentOrNull(t, step, scheme)
        if (tangent == null) {
          if (failureDetail == null) failureDetail = "Curve tangent undefined/non-finite at t=$t"
          Double.NaN
        } else {
          val point = curve.evaluatePosition(t)
          if (!point.isFinite()) {
            if (failureDetail == null) failureDetail = "Curve position non-finite at t=$t: $point"
            Double.NaN
          } else {
            val fVec = field.evaluate(point)
            if (!fVec.isFinite()) {
              if (failureDetail == null) failureDetail = "Vector field non-finite at t=$t, point=$point: $fVec"
              Double.NaN
            } else {
              val dot = fVec.dot(tangent)
              if (!dot.isFinite()) {
                if (failureDetail == null) failureDetail = "Dot product overflowed at t=$t"
                Double.NaN
              } else {
                dot
              }
            }
          }
        }
      },
      a = curve.tStart,
      b = curve.tEnd,
      order = order,
      subintervals = subintervals,
    )
    return propagateFailureDetail(result, failureDetail)
  }

  /** Oriented vector line integral `∫_C F · dr = ∫ F(r(t)) · (±r'(t)) dt` in 3D. */
  fun vectorLineIntegral3D(
    field: VectorField3D,
    curve: ParametricCurve3D,
    order: GaussLegendreOrder = GaussLegendreOrder.N8,
    subintervals: Int = 1,
    step: Double? = null,
    scheme: DerivativeScheme = DerivativeScheme.CENTRAL_4,
  ): QuadratureResult<Double> {
    if (subintervals < 1) {
      return QuadratureResult.Failed(MathFailure.InvalidParameters("subintervals must be >= 1, got $subintervals"))
    }
    if (curve.tStart == curve.tEnd) {
      return QuadratureResult.Succeeded(0.0, QuadratureErrorEstimate.ExactZeroMeasure, 0)
    }

    var failureDetail: String? = null
    val result = Quadrature.gaussLegendre(
      f = { t ->
        val tangent = curve.evaluateTangentOrNull(t, step, scheme)
        if (tangent == null) {
          if (failureDetail == null) failureDetail = "Curve tangent undefined/non-finite at t=$t"
          Double.NaN
        } else {
          val point = curve.evaluatePosition(t)
          if (!point.isFinite()) {
            if (failureDetail == null) failureDetail = "Curve position non-finite at t=$t: $point"
            Double.NaN
          } else {
            val fVec = field.evaluate(point)
            if (!fVec.isFinite()) {
              if (failureDetail == null) failureDetail = "Vector field non-finite at t=$t, point=$point: $fVec"
              Double.NaN
            } else {
              val dot = fVec.dot(tangent)
              if (!dot.isFinite()) {
                if (failureDetail == null) failureDetail = "Dot product overflowed at t=$t"
                Double.NaN
              } else {
                dot
              }
            }
          }
        }
      },
      a = curve.tStart,
      b = curve.tEnd,
      order = order,
      subintervals = subintervals,
    )
    return propagateFailureDetail(result, failureDetail)
  }

  /** Scalar surface integral `∬_S f dS = ∬ f(r(u, v)) |r_u × r_v| du dv` (invariant under orientation reversal). */
  fun scalarSurfaceIntegral3D(
    field: ScalarField3D,
    surface: ParametricSurface3D,
    order: GaussLegendreOrder = GaussLegendreOrder.N8,
    uPanels: Int = 1,
    vPanels: Int = 1,
    stepU: Double? = null,
    stepV: Double? = null,
    scheme: DerivativeScheme = DerivativeScheme.CENTRAL_4,
  ): QuadratureResult<Double> {
    if (uPanels < 1 || vPanels < 1) {
      return QuadratureResult.Failed(MathFailure.InvalidParameters("uPanels and vPanels must be >= 1"))
    }
    if (surface.uStart == surface.uEnd || surface.vStart == surface.vEnd) {
      return QuadratureResult.Succeeded(0.0, QuadratureErrorEstimate.ExactZeroMeasure, 0)
    }

    var failureDetail: String? = null
    val result = Quadrature.integrate2D(
      f = { u, v ->
        val density = surface.evaluateAreaDensityOrNull(u, v, stepU, stepV, scheme)
        if (density == null) {
          if (failureDetail == null) failureDetail = "Surface area density undefined/non-finite at (u=$u, v=$v)"
          Double.NaN
        } else {
          val point = surface.evaluatePosition(u, v)
          if (!point.isFinite()) {
            if (failureDetail == null) failureDetail = "Surface position non-finite at (u=$u, v=$v): $point"
            Double.NaN
          } else {
            val fVal = field.evaluate(point)
            val prod = fVal * density
            if (!fVal.isFinite() || !prod.isFinite()) {
              if (failureDetail == null) failureDetail = "Scalar surface integrand non-finite at (u=$u, v=$v)"
              Double.NaN
            } else {
              prod
            }
          }
        }
      },
      xMin = surface.uStart,
      xMax = surface.uEnd,
      yMin = surface.vStart,
      yMax = surface.vEnd,
      order = order,
      xPanels = uPanels,
      yPanels = vPanels,
    )
    return propagateFailureDetail(result, failureDetail)
  }

  /**
   * Oriented surface flux integral `∬_S F · dS = ∬ F(r(u, v)) · (±(r_u × r_v)) du dv`.
   *
   * Uses the raw oriented area vector directly rather than a normalized unit normal, so coordinate
   * poles where `r_u × r_v = 0` integrate cleanly without division by zero.
   */
  fun fluxIntegral3D(
    field: VectorField3D,
    surface: ParametricSurface3D,
    order: GaussLegendreOrder = GaussLegendreOrder.N8,
    uPanels: Int = 1,
    vPanels: Int = 1,
    stepU: Double? = null,
    stepV: Double? = null,
    scheme: DerivativeScheme = DerivativeScheme.CENTRAL_4,
  ): QuadratureResult<Double> {
    if (uPanels < 1 || vPanels < 1) {
      return QuadratureResult.Failed(MathFailure.InvalidParameters("uPanels and vPanels must be >= 1"))
    }
    if (surface.uStart == surface.uEnd || surface.vStart == surface.vEnd) {
      return QuadratureResult.Succeeded(0.0, QuadratureErrorEstimate.ExactZeroMeasure, 0)
    }

    var failureDetail: String? = null
    val result = Quadrature.integrate2D(
      f = { u, v ->
        val areaVec = surface.evaluateAreaVectorOrNull(u, v, stepU, stepV, scheme)
        if (areaVec == null) {
          if (failureDetail == null) failureDetail = "Surface area vector undefined/non-finite at (u=$u, v=$v)"
          Double.NaN
        } else {
          val point = surface.evaluatePosition(u, v)
          if (!point.isFinite()) {
            if (failureDetail == null) failureDetail = "Surface position non-finite at (u=$u, v=$v): $point"
            Double.NaN
          } else {
            val fVec = field.evaluate(point)
            if (!fVec.isFinite()) {
              if (failureDetail == null) failureDetail = "Vector field non-finite at (u=$u, v=$v), point=$point: $fVec"
              Double.NaN
            } else {
              val dot = fVec.dot(areaVec)
              if (!dot.isFinite()) {
                if (failureDetail == null) failureDetail = "Flux dot product overflowed at (u=$u, v=$v)"
                Double.NaN
              } else {
                dot
              }
            }
          }
        }
      },
      xMin = surface.uStart,
      xMax = surface.uEnd,
      yMin = surface.vStart,
      yMax = surface.vEnd,
      order = order,
      xPanels = uPanels,
      yPanels = vPanels,
    )
    return propagateFailureDetail(result, failureDetail)
  }

  /** Cartesian volume integral `∭_B f(x, y, z) dx dy dz`. */
  fun volumeIntegralCartesian(
    field: ScalarField3D,
    box: Box3D,
    order: GaussLegendreOrder = GaussLegendreOrder.N8,
    xPanels: Int = 1,
    yPanels: Int = 1,
    zPanels: Int = 1,
  ): QuadratureResult<Double> {
    if (xPanels < 1 || yPanels < 1 || zPanels < 1) {
      return QuadratureResult.Failed(MathFailure.InvalidParameters("xPanels, yPanels, and zPanels must be >= 1"))
    }
    if (box.xMin == box.xMax || box.yMin == box.yMax || box.zMin == box.zMax) {
      return QuadratureResult.Succeeded(0.0, QuadratureErrorEstimate.ExactZeroMeasure, 0)
    }

    var failureDetail: String? = null
    val result = Quadrature.integrate3D(
      f = { x, y, z ->
        val value = field.evaluate(Vec3(x, y, z))
        if (!value.isFinite()) {
          if (failureDetail == null) failureDetail = "Cartesian integrand non-finite at ($x, $y, $z): $value"
          Double.NaN
        } else {
          value
        }
      },
      xMin = box.xMin,
      xMax = box.xMax,
      yMin = box.yMin,
      yMax = box.yMax,
      zMin = box.zMin,
      zMax = box.zMax,
      order = order,
      xPanels = xPanels,
      yPanels = yPanels,
      zPanels = zPanels,
    )
    return propagateFailureDetail(result, failureDetail)
  }

  /**
   * Cylindrical volume integral `∭ f(ρ, φ, z) ρ dρ dφ dz`.
   *
   * Normalizes `φ` via [MathTolerances.normalizeAzimuthRad] before constructing [CylindricalCoord]
   * so intervals such as `[0, 2π]` are supported cleanly.
   */
  fun volumeIntegralCylindrical(
    field: ScalarFieldCylindrical,
    box: CylindricalBox,
    order: GaussLegendreOrder = GaussLegendreOrder.N8,
    rhoPanels: Int = 1,
    phiPanels: Int = 1,
    zPanels: Int = 1,
  ): QuadratureResult<Double> {
    if (rhoPanels < 1 || phiPanels < 1 || zPanels < 1) {
      return QuadratureResult.Failed(MathFailure.InvalidParameters("rhoPanels, phiPanels, and zPanels must be >= 1"))
    }
    if (box.rhoMin == box.rhoMax || box.phiMin == box.phiMax || box.zMin == box.zMax) {
      return QuadratureResult.Succeeded(0.0, QuadratureErrorEstimate.ExactZeroMeasure, 0)
    }

    var failureDetail: String? = null
    val result = Quadrature.integrate3D(
      f = { rho, phi, z ->
        val jacobian = CoordinateTransforms.cylindricalScaleFactors(rho).jacobianMagnitude
        val coord = CylindricalCoord(rho = rho, phiRad = MathTolerances.normalizeAzimuthRad(phi), z = z)
        val fVal = field.evaluate(coord)
        val prod = fVal * jacobian
        if (!fVal.isFinite() || !prod.isFinite()) {
          if (failureDetail == null) failureDetail = "Cylindrical integrand non-finite at $coord (f=$fVal, J=$jacobian)"
          Double.NaN
        } else {
          prod
        }
      },
      xMin = box.rhoMin,
      xMax = box.rhoMax,
      yMin = box.phiMin,
      yMax = box.phiMax,
      zMin = box.zMin,
      zMax = box.zMax,
      order = order,
      xPanels = rhoPanels,
      yPanels = phiPanels,
      zPanels = zPanels,
    )
    return propagateFailureDetail(result, failureDetail)
  }

  /**
   * ISO 80000-2 spherical volume integral `∭ f(r, θ, φ) r² sin(θ) dr dθ dφ`.
   *
   * Normalizes `φ` via [MathTolerances.normalizeAzimuthRad] before constructing [SphericalCoord]
   * so intervals such as `[0, 2π]` are supported cleanly.
   */
  fun volumeIntegralSpherical(
    field: ScalarFieldSpherical,
    box: SphericalBox,
    order: GaussLegendreOrder = GaussLegendreOrder.N8,
    rPanels: Int = 1,
    thetaPanels: Int = 1,
    phiPanels: Int = 1,
  ): QuadratureResult<Double> {
    if (rPanels < 1 || thetaPanels < 1 || phiPanels < 1) {
      return QuadratureResult.Failed(MathFailure.InvalidParameters("rPanels, thetaPanels, and phiPanels must be >= 1"))
    }
    if (box.rMin == box.rMax || box.thetaMin == box.thetaMax || box.phiMin == box.phiMax) {
      return QuadratureResult.Succeeded(0.0, QuadratureErrorEstimate.ExactZeroMeasure, 0)
    }

    var failureDetail: String? = null
    val result = Quadrature.integrate3D(
      f = { r, theta, phi ->
        val jacobian = try {
          CoordinateTransforms.sphericalScaleFactors(r, theta).jacobianMagnitude
        } catch (e: IllegalArgumentException) {
          if (failureDetail == null) failureDetail = "Spherical Jacobian overflowed at (r=$r, theta=$theta): ${e.message}"
          return@integrate3D Double.NaN
        }
        val coord = SphericalCoord(r = r, thetaRad = theta, phiRad = MathTolerances.normalizeAzimuthRad(phi))
        val fVal = field.evaluate(coord)
        val prod = fVal * jacobian
        if (!fVal.isFinite() || !prod.isFinite()) {
          if (failureDetail == null) failureDetail = "Spherical integrand non-finite at $coord (f=$fVal, J=$jacobian)"
          Double.NaN
        } else {
          prod
        }
      },
      xMin = box.rMin,
      xMax = box.rMax,
      yMin = box.thetaMin,
      yMax = box.thetaMax,
      zMin = box.phiMin,
      zMax = box.phiMax,
      order = order,
      xPanels = rPanels,
      yPanels = thetaPanels,
      zPanels = phiPanels,
    )
    return propagateFailureDetail(result, failureDetail)
  }

  private fun propagateFailureDetail(
    result: QuadratureResult<Double>,
    detail: String?,
  ): QuadratureResult<Double> = when {
    result is QuadratureResult.Failed &&
      result.failure is MathFailure.NonFiniteEvaluation &&
      detail != null -> QuadratureResult.Failed(MathFailure.NonFiniteEvaluation(detail))
    else -> result
  }
}
