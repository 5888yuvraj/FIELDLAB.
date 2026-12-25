package com.example.physics.math

import com.example.physics.Vec2
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Pure-Kotlin numerical differential operators (`gradient`, `directionalDerivative`, `divergence`,
 * `curl`, `scalarLaplacian`, `vectorLaplacian`) across Cartesian 2D/3D, polar, cylindrical, and
 * ISO 80000-2 spherical coordinates.
 *
 * Conventions & numerical notes:
 * - All angles are in radians; spherical coordinates use ISO 80000-2 `(r, θ, φ)` with `θ` from `+Z`.
 * - Curvilinear vector fields and operator outputs use **local orthonormal** components
 *   (`PolarComponents`, `CylindricalComponents`, `SphericalComponents`), never coordinate-basis components.
 * - Curvilinear operators validate exact coordinate singularities (`r == 0`, `ρ == 0`, `θ == 0`, `θ == π`)
 *   via [CoordinateTransforms] scale factors before any division and return
 *   [DifferentialResult.Singular] honestly.
 * - Central stencils that would cross a non-periodic coordinate boundary (`r < 0`, `ρ < 0`, `θ < 0`,
 *   or `θ > π`) return [DifferentialResult.Singular] with [CurvilinearSingularity.BOUNDARY_DOMAIN]
 *   instead of clamping, mirroring, or extrapolating. Periodic angular coordinates (`θ` in polar,
 *   `φ` in cylindrical/spherical) wrap via [MathTolerances.normalizeAzimuthRad].
 * - Equivalent expanded product-rule forms are used for radial/polar divergence, curl, and Laplacian
 *   terms (e.g., `(1/r) ∂(r ∂f/∂r)/∂r = ∂²f/∂r² + (1/r) ∂f/∂r`) so stencils remain single-radius
 *   and avoid nested finite-difference roundoff amplification.
 * - For polar 2D scalar curl, the mathematically exact orthonormal formula is used:
 *   `C_z = (1/r)[∂(r A_θ)/∂r - ∂A_r/∂θ] = ∂A_θ/∂r + A_θ/r - (1/r)∂A_r/∂θ`
 *   (matching the `z`-component of cylindrical curl, without an erroneous extra `1/r` factor).
 * - Never substitutes `0.0` for singular, invalid-direction, or non-finite evaluations.
 */
object VectorDifferentialOperators {

  // region Cartesian 2D

  /** Estimates the Cartesian 2D gradient `∇f = (∂f/∂x, ∂f/∂y)`. */
  fun gradient2D(
    field: ScalarField2D,
    point: Vec2,
    stepX: Double? = null,
    stepY: Double? = null,
    scheme: DerivativeScheme = DerivativeScheme.CENTRAL_4,
  ): DifferentialResult<Vec2> {
    if (!point.isFinite()) return DifferentialResult.NonFiniteEvaluation
    val gx = FiniteDifference.partialX(field::evaluate, point, stepX, scheme)
      ?: return DifferentialResult.NonFiniteEvaluation
    val gy = FiniteDifference.partialY(field::evaluate, point, stepY, scheme)
      ?: return DifferentialResult.NonFiniteEvaluation
    val result = Vec2(gx, gy)
    return if (result.isFinite()) DifferentialResult.Defined(result) else DifferentialResult.NonFiniteEvaluation
  }

  /**
   * Estimates the Cartesian 2D directional derivative `D_û f = ∇f · û`, where [direction] is
   * interpreted in **Cartesian** `(x, y)` coordinates and normalized via [normalizedOrNull].
   */
  fun directionalDerivative2D(
    field: ScalarField2D,
    point: Vec2,
    direction: Vec2,
    stepX: Double? = null,
    stepY: Double? = null,
    scheme: DerivativeScheme = DerivativeScheme.CENTRAL_4,
  ): DifferentialResult<Double> {
    val unit = direction.normalizedOrNull() ?: return DifferentialResult.InvalidDirection
    return when (val grad = gradient2D(field, point, stepX, stepY, scheme)) {
      is DifferentialResult.Defined -> {
        val value = grad.value.dot(unit)
        if (value.isFinite()) DifferentialResult.Defined(MathTolerances.canonicalizeZero(value))
        else DifferentialResult.NonFiniteEvaluation
      }
      is DifferentialResult.Singular -> grad
      DifferentialResult.NonFiniteEvaluation -> DifferentialResult.NonFiniteEvaluation
      DifferentialResult.InvalidDirection -> DifferentialResult.InvalidDirection
    }
  }

  /** Estimates the Cartesian 2D divergence `∇ · F = ∂Fx/∂x + ∂Fy/∂y`. */
  fun divergence2D(
    field: VectorField2D,
    point: Vec2,
    stepX: Double? = null,
    stepY: Double? = null,
    scheme: DerivativeScheme = DerivativeScheme.CENTRAL_4,
  ): DifferentialResult<Double> {
    if (!point.isFinite()) return DifferentialResult.NonFiniteEvaluation
    val dFxDx = FiniteDifference.partialX({ p -> field.evaluate(p).x }, point, stepX, scheme)
      ?: return DifferentialResult.NonFiniteEvaluation
    val dFyDy = FiniteDifference.partialY({ p -> field.evaluate(p).y }, point, stepY, scheme)
      ?: return DifferentialResult.NonFiniteEvaluation
    val value = dFxDx + dFyDy
    return if (value.isFinite()) DifferentialResult.Defined(MathTolerances.canonicalizeZero(value))
    else DifferentialResult.NonFiniteEvaluation
  }

  /** Estimates the 2D scalar curl `(∇ × F)_z = ∂Fy/∂x − ∂Fx/∂y`. */
  fun curl2DScalar(
    field: VectorField2D,
    point: Vec2,
    stepX: Double? = null,
    stepY: Double? = null,
    scheme: DerivativeScheme = DerivativeScheme.CENTRAL_4,
  ): DifferentialResult<Double> {
    if (!point.isFinite()) return DifferentialResult.NonFiniteEvaluation
    val dFyDx = FiniteDifference.partialX({ p -> field.evaluate(p).y }, point, stepX, scheme)
      ?: return DifferentialResult.NonFiniteEvaluation
    val dFxDy = FiniteDifference.partialY({ p -> field.evaluate(p).x }, point, stepY, scheme)
      ?: return DifferentialResult.NonFiniteEvaluation
    val value = dFyDx - dFxDy
    return if (value.isFinite()) DifferentialResult.Defined(MathTolerances.canonicalizeZero(value))
    else DifferentialResult.NonFiniteEvaluation
  }

