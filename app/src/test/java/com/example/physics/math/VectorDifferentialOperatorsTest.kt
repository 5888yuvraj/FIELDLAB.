package com.example.physics.math

import com.example.physics.Vec2
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pure-JVM unit tests for [VectorDifferentialOperators] and [FieldTypes]. */
class VectorDifferentialOperatorsTest {

  private fun assertVec2Close(expected: Vec2, actual: Vec2, tol: Double) {
    assertEquals("x mismatch for $expected vs $actual", expected.x, actual.x, tol)
    assertEquals("y mismatch for $expected vs $actual", expected.y, actual.y, tol)
  }

  private fun assertVec3Close(expected: Vec3, actual: Vec3, tol: Double) {
    assertEquals("x mismatch for $expected vs $actual", expected.x, actual.x, tol)
    assertEquals("y mismatch for $expected vs $actual", expected.y, actual.y, tol)
    assertEquals("z mismatch for $expected vs $actual", expected.z, actual.z, tol)
  }

  private fun <T> unwrapDefined(result: DifferentialResult<T>): T {
    assertTrue("Expected Defined but got $result", result is DifferentialResult.Defined)
    return (result as DifferentialResult.Defined<T>).value
  }

  @Test
  fun test_cartesianAnalyticalBenchmarks() {
    val p2 = Vec2(1.7, -2.3)
    val p3 = Vec3(1.2, -1.9, 2.4)

    // ∇(r²) = 2r
    val r2Field2D = ScalarField2D { p -> p.x * p.x + p.y * p.y }
    val r2Field3D = ScalarField3D { p -> p.x * p.x + p.y * p.y + p.z * p.z }
    assertVec2Close(2.0 * p2, unwrapDefined(VectorDifferentialOperators.gradient2D(r2Field2D, p2)), 1e-8)
    assertVec3Close(2.0 * p3, unwrapDefined(VectorDifferentialOperators.gradient3D(r2Field3D, p3)), 1e-8)

    // ∇·r = 2 (2D) and 3 (3D)
    val id2 = VectorField2D { p -> p }
    val id3 = VectorField3D { p -> p }
    assertEquals(2.0, unwrapDefined(VectorDifferentialOperators.divergence2D(id2, p2)), 1e-9)
    assertEquals(3.0, unwrapDefined(VectorDifferentialOperators.divergence3D(id3, p3)), 1e-9)

    // ∇×(-y, x, 0) = (0, 0, 2), and ∇×r = 0
    val vortex2 = VectorField2D { p -> Vec2(-p.y, p.x) }
    val vortex3 = VectorField3D { p -> Vec3(-p.y, p.x, 0.0) }
    assertEquals(2.0, unwrapDefined(VectorDifferentialOperators.curl2DScalar(vortex2, p2)), 1e-9)
    assertVec3Close(Vec3(0.0, 0.0, 2.0), unwrapDefined(VectorDifferentialOperators.curl3D(vortex3, p3)), 1e-9)
    assertVec3Close(Vec3.ZERO, unwrapDefined(VectorDifferentialOperators.curl3D(id3, p3)), 1e-9)

    // ∇²(r²) = 4 (2D) and 6 (3D)
    assertEquals(4.0, unwrapDefined(VectorDifferentialOperators.scalarLaplacian2D(r2Field2D, p2)), 1e-6)
    assertEquals(6.0, unwrapDefined(VectorDifferentialOperators.scalarLaplacian3D(r2Field3D, p3)), 1e-6)

    // ∇²(1/r) = 0 away from origin
    val invR = ScalarField3D { p -> 1.0 / p.magnitude() }
    assertEquals(0.0, unwrapDefined(VectorDifferentialOperators.scalarLaplacian3D(invR, p3)), 1e-6)

    // Vector Laplacians
    val vecField2 = VectorField2D { p -> Vec2(p.x * p.x, p.y * p.y * p.y) }
    assertVec2Close(Vec2(2.0, 6.0 * p2.y), unwrapDefined(VectorDifferentialOperators.vectorLaplacian2D(vecField2, p2)), 1e-6)
    val vecField3 = VectorField3D { p -> Vec3(p.x * p.x, p.y * p.y, p.z * p.z * p.z) }
    assertVec3Close(Vec3(2.0, 2.0, 6.0 * p3.z), unwrapDefined(VectorDifferentialOperators.vectorLaplacian3D(vecField3, p3)), 1e-6)
  }

