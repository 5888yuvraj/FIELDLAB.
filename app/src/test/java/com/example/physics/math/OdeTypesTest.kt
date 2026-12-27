package com.example.physics.math

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class OdeTypesTest {
  private fun <T> expectOk(result: AnalysisResult<T>): T {
    assertTrue("Expected Ok, got $result", result is AnalysisResult.Ok)
    return (result as AnalysisResult.Ok).value
  }

  private fun expectErr(result: AnalysisResult<*>): AnalysisFailure {
    assertTrue("Expected Err, got $result", result is AnalysisResult.Err)
    return (result as AnalysisResult.Err).failure
  }

  @Test
  fun odeState_defensiveOwnershipAndSignedZeroCanonicalization() {
    val src = doubleArrayOf(1.0, 2.0, 3.0)
    val state = OdeState(-0.0, src)
    src[0] = -999.0

    assertEquals(0L, state.t.toRawBits())
    assertEquals(3, state.dimension)
    assertEquals(1.0, state[0], 0.0)

    val copied = state.copyValues()
    copied[1] = 888.0
    assertEquals(2.0, state[1], 0.0)

    val target = DoubleArray(3)
    state.copyValuesInto(target)
    assertArrayEquals(doubleArrayOf(1.0, 2.0, 3.0), target, 0.0)
    assertTrue(state.isFinite())

    val nonFinite = OdeState(0.0, doubleArrayOf(1.0, Double.NaN))
    assertFalse(nonFinite.isFinite())
  }

  @Test
  fun mechanicalState_defensiveOwnershipAndValidation() {
    val q = doubleArrayOf(1.0, -2.0)
    val v = doubleArrayOf(3.0, 4.0)
    val state = MechanicalState(-0.0, q, v)
    q[0] = 999.0
    v[1] = -999.0

    assertEquals(0L, state.t.toRawBits())
    assertEquals(1.0, state.positionAt(0), 0.0)
    assertEquals(4.0, state.velocityAt(1), 0.0)

    val qCopy = state.copyPosition()
    val vCopy = state.copyVelocity()
    qCopy[0] = 123.0
    vCopy[1] = 456.0
    assertEquals(1.0, state.positionAt(0), 0.0)
    assertEquals(4.0, state.velocityAt(1), 0.0)

    assertThrows(IllegalArgumentException::class.java) {
      MechanicalState(0.0, doubleArrayOf(1.0), doubleArrayOf(1.0, 2.0))
    }
    assertThrows(IllegalArgumentException::class.java) {
      MechanicalState(0.0, doubleArrayOf(), doubleArrayOf())
    }
  }

  @Test
  fun odeTrajectory_andMechanicalTrajectory_areDeeplyImmutable() {
    val times = doubleArrayOf(-0.0, 0.5, 1.0)
    val states = arrayOf(
      doubleArrayOf(1.0, 2.0),
      doubleArrayOf(3.0, 4.0),
      doubleArrayOf(5.0, 6.0),
    )
    val traj = OdeTrajectory(times, states)
    times[0] = 99.0
    states[0][0] = -99.0

    assertEquals(0L, traj.timeAt(0).toRawBits())
    assertEquals(1.0, traj.stateAt(0)[0], 0.0)

    val outTimes = traj.copyTimes()
    outTimes[2] = -42.0
    assertEquals(1.0, traj.timeAt(2), 0.0)
    assertArrayEquals(doubleArrayOf(1.0, 3.0, 5.0), traj.copyComponent(0), 0.0)

    val pos = arrayOf(doubleArrayOf(1.0), doubleArrayOf(2.0))
    val vel = arrayOf(doubleArrayOf(3.0), doubleArrayOf(4.0))
    val mechTimes = doubleArrayOf(-0.0, 1.0)
    val mechTraj = MechanicalTrajectory(mechTimes, pos, vel)
    mechTimes[1] = 99.0
    pos[0][0] = -10.0
    vel[1][0] = -20.0

    assertEquals(0L, mechTraj.timeAt(0).toRawBits())
    assertEquals(1.0, mechTraj.timeAt(1), 0.0)
    assertEquals(1.0, mechTraj.stateAt(0).positionAt(0), 0.0)
    assertEquals(4.0, mechTraj.stateAt(1).velocityAt(0), 0.0)
  }

  @Test
  fun denseOutputSegment_defensiveOwnershipAndExactEndpoints() {
    val r1 = doubleArrayOf(1.0, 2.0)
    val r2 = doubleArrayOf(3.0, 4.0)
    val r3 = doubleArrayOf(0.5, -0.5)
    val r4 = doubleArrayOf(-0.2, 0.2)
    val r5 = doubleArrayOf(0.1, -0.1)
    val yEnd = doubleArrayOf(4.0, 6.0)

    val seg = DenseOutputSegment(-0.0, 1.0, r1, r2, r3, r4, r5, yEnd)
    r1[0] = 999.0
    r2[0] = 999.0
    r3[0] = 999.0
    r4[0] = 999.0
    r5[0] = 999.0
    yEnd[0] = -999.0

    assertEquals(0L, seg.tStart.toRawBits())
    val s0 = expectOk(seg.evaluate(0.0))
    val s1 = expectOk(seg.evaluate(1.0))
    assertArrayEquals(doubleArrayOf(1.0, 2.0), s0.copyValues(), 0.0)
    assertArrayEquals(doubleArrayOf(4.0, 6.0), s1.copyValues(), 0.0)

    val returnedStart = seg.copyStartState()
    val returnedEnd = seg.copyEndState()
    returnedStart[0] = -123.0
    returnedEnd[0] = -456.0
    assertArrayEquals(doubleArrayOf(1.0, 2.0), seg.copyStartState(), 0.0)
    assertArrayEquals(doubleArrayOf(4.0, 6.0), seg.copyEndState(), 0.0)

    val out = DoubleArray(2)
    seg.evaluateInto(0.5, out)
    val evalMid = expectOk(seg.evaluate(0.5))
    assertArrayEquals(evalMid.copyValues(), out, 0.0)
  }

  @Test
  fun odeDenseOutput_defensiveListOwnershipAndSampleAtPrecedence() {
    val seg = DenseOutputSegment(
      tStart = 0.0,
      tEnd = 1.0,
      r1 = doubleArrayOf(0.0),
      r2 = doubleArrayOf(1.0),
      r3 = doubleArrayOf(0.0),
      r4 = doubleArrayOf(0.0),
      r5 = doubleArrayOf(0.0),
      yEnd = doubleArrayOf(1.0),
    )
    val mutableSegs = mutableListOf(seg)
    val anchor = doubleArrayOf(0.0)
    val dense = OdeDenseOutput(0.0, 1.0, anchor, mutableSegs)
    mutableSegs.clear()
    anchor[0] = 777.0

    assertEquals(1, dense.segmentCount)
    assertEquals(0.0, dense.copyAnchorState()[0], 0.0)

    // Precedence 1: empty -> InvalidInput
    assertTrue(expectErr(dense.sampleAt(doubleArrayOf())) is AnalysisFailure.InvalidInput)

    // Precedence 2: non-finite beats out-of-range and unordered -> NonFiniteInput
    assertTrue(
      expectErr(dense.sampleAt(doubleArrayOf(10.0, Double.NaN, 0.2))) is AnalysisFailure.NonFiniteInput,
    )

    // Precedence 3: out-of-range beats unordered/duplicate -> DomainError
    assertTrue(
      expectErr(dense.sampleAt(doubleArrayOf(0.8, 0.2, 1.5))) is AnalysisFailure.DomainError,
    )

    // Precedence 4: duplicate or non-monotone -> InvalidInput
    assertTrue(
      expectErr(dense.sampleAt(doubleArrayOf(0.2, 0.2, 0.5))) is AnalysisFailure.InvalidInput,
    )
    assertTrue(
      expectErr(dense.sampleAt(doubleArrayOf(0.5, 0.2))) is AnalysisFailure.InvalidInput,
    )

    // Single valid query succeeds
    val single = expectOk(dense.sampleAt(doubleArrayOf(0.25)))
    assertEquals(1, single.sampleCount)
    assertEquals(0.25, single.stateAt(0)[0], 1e-15)

    // Uniform sample on non-zero span
    val uniform = expectOk(dense.sampleUniform(5))
    assertEquals(5, uniform.sampleCount)
    assertEquals(0.0, uniform.timeAt(0), 0.0)
    assertEquals(1.0, uniform.timeAt(4), 0.0)
    assertEquals(0.5, uniform.stateAt(2)[0], 1e-15)
    assertTrue(expectErr(dense.sampleUniform(1)) is AnalysisFailure.InvalidInput)
  }

  @Test
  fun odeDenseOutput_zeroSpanAndBackwardValidation() {
    val zeroDense = OdeDenseOutput(-0.0, 0.0, doubleArrayOf(3.5), emptyList())
    assertTrue(zeroDense.isZeroSpan)
    assertEquals(0L, zeroDense.tStart.toRawBits())
    assertEquals(0L, zeroDense.tEnd.toRawBits())

    assertEquals(3.5, expectOk(zeroDense.evaluate(-0.0))[0], 0.0)
    assertEquals(1, expectOk(zeroDense.sampleUniform(1)).sampleCount)
    assertTrue(expectErr(zeroDense.sampleUniform(2)) is AnalysisFailure.InvalidInput)
    assertTrue(expectErr(zeroDense.sampleAt(doubleArrayOf(-0.0, 0.0))) is AnalysisFailure.InvalidInput)
    assertTrue(expectErr(zeroDense.sampleAt(doubleArrayOf(0.1))) is AnalysisFailure.DomainError)

    val backSeg = DenseOutputSegment(
      tStart = 1.0,
      tEnd = 0.0,
      r1 = doubleArrayOf(1.0),
      r2 = doubleArrayOf(-1.0),
      r3 = doubleArrayOf(0.0),
      r4 = doubleArrayOf(0.0),
      r5 = doubleArrayOf(0.0),
      yEnd = doubleArrayOf(0.0),
    )
    val backDense = OdeDenseOutput(1.0, 0.0, doubleArrayOf(1.0), listOf(backSeg))
    val backSamples = expectOk(backDense.sampleAt(doubleArrayOf(1.0, 0.5, 0.0)))
    assertEquals(3, backSamples.sampleCount)
    assertEquals(0.5, backSamples.stateAt(1)[0], 1e-15)
    assertTrue(expectErr(backDense.sampleAt(doubleArrayOf(0.0, 0.5))) is AnalysisFailure.InvalidInput)
  }

  @Test
  fun configValidation_rejectsInvalidParameters() {
    assertThrows(IllegalArgumentException::class.java) { OdeStepConfig(0) }
    assertThrows(IllegalArgumentException::class.java) { SubstepConfig(0, 0.1) }
    assertThrows(IllegalArgumentException::class.java) { SubstepConfig(1, 0.0) }
    assertThrows(IllegalArgumentException::class.java) { AdaptiveOdeConfig(safetyFactor = 1.0) }
    assertThrows(IllegalArgumentException::class.java) { AdaptiveOdeConfig(minShrinkFactor = 0.0) }
    assertThrows(IllegalArgumentException::class.java) { AdaptiveOdeConfig(maxGrowthFactor = 0.5) }
    assertThrows(IllegalArgumentException::class.java) { AdaptiveOdeConfig(minStepSize = 2.0, maxStepSize = 1.0) }
    assertThrows(IllegalArgumentException::class.java) { AdaptiveOdeConfig(maxSteps = 10, maxAttempts = 5) }
    assertThrows(IllegalArgumentException::class.java) {
      OdeStats(-1, 0, 0L, 0.0, 0.0, 0.0, 0.0)
    }
    assertThrows(IllegalArgumentException::class.java) {
      OdeStats(1, 0, 1L, 0.1, -0.1, 0.1, 0.1)
    }
  }
}