  /** Estimates the Cartesian 2D scalar Laplacian `∇²f = ∂²f/∂x² + ∂²f/∂y²`. */
  fun scalarLaplacian2D(
    field: ScalarField2D,
    point: Vec2,
    stepX: Double? = null,
    stepY: Double? = null,
    scheme: DerivativeScheme = DerivativeScheme.CENTRAL_4,
  ): DifferentialResult<Double> {
    if (!point.isFinite()) return DifferentialResult.NonFiniteEvaluation
    val d2x = FiniteDifference.secondPartial(field::evaluate, point, Axis2D.X, Axis2D.X, stepX, stepX, scheme)
      ?: return DifferentialResult.NonFiniteEvaluation
    val d2y = FiniteDifference.secondPartial(field::evaluate, point, Axis2D.Y, Axis2D.Y, stepY, stepY, scheme)
      ?: return DifferentialResult.NonFiniteEvaluation
    val value = d2x + d2y
    return if (value.isFinite()) DifferentialResult.Defined(MathTolerances.canonicalizeZero(value))
    else DifferentialResult.NonFiniteEvaluation
  }

  /** Estimates the Cartesian 2D vector Laplacian component-wise: `∇²F = (∇²Fx, ∇²Fy)`. */
  fun vectorLaplacian2D(
    field: VectorField2D,
    point: Vec2,
    stepX: Double? = null,
    stepY: Double? = null,
    scheme: DerivativeScheme = DerivativeScheme.CENTRAL_4,
  ): DifferentialResult<Vec2> {
    val lx = scalarLaplacian2D({ p -> field.evaluate(p).x }, point, stepX, stepY, scheme)
    if (lx !is DifferentialResult.Defined) return propagateFailure(lx)
    val ly = scalarLaplacian2D({ p -> field.evaluate(p).y }, point, stepX, stepY, scheme)
    if (ly !is DifferentialResult.Defined) return propagateFailure(ly)
    val result = Vec2(lx.value, ly.value)
    return if (result.isFinite()) DifferentialResult.Defined(result) else DifferentialResult.NonFiniteEvaluation
  }

  // endregion

  // region Cartesian 3D

  /** Estimates the Cartesian 3D gradient `∇f = (∂f/∂x, ∂f/∂y, ∂f/∂z)`. */
  fun gradient3D(
    field: ScalarField3D,
    point: Vec3,
    stepX: Double? = null,
    stepY: Double? = null,
    stepZ: Double? = null,
    scheme: DerivativeScheme = DerivativeScheme.CENTRAL_4,
  ): DifferentialResult<Vec3> {
    if (!point.isFinite()) return DifferentialResult.NonFiniteEvaluation
    val gx = FiniteDifference.partialX(field::evaluate, point, stepX, scheme)
      ?: return DifferentialResult.NonFiniteEvaluation
    val gy = FiniteDifference.partialY(field::evaluate, point, stepY, scheme)
      ?: return DifferentialResult.NonFiniteEvaluation
    val gz = FiniteDifference.partialZ(field::evaluate, point, stepZ, scheme)
      ?: return DifferentialResult.NonFiniteEvaluation
    val result = Vec3(gx, gy, gz)
    return if (result.isFinite()) DifferentialResult.Defined(result) else DifferentialResult.NonFiniteEvaluation
  }

  /**
   * Estimates the Cartesian 3D directional derivative `D_û f = ∇f · û`, where [direction] is
   * interpreted in **Cartesian** `(x, y, z)` coordinates and normalized via [Vec3.normalizedOrNull].
   */
  fun directionalDerivative3D(
    field: ScalarField3D,
    point: Vec3,
    direction: Vec3,
    stepX: Double? = null,
    stepY: Double? = null,
    stepZ: Double? = null,
    scheme: DerivativeScheme = DerivativeScheme.CENTRAL_4,
  ): DifferentialResult<Double> {
    val unit = direction.normalizedOrNull() ?: return DifferentialResult.InvalidDirection
    return when (val grad = gradient3D(field, point, stepX, stepY, stepZ, scheme)) {
      is DifferentialResult.Defined -> {
        val value = grad.value.dot(unit)
        if (value.isFinite()) DifferentialResult.Defined(MathTolerances.canonicalizeZero(value))
        else DifferentialResult.NonFiniteEvaluation
      }
      is DifferentialResult.Singular -> grad
      DifferentialResult.NonFiniteEvaluation -> DifferentialResult.NonFiniteEvaluation
      DifferentialResult.InvalidDirection -> DifferentialResult.InvalidDirection
    }
  }

  /** Estimates the Cartesian 3D divergence `∇ · F = ∂Fx/∂x + ∂Fy/∂y + ∂Fz/∂z`. */
  fun divergence3D(
    field: VectorField3D,
    point: Vec3,
    stepX: Double? = null,
    stepY: Double? = null,
    stepZ: Double? = null,
    scheme: DerivativeScheme = DerivativeScheme.CENTRAL_4,
  ): DifferentialResult<Double> {
    if (!point.isFinite()) return DifferentialResult.NonFiniteEvaluation
    val dFxDx = FiniteDifference.partialX({ p -> field.evaluate(p).x }, point, stepX, scheme)
      ?: return DifferentialResult.NonFiniteEvaluation
    val dFyDy = FiniteDifference.partialY({ p -> field.evaluate(p).y }, point, stepY, scheme)
      ?: return DifferentialResult.NonFiniteEvaluation
    val dFzDz = FiniteDifference.partialZ({ p -> field.evaluate(p).z }, point, stepZ, scheme)
      ?: return DifferentialResult.NonFiniteEvaluation
    val value = dFxDx + dFyDy + dFzDz
    return if (value.isFinite()) DifferentialResult.Defined(MathTolerances.canonicalizeZero(value))
    else DifferentialResult.NonFiniteEvaluation
  }

  /** Estimates the Cartesian 3D curl `∇ × F = (∂Fz/∂y − ∂Fy/∂z, ∂Fx/∂z − ∂Fz/∂x, ∂Fy/∂x − ∂Fx/∂y)`. */
  fun curl3D(
    field: VectorField3D,
    point: Vec3,
    stepX: Double? = null,
    stepY: Double? = null,
    stepZ: Double? = null,
    scheme: DerivativeScheme = DerivativeScheme.CENTRAL_4,
  ): DifferentialResult<Vec3> {
    if (!point.isFinite()) return DifferentialResult.NonFiniteEvaluation
    val dFzDy = FiniteDifference.partialY({ p -> field.evaluate(p).z }, point, stepY, scheme)
      ?: return DifferentialResult.NonFiniteEvaluation
    val dFyDz = FiniteDifference.partialZ({ p -> field.evaluate(p).y }, point, stepZ, scheme)
      ?: return DifferentialResult.NonFiniteEvaluation
    val dFxDz = FiniteDifference.partialZ({ p -> field.evaluate(p).x }, point, stepZ, scheme)
      ?: return DifferentialResult.NonFiniteEvaluation
    val dFzDx = FiniteDifference.partialX({ p -> field.evaluate(p).z }, point, stepX, scheme)
      ?: return DifferentialResult.NonFiniteEvaluation
    val dFyDx = FiniteDifference.partialX({ p -> field.evaluate(p).y }, point, stepX, scheme)
      ?: return DifferentialResult.NonFiniteEvaluation
    val dFxDy = FiniteDifference.partialY({ p -> field.evaluate(p).x }, point, stepY, scheme)
      ?: return DifferentialResult.NonFiniteEvaluation
    val result = Vec3(
      x = MathTolerances.canonicalizeZero(dFzDy - dFyDz),
      y = MathTolerances.canonicalizeZero(dFxDz - dFzDx),
      z = MathTolerances.canonicalizeZero(dFyDx - dFxDy),
    )
    return if (result.isFinite()) DifferentialResult.Defined(result) else DifferentialResult.NonFiniteEvaluation
  }

