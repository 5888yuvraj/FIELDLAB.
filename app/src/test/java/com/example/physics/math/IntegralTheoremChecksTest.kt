package com.example.physics.math

import com.example.physics.Vec2
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IntegralTheoremChecksTest {

  private fun expectChecked(result: TheoremCheckResult): TheoremResidual {
    assertTrue("Expected Checked but got $result", result is TheoremCheckResult.Checked)
    return (result as TheoremCheckResult.Checked).residual
  }

  private fun expectTheoremFailed(result: TheoremCheckResult): TheoremCheckResult.Failed {
    assertTrue("Expected Failed but got $result", result is TheoremCheckResult.Failed)
    return result as TheoremCheckResult.Failed
  }

  @Test
  fun greensTheoremBox2DMatchesAnalyticAndNumericalCurl() {
    // F(x, y) = (-y², x²), curl_z = 2x + 2y.
    val field = VectorField2D { p -> Vec2(-p.y * p.y, p.x * p.x) }
    val box = Box2D(0.0, 2.0, -1.0, 3.0)

    val numRes = expectChecked(
      IntegralTheoremChecks.verifyGreensTheorem(field, box, GaussLegendreOrder.N8, panels = 2, absTol = 1e-7, relTol = 1e-7),
    )
    assertTrue("Expected Green Box2D within tolerance: $numRes", numRes.withinTolerance)
    assertEquals(DerivativeSource.NUMERICAL_FINITE_DIFFERENCE, numRes.derivativeSource)
    assertTrue(numRes.interiorFieldEvaluations > 0)
    assertTrue(numRes.boundaryFieldEvaluations > 0)
    assertEquals(QuadratureErrorEstimate.Unavailable, numRes.boundaryErrorEstimate)
    assertEquals(QuadratureErrorEstimate.Unavailable, numRes.interiorErrorEstimate)
    // ∫_0^2 ∫_-1^3 (2x + 2y) dy dx = 2 * (8 + 8) = 32
    assertEquals(32.0, numRes.boundaryIntegral, 1e-10)
    assertEquals(32.0, numRes.interiorIntegral, 1e-7)

    // Analytic override uses 0 interior field evaluations!
    val anaRes = expectChecked(
      IntegralTheoremChecks.verifyGreensTheorem(
        field = field,
        region = box,
        order = GaussLegendreOrder.N8,
        panels = 2,
        analyticCurl = { p -> 2.0 * p.x + 2.0 * p.y },
        absTol = 1e-10,
        relTol = 1e-10,
      ),
    )
    assertTrue(anaRes.withinTolerance)
    assertEquals(DerivativeSource.ANALYTIC_OVERRIDE, anaRes.derivativeSource)
    assertEquals(0, anaRes.interiorFieldEvaluations)
    assertEquals(anaRes.interiorOperatorEvaluations, 256)
  }

  @Test
  fun greensTheoremDisk2DAndThinBox2DErrorEstimateRules() {
    val field = VectorField2D { p -> Vec2(-p.y, p.x) }
    val disk = Disk2D(Vec2(1.0, -1.0), 2.0)
    val res = expectChecked(
      IntegralTheoremChecks.verifyGreensTheorem(field, disk, GaussLegendreOrder.N8, panels = 2, absTol = 1e-7, relTol = 1e-7),
    )
    assertTrue(res.withinTolerance)
    assertEquals(8.0 * PI, res.boundaryIntegral, 1e-10)
    assertEquals(8.0 * PI, res.interiorIntegral, 1e-7)

    // Zero-radius disk -> ExactZeroMeasure on both sides, 0 evaluations.
    val zeroDisk = expectChecked(IntegralTheoremChecks.verifyGreensTheorem(field, Disk2D(Vec2(0.0, 0.0), 0.0)))
    assertEquals(QuadratureErrorEstimate.ExactZeroMeasure, zeroDisk.boundaryErrorEstimate)
    assertEquals(QuadratureErrorEstimate.ExactZeroMeasure, zeroDisk.interiorErrorEstimate)
    assertEquals(0, zeroDisk.boundaryFieldEvaluations)
    assertEquals(0, zeroDisk.interiorFieldEvaluations)
    assertEquals(0, zeroDisk.interiorOperatorEvaluations)

    // Thin vertical segment (xMin == xMax, yMin < yMax): interior is ExactZeroMeasure, boundary is Unavailable!
    val thinBox = Box2D(1.0, 1.0, 0.0, 2.0)
    val thinRes = expectChecked(IntegralTheoremChecks.verifyGreensTheorem(field, thinBox, GaussLegendreOrder.N4))
    assertEquals(QuadratureErrorEstimate.ExactZeroMeasure, thinRes.interiorErrorEstimate)
    assertEquals(QuadratureErrorEstimate.Unavailable, thinRes.boundaryErrorEstimate)
    assertEquals(0, thinRes.interiorOperatorEvaluations)
    assertTrue(thinRes.boundaryFieldEvaluations > 0)
    assertEquals(0.0, thinRes.boundaryIntegral, 1e-14)
  }

  @Test
  fun stokesTheoremHemisphereAndInconsistentOrientationFailure() {
    // F = (-y, x, z²), curl F = (0, 0, 2).
    val field = VectorField3D { p -> Vec3(-p.y, p.x, p.z * p.z) }
    val radius = 2.0
    // Upper hemisphere: u = θ ∈ [0, π/2], v = φ ∈ [0, 2π], outward normal (+r_θ × r_φ) matches CCW equator.
    val hemisphere = ParametricSurface3D(
      uStart = 0.0,
      uEnd = 0.5 * PI,
      vStart = 0.0,
      vEnd = 2.0 * PI,
      position = { theta, phi ->
        val rSin = if (theta == 0.0) 0.0 else radius * sin(theta)
        Vec3(rSin * cos(phi), rSin * sin(phi), radius * cos(theta))
      },
      dU = { theta, phi ->
        Vec3(radius * cos(theta) * cos(phi), radius * cos(theta) * sin(phi), -radius * sin(theta))
      },
      dV = { theta, phi ->
        val rSin = if (theta == 0.0) 0.0 else radius * sin(theta)
        Vec3(-rSin * sin(phi), rSin * cos(phi), 0.0)
      },
      orientation = SurfaceOrientation.POSITIVE_PARAMETER_NORMAL,
    )
    val equatorCCW = ParametricCurve3D(
      tStart = 0.0,
      tEnd = 2.0 * PI,
      position = { phi -> Vec3(radius * cos(phi), radius * sin(phi), 0.0) },
      derivative = { phi -> Vec3(-radius * sin(phi), radius * cos(phi), 0.0) },
    )

    val ok = expectChecked(
      IntegralTheoremChecks.verifyStokesTheorem(field, hemisphere, listOf(equatorCCW), GaussLegendreOrder.N12, panels = 2, absTol = 1e-6, relTol = 1e-6),
    )
    assertTrue("Stokes hemisphere failed: $ok", ok.withinTolerance)
    assertEquals(8.0 * PI, ok.boundaryIntegral, 1e-10)
    assertEquals(8.0 * PI, ok.interiorIntegral, 1e-6)

    // Reversed boundary curve -> residual ≈ 2|I| and withinTolerance = false!
    val wrong = expectChecked(
      IntegralTheoremChecks.verifyStokesTheorem(field, hemisphere, listOf(equatorCCW.reversed()), GaussLegendreOrder.N12, panels = 2, absTol = 1e-6, relTol = 1e-6),
    )
    assertFalse(wrong.withinTolerance)
    assertEquals(16.0 * PI, wrong.absoluteResidual, 1e-5)

    // Open curve fails closure check explicitly.
    val openCurve = ParametricCurve3D(0.0, PI, { phi -> Vec3(radius * cos(phi), radius * sin(phi), 0.0) })
    val openFail = expectTheoremFailed(IntegralTheoremChecks.verifyStokesTheorem(field, hemisphere, listOf(openCurve)))
    assertEquals(IntegrationSide.BOUNDARY, openFail.side)
    assertTrue(openFail.failure is MathFailure.InvalidParameters)
  }

  @Test
  fun divergenceTheoremBox3DAndBall3DIncludingShiftedZeroFluxPointSource() {
    val field = VectorField3D { p -> Vec3(p.x * p.x, p.y * p.y * p.y, p.z) }
    val box = Box3D(-1.0, 1.0, 0.0, 2.0, -2.0, 3.0)
    val boxRes = expectChecked(
      IntegralTheoremChecks.verifyDivergenceTheorem(field, box, GaussLegendreOrder.N8, panels = 1, absTol = 1e-7, relTol = 1e-7),
    )
    assertTrue("Divergence Box3D failed: $boxRes", boxRes.withinTolerance)

    // Ball3D centered at (1, 0, -1), radius 2, F = r_vec = p (div F = 3 -> flux = 3 * 4/3 π R³ = 32π).
    val ball = Ball3D(Vec3(1.0, 0.0, -1.0), 2.0)
    val ballRes = expectChecked(
      IntegralTheoremChecks.verifyDivergenceTheorem(
        field = { p -> p },
        region = ball,
        order = GaussLegendreOrder.N12,
        panels = 1,
        absTol = 1e-7,
        relTol = 1e-7,
      ),
    )
    assertTrue("Divergence Ball3D failed: $ballRes", ballRes.withinTolerance)
    assertEquals(32.0 * PI, ballRes.boundaryIntegral, 1e-9)
    assertEquals(32.0 * PI, ballRes.interiorIntegral, 1e-7)

    // Flat plate Box3D: interior ExactZeroMeasure, boundary Unavailable.
    val plate = Box3D(0.0, 0.0, 0.0, 2.0, 0.0, 3.0)
    val plateRes = expectChecked(IntegralTheoremChecks.verifyDivergenceTheorem({ p -> p }, plate, GaussLegendreOrder.N4))
    assertEquals(QuadratureErrorEstimate.ExactZeroMeasure, plateRes.interiorErrorEstimate)
    assertEquals(QuadratureErrorEstimate.Unavailable, plateRes.boundaryErrorEstimate)
    assertEquals(0, plateRes.interiorOperatorEvaluations)

    // Point-source field centered at origin; ball excludes origin -> net flux = 0!
    val shiftedBall = Ball3D(Vec3(4.0, 0.0, 0.0), 1.0)
    val dipoleFreeField = VectorField3D { p ->
      val r = p.magnitude()
      p / (r * r * r)
    }
    val zeroFluxRes = expectChecked(
      IntegralTheoremChecks.verifyDivergenceTheorem(dipoleFreeField, shiftedBall, GaussLegendreOrder.N12, panels = 2, absTol = 1e-6, relTol = 1e-6),
    )
    assertTrue("Expected zero net flux outside origin: $zeroFluxRes", zeroFluxRes.withinTolerance)
    assertEquals(0.0, zeroFluxRes.boundaryIntegral, 1e-6)
  }

  @Test
  fun analyticOverrideFailureDoesNotSilentlyFallBackToFiniteDifferences() {
    var fieldCalls = 0
    val field = VectorField2D { p -> fieldCalls++; Vec2(-p.y, p.x) }
    val box = Box2D(0.0, 1.0, 0.0, 1.0)
    val failed = expectTheoremFailed(
      IntegralTheoremChecks.verifyGreensTheorem(
        field = field,
        region = box,
        order = GaussLegendreOrder.N4,
        analyticCurl = { Double.NaN },
      ),
    )
    assertEquals(IntegrationSide.INTERIOR, failed.side)
    assertTrue(failed.failure is MathFailure.NonFiniteEvaluation)
  }

  @Test
  fun conservativeDiagnosticsHandleGradientPuncturedVortexAndEmptySamples() {
    // Conservative gradient field: F = (2x, 2y).
    val gradField = VectorField2D { p -> Vec2(2.0 * p.x, 2.0 * p.y) }
    val pts = listOf(Vec2(1.0, 2.0), Vec2(-3.0, 0.5), Vec2(0.0, 0.0))
    val ok = IntegralTheoremChecks.checkConservative2D(gradField, pts, curlTolerance = 1e-6)
    assertTrue(ok is ConservativeCheckResult.Checked)
    val diag = (ok as ConservativeCheckResult.Checked).diagnostics
    assertTrue(diag.isLocallyIrrotational)
    assertTrue(diag.note.contains("multiply-connected"))

    // Punctured vortex (-y, x) / (x² + y²) has local curl = 0 everywhere away from origin,
    // yet nonzero circulation around origin -> note caveat applies!
    val vortex = VectorField2D { p ->
      val r2 = p.x * p.x + p.y * p.y
      Vec2(-p.y / r2, p.x / r2)
    }
    val vortexCheck = IntegralTheoremChecks.checkConservative2D(vortex, listOf(Vec2(1.0, 0.0), Vec2(0.0, 1.0), Vec2(-1.0, 0.0)))
    assertTrue((vortexCheck as ConservativeCheckResult.Checked).diagnostics.isLocallyIrrotational)
    val circ = VectorIntegrals.vectorLineIntegral2D(vortex, Disk2D(Vec2(0.0, 0.0), 1.0).boundaryCurve(), GaussLegendreOrder.N8, 2)
    assertEquals(2.0 * PI, (circ as QuadratureResult.Succeeded).value, 1e-12)

    // Empty sample list rejected explicitly.
    val emptyFail = IntegralTheoremChecks.checkConservative2D(gradField, emptyList())
    assertTrue(emptyFail is ConservativeCheckResult.Failed)
    assertEquals(-1, (emptyFail as ConservativeCheckResult.Failed).sampleIndex)

    // 3D conservative check with analytic override uses 0 field calls.
    var calls3 = 0
    val grad3 = VectorField3D { p -> calls3++; Vec3(p.y * p.z, p.x * p.z, p.x * p.y) }
    val ok3 = IntegralTheoremChecks.checkConservative3D(grad3, listOf(Vec3(1.0, 2.0, 3.0)), analyticCurl = { Vec3.ZERO })
    val diag3 = (ok3 as ConservativeCheckResult.Checked).diagnostics
    assertEquals(DerivativeSource.ANALYTIC_OVERRIDE, diag3.derivativeSource)
    assertEquals(0, diag3.fieldEvaluationCount)
    assertEquals(0, calls3)
  }

  @Test
  fun pathIndependenceAndPotentialRecoverySignConventions() {
    val field = VectorField2D { p -> Vec2(2.0 * p.x, 3.0 * p.y * p.y) }
    // Straight line from (0, 0) to (1, 1) and parabolic path from (0, 0) to (1, 1).
    val straight = ParametricCurve2D(0.0, 1.0, { t -> Vec2(t, t) }, { Vec2(1.0, 1.0) })
    val parabola = ParametricCurve2D(0.0, 1.0, { t -> Vec2(t, t * t) }, { t -> Vec2(1.0, 2.0 * t) })

    val cmpRes = IntegralTheoremChecks.checkPathIndependence2D(field, straight, parabola, GaussLegendreOrder.N8)
    assertTrue(cmpRes is PathIndependenceResult.Compared)
    val cmp = (cmpRes as PathIndependenceResult.Compared).comparison
    assertTrue(cmp.withinTolerance)
    // ∫ (2x dx + 3y² dy) = [x² + y³] from (0,0) to (1,1) = 2.0
    assertEquals(2.0, cmp.pathAIntegral, 1e-12)
    assertEquals(2.0, cmp.pathBIntegral, 1e-12)

    // Reversed pathB shares endpoints wrongly -> EndpointMismatch("start", ...).
    val mismatch = IntegralTheoremChecks.checkPathIndependence2D(field, straight, parabola.reversed())
    assertTrue(mismatch is PathIndependenceResult.EndpointMismatch)
    assertEquals("start", (mismatch as PathIndependenceResult.EndpointMismatch).endpoint)

    // Potential recovery sign conventions preserve errorEstimate & evaluationCount verbatim.
    val forcePot = IntegralTheoremChecks.recoverPotentialDifference2D(
      field, straight, PotentialSignConvention.FORCE_MINUS_GRAD, GaussLegendreOrder.N4,
    ) as QuadratureResult.Succeeded
    val gradPot = IntegralTheoremChecks.recoverPotentialDifference2D(
      field, straight, PotentialSignConvention.FIELD_PLUS_GRAD, GaussLegendreOrder.N4,
    ) as QuadratureResult.Succeeded
    assertEquals(-2.0, forcePot.value, 1e-12)
    assertEquals(2.0, gradPot.value, 1e-12)
    assertEquals(QuadratureErrorEstimate.Unavailable, forcePot.errorEstimate)
    assertEquals(4, forcePot.evaluationCount)
  }

  @Test
  fun multiPieceErrorEstimateAggregationFollowsStrictHierarchy() {
    // Any Unavailable dominates AdaptiveHeuristic and ExactZeroMeasure.
    val mixed = IntegralTheoremChecks.aggregateResults(
      listOf(
        QuadratureResult.Succeeded(1.0, QuadratureErrorEstimate.AdaptiveHeuristic(1e-6), 5),
        QuadratureResult.Succeeded(2.0, QuadratureErrorEstimate.Unavailable, 4),
        QuadratureResult.Succeeded(0.0, QuadratureErrorEstimate.ExactZeroMeasure, 0),
      ),
    ) as QuadratureResult.Succeeded
    assertEquals(3.0, mixed.value, 1e-14)
    assertEquals(QuadratureErrorEstimate.Unavailable, mixed.errorEstimate)
    assertEquals(9, mixed.evaluationCount)

    // All AdaptiveHeuristic sums both values and errors.
    val heur = IntegralTheoremChecks.aggregateResults(
      listOf(
        QuadratureResult.Succeeded(1.0, QuadratureErrorEstimate.AdaptiveHeuristic(2e-6), 5),
        QuadratureResult.Succeeded(2.5, QuadratureErrorEstimate.AdaptiveHeuristic(3e-6), 9),
      ),
    ) as QuadratureResult.Succeeded
    assertEquals(3.5, heur.value, 1e-14)
    assertEquals(5e-6, (heur.errorEstimate as QuadratureErrorEstimate.AdaptiveHeuristic).value, 1e-15)
    assertEquals(14, heur.evaluationCount)

    // All ExactZeroMeasure remains ExactZeroMeasure.
    val exact = IntegralTheoremChecks.aggregateResults(
      listOf(
        QuadratureResult.Succeeded(0.0, QuadratureErrorEstimate.ExactZeroMeasure, 0),
        QuadratureResult.Succeeded(0.0, QuadratureErrorEstimate.ExactZeroMeasure, 0),
      ),
    ) as QuadratureResult.Succeeded
    assertEquals(0.0, exact.value, 0.0)
    assertEquals(QuadratureErrorEstimate.ExactZeroMeasure, exact.errorEstimate)
    assertEquals(0, exact.evaluationCount)

    // Any Failed propagates immediately.
    val fail = IntegralTheoremChecks.aggregateResults(
      listOf(
        QuadratureResult.Succeeded(1.0, QuadratureErrorEstimate.AdaptiveHeuristic(1e-6), 5),
        QuadratureResult.Failed(MathFailure.NonFiniteEvaluation("boom")),
      ),
    )
    assertTrue(fail is QuadratureResult.Failed)
  }
}