  @Test
  fun test_vectorCalculusIdentitiesAndDirectionalDerivative() {
    val p2 = Vec2(0.8, 1.1)
    val p3 = Vec3(0.7, -0.6, 0.9)

    val scalarF = ScalarField3D { p -> sin(p.x) * exp(0.3 * p.y) * (1.0 + p.z * p.z) }
    val scalarG = ScalarField3D { p -> cos(0.8 * p.x + 0.5 * p.y) + p.z * p.z * p.y }
    val vecF = VectorField3D { p ->
      Vec3(p.y * p.z + sin(p.x), p.x * p.z + cos(p.y), p.x * p.y + exp(0.2 * p.z))
    }

    // curl(grad(f)) ≈ 0 (explicit wider step matches nested finite-difference conditioning).
    val gradField = VectorField3D { q ->
      unwrapDefined(VectorDifferentialOperators.gradient3D(scalarF, q, stepX = 1e-3, stepY = 1e-3, stepZ = 1e-3))
    }
    assertVec3Close(
      Vec3.ZERO,
      unwrapDefined(VectorDifferentialOperators.curl3D(gradField, p3, stepX = 1e-2, stepY = 1e-2, stepZ = 1e-2)),
      1e-5,
    )

    // div(curl(F)) ≈ 0
    val curlField = VectorField3D { q ->
      unwrapDefined(VectorDifferentialOperators.curl3D(vecF, q, stepX = 1e-3, stepY = 1e-3, stepZ = 1e-3))
    }
    assertEquals(
      0.0,
      unwrapDefined(VectorDifferentialOperators.divergence3D(curlField, p3, stepX = 1e-2, stepY = 1e-2, stepZ = 1e-2)),
      1e-5,
    )

    // Product rule: div(g F) = grad(g) · F + g div(F)
    val gF = VectorField3D { q -> vecF.evaluate(q) * scalarG.evaluate(q) }
    val lhsDiv = unwrapDefined(VectorDifferentialOperators.divergence3D(gF, p3))
    val gradG = unwrapDefined(VectorDifferentialOperators.gradient3D(scalarG, p3))
    val divF = unwrapDefined(VectorDifferentialOperators.divergence3D(vecF, p3))
    val rhsDiv = gradG.dot(vecF.evaluate(p3)) + scalarG.evaluate(p3) * divF
    assertEquals(rhsDiv, lhsDiv, 1e-7)

    // Product rule: curl(g F) = grad(g) × F + g curl(F)
    val lhsCurl = unwrapDefined(VectorDifferentialOperators.curl3D(gF, p3))
    val curlF = unwrapDefined(VectorDifferentialOperators.curl3D(vecF, p3))
    val rhsCurl = gradG.cross(vecF.evaluate(p3)) + curlF * scalarG.evaluate(p3)
    assertVec3Close(rhsCurl, lhsCurl, 1e-7)

    // Directional derivative equals grad · û and is invariant under positive rescaling.
    val dir3 = Vec3(1.5, -2.0, 0.7)
    val d1 = unwrapDefined(VectorDifferentialOperators.directionalDerivative3D(scalarF, p3, dir3))
    val d2 = unwrapDefined(VectorDifferentialOperators.directionalDerivative3D(scalarF, p3, dir3 * 1e6))
    val expectedDir3 = unwrapDefined(VectorDifferentialOperators.gradient3D(scalarF, p3)).dot(dir3.normalizedOrNull()!!)
    assertEquals(expectedDir3, d1, 1e-12)
    assertEquals(d1, d2, 1e-12)

    val scalar2 = ScalarField2D { p -> p.x * p.y * p.y + sin(p.x - p.y) }
    val dir2 = Vec2(-3.0, 4.0)
    val d2a = unwrapDefined(VectorDifferentialOperators.directionalDerivative2D(scalar2, p2, dir2))
    val d2b = unwrapDefined(VectorDifferentialOperators.directionalDerivative2D(scalar2, p2, dir2 * 0.01))
    val expectedDir2 = unwrapDefined(VectorDifferentialOperators.gradient2D(scalar2, p2)).dot(dir2.normalizedOrNull()!!)
    assertEquals(expectedDir2, d2a, 1e-12)
    assertEquals(d2a, d2b, 1e-12)
  }

