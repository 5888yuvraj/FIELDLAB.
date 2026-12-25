package com.example.physics.math

import com.example.physics.Vec2

/**
 * 2D scalar field `f(x, y)` evaluated in right-handed Cartesian coordinates.
 * Output is a dimensionless or domain-typed scalar [Double].
 */
fun interface ScalarField2D {
  fun evaluate(point: Vec2): Double
}

/**
 * 3D scalar field `f(x, y, z)` evaluated in right-handed Cartesian coordinates.
 * Output is a dimensionless or domain-typed scalar [Double].
 */
fun interface ScalarField3D {
  fun evaluate(point: Vec3): Double
}

/**
 * 2D vector field `F(x, y) = (Fx, Fy)` evaluated in right-handed Cartesian coordinates.
 * Output components are strictly **Cartesian** `(Fx, Fy)`.
 */
fun interface VectorField2D {
  fun evaluate(point: Vec2): Vec2
}

/**
 * 3D vector field `F(x, y, z) = (Fx, Fy, Fz)` evaluated in right-handed Cartesian coordinates.
 * Output components are strictly **Cartesian** `(Fx, Fy, Fz)`.
 */
fun interface VectorField3D {
  fun evaluate(point: Vec3): Vec3
}

/**
 * Scalar field `f(r, θ)` evaluated in polar coordinates (`r >= 0`, `θ ∈ (-π, π]` from `+X` toward `+Y`).
 * Output is a scalar [Double].
 */
fun interface ScalarFieldPolar {
  fun evaluate(coord: PolarCoord): Double
}

/**
 * Scalar field `f(ρ, φ, z)` evaluated in cylindrical coordinates (`ρ >= 0`, `φ ∈ (-π, π]`, `z ∈ ℝ`).
 * Output is a scalar [Double].
 */
fun interface ScalarFieldCylindrical {
  fun evaluate(coord: CylindricalCoord): Double
}

/**
 * Scalar field `f(r, θ, φ)` evaluated in ISO 80000-2 spherical coordinates
 * (`r >= 0`, `θ ∈ [0, π]` from `+Z`, `φ ∈ (-π, π]` from `+X` toward `+Y`).
 * Output is a scalar [Double].
 */
fun interface ScalarFieldSpherical {
  fun evaluate(coord: SphericalCoord): Double
}

/**
 * Vector field evaluated at polar coordinate `(r, θ)`.
 * Output is strictly **local orthonormal** components `(A_r, A_θ)` — NOT Cartesian `(x, y)`.
 */
fun interface VectorFieldPolar {
  fun evaluate(coord: PolarCoord): PolarComponents
}

/**
 * Vector field evaluated at cylindrical coordinate `(ρ, φ, z)`.
 * Output is strictly **local orthonormal** components `(A_ρ, A_φ, A_z)` — NOT Cartesian `(x, y, z)`.
 */
fun interface VectorFieldCylindrical {
  fun evaluate(coord: CylindricalCoord): CylindricalComponents
}

/**
 * Vector field evaluated at ISO 80000-2 spherical coordinate `(r, θ, φ)`.
 * Output is strictly **local orthonormal** components `(A_r, A_θ, A_φ)` — NOT Cartesian `(x, y, z)`.
 */
fun interface VectorFieldSpherical {
  fun evaluate(coord: SphericalCoord): SphericalComponents
}

/** Explicit geometric/domain reason why a curvilinear differential operator cannot be evaluated. */
enum class CurvilinearSingularity {
  /** Exact polar or spherical origin (`r == 0.0`). */
  ORIGIN,

  /** Exact cylindrical symmetry axis (`ρ == 0.0`). */
  ON_Z_AXIS,

  /** Exact spherical polar axis (`θ == 0.0` at `+Z` or `θ == π` at `-Z`). */
  ON_POLAR_AXIS,

  /** Central finite-difference stencil would cross a valid coordinate domain boundary (`r < 0`, `ρ < 0`, `θ < 0`, or `θ > π`). */
  BOUNDARY_DOMAIN,
}

/** Explicit outcome of evaluating a numerical differential operator on a scalar or vector field. */
sealed interface DifferentialResult<out T> {
  /** Successful finite result. */
  data class Defined<T>(val value: T) : DifferentialResult<T>

  /** Evaluation point is an exact coordinate singularity or stencil crosses a domain boundary. */
  data class Singular(val reason: CurvilinearSingularity) : DifferentialResult<Nothing>

  /** A field sample, step resolution, or intermediate/final derivative arithmetic was non-finite or unusable. */
  data object NonFiniteEvaluation : DifferentialResult<Nothing>

  /** Supplied direction vector for a directional derivative was zero or non-finite. */
  data object InvalidDirection : DifferentialResult<Nothing>
}
