package com.example.physics.math

import kotlin.math.ceil
import kotlin.math.pow
import kotlin.math.ulp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StabilityDiagnosticsTest {

  private fun <T> expectOk(res: AnalysisResult<T>): T {
    assertTrue("Expected Ok but got $res", res is AnalysisResult.Ok)
    return (res as AnalysisResult.Ok<T>).value
  }

  private fun expectErr(res: AnalysisResult<*>): AnalysisFailure {
    assertTrue("Expected Err but got $res", res is AnalysisResult.Err)
    return (res as AnalysisResult.Err).failure
  }

  @Test
  fun classifiesAllNineConvergenceBehaviorsAndPrecedence() {
    // 1. NON_FINITE
    val nonFinite = expectOk(StabilityDiagnostics.analyzeSequence(doubleArrayOf(1.0, Double.NaN, 0.5, 0.25)))
    assertEquals(ConvergenceBehavior.NON_FINITE, nonFinite.behavior)

    // 2. INSUFFICIENT_DATA
    val insufficient = expectOk(StabilityDiagnostics.analyzeSequence(doubleArrayOf(1.0, 0.5, 0.25)))
    assertEquals(ConvergenceBehavior.INSUFFICIENT_DATA, insufficient.behavior)

    // 3. DIVERGING
    val diverging = expectOk(
      StabilityDiagnostics.analyzeSequence(
        iterates = doubleArrayOf(1.0, 2.0, 4.0, 8.0),
        residuals = doubleArrayOf(1.0, 2.0, 4.0, 8.0),
      ),
    )
    assertEquals(ConvergenceBehavior.DIVERGING, diverging.behavior)

    // 4. STAGNATING (stuck iterates without residuals -> isResidualAtFloor == null)
    val stuckIterates = expectOk(StabilityDiagnostics.analyzeSequence(doubleArrayOf(1.0, 1.0, 1.0, 1.0, 1.0)))
    assertEquals(ConvergenceBehavior.STAGNATING, stuckIterates.behavior)
    assertEquals(ActiveSignalKind.ITERATE_DIFFERENCES, stuckIterates.activeSignalKind)
    assertNull(stuckIterates.isResidualAtFloor)

    // STAGNATING with nonzero residual (NOT at floor)
    val stuckNonZeroRes = expectOk(
      StabilityDiagnostics.analyzeSequence(
        iterates = doubleArrayOf(1.0, 1.0, 1.0, 1.0),
        residuals = doubleArrayOf(0.5, 0.5, 0.5, 0.5),
      ),
    )
    assertEquals(ConvergenceBehavior.STAGNATING, stuckNonZeroRes.behavior)
    assertEquals(ActiveSignalKind.RESIDUALS, stuckNonZeroRes.activeSignalKind)
    assertEquals(false, stuckNonZeroRes.isResidualAtFloor)

    // STAGNATING with residual at floor
    val residualFloor = expectOk(
      StabilityDiagnostics.analyzeSequence(
        iterates = doubleArrayOf(1.0, 1.0, 1.0, 1.0),
        residuals = doubleArrayOf(1e-14, 1e-14, 1e-14, 1e-14),
      ),
    )
    assertEquals(ConvergenceBehavior.STAGNATING, residualFloor.behavior)
    assertEquals(true, residualFloor.isResidualAtFloor)

    // 5. OSCILLATING (damped alternating sequence takes precedence over CONVERGING_*)
    val dampedOsc = expectOk(
      StabilityDiagnostics.analyzeSequence(
        iterates = doubleArrayOf(1.0, -0.5, 0.25, -0.125, 0.0625),
        residuals = doubleArrayOf(1.0, -0.5, 0.25, -0.125, 0.0625),
      ),
    )
    assertEquals(ConvergenceBehavior.OSCILLATING, dampedOsc.behavior)
    assertEquals(1.0, dampedOsc.signFlipFraction!!, 1e-15)

    // 6. CONVERGING_QUADRATIC (p = 2.0)
    val eQuad = DoubleArray(4) { i -> 0.5.pow(2.0.pow(i.toDouble())) }
    val quad = expectOk(StabilityDiagnostics.analyzeSequence(doubleArrayOf(0.0, 0.1, 0.2, 0.3), residuals = eQuad))
    assertEquals(ConvergenceBehavior.CONVERGING_QUADRATIC, quad.behavior)
    assertEquals(2.0, quad.observedOrder!!, 1e-10)

    // 7. CONVERGING_SUPERLINEAR (p = 1.5)
    val eSup = DoubleArray(4)
    eSup[0] = 0.5
    for (i in 1 until 4) eSup[i] = eSup[i - 1].pow(1.5)
    val sup = expectOk(StabilityDiagnostics.analyzeSequence(doubleArrayOf(0.0, 0.1, 0.2, 0.3), residuals = eSup))
    assertEquals(ConvergenceBehavior.CONVERGING_SUPERLINEAR, sup.behavior)
    assertEquals(1.5, sup.observedOrder!!, 1e-10)

    // 8. CONVERGING_LINEAR (p = 1.0)
    val lin = expectOk(
      StabilityDiagnostics.analyzeSequence(
        iterates = doubleArrayOf(0.0, 1.0, 1.5, 1.75, 1.875),
      ),
    )
    assertEquals(ConvergenceBehavior.CONVERGING_LINEAR, lin.behavior)
    assertEquals(1.0, lin.observedOrder!!, 1e-10)

    // 9. UNCLASSIFIED (irregular finite positive sequence)
    val irregular = expectOk(
      StabilityDiagnostics.analyzeSequence(
        iterates = doubleArrayOf(0.0, 1.0, 2.0, 3.0, 4.0),
        residuals = doubleArrayOf(1.0, 0.2, 0.8, 0.3, 0.5),
      ),
    )
    assertEquals(ConvergenceBehavior.UNCLASSIFIED, irregular.behavior)
  }

  @Test
  fun amplificationDiagnosticsDistinguishExactZeroSubnormalRoundToZeroAndOverflow() {
    val exactZero = expectOk(StabilityDiagnostics.analyzeAmplification(0.0, steps = 10))
    assertEquals(AmplificationRegime.EXACT_ZERO, exactZero.regime)
    assertEquals(0.0, exactZero.projectedMagnitudeAtN, 0.0)
    assertNull(exactZero.logMagnitudeAtN)
    assertTrue(exactZero.isStable)
    assertFalse(exactZero.willUnderflowAtN)
    assertFalse(exactZero.mayRoundToZero)
    assertFalse(exactZero.underflowedToZero)
    assertFalse(exactZero.willOverflowAtN)

    val zeroSteps = expectOk(StabilityDiagnostics.analyzeAmplification(1e200, steps = 0))
    assertEquals(1.0, zeroSteps.projectedMagnitudeAtN, 0.0)
    assertFalse(zeroSteps.willOverflowAtN)
    assertFalse(zeroSteps.willUnderflowAtN)

    // Subnormal-only (1e-320 is subnormal and > 0).
    val subnormal = expectOk(StabilityDiagnostics.analyzeAmplification(1e-160, steps = 2))
    assertTrue(subnormal.willUnderflowAtN)
    assertFalse(subnormal.mayRoundToZero)
    assertFalse(subnormal.underflowedToZero)
    assertTrue(subnormal.projectedMagnitudeAtN > 0.0)

    // Exact binary64 subnormal boundary: 2^-1074 = Double.MIN_VALUE; 2^-1075 rounds to 0 under round-to-nearest-even.
    val minSub = expectOk(StabilityDiagnostics.analyzeAmplification(0.5, steps = 1074))
    assertTrue(minSub.willUnderflowAtN)
    assertFalse(minSub.mayRoundToZero)
    assertFalse(minSub.underflowedToZero)
    assertEquals(Double.MIN_VALUE, minSub.projectedMagnitudeAtN, 0.0)

    val halfMinSub = expectOk(StabilityDiagnostics.analyzeAmplification(0.5, steps = 1075))
    assertTrue(halfMinSub.willUnderflowAtN)
    assertTrue(halfMinSub.mayRoundToZero)
    assertTrue(halfMinSub.underflowedToZero)
    assertEquals(0.0, halfMinSub.projectedMagnitudeAtN, 0.0)

    // Overflow.
    val overflow = expectOk(StabilityDiagnostics.analyzeAmplification(1e200, steps = 2))
    assertEquals(AmplificationRegime.GROWING, overflow.regime)
    assertFalse(overflow.isStable)
    assertTrue(overflow.willOverflowAtN)
    assertTrue(overflow.projectedMagnitudeAtN.isInfinite())
  }

  @Test
  fun dimensionlessHelpersPreventIntermediateOverflowAndWraparound() {
    // Courant intermediate overflow: 1e200 * 1e200 overflows, but (1e200 * 1e200) / 1e150 = 1e250.
    val cfl = expectOk(StabilityDiagnostics.courantNumber(1e200, 1e200, 1e150))
    assertEquals(1e250, cfl, 1e236)
    assertEquals(0.0, expectOk(StabilityDiagnostics.courantNumber(0.0, 1.0, 1.0)), 0.0)
    assertTrue(expectErr(StabilityDiagnostics.courantNumber(1.0, 1.0, 0.0)) is AnalysisFailure.InvalidInput)
    assertTrue(expectErr(StabilityDiagnostics.courantNumber(1e200, 1e200, 1.0)) is AnalysisFailure.NonFiniteOutput)

    // Diffusion number with tiny dx = 1e-200 (dx^2 would underflow to 0).
    val diffOk = expectOk(StabilityDiagnostics.diffusionNumber(1e-200, 1e-200, 1e-200))
    assertEquals(1.0, diffOk, 1e-14)
    val diffLarge = expectOk(StabilityDiagnostics.diffusionNumber(1.0, 1e-200, 1e-200))
    assertEquals(1e200, diffLarge, 1e186)
    assertTrue(expectErr(StabilityDiagnostics.diffusionNumber(1.0, 1.0, 1e-200)) is AnalysisFailure.NonFiniteOutput)
    assertTrue(expectErr(StabilityDiagnostics.diffusionNumber(1.0, -1.0, 1.0)) is AnalysisFailure.InvalidInput)

    // Phase advance.
    assertEquals(6.0, expectOk(StabilityDiagnostics.phaseAdvance(3.0, 2.0)), 1e-15)
    assertTrue(expectErr(StabilityDiagnostics.phaseAdvance(1e200, 1e200)) is AnalysisFailure.NonFiniteOutput)
    assertTrue(expectErr(StabilityDiagnostics.phaseAdvance(-1.0, 1.0)) is AnalysisFailure.InvalidInput)

    // Safe substep count.
    assertEquals(0, expectOk(StabilityDiagnostics.safeSubstepCount(0.0, 0.1)))
    assertEquals(4, expectOk(StabilityDiagnostics.safeSubstepCount(1.0, 0.3)))
    assertTrue(expectErr(StabilityDiagnostics.safeSubstepCount(1e12, 1.0, maxSubsteps = 1_000_000)) is AnalysisFailure.LimitExceeded)
    assertTrue(expectErr(StabilityDiagnostics.safeSubstepCount(1e12, 1.0, maxSubsteps = Int.MAX_VALUE)) is AnalysisFailure.LimitExceeded)
    assertTrue(expectErr(StabilityDiagnostics.safeSubstepCount(10.0, 0.0)) is AnalysisFailure.InvalidInput)
    // Exact boundary / ULP guard check: every returned count n satisfies totalAdvance / n <= maxPerStep.
    val n = expectOk(StabilityDiagnostics.safeSubstepCount(1.0, 0.1))
    assertTrue(1.0 / n.toDouble() <= 0.1)
  }

  @Test
  fun safeSubstepCountOneUlpGuardCorrectsCeilingAndRespectsMaxSubsteps() {
    val totalAdvance = 11.9
    val maxPerStep = 0.7
    val initialCeil = ceil(totalAdvance / maxPerStep).toInt()

    // Confirm initial ceiling estimate fails the postcondition by exactly 1 ULP of maxPerStep.
    assertEquals(17, initialCeil)
    val initialStep = totalAdvance / initialCeil.toDouble()
    assertTrue("Expected $initialStep > $maxPerStep", initialStep > maxPerStep)
    assertEquals(maxPerStep.ulp, initialStep - maxPerStep, 0.0)

    // Guard must increment 17 -> 18 so the returned count satisfies totalAdvance / n <= maxPerStep.
    val corrected = expectOk(StabilityDiagnostics.safeSubstepCount(totalAdvance, maxPerStep))
    assertEquals(18, corrected)
    assertTrue(corrected > initialCeil)
    assertTrue(totalAdvance / corrected.toDouble() <= maxPerStep)

    // Guard must still enforce maxSubsteps when initialCeil <= maxSubsteps but incremented count exceeds it.
    val blockedByCap = expectErr(
      StabilityDiagnostics.safeSubstepCount(totalAdvance, maxPerStep, maxSubsteps = initialCeil),
    )
    assertTrue(blockedByCap is AnalysisFailure.LimitExceeded)
  }
}