  @Test
  fun test_cartesianVsCurvilinearAgreementAcrossRadiiAndOctants() {
    val scalar2Cart = ScalarField2D { p -> p.x * p.x * p.y + 0.5 * (p.x * p.x + p.y * p.y) }
    val scalar2Polar = ScalarFieldPolar { c -> scalar2Cart.evaluate(CoordinateTransforms.polarToCartesian(c)) }
    val vec2Cart = VectorField2D { p -> Vec2(-p.y + 0.3 * p.x, p.x - 0.2 * p.y) }
    val vec2Polar = VectorFieldPolar { c ->
      val p = CoordinateTransforms.polarToCartesian(c)
      CurvilinearFrames.vecToPolarComponents(vec2Cart.evaluate(p), CurvilinearFrames.polarBasis(c.thetaRad))
    }

    val scalar3Cart = ScalarField3D { p -> p.x * p.y + 0.4 * p.z * p.z + 0.25 * (p.x * p.x + p.y * p.y + p.z * p.z) }
    val scalar3Cyl = ScalarFieldCylindrical { c -> scalar3Cart.evaluate(CoordinateTransforms.cylindricalToCartesian(c)) }
    val scalar3Sph = ScalarFieldSpherical { c -> scalar3Cart.evaluate(CoordinateTransforms.sphericalToCartesian(c)) }

    val vec3Cart = VectorField3D { p -> Vec3(-p.y + 0.2 * p.z, p.x + 0.1 * p.y, 0.3 * p.x * p.y - 0.4 * p.z) }
    val vec3Cyl = VectorFieldCylindrical { c ->
      val p = CoordinateTransforms.cylindricalToCartesian(c)
      CurvilinearFrames.vecToCylindricalComponents(vec3Cart.evaluate(p), CurvilinearFrames.cylindricalBasis(c.phiRad))
    }
    val vec3Sph = VectorFieldSpherical { c ->
      val p = CoordinateTransforms.sphericalToCartesian(c)
      val basis = (CurvilinearFrames.sphericalBasis(c.thetaRad, c.phiRad) as SphericalBasisResult.Defined).basis
      CurvilinearFrames.vecToSphericalComponents(vec3Cart.evaluate(p), basis)
    }

    // Radii 1e-3, 1.0, 1e3 across distinct quadrants/octants (including phi = PI periodic wrap!).
    val radii = doubleArrayOf(1e-3, 1.0, 1e3)
    val polarAngles = doubleArrayOf(0.55, 2.4, PI, -1.9)
    for (r in radii) {
      val hR = r * 1e-3
      val hR2 = r * 1e-2
      for (theta in polarAngles) {
        val pc = PolarCoord(r, theta)
        val p2 = CoordinateTransforms.polarToCartesian(pc)
        val pBasis = CurvilinearFrames.polarBasis(theta)

        val gCart = unwrapDefined(VectorDifferentialOperators.gradient2D(scalar2Cart, p2, hR, hR))
        val gPol = unwrapDefined(VectorDifferentialOperators.polarGradient(scalar2Polar, pc, hR, 1e-3))
        assertVec2Close(gCart, CurvilinearFrames.polarComponentsToVec2(gPol, pBasis), max(1e-5, gCart.magnitude() * 1e-5))

        val divCart = unwrapDefined(VectorDifferentialOperators.divergence2D(vec2Cart, p2, hR, hR))
        val divPol = unwrapDefined(VectorDifferentialOperators.polarDivergence(vec2Polar, pc, hR, 1e-3))
        assertEquals(divCart, divPol, 1e-5)

        val curlCart = unwrapDefined(VectorDifferentialOperators.curl2DScalar(vec2Cart, p2, hR, hR))
        val curlPol = unwrapDefined(VectorDifferentialOperators.polarCurlScalar(vec2Polar, pc, hR, 1e-3))
        assertEquals(curlCart, curlPol, 1e-5)

        val lapCart = unwrapDefined(VectorDifferentialOperators.scalarLaplacian2D(scalar2Cart, p2, hR2, hR2))
        val lapPol = unwrapDefined(VectorDifferentialOperators.polarScalarLaplacian(scalar2Polar, pc, hR2, 1e-2))
        assertEquals(lapCart, lapPol, max(1e-3, kotlin.math.abs(lapCart) * 1e-3))
      }
    }

    // 3D cylindrical & spherical checks across multiple octants and radii 1e-3, 1.0, 1e3.
    val cylPhis = doubleArrayOf(0.45, 2.2, PI, -0.9)
    val sphConfigs = listOf(0.6 to 0.5, 1.1 to -2.1, 2.3 to 2.7, 2.0 to PI)
    for (r in radii) {
      val h = r * 1e-3
      val h2 = r * 1e-2
      for (phi in cylPhis) {
        val cc = CylindricalCoord(r, phi, 0.35 * r)
        val p3 = CoordinateTransforms.cylindricalToCartesian(cc)
        val cBasis = CurvilinearFrames.cylindricalBasis(phi)

        val gCart = unwrapDefined(VectorDifferentialOperators.gradient3D(scalar3Cart, p3, h, h, h))
        val gCyl = unwrapDefined(VectorDifferentialOperators.cylindricalGradient(scalar3Cyl, cc, h, 1e-3, h))
        assertVec3Close(gCart, CurvilinearFrames.cylindricalComponentsToVec3(gCyl, cBasis), max(1e-5, gCart.magnitude() * 1e-5))

        assertEquals(
          unwrapDefined(VectorDifferentialOperators.divergence3D(vec3Cart, p3, h, h, h)),
          unwrapDefined(VectorDifferentialOperators.cylindricalDivergence(vec3Cyl, cc, h, 1e-3, h)),
          max(1e-4, r * 1e-5),
        )

        val cCart = unwrapDefined(VectorDifferentialOperators.curl3D(vec3Cart, p3, h, h, h))
        val cCyl = unwrapDefined(VectorDifferentialOperators.cylindricalCurl(vec3Cyl, cc, h, 1e-3, h))
        assertVec3Close(cCart, CurvilinearFrames.cylindricalComponentsToVec3(cCyl, cBasis), max(1e-4, cCart.magnitude() * 1e-4))

        val lCart = unwrapDefined(VectorDifferentialOperators.scalarLaplacian3D(scalar3Cart, p3, h2, h2, h2))
        val lCyl = unwrapDefined(VectorDifferentialOperators.cylindricalScalarLaplacian(scalar3Cyl, cc, h2, 1e-2, h2))
        assertEquals(lCart, lCyl, max(1e-3, kotlin.math.abs(lCart) * 1e-3))
      }

      for ((theta, phi) in sphConfigs) {
        val sc = SphericalCoord(r, theta, phi)
        val p3 = CoordinateTransforms.sphericalToCartesian(sc)
        val sBasis = (CurvilinearFrames.sphericalBasis(theta, phi) as SphericalBasisResult.Defined).basis

        val gCart = unwrapDefined(VectorDifferentialOperators.gradient3D(scalar3Cart, p3, h, h, h))
        val gSph = unwrapDefined(VectorDifferentialOperators.sphericalGradient(scalar3Sph, sc, h, 1e-3, 1e-3))
        assertVec3Close(gCart, CurvilinearFrames.sphericalComponentsToVec3(gSph, sBasis), max(1e-5, gCart.magnitude() * 1e-5))

        assertEquals(
          unwrapDefined(VectorDifferentialOperators.divergence3D(vec3Cart, p3, h, h, h)),
          unwrapDefined(VectorDifferentialOperators.sphericalDivergence(vec3Sph, sc, h, 1e-3, 1e-3)),
          max(1e-4, r * 1e-5),
        )

        val cCart = unwrapDefined(VectorDifferentialOperators.curl3D(vec3Cart, p3, h, h, h))
        val cSph = unwrapDefined(VectorDifferentialOperators.sphericalCurl(vec3Sph, sc, h, 1e-3, 1e-3))
        assertVec3Close(cCart, CurvilinearFrames.sphericalComponentsToVec3(cSph, sBasis), max(1e-4, cCart.magnitude() * 1e-4))

        val lCart = unwrapDefined(VectorDifferentialOperators.scalarLaplacian3D(scalar3Cart, p3, h2, h2, h2))
        val lSph = unwrapDefined(VectorDifferentialOperators.sphericalScalarLaplacian(scalar3Sph, sc, h2, 1e-2, 1e-2))
        assertEquals(lCart, lSph, max(1e-3, kotlin.math.abs(lCart) * 1e-3))
      }
    }
  }