  /** Estimates the Cartesian 3D scalar Laplacian `∇²f = ∂²f/∂x² + ∂²f/∂y² + ∂²f/∂z²`. */
  fun scalarLaplacian3D(
    field: ScalarField3D,
    point: Vec3,
    stepX: Double? = null,
    stepY: Double? = null,
    stepZ: Double? = null,
    scheme: DerivativeScheme = DerivativeScheme.CENTRAL_4,
  ): DifferentialResult<Double> {
    if (!point.isFinite()) return DifferentialResult.NonFiniteEvaluation
    val d2x = FiniteDifference.secondPartial(field::evaluate, point, Axis3D.X, Axis3D.X, stepX, stepX, scheme)
      ?: return DifferentialResult.NonFiniteEvaluation
    val d2y = FiniteDifference.secondPartial(field::evaluate, point, Axis3D.Y, Axis3D.Y, stepY, stepY, scheme)
      ?: return DifferentialResult.NonFiniteEvaluation
    val d2z = FiniteDifference.secondPartial(field::evaluate, point, Axis3D.Z, Axis3D.Z, stepZ, stepZ, scheme)
      ?: return DifferentialResult.NonFiniteEvaluation
    val value = d2x + d2y + d2z
    return if (value.isFinite()) DifferentialResult.Defined(MathTolerances.canonicalizeZero(value))
    else DifferentialResult.NonFiniteEvaluation
  }

  /** Estimates the Cartesian 3D vector Laplacian component-wise: `∇²F = (∇²Fx, ∇²Fy, ∇²Fz)`. */
  fun vectorLaplacian3D(
    field: VectorField3D,
    point: Vec3,
    stepX: Double? = null,
    stepY: Double? = null,
    stepZ: Double? = null,
    scheme: DerivativeScheme = DerivativeScheme.CENTRAL_4,
  ): DifferentialResult<Vec3> {
    val lx = scalarLaplacian3D({ p -> field.evaluate(p).x }, point, stepX, stepY, stepZ, scheme)
    if (lx !is DifferentialResult.Defined) return propagateFailure(lx)
    val ly = scalarLaplacian3D({ p -> field.evaluate(p).y }, point, stepX, stepY, stepZ, scheme)
    if (ly !is DifferentialResult.Defined) return propagateFailure(ly)
    val lz = scalarLaplacian3D({ p -> field.evaluate(p).z }, point, stepX, stepY, stepZ, scheme)
    if (lz !is DifferentialResult.Defined) return propagateFailure(lz)
    val result = Vec3(lx.value, ly.value, lz.value)
    return if (result.isFinite()) DifferentialResult.Defined(result) else DifferentialResult.NonFiniteEvaluation
  }

  // endregion

  // region Polar (local orthonormal components: r, theta)

  /** Estimates the polar gradient `∇f = (∂f/∂r, (1/r) ∂f/∂θ)` in local orthonormal components. */
  fun polarGradient(
    field: ScalarFieldPolar,
    coord: PolarCoord,
    stepR: Double? = null,
    stepTheta: Double? = null,
    scheme: DerivativeScheme = DerivativeScheme.CENTRAL_4,
  ): DifferentialResult<PolarComponents> {
    val scale = CoordinateTransforms.polarScaleFactors(coord)
    if (scale.isSingular) return DifferentialResult.Singular(CurvilinearSingularity.ORIGIN)
    val hR = FiniteDifference.resolveFirstStep(coord.r, stepR, scheme)
      ?: return DifferentialResult.NonFiniteEvaluation
    val hT = FiniteDifference.resolveFirstStep(coord.thetaRad, stepTheta, scheme)
      ?: return DifferentialResult.NonFiniteEvaluation
    if (!isNonNegativeStencilValid(coord.r, hR, scheme)) {
      return DifferentialResult.Singular(CurvilinearSingularity.BOUNDARY_DOMAIN)
    }

    val dfDr = FiniteDifference.firstDerivative(
      { r -> field.evaluate(PolarCoord(r, coord.thetaRad)) }, coord.r, hR, scheme,
    ) ?: return DifferentialResult.NonFiniteEvaluation
    val dfDt = FiniteDifference.firstDerivative(
      { t -> field.evaluate(PolarCoord(coord.r, MathTolerances.normalizeAzimuthRad(t))) }, coord.thetaRad, hT, scheme,
    ) ?: return DifferentialResult.NonFiniteEvaluation

    val result = PolarComponents(
      r = dfDr,
      theta = MathTolerances.canonicalizeZero(dfDt / scale.hTheta),
    )
    return if (result.isFinite()) DifferentialResult.Defined(result) else DifferentialResult.NonFiniteEvaluation
  }

  /**
   * Estimates the polar divergence `∇ · A = (1/r) ∂(r A_r)/∂r + (1/r) ∂A_θ/∂θ`
   * (evaluated via the equivalent single-radius expansion `∂A_r/∂r + A_r/r + (1/r) ∂A_θ/∂θ`).
   */
  fun polarDivergence(
    field: VectorFieldPolar,
    coord: PolarCoord,
    stepR: Double? = null,
    stepTheta: Double? = null,
    scheme: DerivativeScheme = DerivativeScheme.CENTRAL_4,
  ): DifferentialResult<Double> {
    val scale = CoordinateTransforms.polarScaleFactors(coord)
    if (scale.isSingular) return DifferentialResult.Singular(CurvilinearSingularity.ORIGIN)
    val hR = FiniteDifference.resolveFirstStep(coord.r, stepR, scheme)
      ?: return DifferentialResult.NonFiniteEvaluation
    val hT = FiniteDifference.resolveFirstStep(coord.thetaRad, stepTheta, scheme)
      ?: return DifferentialResult.NonFiniteEvaluation
    if (!isNonNegativeStencilValid(coord.r, hR, scheme)) {
      return DifferentialResult.Singular(CurvilinearSingularity.BOUNDARY_DOMAIN)
    }

    val center = field.evaluate(coord)
    if (!center.isFinite()) return DifferentialResult.NonFiniteEvaluation
    val dArDr = FiniteDifference.firstDerivative(
      { r -> field.evaluate(PolarCoord(r, coord.thetaRad)).r }, coord.r, hR, scheme,
    ) ?: return DifferentialResult.NonFiniteEvaluation
    val dAtDt = FiniteDifference.firstDerivative(
      { t -> field.evaluate(PolarCoord(coord.r, MathTolerances.normalizeAzimuthRad(t))).theta }, coord.thetaRad, hT, scheme,
    ) ?: return DifferentialResult.NonFiniteEvaluation

    val value = dArDr + (center.r + dAtDt) / scale.hTheta
    return if (value.isFinite()) DifferentialResult.Defined(MathTolerances.canonicalizeZero(value))
    else DifferentialResult.NonFiniteEvaluation
  }

