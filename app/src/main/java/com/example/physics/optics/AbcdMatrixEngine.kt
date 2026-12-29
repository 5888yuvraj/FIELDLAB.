package com.example.physics.optics

import kotlin.math.PI
import kotlin.math.abs

/**
 * Pure Kotlin/JVM **2×2 ABCD Ray-Transfer Matrix** engine for **O38 — Optical Systems & Ray Tracing**.
 *
 * Models a coaxial thin-lens doublet cascade:
 * `M_sys = T(d_back) · L(f2) · T(d_gap) · L(f1) · T(d_front)`
 * where free-space propagation `T(d) = [[1, d], [0, 1]]` and thin lens `L(f) = [[1, 0], [-1/f, 1]]`.
 * Strictly satisfies `det(M_sys) = 1.0` in uniform air.
 */
data class AbcdMatrix(
  val a: Double,
  val b: Double,
  val c: Double,
  val d: Double,
) {
  val determinant: Double get() = a * d - b * c

  operator fun times(other: AbcdMatrix): AbcdMatrix = AbcdMatrix(
    a = a * other.a + b * other.c,
    b = a * other.b + b * other.d,
    c = c * other.a + d * other.c,
    d = c * other.b + d * other.d,
  )

  fun apply(y: Double, thetaRad: Double): Pair<Double, Double> =
    (a * y + b * thetaRad) to (c * y + d * thetaRad)

  companion object {
    fun freeSpace(distanceM: Double): AbcdMatrix = AbcdMatrix(1.0, distanceM, 0.0, 1.0)
    fun thinLens(focalLengthM: Double): AbcdMatrix = AbcdMatrix(1.0, 0.0, -1.0 / focalLengthM, 1.0)
  }
}

data class AbcdSystemParams(
  val focal1M: Double = 0.40,
  val focal2M: Double = 0.50,
  val gapDistanceM: Double = 0.30,
  val inputHeightMm: Double = 15.0,
  val inputAngleDeg: Double = 2.0,
)

data class RayTraceSegment(
  val xM: Double,
  val yMm: Double,
)

data class AbcdSystemResult(
  val systemMatrix: AbcdMatrix,
  val determinant: Double,
  val effectiveFocalLengthM: Double?,
  val backFocalDistanceM: Double?,
  val frontFocalDistanceM: Double?,
  val outputHeightMm: Double,
  val outputAngleDeg: Double,
  val primaryRayPath: List<RayTraceSegment>,
  val parallelRayPath: List<RayTraceSegment>,
)

object AbcdMatrixEngine {
  fun solve(params: AbcdSystemParams): AbcdSystemResult {
    val f1 = params.focal1M.coerceIn(-1.5, 1.5).let { if (abs(it) < 0.1) 0.1 else it }
    val f2 = params.focal2M.coerceIn(-1.5, 1.5).let { if (abs(it) < 0.1) 0.1 else it }
    val gap = params.gapDistanceM.coerceIn(0.05, 1.2)
    val dFront = 0.25
    val dBack = 0.45

    // System matrix from Lens 1 front vertex to Lens 2 back vertex.
    val mCore = AbcdMatrix.thinLens(f2) * AbcdMatrix.freeSpace(gap) * AbcdMatrix.thinLens(f1)
    val fEff = if (abs(mCore.c) < 1e-4) null else -1.0 / mCore.c
    val bfd = if (abs(mCore.c) < 1e-4) null else -mCore.a / mCore.c
    val ffd = if (abs(mCore.c) < 1e-4) null else -mCore.d / mCore.c

    val y0M = params.inputHeightMm.coerceIn(-30.0, 30.0) * 1e-3
    val theta0Rad = params.inputAngleDeg.coerceIn(-8.0, 8.0) * PI / 180.0

    fun trace(startY: Double, startTheta: Double): List<RayTraceSegment> {
      val (y1, t1) = AbcdMatrix.freeSpace(dFront).apply(startY, startTheta)
      val (y1Out, t1Out) = AbcdMatrix.thinLens(f1).apply(y1, t1)
      val (y2, t2) = AbcdMatrix.freeSpace(gap).apply(y1Out, t1Out)
      val (y2Out, t2Out) = AbcdMatrix.thinLens(f2).apply(y2, t2)
      val (y3, _) = AbcdMatrix.freeSpace(dBack).apply(y2Out, t2Out)
      return listOf(
        RayTraceSegment(0.0, startY * 1000.0),
        RayTraceSegment(dFront, y1 * 1000.0),
        RayTraceSegment(dFront + gap, y2 * 1000.0),
        RayTraceSegment(dFront + gap + dBack, y3 * 1000.0),
      )
    }

    val primary = trace(y0M, theta0Rad)
    val parallel = trace(0.018, 0.0)
    val (yOut, tOut) = mCore.apply(y0M, theta0Rad)

    return AbcdSystemResult(
      systemMatrix = mCore,
      determinant = mCore.determinant,
      effectiveFocalLengthM = fEff,
      backFocalDistanceM = bfd,
      frontFocalDistanceM = ffd,
      outputHeightMm = yOut * 1000.0,
      outputAngleDeg = tOut * 180.0 / PI,
      primaryRayPath = primary,
      parallelRayPath = parallel,
    )
  }
}
