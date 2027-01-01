package com.example.physics.mf

import com.example.ui.mf.MATH_LEGEND_SWATCH_WIDTH_DP
import com.example.ui.mf.splitFiniteSegments
import com.example.ui.mf.visibleBarLabelIndices
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.pow

class MathRemediationRegressionTest {

  @Test
  fun mf15_usesPropagatedRssContributionsForDominanceAndHandlesNegativeZeroAndUnary() {
    // A + B: A has smaller relative unc (1%) but larger RSS contribution (1.0 vs 0.1)
    val addOut = MathFoundationsFacade.measurementErrors(
      MathFoundationsParams(uncOp = 0, measA = 100.0, uncA = 1.0, measB = 1.0, uncB = 0.1),
    )
    assertNull(addOut.errorMessage)
    assertEquals("A", addOut.detailMetrics.first { it.label == "Dominant source" }.value)

    // A - B with negative A: |A| = 10 => rel unc A = 5%, RSS contrib A = 0.5 > B = 0.2
    val subOut = MathFoundationsFacade.measurementErrors(
      MathFoundationsParams(uncOp = 1, measA = -10.0, uncA = 0.5, measB = 2.0, uncB = 0.2),
    )
    assertNull(subOut.errorMessage)
    assertEquals("A", subOut.detailMetrics.first { it.label == "Dominant source" }.value)
    assertTrue(subOut.detailMetrics.first { it.label == "A ± σ_A" }.value.contains("5.00%"))

    // Unary power A^p excludes operand B completely
    val powOut = MathFoundationsFacade.measurementErrors(
      MathFoundationsParams(uncOp = 4, measA = 3.0, uncA = 0.1, measB = 999.0, uncB = 500.0, uncExponent = 2.0),
    )
    assertNull(powOut.errorMessage)
    assertTrue(powOut.detailMetrics.none { it.label.startsWith("B") || it.label.contains("∂f/∂B") })
    assertEquals("A (unary)", powOut.detailMetrics.first { it.label == "Dominant source" }.value)
    val powBars = (powOut.visual as MathVisualPayload.BarChart).bars
    assertEquals(listOf("c_A", "σ_f"), powBars.map { it.label })

    // Zero operand produces explicit undefined relative uncertainty rather than divide-by-zero masking
    val zeroOut = MathFoundationsFacade.measurementErrors(
      MathFoundationsParams(uncOp = 0, measA = 0.0, uncA = 0.5, measB = 2.0, uncB = 0.1),
    )
    assertNull(zeroOut.errorMessage)
    assertNotNull(zeroOut.note)
    assertTrue(zeroOut.note!!.contains("undefined", ignoreCase = true))
    assertTrue(zeroOut.detailMetrics.first { it.label == "A ± σ_A" }.value.contains("undefined"))
    assertEquals("A", zeroOut.detailMetrics.first { it.label == "Dominant source" }.value)

    // Division by zero surfaces an error
    val divErr = MathFoundationsFacade.measurementErrors(
      MathFoundationsParams(uncOp = 3, measA = 2.0, uncA = 0.1, measB = 0.0, uncB = 0.1),
    )
    assertNotNull(divErr.errorMessage)

    // Multiplication preserves correct dominance from RSS contributions
    val mulOut = MathFoundationsFacade.measurementErrors(
      MathFoundationsParams(uncOp = 2, measA = 10.0, uncA = 0.1, measB = 2.0, uncB = 0.5),
    )
    assertNull(mulOut.errorMessage)
    assertEquals("B", mulOut.detailMetrics.first { it.label == "Dominant source" }.value)
  }

  @Test
  fun mf46_separatesSPlaneFromTimeDomainAndArgandBreaksNonFiniteSegments() {
    val out = MathAdvancedToolsFacade.laplaceTransforms(
      MathAdvancedToolsParams(laplaceOmegaN = 2.0, laplaceZeta = 0.35),
    )
    assertNull(out.errorMessage)
    val argand = out.visual as MathVisualPayload.ArgandPlot
    assertTrue("s-plane must not carry rescaled time-domain curve", argand.curveXs.isEmpty())
    assertTrue("s-plane must not carry rescaled time-domain curve", argand.curveYs.isEmpty())
    assertEquals(2, argand.poles.size)
    assertTrue(argand.poles.all { it.x.isFinite() && it.y.isFinite() && it.x < 0.0 })

    val stepChart = out.secondaryVisual as MathVisualPayload.LineChart
    assertEquals("Time t (s)", stepChart.xLabel)
    assertEquals("Amplitude y(t)", stepChart.yLabel)
    assertTrue(stepChart.series.first().xs.isNotEmpty())

    // Argand segment splitter excludes NaN/Inf and preserves finite points after invalid samples
    val segments = splitFiniteSegments(
      xs = listOf(0.0, 1.0, Double.NaN, 2.0, 3.0, Double.POSITIVE_INFINITY, 4.0),
      ys = listOf(0.0, 1.0, 0.5, 2.0, 3.0, 1.0, 4.0),
    )
    assertEquals(3, segments.size)
    assertEquals(listOf(0.0 to 0.0, 1.0 to 1.0), segments[0])
    assertEquals(listOf(2.0 to 2.0, 3.0 to 3.0), segments[1])
    assertEquals(listOf(4.0 to 4.0), segments[2])

    // Explicit ArgandPlot zeros data model retains finite zero coordinates
    val withZeros = MathVisualPayload.ArgandPlot(
      title = "Pole-Zero Test",
      poles = listOf(MathMarker(-1.0, 1.0, "×", MathColorRole.ERROR)),
      zeros = listOf(MathMarker(-2.5, 0.0, "○", MathColorRole.PRIMARY)),
    )
    assertEquals(1, withZeros.zeros.size)
    assertEquals(-2.5, withZeros.zeros.first().x, 1e-12)
  }