  /**
   * Estimates the polar 2D scalar curl `C_z = (1/r)[∂(r A_θ)/∂r − ∂A_r/∂θ]`
   * (equivalently `∂A_θ/∂r + A_θ/r − (1/r)∂A_r/∂θ`).
   */
  fun polarCurlScalar(
    field: VectorFieldPolar,
    coord: PolarCoord,
    stepR: Double? = null,
    stepTheta: Double? = null,
    scheme: DerivativeScheme = DerivativeScheme.CENTRAL_4,
  ): DifferentialResult<Double> {
    val scale = CoordinateTransforms.polarScaleFactors(coord)
    if (scale.isSingular) return DifferentialResult.Singular(CurvilinearSingularity.ORIGIN)
    val hR = FiniteDifference.resolveFirstStep(coord.r, stepR, scheme)
      ?: return DifferentialResult.NonFiniteEvaluation
    val hT = FiniteDifference.resolveFirstStep(coord.thetaRad, stepTheta, scheme)
      ?: return DifferentialResult.NonFiniteEvaluation
    if (!isNonNegativeStencilValid(coord.r, hR, scheme)) {
      return DifferentialResult.Singular(CurvilinearSingularity.BOUNDARY_DOMAIN)
    }

    val center = field.evaluate(coord)
    if (!center.isFinite()) return DifferentialResult.NonFiniteEvaluation
    val dAtDr = FiniteDifference.firstDerivative(
      { r -> field.evaluate(PolarCoord(r, coord.thetaRad)).theta }, coord.r, hR, scheme,
    ) ?: return DifferentialResult.NonFiniteEvaluation
    val dArDt = FiniteDifference.firstDerivative(
      { t -> field.evaluate(PolarCoord(coord.r, MathTolerances.normalizeAzimuthRad(t))).r }, coord.thetaRad, hT, scheme,
    ) ?: return DifferentialResult.NonFiniteEvaluation

    val value = dAtDr + (center.theta - dArDt) / scale.hTheta
    return if (value.isFinite()) DifferentialResult.Defined(MathTolerances.canonicalizeZero(value))
    else DifferentialResult.NonFiniteEvaluation
  }

  /**
   * Estimates the polar scalar Laplacian `∇²f = (1/r) ∂(r ∂f/∂r)/∂r + (1/r²) ∂²f/∂θ²`
   * (evaluated via the equivalent single-radius expansion `∂²f/∂r² + (1/r)∂f/∂r + (1/r²)∂²f/∂θ²`).
   */
  fun polarScalarLaplacian(
    field: ScalarFieldPolar,
    coord: PolarCoord,
    stepR: Double? = null,
    stepTheta: Double? = null,
    scheme: DerivativeScheme = DerivativeScheme.CENTRAL_4,
  ): DifferentialResult<Double> {
    val scale = CoordinateTransforms.polarScaleFactors(coord)
    if (scale.isSingular) return DifferentialResult.Singular(CurvilinearSingularity.ORIGIN)
    val hR = FiniteDifference.resolveSecondStep(coord.r, stepR, scheme)
      ?: return DifferentialResult.NonFiniteEvaluation
    val hT = FiniteDifference.resolveSecondStep(coord.thetaRad, stepTheta, scheme)
      ?: return DifferentialResult.NonFiniteEvaluation
    if (!isNonNegativeStencilValid(coord.r, hR, scheme)) {
      return DifferentialResult.Singular(CurvilinearSingularity.BOUNDARY_DOMAIN)
    }

    val fR = { r: Double -> field.evaluate(PolarCoord(r, coord.thetaRad)) }
    val fT = { t: Double -> field.evaluate(PolarCoord(coord.r, MathTolerances.normalizeAzimuthRad(t))) }
    val dfDr = FiniteDifference.firstDerivative(fR, coord.r, hR, scheme)
      ?: return DifferentialResult.NonFiniteEvaluation
    val d2fDr2 = FiniteDifference.secondDerivative(fR, coord.r, hR, scheme)
      ?: return DifferentialResult.NonFiniteEvaluation
    val d2fDt2 = FiniteDifference.secondDerivative(fT, coord.thetaRad, hT, scheme)
      ?: return DifferentialResult.NonFiniteEvaluation

    val value = d2fDr2 + (dfDr + d2fDt2 / scale.hTheta) / scale.hTheta
    return if (value.isFinite()) DifferentialResult.Defined(MathTolerances.canonicalizeZero(value))
    else DifferentialResult.NonFiniteEvaluation
  }

  // endregion

  // region Cylindrical (local orthonormal components: rho, phi, z)

  /** Estimates the cylindrical gradient `∇f = (∂f/∂ρ, (1/ρ)∂f/∂φ, ∂f/∂z)`. */
  fun cylindricalGradient(
    field: ScalarFieldCylindrical,
    coord: CylindricalCoord,
    stepRho: Double? = null,
    stepPhi: Double? = null,
    stepZ: Double? = null,
    scheme: DerivativeScheme = DerivativeScheme.CENTRAL_4,
  ): DifferentialResult<CylindricalComponents> {
    val scale = CoordinateTransforms.cylindricalScaleFactors(coord)
    if (scale.isSingular) return DifferentialResult.Singular(CurvilinearSingularity.ON_Z_AXIS)
    val hRho = FiniteDifference.resolveFirstStep(coord.rho, stepRho, scheme)
      ?: return DifferentialResult.NonFiniteEvaluation
    val hPhi = FiniteDifference.resolveFirstStep(coord.phiRad, stepPhi, scheme)
      ?: return DifferentialResult.NonFiniteEvaluation
    val hZ = FiniteDifference.resolveFirstStep(coord.z, stepZ, scheme)
      ?: return DifferentialResult.NonFiniteEvaluation
    if (!isNonNegativeStencilValid(coord.rho, hRho, scheme)) {
      return DifferentialResult.Singular(CurvilinearSingularity.BOUNDARY_DOMAIN)
    }

    val dfDrho = FiniteDifference.firstDerivative(
      { rho -> field.evaluate(CylindricalCoord(rho, coord.phiRad, coord.z)) }, coord.rho, hRho, scheme,
    ) ?: return DifferentialResult.NonFiniteEvaluation
    val dfDphi = FiniteDifference.firstDerivative(
      { phi -> field.evaluate(CylindricalCoord(coord.rho, MathTolerances.normalizeAzimuthRad(phi), coord.z)) },
      coord.phiRad, hPhi, scheme,
    ) ?: return DifferentialResult.NonFiniteEvaluation
    val dfDz = FiniteDifference.firstDerivative(
      { z -> field.evaluate(CylindricalCoord(coord.rho, coord.phiRad, z)) }, coord.z, hZ, scheme,
    ) ?: return DifferentialResult.NonFiniteEvaluation

    val result = CylindricalComponents(
      rho = dfDrho,
      phi = MathTolerances.canonicalizeZero(dfDphi / scale.hPhi),
      z = dfDz,
    )
    return if (result.isFinite()) DifferentialResult.Defined(result) else DifferentialResult.NonFiniteEvaluation
  }

