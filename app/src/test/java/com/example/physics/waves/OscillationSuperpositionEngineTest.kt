package com.example.physics.waves

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.sqrt

class OscillationSuperpositionEngineTest {

  @Test
  fun straightLine_inPhaseAndOppositePhase() {
    val inPhase = OscillationSuperpositionEngine(SuperpositionParameters.straightLine(amplitudeM = 1.2, oppositePhase = false))
    assertEquals(SuperpositionShape.STRAIGHT_LINE, inPhase.analysis.shape)
    assertEquals(SuperpositionPhaseCase.IN_PHASE, inPhase.analysis.phaseCase)
    assertEquals(SuperpositionPeriodicity.CLOSED_PERIODIC, inPhase.analysis.periodicity)
    assertEquals(1, inPhase.analysis.ratioP)
    assertEquals(1, inPhase.analysis.ratioQ)

    val ptsIn = inPhase.sampleAnalyticalTrajectory(120)
    ptsIn.forEach { assertEquals(it.xM, it.yM, 1e-12) }

    val opp = OscillationSuperpositionEngine(SuperpositionParameters.straightLine(amplitudeM = 0.8, oppositePhase = true))
    assertEquals(SuperpositionShape.STRAIGHT_LINE, opp.analysis.shape)
    assertEquals(SuperpositionPhaseCase.OPPOSITE_PHASE, opp.analysis.phaseCase)
    opp.sampleAnalyticalTrajectory(120).forEach { assertEquals(-it.xM, it.yM, 1e-12) }
  }

  @Test
  fun circleAndEllipse_quadratureAndUnequalAmplitudes() {
    val circle = OscillationSuperpositionEngine(SuperpositionParameters.circle(amplitudeM = 1.1))
    assertEquals(SuperpositionShape.CIRCLE, circle.analysis.shape)
    assertEquals(SuperpositionPhaseCase.QUADRATURE, circle.analysis.phaseCase)
    assertTrue(circle.analysis.isClosed)
    circle.sampleAnalyticalTrajectory(180).forEach {
      assertEquals(1.1, hypot(it.xM, it.yM), 1e-12)
    }

    val ellipse = OscillationSuperpositionEngine(SuperpositionParameters.ellipse())
    assertEquals(SuperpositionShape.ELLIPSE, ellipse.analysis.shape)
    assertEquals(SuperpositionPhaseCase.GENERAL, ellipse.analysis.phaseCase)
    assertEquals(PI, ellipse.analysis.closedPeriodSeconds!!, 1e-12)
    // Verify endpoint closes cleanly back to t = 0.
    val pts = ellipse.sampleAnalyticalTrajectory(240)
    assertEquals(pts.first().xM, pts.last().xM, 1e-12)
    assertEquals(pts.first().yM, pts.last().yM, 1e-12)
  }

  @Test
  fun lissajousRatios_figureEightAnd2To3And3To2() {
    val fig8 = OscillationSuperpositionEngine(SuperpositionParameters.figureEight())
    assertEquals(SuperpositionShape.FIGURE_EIGHT, fig8.analysis.shape)
    assertEquals("1:2", fig8.analysis.ratioLabel)
    assertEquals(2.0 * PI, fig8.analysis.closedPeriodSeconds!!, 1e-12)
    // Passes through origin at t = 0 and t = pi.
    val mid = fig8.snapshotAt(PI)
    assertEquals(0.0, mid.xM, 1e-12)
    assertEquals(0.0, mid.yM, 1e-12)

    val l12 = OscillationSuperpositionEngine(SuperpositionParameters.lissajous1To2())
    assertEquals(SuperpositionShape.LISSAJOUS_CLOSED, l12.analysis.shape)
    assertEquals("1:2", l12.analysis.ratioLabel)

    val l23 = OscillationSuperpositionEngine(SuperpositionParameters.lissajous2To3())
    assertEquals(SuperpositionShape.LISSAJOUS_CLOSED, l23.analysis.shape)
    assertEquals("2:3", l23.analysis.ratioLabel)
    assertEquals(2.0 * PI, l23.analysis.closedPeriodSeconds!!, 1e-12)
    val pts23 = l23.sampleAnalyticalTrajectory(360)
    assertEquals(pts23.first().xM, pts23.last().xM, 1e-12)
    assertEquals(pts23.first().yM, pts23.last().yM, 1e-12)

    val l32 = OscillationSuperpositionEngine(
      SuperpositionParameters(omegaXRadPerS = 3.0, omegaYRadPerS = 2.0, phaseYRad = PI / 2.0),
    )
    assertEquals("3:2", l32.analysis.ratioLabel)
    assertEquals(2.0 * PI, l32.analysis.closedPeriodSeconds!!, 1e-12)
    assertTrue(l32.analysis.isClosed)
  }