  @Test
  fun mf48_andSharedCharts_barLabelAlignmentLegendSwatchAndPoissonTailMass() {
    assertTrue("Legend swatch width must be > 0 dp", MATH_LEGEND_SWATCH_WIDTH_DP > 0)

    // Binomial (13 bars): first and last indices always included and in bounds
    val bin = MathAdvancedToolsFacade.statisticalDistributions(
      MathAdvancedToolsParams(probKind = 1, probParam = 0.5),
    )
    val binBars = (bin.visual as MathVisualPayload.BarChart).bars
    assertEquals(13, binBars.size)
    assertEquals(1.0, binBars.sumOf { it.value }, 1e-6)
    val binLabelIdx = visibleBarLabelIndices(binBars.size)
    assertTrue(0 in binLabelIdx && binBars.lastIndex in binLabelIdx)
    assertTrue(binLabelIdx.all { it in binBars.indices })

    // Poisson lambda = 7.2 (probParam = 0.9): extends beyond k=15 until tail <= 1e-4 without artificial renorm
    val pois = MathAdvancedToolsFacade.statisticalDistributions(
      MathAdvancedToolsParams(probKind = 2, probParam = 0.9),
    )
    val poisBars = (pois.visual as MathVisualPayload.BarChart).bars
    assertTrue("Expected Poisson support > 16 bars for lambda=7.2, got ${poisBars.size}", poisBars.size > 16)
    val rawSum = poisBars.sumOf { it.value }
    assertTrue("Expected captured mass >= 0.9999, got $rawSum", rawSum >= 0.9999)
    assertTrue("Raw sum must not exceed 1.0 (no artificial inflation)", rawSum <= 1.0 + 1e-12)
    val capturedMetric = pois.primaryMetrics.first { it.label == "Captured ΣP" }.value.toDouble()
    assertEquals(rawSum, capturedMetric, 1e-4)
    val poisLabelIdx = visibleBarLabelIndices(poisBars.size)
    assertTrue(0 in poisLabelIdx && poisBars.lastIndex in poisLabelIdx)
    assertTrue(poisLabelIdx.size <= 12)
  }

  @Test
  fun mf49_scaleAwareMatrixSingularityAndConditionClassification() {
    // 1. Small-scale well-conditioned matrix 1e-6 * I
    val small = MathAdvancedToolsFacade.matricesAndLinearAlgebra(
      MathAdvancedToolsParams(matA11 = 1e-6, matA12 = 0.0, matA22 = 1e-6),
    )
    assertEquals("YES", small.primaryMetrics[2].value)
    assertEquals("2 (full rank)", small.detailMetrics.first { it.label == "Numerical rank" }.value)
    val smallInv = (small.visual as MathVisualPayload.MatrixView).secondaryValues
    assertEquals(1e6, smallInv[0][0], 1e-3)

    // 2. Ordinary well-conditioned matrix
    val ord = MathAdvancedToolsFacade.matricesAndLinearAlgebra(
      MathAdvancedToolsParams(matA11 = 3.0, matA12 = 1.0, matA22 = 2.0),
    )
    assertEquals("YES", ord.primaryMetrics[2].value)

    // 3. Genuinely singular matrix
    val sing = MathAdvancedToolsFacade.matricesAndLinearAlgebra(
      MathAdvancedToolsParams(matA11 = 1.0, matA12 = 1.0, matA22 = 1.0),
    )
    assertEquals("SINGULAR", sing.primaryMetrics[2].value)
    assertEquals("1", sing.detailMetrics.first { it.label == "Numerical rank" }.value)

    // 4. Poorly conditioned matrices: ill-conditioned (full rank) vs rank-deficient near eps
    val ill = MathAdvancedToolsFacade.matricesAndLinearAlgebra(
      MathAdvancedToolsParams(matA11 = 1.0, matA12 = 0.0, matA22 = 1e-12),
    )
    assertEquals("ILL-CONDITIONED", ill.primaryMetrics[2].value)
    assertTrue(ill.detailMetrics.first { it.label == "Numerical rank" }.value.startsWith("2"))

    val nearZeroRank = MathAdvancedToolsFacade.matricesAndLinearAlgebra(
      MathAdvancedToolsParams(matA11 = 1.0, matA12 = 0.0, matA22 = 1e-16),
    )
    assertEquals("SINGULAR", nearZeroRank.primaryMetrics[2].value)
    assertEquals("1", nearZeroRank.detailMetrics.first { it.label == "Numerical rank" }.value)
  }