  /**
   * Estimates the cylindrical divergence `∇ · A = (1/ρ)∂(ρ A_ρ)/∂ρ + (1/ρ)∂A_φ/∂φ + ∂A_z/∂z`
   * (evaluated via the equivalent single-radius expansion `∂A_ρ/∂ρ + A_ρ/ρ + (1/ρ)∂A_φ/∂φ + ∂A_z/∂z`).
   */
  fun cylindricalDivergence(
    field: VectorFieldCylindrical,
    coord: CylindricalCoord,
    stepRho: Double? = null,
    stepPhi: Double? = null,
    stepZ: Double? = null,
    scheme: DerivativeScheme = DerivativeScheme.CENTRAL_4,
  ): DifferentialResult<Double> {
    val scale = CoordinateTransforms.cylindricalScaleFactors(coord)
    if (scale.isSingular) return DifferentialResult.Singular(CurvilinearSingularity.ON_Z_AXIS)
    val hRho = FiniteDifference.resolveFirstStep(coord.rho, stepRho, scheme)
      ?: return DifferentialResult.NonFiniteEvaluation
    val hPhi = FiniteDifference.resolveFirstStep(coord.phiRad, stepPhi, scheme)
      ?: return DifferentialResult.NonFiniteEvaluation
    val hZ = FiniteDifference.resolveFirstStep(coord.z, stepZ, scheme)
      ?: return DifferentialResult.NonFiniteEvaluation
    if (!isNonNegativeStencilValid(coord.rho, hRho, scheme)) {
      return DifferentialResult.Singular(CurvilinearSingularity.BOUNDARY_DOMAIN)
    }

    val center = field.evaluate(coord)
    if (!center.isFinite()) return DifferentialResult.NonFiniteEvaluation
    val dArhoDrho = FiniteDifference.firstDerivative(
      { rho -> field.evaluate(CylindricalCoord(rho, coord.phiRad, coord.z)).rho }, coord.rho, hRho, scheme,
    ) ?: return DifferentialResult.NonFiniteEvaluation
    val dAphiDphi = FiniteDifference.firstDerivative(
      { phi -> field.evaluate(CylindricalCoord(coord.rho, MathTolerances.normalizeAzimuthRad(phi), coord.z)).phi },
      coord.phiRad, hPhi, scheme,
    ) ?: return DifferentialResult.NonFiniteEvaluation
    val dAzDz = FiniteDifference.firstDerivative(
      { z -> field.evaluate(CylindricalCoord(coord.rho, coord.phiRad, z)).z }, coord.z, hZ, scheme,
    ) ?: return DifferentialResult.NonFiniteEvaluation

    val value = dArhoDrho + (center.rho + dAphiDphi) / scale.hPhi + dAzDz
    return if (value.isFinite()) DifferentialResult.Defined(MathTolerances.canonicalizeZero(value))
    else DifferentialResult.NonFiniteEvaluation
  }

  /**
   * Estimates the cylindrical curl in local orthonormal components `(ρ, φ, z)`:
   * - `C_ρ = (1/ρ)∂A_z/∂φ − ∂A_φ/∂z`
   * - `C_φ = ∂A_ρ/∂z − ∂A_z/∂ρ`
   * - `C_z = (1/ρ)[∂(ρ A_φ)/∂ρ − ∂A_ρ/∂φ] = ∂A_φ/∂ρ + A_φ/ρ − (1/ρ)∂A_ρ/∂φ`
   */
  fun cylindricalCurl(
    field: VectorFieldCylindrical,
    coord: CylindricalCoord,
    stepRho: Double? = null,
    stepPhi: Double? = null,
    stepZ: Double? = null,
    scheme: DerivativeScheme = DerivativeScheme.CENTRAL_4,
  ): DifferentialResult<CylindricalComponents> {
    val scale = CoordinateTransforms.cylindricalScaleFactors(coord)
    if (scale.isSingular) return DifferentialResult.Singular(CurvilinearSingularity.ON_Z_AXIS)
    val hRho = FiniteDifference.resolveFirstStep(coord.rho, stepRho, scheme)
      ?: return DifferentialResult.NonFiniteEvaluation
    val hPhi = FiniteDifference.resolveFirstStep(coord.phiRad, stepPhi, scheme)
      ?: return DifferentialResult.NonFiniteEvaluation
    val hZ = FiniteDifference.resolveFirstStep(coord.z, stepZ, scheme)
      ?: return DifferentialResult.NonFiniteEvaluation
    if (!isNonNegativeStencilValid(coord.rho, hRho, scheme)) {
      return DifferentialResult.Singular(CurvilinearSingularity.BOUNDARY_DOMAIN)
    }

    val center = field.evaluate(coord)
    if (!center.isFinite()) return DifferentialResult.NonFiniteEvaluation
    val dAzDphi = FiniteDifference.firstDerivative(
      { phi -> field.evaluate(CylindricalCoord(coord.rho, MathTolerances.normalizeAzimuthRad(phi), coord.z)).z },
      coord.phiRad, hPhi, scheme,
    ) ?: return DifferentialResult.NonFiniteEvaluation
    val dAphiDz = FiniteDifference.firstDerivative(
      { z -> field.evaluate(CylindricalCoord(coord.rho, coord.phiRad, z)).phi }, coord.z, hZ, scheme,
    ) ?: return DifferentialResult.NonFiniteEvaluation
    val dArhoDz = FiniteDifference.firstDerivative(
      { z -> field.evaluate(CylindricalCoord(coord.rho, coord.phiRad, z)).rho }, coord.z, hZ, scheme,
    ) ?: return DifferentialResult.NonFiniteEvaluation
    val dAzDrho = FiniteDifference.firstDerivative(
      { rho -> field.evaluate(CylindricalCoord(rho, coord.phiRad, coord.z)).z }, coord.rho, hRho, scheme,
    ) ?: return DifferentialResult.NonFiniteEvaluation
    val dAphiDrho = FiniteDifference.firstDerivative(
      { rho -> field.evaluate(CylindricalCoord(rho, coord.phiRad, coord.z)).phi }, coord.rho, hRho, scheme,
    ) ?: return DifferentialResult.NonFiniteEvaluation
    val dArhoDphi = FiniteDifference.firstDerivative(
      { phi -> field.evaluate(CylindricalCoord(coord.rho, MathTolerances.normalizeAzimuthRad(phi), coord.z)).rho },
      coord.phiRad, hPhi, scheme,
    ) ?: return DifferentialResult.NonFiniteEvaluation

    val result = CylindricalComponents(
      rho = MathTolerances.canonicalizeZero(dAzDphi / scale.hPhi - dAphiDz),
      phi = MathTolerances.canonicalizeZero(dArhoDz - dAzDrho),
      z = MathTolerances.canonicalizeZero(dAphiDrho + (center.phi - dArhoDphi) / scale.hPhi),
    )
    return if (result.isFinite()) DifferentialResult.Defined(result) else DifferentialResult.NonFiniteEvaluation
  }