  @Test
  fun test_singularitiesBoundariesNearPoleInvalidDirectionAndNonFinite() {
    val sPol = ScalarFieldPolar { c -> c.r * c.r }
    val vPol = VectorFieldPolar { c -> PolarComponents(c.r, 0.0) }
    val sCyl = ScalarFieldCylindrical { c -> c.rho * c.rho + c.z }
    val vCyl = VectorFieldCylindrical { c -> CylindricalComponents(c.rho, 0.0, 0.0) }
    val sSph = ScalarFieldSpherical { c -> c.r * c.r }
    val vSph = VectorFieldSpherical { c -> SphericalComponents(c.r, 0.0, 0.0) }

    // Exact singularities.
    assertEquals(
      DifferentialResult.Singular(CurvilinearSingularity.ORIGIN),
      VectorDifferentialOperators.polarGradient(sPol, PolarCoord(0.0, 0.0)),
    )
    assertEquals(
      DifferentialResult.Singular(CurvilinearSingularity.ORIGIN),
      VectorDifferentialOperators.polarDivergence(vPol, PolarCoord(0.0, 0.5)),
    )
    assertEquals(
      DifferentialResult.Singular(CurvilinearSingularity.ON_Z_AXIS),
      VectorDifferentialOperators.cylindricalCurl(vCyl, CylindricalCoord(0.0, 0.0, 2.0)),
    )
    assertEquals(
      DifferentialResult.Singular(CurvilinearSingularity.ON_Z_AXIS),
      VectorDifferentialOperators.cylindricalScalarLaplacian(sCyl, CylindricalCoord(0.0, 0.3, -1.0)),
    )
    assertEquals(
      DifferentialResult.Singular(CurvilinearSingularity.ORIGIN),
      VectorDifferentialOperators.sphericalGradient(sSph, SphericalCoord(0.0, 0.5, 0.0)),
    )
    assertEquals(
      DifferentialResult.Singular(CurvilinearSingularity.ON_POLAR_AXIS),
      VectorDifferentialOperators.sphericalDivergence(vSph, SphericalCoord(2.0, 0.0, 0.0)),
    )
    assertEquals(
      DifferentialResult.Singular(CurvilinearSingularity.ON_POLAR_AXIS),
      VectorDifferentialOperators.sphericalScalarLaplacian(sSph, SphericalCoord(2.0, PI, 0.0)),
    )

    // Boundary-crossing stencils return BOUNDARY_DOMAIN rather than clamping/mirroring.
    assertEquals(
      DifferentialResult.Singular(CurvilinearSingularity.BOUNDARY_DOMAIN),
      VectorDifferentialOperators.polarGradient(sPol, PolarCoord(1e-3, 0.5)),
    )
    assertEquals(
      DifferentialResult.Singular(CurvilinearSingularity.BOUNDARY_DOMAIN),
      VectorDifferentialOperators.cylindricalDivergence(vCyl, CylindricalCoord(1e-3, 0.5, 0.0)),
    )
    assertEquals(
      DifferentialResult.Singular(CurvilinearSingularity.BOUNDARY_DOMAIN),
      VectorDifferentialOperators.sphericalGradient(sSph, SphericalCoord(2.0, 1e-4, 0.5)),
    )
    assertEquals(
      DifferentialResult.Singular(CurvilinearSingularity.BOUNDARY_DOMAIN),
      VectorDifferentialOperators.sphericalCurl(vSph, SphericalCoord(2.0, PI - 1e-4, 0.5)),
    )

    // Near-pole point with an interior explicit step is NOT mistaken for an exact singularity.
    val nearPole = SphericalCoord(2.0, 1e-4, 0.5)
    val nearPoleGrad = unwrapDefined(
      VectorDifferentialOperators.sphericalGradient(sSph, nearPole, stepR = 1e-3, stepTheta = 1e-6, stepPhi = 1e-3),
    )
    assertEquals(4.0, nearPoleGrad.r, 1e-8)
    assertEquals(0.0, nearPoleGrad.theta, 1e-8)
    assertEquals(0.0, nearPoleGrad.phi, 1e-8)

    // Zero and non-finite directions -> InvalidDirection.
    val f3 = ScalarField3D { p -> p.x + p.y + p.z }
    assertEquals(
      DifferentialResult.InvalidDirection,
      VectorDifferentialOperators.directionalDerivative3D(f3, Vec3(1.0, 1.0, 1.0), Vec3.ZERO),
    )
    assertEquals(
      DifferentialResult.InvalidDirection,
      VectorDifferentialOperators.directionalDerivative3D(f3, Vec3(1.0, 1.0, 1.0), Vec3(Double.NaN, 0.0, 1.0)),
    )
    assertEquals(
      DifferentialResult.InvalidDirection,
      VectorDifferentialOperators.directionalDerivative2D({ p -> p.x }, Vec2(1.0, 1.0), Vec2(0.0, 0.0)),
    )

    // Non-finite field output -> NonFiniteEvaluation.
    assertEquals(
      DifferentialResult.NonFiniteEvaluation,
      VectorDifferentialOperators.gradient3D({ Double.NaN }, Vec3(1.0, 2.0, 3.0)),
    )
    assertEquals(
      DifferentialResult.NonFiniteEvaluation,
      VectorDifferentialOperators.divergence2D({ Vec2(Double.POSITIVE_INFINITY, 0.0) }, Vec2(1.0, 1.0)),
    )
  }
}