  @Test
  fun quasiperiodicIrrationalRatio_isClassifiedAsOpen() {
    val open = OscillationSuperpositionEngine(SuperpositionParameters.quasiperiodicSqrt2())
    assertEquals(SuperpositionPeriodicity.OPEN_QUASIPERIODIC, open.analysis.periodicity)
    assertEquals(SuperpositionShape.QUASIPERIODIC_OPEN, open.analysis.shape)
    assertFalse(open.analysis.isClosed)
    assertNull(open.analysis.ratioP)
    assertNull(open.analysis.closedPeriodSeconds)
    assertEquals(sqrt(2.0), open.analysis.frequencyRatio, 1e-12)

    val pts = open.sampleAnalyticalTrajectory(sampleCount = 400, openCycles = 12.0)
    assertTrue(hypot(pts.last().xM - pts.first().xM, pts.last().yM - pts.first().yM) > 1e-2)
  }

  @Test
  fun degenerateAxisAndPointCases_areHandledExplicitly() {
    val pt = OscillationSuperpositionEngine(SuperpositionParameters(amplitudeXM = 0.0, amplitudeYM = 0.0))
    assertEquals(SuperpositionPeriodicity.STATIC_POINT, pt.analysis.periodicity)
    assertEquals(SuperpositionShape.POINT, pt.analysis.shape)

    val axisX = OscillationSuperpositionEngine(SuperpositionParameters(amplitudeXM = 1.0, amplitudeYM = 0.0))
    assertEquals(SuperpositionPeriodicity.ONE_DIMENSIONAL_AXIS, axisX.analysis.periodicity)
    assertEquals(SuperpositionShape.AXIS_X, axisX.analysis.shape)
    assertNotNull(axisX.analysis.closedPeriodSeconds)

    val axisY = OscillationSuperpositionEngine(SuperpositionParameters(amplitudeXM = 0.0, amplitudeYM = 1.0))
    assertEquals(SuperpositionPeriodicity.ONE_DIMENSIONAL_AXIS, axisY.analysis.periodicity)
    assertEquals(SuperpositionShape.AXIS_Y, axisY.analysis.shape)
  }

  @Test
  fun kinematicsDeterminismAndValidation() {
    val p = SuperpositionParameters.lissajous2To3()
    val a = OscillationSuperpositionEngine(p)
    val b = OscillationSuperpositionEngine(p)
    repeat(150) {
      assertTrue(a.step(1.0 / 60.0))
      assertTrue(b.step(1.0 / 60.0))
    }
    val sa = a.snapshot()
    val sb = b.snapshot()
    assertEquals(sa.xM, sb.xM, 0.0)
    assertEquals(sa.yM, sb.yM, 0.0)
    assertEquals(sa.vxMPerS, sb.vxMPerS, 0.0)
    assertEquals(sa.vyMPerS, sb.vyMPerS, 0.0)
    // Exact SHM acceleration check: aᵢ = −ωᵢ² xᵢ
    assertEquals(-p.omegaXRadPerS * p.omegaXRadPerS * sa.xM, sa.axMPerS2, 1e-12)
    assertEquals(-p.omegaYRadPerS * p.omegaYRadPerS * sa.yM, sa.ayMPerS2, 1e-12)
    assertTrue(abs(sa.displacementMagnitudeM - hypot(sa.xM, sa.yM)) < 1e-12)

    assertFalse(a.step(0.0))
    assertFalse(a.step(-0.1))
    assertFalse(a.step(Double.NaN))
    assertFalse(a.step(Double.POSITIVE_INFINITY))

    assertThrows(IllegalArgumentException::class.java) { SuperpositionParameters(amplitudeXM = -0.1) }
    assertThrows(IllegalArgumentException::class.java) { SuperpositionParameters(omegaXRadPerS = 0.0) }
    assertThrows(IllegalArgumentException::class.java) { SuperpositionParameters(omegaYRadPerS = -1.0) }
    assertThrows(IllegalArgumentException::class.java) { SuperpositionParameters(phaseXRad = Double.NaN) }
    assertThrows(IllegalArgumentException::class.java) { a.sampleAnalyticalTrajectory(sampleCount = 1) }
  }
}