  /**
   * Estimates the cylindrical scalar Laplacian
   * `∇²f = (1/ρ)∂(ρ ∂f/∂ρ)/∂ρ + (1/ρ²)∂²f/∂φ² + ∂²f/∂z²`
   * (evaluated via the equivalent single-radius expansion
   * `∂²f/∂ρ² + (1/ρ)∂f/∂ρ + (1/ρ²)∂²f/∂φ² + ∂²f/∂z²`).
   */
  fun cylindricalScalarLaplacian(
    field: ScalarFieldCylindrical,
    coord: CylindricalCoord,
    stepRho: Double? = null,
    stepPhi: Double? = null,
    stepZ: Double? = null,
    scheme: DerivativeScheme = DerivativeScheme.CENTRAL_4,
  ): DifferentialResult<Double> {
    val scale = CoordinateTransforms.cylindricalScaleFactors(coord)
    if (scale.isSingular) return DifferentialResult.Singular(CurvilinearSingularity.ON_Z_AXIS)
    val hRho = FiniteDifference.resolveSecondStep(coord.rho, stepRho, scheme)
      ?: return DifferentialResult.NonFiniteEvaluation
    val hPhi = FiniteDifference.resolveSecondStep(coord.phiRad, stepPhi, scheme)
      ?: return DifferentialResult.NonFiniteEvaluation
    val hZ = FiniteDifference.resolveSecondStep(coord.z, stepZ, scheme)
      ?: return DifferentialResult.NonFiniteEvaluation
    if (!isNonNegativeStencilValid(coord.rho, hRho, scheme)) {
      return DifferentialResult.Singular(CurvilinearSingularity.BOUNDARY_DOMAIN)
    }

    val fRho = { rho: Double -> field.evaluate(CylindricalCoord(rho, coord.phiRad, coord.z)) }
    val fPhi = { phi: Double ->
      field.evaluate(CylindricalCoord(coord.rho, MathTolerances.normalizeAzimuthRad(phi), coord.z))
    }
    val fZ = { z: Double -> field.evaluate(CylindricalCoord(coord.rho, coord.phiRad, z)) }

    val dfDrho = FiniteDifference.firstDerivative(fRho, coord.rho, hRho, scheme)
      ?: return DifferentialResult.NonFiniteEvaluation
    val d2fDrho2 = FiniteDifference.secondDerivative(fRho, coord.rho, hRho, scheme)
      ?: return DifferentialResult.NonFiniteEvaluation
    val d2fDphi2 = FiniteDifference.secondDerivative(fPhi, coord.phiRad, hPhi, scheme)
      ?: return DifferentialResult.NonFiniteEvaluation
    val d2fDz2 = FiniteDifference.secondDerivative(fZ, coord.z, hZ, scheme)
      ?: return DifferentialResult.NonFiniteEvaluation

    val value = d2fDrho2 + (dfDrho + d2fDphi2 / scale.hPhi) / scale.hPhi + d2fDz2
    return if (value.isFinite()) DifferentialResult.Defined(MathTolerances.canonicalizeZero(value))
    else DifferentialResult.NonFiniteEvaluation
  }

  // endregion

  // region Spherical ISO 80000-2 (local orthonormal components: r, theta, phi)

  /**
   * Estimates the ISO 80000-2 spherical gradient
   * `∇f = (∂f/∂r, (1/r)∂f/∂θ, (1/(r sin θ))∂f/∂φ)`.
   */
  fun sphericalGradient(
    field: ScalarFieldSpherical,
    coord: SphericalCoord,
    stepR: Double? = null,
    stepTheta: Double? = null,
    stepPhi: Double? = null,
    scheme: DerivativeScheme = DerivativeScheme.CENTRAL_4,
  ): DifferentialResult<SphericalComponents> {
    val singularity = sphericalPointSingularity(coord)
    if (singularity != null) return DifferentialResult.Singular(singularity)
    val scale = CoordinateTransforms.sphericalScaleFactors(coord)
    if (scale.hPhi == 0.0 || !scale.hPhi.isFinite()) return DifferentialResult.NonFiniteEvaluation

    val hR = FiniteDifference.resolveFirstStep(coord.r, stepR, scheme)
      ?: return DifferentialResult.NonFiniteEvaluation
    val hT = FiniteDifference.resolveFirstStep(coord.thetaRad, stepTheta, scheme)
      ?: return DifferentialResult.NonFiniteEvaluation
    val hP = FiniteDifference.resolveFirstStep(coord.phiRad, stepPhi, scheme)
      ?: return DifferentialResult.NonFiniteEvaluation
    if (!isNonNegativeStencilValid(coord.r, hR, scheme) || !isPolarAngleStencilValid(coord.thetaRad, hT, scheme)) {
      return DifferentialResult.Singular(CurvilinearSingularity.BOUNDARY_DOMAIN)
    }

    val dfDr = FiniteDifference.firstDerivative(
      { r -> field.evaluate(SphericalCoord(r, coord.thetaRad, coord.phiRad)) }, coord.r, hR, scheme,
    ) ?: return DifferentialResult.NonFiniteEvaluation
    val dfDt = FiniteDifference.firstDerivative(
      { t -> field.evaluate(SphericalCoord(coord.r, t, coord.phiRad)) }, coord.thetaRad, hT, scheme,
    ) ?: return DifferentialResult.NonFiniteEvaluation
    val dfDp = FiniteDifference.firstDerivative(
      { p -> field.evaluate(SphericalCoord(coord.r, coord.thetaRad, MathTolerances.normalizeAzimuthRad(p))) },
      coord.phiRad, hP, scheme,
    ) ?: return DifferentialResult.NonFiniteEvaluation

    val result = SphericalComponents(
      r = dfDr,
      theta = MathTolerances.canonicalizeZero(dfDt / scale.hTheta),
      phi = MathTolerances.canonicalizeZero(dfDp / scale.hPhi),
    )
    return if (result.isFinite()) DifferentialResult.Defined(result) else DifferentialResult.NonFiniteEvaluation
  }