  @Test
  fun mf51_physicalInertiaTensorValidationRejectsNonPdAndTriangleViolations() {
    // Valid rigid-body inertia tensor (e.g., diag(2, 3, 4): PD and 2+3 >= 4)
    val valid = MathAdvancedToolsFacade.evaluatePhysicalInertiaTensor(2.0, 3.0, 4.0, 0.0, 0.0, 0.0)
    assertNull(valid.errorMessage)
    assertTrue(valid.primaryMetrics.all { it.unit == "kg·m²" })
    assertEquals("PASS", valid.detailMetrics.first { it.label == "PD (Cholesky)" }.value)
    assertEquals("PASS", valid.detailMetrics.first { it.label == "Triangle ineq." }.value)

    // Symmetric non-positive-definite tensor (slider-reachable case)
    val nonPd = MathAdvancedToolsFacade.evaluatePhysicalInertiaTensor(0.5, 0.5, 0.7, 0.0, 1.5, 0.0)
    assertNotNull(nonPd.errorMessage)
    assertEquals("INVALID", nonPd.primaryMetrics[0].value)
    assertFalse("Non-physical moments must not carry kg·m²", nonPd.primaryMetrics.any { it.unit == "kg·m²" })
    assertEquals("FAIL", nonPd.detailMetrics.first { it.label == "PD (Cholesky)" }.value)

    // Positive-definite tensor violating principal-moment triangle inequality (1 + 1 < 3)
    val badTri = MathAdvancedToolsFacade.evaluatePhysicalInertiaTensor(1.0, 1.0, 3.0, 0.0, 0.0, 0.0)
    assertNotNull(badTri.errorMessage)
    assertEquals("INVALID", badTri.primaryMetrics[0].value)
    assertFalse(badTri.primaryMetrics.any { it.unit == "kg·m²" })
    assertEquals("PASS", badTri.detailMetrics.first { it.label == "PD (Cholesky)" }.value)
    assertEquals("FAIL", badTri.detailMetrics.first { it.label == "Triangle ineq." }.value)
  }

  @Test
  fun mf53_numericalOdeUsesInteractiveParametersAndValidatesDomain() {
    val base = MathAdvancedToolsFacade.numericalOdeSolutions(
      MathAdvancedToolsParams(odeDecayRate = 1.0, odeTEnd = 2.0, odeMaxSteps = 64),
    )
    val faster = MathAdvancedToolsFacade.numericalOdeSolutions(
      MathAdvancedToolsParams(odeDecayRate = 2.0, odeTEnd = 3.0, odeMaxSteps = 128),
    )
    assertNull(base.errorMessage)
    assertNull(faster.errorMessage)
    assertTrue(base.equationReadout != faster.equationReadout)
    assertTrue(base.primaryMetrics[0].label != faster.primaryMetrics[0].label)
    val exactFaster = faster.detailMetrics.first { it.label.startsWith("Exact y") }.value.toDouble()
    assertEquals(exp(-6.0), exactFaster, 1e-6)
    val rk4Slope = base.primaryMetrics[2].value.toDouble()
    assertTrue("Expected RK4 slope near 4, got $rk4Slope", rk4Slope in 3.7..4.3)

    val invalid = MathAdvancedToolsFacade.numericalOdeSolutions(
      MathAdvancedToolsParams(odeDecayRate = -1.0, odeTEnd = 2.0, odeMaxSteps = 64),
    )
    assertNotNull(invalid.errorMessage)
  }

