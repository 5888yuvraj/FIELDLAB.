package com.example.physics.waves

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.hypot

class LissajousFiguresEngineTest {

  @Test
  fun ratioReductionAndClosure_matchExpectedPeriod() {
    val reducible = LissajousParameters(amplitudeA = 1.0, amplitudeB = 1.0, freqA = 4, freqB = 6, deltaRad = 0.0)
    assertTrue(reducible.isReducible)
    assertEquals(2, reducible.reducedP)
    assertEquals(3, reducible.reducedQ)
    assertEquals("2:3", reducible.ratioLabel)
    assertEquals(PI, reducible.closedPeriodSeconds, 1e-12)

    val engine = LissajousFiguresEngine(reducible)
    assertEquals(engine.trajectory.first().xM, engine.trajectory.last().xM, 1e-12)
    assertEquals(engine.trajectory.first().yM, engine.trajectory.last().yM, 1e-12)
  }

  @Test
  fun oneToOneSpecialCases_lineCircleAndEllipse() {
    val line = LissajousFiguresEngine(LissajousParameters.straightLine())
    assertTrue(line.geometry.isRetraced)
    assertTrue(line.geometry.crossings.isEmpty())
    assertTrue(line.geometry.symmetry.acrossDiagonalPos)
    assertTrue(line.geometry.symmetry.centralOrigin)
    assertTrue(line.geometry.classification.contains("Line"))

    val circle = LissajousFiguresEngine(LissajousParameters.circle())
    assertFalse(circle.geometry.isRetraced)
    assertTrue(circle.geometry.symmetry.acrossXAxis)
    assertTrue(circle.geometry.symmetry.acrossYAxis)
    assertTrue(circle.geometry.symmetry.acrossDiagonalPos)
    assertTrue(circle.geometry.symmetry.acrossDiagonalNeg)
    circle.trajectory.forEach { assertEquals(1.0, hypot(it.xM, it.yM), 1e-12) }

    val ellipse = LissajousFiguresEngine(LissajousParameters.ellipse())
    assertFalse(ellipse.geometry.isRetraced)
    assertEquals(FigureBounds(-1.2, 1.2, -0.8, 0.8), ellipse.geometry.bounds)
    assertTrue(ellipse.geometry.symmetry.centralOrigin)
    assertFalse(ellipse.geometry.symmetry.acrossDiagonalPos)
  }

  @Test
  fun figureEightAndRetraced1To2_distinguishedByExactPhase() {
    val fig8 = LissajousFiguresEngine(LissajousParameters.figureEight())
    assertFalse(fig8.geometry.isRetraced)
    assertEquals(1, fig8.geometry.crossings.size)
    assertEquals(0.0, fig8.geometry.crossings.first().x, 0.03)
    assertEquals(0.0, fig8.geometry.crossings.first().y, 0.03)
    assertTrue(fig8.geometry.symmetry.acrossXAxis)
    assertTrue(fig8.geometry.symmetry.acrossYAxis)
    assertTrue(fig8.geometry.symmetry.centralOrigin)

    val retraced = LissajousFiguresEngine(LissajousParameters.ratio1To2Retraced())
    assertTrue(retraced.geometry.isRetraced)
    assertTrue(retraced.geometry.crossings.isEmpty())
  }

  @Test
  fun higherOrderRatios_2To3_3To4_3To5_detectCrossingsAndLobes() {
    val f23 = LissajousFiguresEngine(LissajousParameters.ratio2To3())
    assertFalse(f23.geometry.isRetraced)
    assertTrue("Expected >=4 horizontal lobes on 2:3, got ${f23.geometry.horizontalLobes.size}", f23.geometry.horizontalLobes.size >= 4)
    assertTrue("Expected >=3 vertical lobes on 2:3, got ${f23.geometry.verticalLobes.size}", f23.geometry.verticalLobes.size >= 3)
    assertTrue("Expected self-intersections on 2:3, got ${f23.geometry.crossings.size}", f23.geometry.crossings.size >= 2)

    val f34 = LissajousFiguresEngine(LissajousParameters.ratio3To4())
    assertFalse(f34.geometry.isRetraced)
    assertTrue(f34.geometry.crossings.size >= 4)

    val f35 = LissajousFiguresEngine(LissajousParameters.ratio3To5())
    assertFalse(f35.geometry.isRetraced)
    assertTrue(f35.geometry.crossings.size >= 4)
  }

  @Test
  fun amplitudeScaling_preservesTopologyAndScalesBounds() {
    val base = LissajousFiguresEngine(LissajousParameters(1.0, 1.0, 2, 3, 0.0))
    val scaled = LissajousFiguresEngine(LissajousParameters(1.5, 0.5, 2, 3, 0.0))
    assertEquals(base.geometry.isRetraced, scaled.geometry.isRetraced)
    assertEquals(base.geometry.crossings.size, scaled.geometry.crossings.size)
    assertEquals(base.geometry.horizontalLobes.size, scaled.geometry.horizontalLobes.size)
    assertEquals(FigureBounds(-1.5, 1.5, -0.5, 0.5), scaled.geometry.bounds)
  }

  @Test
  fun degenerateDeterminismAndValidation() {
    val deg = LissajousFiguresEngine(LissajousParameters(amplitudeA = 0.0, amplitudeB = 1.0, freqA = 2, freqB = 3, deltaRad = 0.0))
    assertTrue(deg.geometry.isDegenerate)
    assertTrue(deg.geometry.isRetraced)

    val p = LissajousParameters.ratio3To4()
    val a = LissajousFiguresEngine(p)
    val b = LissajousFiguresEngine(p)
    repeat(100) {
      assertTrue(a.step(1.0 / 60.0))
      assertTrue(b.step(1.0 / 60.0))
    }
    assertEquals(a.snapshot().x, b.snapshot().x, 0.0)
    assertEquals(a.snapshot().y, b.snapshot().y, 0.0)
    assertFalse(a.step(0.0))
    assertFalse(a.step(Double.NaN))

    assertThrows(IllegalArgumentException::class.java) { LissajousParameters(amplitudeA = -1.0) }
    assertThrows(IllegalArgumentException::class.java) { LissajousParameters(freqA = 0) }
    assertThrows(IllegalArgumentException::class.java) { LissajousParameters(freqB = -2) }
    assertThrows(IllegalArgumentException::class.java) { LissajousParameters(deltaRad = Double.POSITIVE_INFINITY) }
  }
}