  /**
   * Estimates the ISO 80000-2 spherical divergence
   * `∇ · A = (1/r²)∂(r² A_r)/∂r + (1/(r sin θ))∂(sin θ A_θ)/∂θ + (1/(r sin θ))∂A_φ/∂φ`
   * (evaluated via the equivalent single-radius expansion
   * `(∂A_r/∂r + 2 A_r / r) + (∂A_θ/∂θ + cot(θ) A_θ) / r + (∂A_φ/∂φ) / (r sin θ)`).
   */
  fun sphericalDivergence(
    field: VectorFieldSpherical,
    coord: SphericalCoord,
    stepR: Double? = null,
    stepTheta: Double? = null,
    stepPhi: Double? = null,
    scheme: DerivativeScheme = DerivativeScheme.CENTRAL_4,
  ): DifferentialResult<Double> {
    val singularity = sphericalPointSingularity(coord)
    if (singularity != null) return DifferentialResult.Singular(singularity)
    val scale = CoordinateTransforms.sphericalScaleFactors(coord)
    if (scale.hPhi == 0.0 || !scale.hPhi.isFinite()) return DifferentialResult.NonFiniteEvaluation

    val hR = FiniteDifference.resolveFirstStep(coord.r, stepR, scheme)
      ?: return DifferentialResult.NonFiniteEvaluation
    val hT = FiniteDifference.resolveFirstStep(coord.thetaRad, stepTheta, scheme)
      ?: return DifferentialResult.NonFiniteEvaluation
    val hP = FiniteDifference.resolveFirstStep(coord.phiRad, stepPhi, scheme)
      ?: return DifferentialResult.NonFiniteEvaluation
    if (!isNonNegativeStencilValid(coord.r, hR, scheme) || !isPolarAngleStencilValid(coord.thetaRad, hT, scheme)) {
      return DifferentialResult.Singular(CurvilinearSingularity.BOUNDARY_DOMAIN)
    }

    val center = field.evaluate(coord)
    if (!center.isFinite()) return DifferentialResult.NonFiniteEvaluation
    val cotTheta = cos(coord.thetaRad) / sin(coord.thetaRad)
    if (!cotTheta.isFinite()) return DifferentialResult.NonFiniteEvaluation

    val dArDr = FiniteDifference.firstDerivative(
      { r -> field.evaluate(SphericalCoord(r, coord.thetaRad, coord.phiRad)).r }, coord.r, hR, scheme,
    ) ?: return DifferentialResult.NonFiniteEvaluation
    val dAtDt = FiniteDifference.firstDerivative(
      { t -> field.evaluate(SphericalCoord(coord.r, t, coord.phiRad)).theta }, coord.thetaRad, hT, scheme,
    ) ?: return DifferentialResult.NonFiniteEvaluation
    val dApDp = FiniteDifference.firstDerivative(
      { p -> field.evaluate(SphericalCoord(coord.r, coord.thetaRad, MathTolerances.normalizeAzimuthRad(p))).phi },
      coord.phiRad, hP, scheme,
    ) ?: return DifferentialResult.NonFiniteEvaluation

    val radialTerm = dArDr + (2.0 * center.r) / scale.hTheta
    val thetaTerm = (dAtDt + cotTheta * center.theta) / scale.hTheta
    val phiTerm = dApDp / scale.hPhi
    val value = radialTerm + thetaTerm + phiTerm
    return if (value.isFinite()) DifferentialResult.Defined(MathTolerances.canonicalizeZero(value))
    else DifferentialResult.NonFiniteEvaluation
  }

  /**
   * Estimates the ISO 80000-2 spherical curl in local orthonormal components `(r, θ, φ)`:
   * - `C_r = [∂(sin θ A_φ)/∂θ − ∂A_θ/∂φ] / (r sin θ)`
   * - `C_θ = [(1/sin θ)∂A_r/∂φ − ∂(r A_φ)/∂r] / r`
   * - `C_φ = [∂(r A_θ)/∂r − ∂A_r/∂θ] / r`
   */
  fun sphericalCurl(
    field: VectorFieldSpherical,
    coord: SphericalCoord,
    stepR: Double? = null,
    stepTheta: Double? = null,
    stepPhi: Double? = null,
    scheme: DerivativeScheme = DerivativeScheme.CENTRAL_4,
  ): DifferentialResult<SphericalComponents> {
    val singularity = sphericalPointSingularity(coord)
    if (singularity != null) return DifferentialResult.Singular(singularity)
    val scale = CoordinateTransforms.sphericalScaleFactors(coord)
    if (scale.hPhi == 0.0 || !scale.hPhi.isFinite()) return DifferentialResult.NonFiniteEvaluation

    val hR = FiniteDifference.resolveFirstStep(coord.r, stepR, scheme)
      ?: return DifferentialResult.NonFiniteEvaluation
    val hT = FiniteDifference.resolveFirstStep(coord.thetaRad, stepTheta, scheme)
      ?: return DifferentialResult.NonFiniteEvaluation
    val hP = FiniteDifference.resolveFirstStep(coord.phiRad, stepPhi, scheme)
      ?: return DifferentialResult.NonFiniteEvaluation
    if (!isNonNegativeStencilValid(coord.r, hR, scheme) || !isPolarAngleStencilValid(coord.thetaRad, hT, scheme)) {
      return DifferentialResult.Singular(CurvilinearSingularity.BOUNDARY_DOMAIN)
    }

    val center = field.evaluate(coord)
    if (!center.isFinite()) return DifferentialResult.NonFiniteEvaluation
    val cotTheta = cos(coord.thetaRad) / sin(coord.thetaRad)
    if (!cotTheta.isFinite()) return DifferentialResult.NonFiniteEvaluation

    val dApDt = FiniteDifference.firstDerivative(
      { t -> field.evaluate(SphericalCoord(coord.r, t, coord.phiRad)).phi }, coord.thetaRad, hT, scheme,
    ) ?: return DifferentialResult.NonFiniteEvaluation
    val dAtDp = FiniteDifference.firstDerivative(
      { p -> field.evaluate(SphericalCoord(coord.r, coord.thetaRad, MathTolerances.normalizeAzimuthRad(p))).theta },
      coord.phiRad, hP, scheme,
    ) ?: return DifferentialResult.NonFiniteEvaluation
    val dArDp = FiniteDifference.firstDerivative(
      { p -> field.evaluate(SphericalCoord(coord.r, coord.thetaRad, MathTolerances.normalizeAzimuthRad(p))).r },
      coord.phiRad, hP, scheme,
    ) ?: return DifferentialResult.NonFiniteEvaluation
    val dApDr = FiniteDifference.firstDerivative(
      { r -> field.evaluate(SphericalCoord(r, coord.thetaRad, coord.phiRad)).phi }, coord.r, hR, scheme,
    ) ?: return DifferentialResult.NonFiniteEvaluation
    val dAtDr = FiniteDifference.firstDerivative(
      { r -> field.evaluate(SphericalCoord(r, coord.thetaRad, coord.phiRad)).theta }, coord.r, hR, scheme,
    ) ?: return DifferentialResult.NonFiniteEvaluation
    val dArDt = FiniteDifference.firstDerivative(
      { t -> field.evaluate(SphericalCoord(coord.r, t, coord.phiRad)).r }, coord.thetaRad, hT, scheme,
    ) ?: return DifferentialResult.NonFiniteEvaluation

    val cR = (dApDt + cotTheta * center.phi) / scale.hTheta - dAtDp / scale.hPhi
    val cTheta = dArDp / scale.hPhi - (dApDr + center.phi / scale.hTheta)
    val cPhi = (dAtDr + center.theta / scale.hTheta) - dArDt / scale.hTheta
    val result = SphericalComponents(
      r = MathTolerances.canonicalizeZero(cR),
      theta = MathTolerances.canonicalizeZero(cTheta),
      phi = MathTolerances.canonicalizeZero(cPhi),
    )
    return if (result.isFinite()) DifferentialResult.Defined(result) else DifferentialResult.NonFiniteEvaluation
  }