  @Test
  fun mf54_errorPropagationNoSilentFallbackAndAlignedMarkerDomain() {
    val valid = MathAdvancedToolsFacade.errorPropagationMode(
      MathAdvancedToolsParams(errBaseVal = 4.0, errSigma = 0.1, errPower = 2.0),
    )
    assertNull(valid.errorMessage)
    assertEquals("2.00", valid.primaryMetrics[2].value)

    // At x = 0 with p = 2, f(0) = 0 => condition number is undefined (must NOT fall back to 2.00)
    val undef = MathAdvancedToolsFacade.errorPropagationMode(
      MathAdvancedToolsParams(errBaseVal = 0.0, errSigma = 0.1, errPower = 2.0),
    )
    assertNotNull(undef.errorMessage)
    assertTrue(undef.primaryMetrics[2].value.startsWith("Undefined"))

    // Slider upper boundary x = 6.0 must stay inside curve domain without clamping to 4.0
    val high = MathAdvancedToolsFacade.errorPropagationMode(
      MathAdvancedToolsParams(errBaseVal = 6.0, errSigma = 0.12, errPower = 2.0),
    )
    val highChart = high.visual as MathVisualPayload.LineChart
    assertEquals(6.0, highChart.series.first().xs.last(), 1e-9)
    assertEquals(6.0, highChart.markers.first().x, 1e-9)
    assertEquals(6.0, highChart.xMaxOverride!!, 1e-9)

    // Slider lower boundary x = 0.6 stays inside curve domain
    val low = MathAdvancedToolsFacade.errorPropagationMode(
      MathAdvancedToolsParams(errBaseVal = 0.6, errSigma = 0.05, errPower = 2.0),
    )
    val lowChart = low.visual as MathVisualPayload.LineChart
    assertEquals(0.6, lowChart.markers.first().x, 1e-9)
    assertTrue(lowChart.xMinOverride!! <= 0.6)
  }

  @Test
  fun mf55_upwindAmplificationMatchesAnalyticalFormulaAndHandlesNonFiniteInputs() {
    // Stable damped: C = 1.0 * 0.08 / 0.1 = 0.8 => G(pi) = 1 - 1.6 = -0.6 => |G(pi)| = 0.6
    val stable = MathAdvancedToolsFacade.stabilityAndConvergence(
      MathAdvancedToolsParams(cflSpeed = 1.0, cflDt = 0.08, cflDx = 0.1),
    )
    assertNull(stable.errorMessage)
    assertEquals("STABLE", stable.primaryMetrics[1].value)
    val expectedStable20 = 0.6.pow(20.0)
    assertEquals(expectedStable20, stable.primaryMetrics[2].value.toDouble(), 1e-4)
    val stableYs = (stable.visual as MathVisualPayload.LineChart).series.first().ys
    assertEquals(0.6.pow(10.0), stableYs[10], 1e-9)

    // Exact Nyquist annihilation at C = 0.5 => |G(pi)| = 0
    val exactDamp = MathAdvancedToolsFacade.stabilityAndConvergence(
      MathAdvancedToolsParams(cflSpeed = 1.0, cflDt = 0.05, cflDx = 0.1),
    )
    assertEquals("STABLE", exactDamp.primaryMetrics[1].value)
    assertEquals(0.0, exactDamp.primaryMetrics[2].value.toDouble(), 1e-12)

    // Unstable: C = 2.0 * 0.1 / 0.1 = 2.0 => G(pi) = 1 - 4 = -3.0 => |G(pi)| = 3.0
    val unstable = MathAdvancedToolsFacade.stabilityAndConvergence(
      MathAdvancedToolsParams(cflSpeed = 2.0, cflDt = 0.1, cflDx = 0.1),
    )
    assertNull(unstable.errorMessage)
    assertEquals("BLOW-UP", unstable.primaryMetrics[1].value)
    val expectedUnstable20 = 3.0.pow(20.0)
    assertEquals(expectedUnstable20, unstable.primaryMetrics[2].value.toDouble(), expectedUnstable20 * 1e-3)
    val unstableYs = (unstable.visual as MathVisualPayload.LineChart).series.first().ys
    assertEquals(3.0.pow(2.0), unstableYs[2], 1e-9)

    // Non-finite and invalid parameters must be reported INVALID, never BLOW-UP
    val nanOut = MathAdvancedToolsFacade.stabilityAndConvergence(
      MathAdvancedToolsParams(cflSpeed = Double.NaN, cflDt = 0.05, cflDx = 0.1),
    )
    assertNotNull(nanOut.errorMessage)
    assertEquals("INVALID", nanOut.primaryMetrics[1].value)

    val infOut = MathAdvancedToolsFacade.stabilityAndConvergence(
      MathAdvancedToolsParams(cflSpeed = Double.POSITIVE_INFINITY, cflDt = 0.05, cflDx = 0.1),
    )
    assertNotNull(infOut.errorMessage)
    assertEquals("INVALID", infOut.primaryMetrics[1].value)

    val zeroDx = MathAdvancedToolsFacade.stabilityAndConvergence(
      MathAdvancedToolsParams(cflSpeed = 1.0, cflDt = 0.05, cflDx = 0.0),
    )
    assertNotNull(zeroDx.errorMessage)
    assertEquals("INVALID", zeroDx.primaryMetrics[1].value)
  }
}