  /**
   * Estimates the ISO 80000-2 spherical scalar Laplacian
   * `∇²f = (1/r²)∂(r² ∂f/∂r)/∂r + (1/(r² sin θ))∂(sin θ ∂f/∂θ)/∂θ + (1/(r² sin² θ))∂²f/∂φ²`
   * (evaluated via the equivalent single-radius expansion
   * `∂²f/∂r² + (2/r)∂f/∂r + (∂²f/∂θ² + cot(θ)∂f/∂θ)/r² + (∂²f/∂φ²)/(r sin θ)²`).
   */
  fun sphericalScalarLaplacian(
    field: ScalarFieldSpherical,
    coord: SphericalCoord,
    stepR: Double? = null,
    stepTheta: Double? = null,
    stepPhi: Double? = null,
    scheme: DerivativeScheme = DerivativeScheme.CENTRAL_4,
  ): DifferentialResult<Double> {
    val singularity = sphericalPointSingularity(coord)
    if (singularity != null) return DifferentialResult.Singular(singularity)
    val scale = CoordinateTransforms.sphericalScaleFactors(coord)
    if (scale.hPhi == 0.0 || !scale.hPhi.isFinite()) return DifferentialResult.NonFiniteEvaluation

    val hR = FiniteDifference.resolveSecondStep(coord.r, stepR, scheme)
      ?: return DifferentialResult.NonFiniteEvaluation
    val hT = FiniteDifference.resolveSecondStep(coord.thetaRad, stepTheta, scheme)
      ?: return DifferentialResult.NonFiniteEvaluation
    val hP = FiniteDifference.resolveSecondStep(coord.phiRad, stepPhi, scheme)
      ?: return DifferentialResult.NonFiniteEvaluation
    if (!isNonNegativeStencilValid(coord.r, hR, scheme) || !isPolarAngleStencilValid(coord.thetaRad, hT, scheme)) {
      return DifferentialResult.Singular(CurvilinearSingularity.BOUNDARY_DOMAIN)
    }

    val cotTheta = cos(coord.thetaRad) / sin(coord.thetaRad)
    if (!cotTheta.isFinite()) return DifferentialResult.NonFiniteEvaluation

    val fR = { r: Double -> field.evaluate(SphericalCoord(r, coord.thetaRad, coord.phiRad)) }
    val fT = { t: Double -> field.evaluate(SphericalCoord(coord.r, t, coord.phiRad)) }
    val fP = { p: Double ->
      field.evaluate(SphericalCoord(coord.r, coord.thetaRad, MathTolerances.normalizeAzimuthRad(p)))
    }

    val dfDr = FiniteDifference.firstDerivative(fR, coord.r, hR, scheme)
      ?: return DifferentialResult.NonFiniteEvaluation
    val d2fDr2 = FiniteDifference.secondDerivative(fR, coord.r, hR, scheme)
      ?: return DifferentialResult.NonFiniteEvaluation
    val dfDt = FiniteDifference.firstDerivative(fT, coord.thetaRad, hT, scheme)
      ?: return DifferentialResult.NonFiniteEvaluation
    val d2fDt2 = FiniteDifference.secondDerivative(fT, coord.thetaRad, hT, scheme)
      ?: return DifferentialResult.NonFiniteEvaluation
    val d2fDp2 = FiniteDifference.secondDerivative(fP, coord.phiRad, hP, scheme)
      ?: return DifferentialResult.NonFiniteEvaluation

    val radialTerm = d2fDr2 + (2.0 * dfDr) / scale.hTheta
    val thetaTerm = ((d2fDt2 + cotTheta * dfDt) / scale.hTheta) / scale.hTheta
    val phiTerm = (d2fDp2 / scale.hPhi) / scale.hPhi
    val value = radialTerm + thetaTerm + phiTerm
    return if (value.isFinite()) DifferentialResult.Defined(MathTolerances.canonicalizeZero(value))
    else DifferentialResult.NonFiniteEvaluation
  }

  // endregion

  private fun sphericalPointSingularity(coord: SphericalCoord): CurvilinearSingularity? =
    when {
      coord.r == 0.0 -> CurvilinearSingularity.ORIGIN
      coord.thetaRad == 0.0 || coord.thetaRad == PI -> CurvilinearSingularity.ON_POLAR_AXIS
      else -> null
    }

  private fun isNonNegativeStencilValid(coord: Double, step: Double, scheme: DerivativeScheme): Boolean {
    val reach = scheme.stencilRadius() * step
    if (!reach.isFinite()) return false
    val lower = coord - reach
    return lower.isFinite() && lower >= 0.0
  }

  private fun isPolarAngleStencilValid(thetaRad: Double, step: Double, scheme: DerivativeScheme): Boolean {
    val reach = scheme.stencilRadius() * step
    if (!reach.isFinite()) return false
    val lower = thetaRad - reach
    val upper = thetaRad + reach
    return lower.isFinite() && upper.isFinite() && lower >= 0.0 && upper <= PI
  }

  private fun <T> propagateFailure(result: DifferentialResult<*>): DifferentialResult<T> =
    when (result) {
      is DifferentialResult.Singular -> result
      DifferentialResult.NonFiniteEvaluation -> DifferentialResult.NonFiniteEvaluation
      DifferentialResult.InvalidDirection -> DifferentialResult.InvalidDirection
      is DifferentialResult.Defined -> DifferentialResult.NonFiniteEvaluation
    }
}
