package com.example.physics.mechanics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.hypot
import kotlin.math.sqrt

class KinematicsLabEngineTest {

  private fun <T> MechanicsResult<T>.requireOk(): T =
    when (this) {
      is MechanicsResult.Ok -> value
      is MechanicsResult.Err -> throw AssertionError("Expected Ok, got Err: $failure")
    }

  @Test
  fun m1_distanceDisplacement_handlesUnidirectionalAndClosedLoop() {
    val straight = KinematicsLabEngine.evaluateDistanceDisplacement(
      DistanceDisplacementParams(outDistanceM = 80.0, returnDistanceM = 0.0, lateralOffsetM = 0.0, durationS = 10.0),
    ).requireOk()
    assertEquals(80.0, straight.metrics.first { it.label == "Distance (d)" }.value, 1e-6)
    assertEquals(80.0, straight.metrics.first { it.label == "Displacement |Δr|" }.value, 1e-6)
    assertEquals(1.0, straight.metrics.first { it.label == "Straightness |Δr|/d" }.value, 1e-6)

    val closed = KinematicsLabEngine.evaluateDistanceDisplacement(
      DistanceDisplacementParams(outDistanceM = 50.0, returnDistanceM = 50.0, lateralOffsetM = 0.0, durationS = 10.0),
    ).requireOk()
    assertEquals(100.0, closed.metrics.first { it.label == "Distance (d)" }.value, 1e-6)
    assertEquals(0.0, closed.metrics.first { it.label == "Displacement |Δr|" }.value, 1e-6)
    assertNotNull(closed.edgeNote)
    assertTrue(closed.edgeNote!!.contains("Closed loop"))

    val invalid = KinematicsLabEngine.evaluateDistanceDisplacement(
      DistanceDisplacementParams(outDistanceM = -5.0, durationS = 10.0),
    )
    assertTrue(invalid is MechanicsResult.Err)
  }

  @Test
  fun m2_to_m9_linearKinematicsAndQuadratureMatchAnalytics() {
    // M2 reversal: x0=0, v0=-4, a=2 -> reverses at t=2
    val m2 = KinematicsLabEngine.evaluateLinearMotion(
      "M2",
      LinearKinematicsParams(x0M = 0.0, v0MPerS = -4.0, accelMPerS2 = 2.0, tMaxS = 6.0, tProbeS = 5.0),
    ).requireOk()
    assertNotNull(m2.edgeNote)
    val avgSpeed = m2.metrics.first { it.label == "Avg Speed" }.value
    val avgVel = m2.metrics.first { it.label == "Avg Velocity" }.value
    assertTrue(avgSpeed > abs(avgVel))

    // M3 speeding up vs slowing down sign check
    val m3Slow = KinematicsLabEngine.evaluateLinearMotion(
      "M3",
      LinearKinematicsParams(v0MPerS = -5.0, accelMPerS2 = 2.0, jerkMPerS3 = 0.0, tMaxS = 4.0, tProbeS = 1.0),
    ).requireOk()
    assertEquals("SLOWING DOWN", m3Slow.regimeLabel)
    val m3Fast = KinematicsLabEngine.evaluateLinearMotion(
      "M3",
      LinearKinematicsParams(v0MPerS = -5.0, accelMPerS2 = -2.0, jerkMPerS3 = 0.0, tMaxS = 4.0, tProbeS = 1.0),
    ).requireOk()
    assertEquals("SPEEDING UP", m3Fast.regimeLabel)

    // M4 uniform motion -> a = 0
    val m4 = KinematicsLabEngine.evaluateLinearMotion(
      "M4",
      LinearKinematicsParams(x0M = 5.0, v0MPerS = 3.0, accelMPerS2 = 9.0, tMaxS = 10.0, tProbeS = 4.0),
    ).requireOk()
    assertEquals(17.0, m4.metrics.first { it.label == "Position x(t)" }.value, 0.25)
    assertEquals(0.0, m4.metrics.first { it.label == "Acceleration a" }.value, 1e-9)

    // M5 oscillatory non-uniform detects turning points
    val m5 = KinematicsLabEngine.evaluateLinearMotion(
      "M5",
      LinearKinematicsParams(v0MPerS = 0.0, waveAmpM = 10.0, waveFreqHz = 0.3, tMaxS = 6.0, tProbeS = 2.0),
    ).requireOk()
    assertTrue(m5.metrics.first { it.label == "Turning Points" }.value >= 2.0)

    // M6 x-t graph tangent & secant
    val m6 = KinematicsLabEngine.evaluateLinearMotion(
      "M6",
      LinearKinematicsParams(x0M = 0.0, v0MPerS = 2.0, accelMPerS2 = 2.0, tMaxS = 8.0, tProbeS = 4.0),
    ).requireOk()
    assertEquals("CONCAVE UP (a > 0)", m6.regimeLabel)

    // M7 v-t quadrature area matches exact Δx
    val m7 = KinematicsLabEngine.evaluateLinearMotion(
      "M7",
      LinearKinematicsParams(x0M = 0.0, v0MPerS = 4.0, accelMPerS2 = 2.0, tMaxS = 8.0, tProbeS = 4.0),
    ).requireOk()
    val area = m7.metrics.first { it.label == "Signed Area ∫v dt" }.value
    val exactDx = m7.metrics.first { it.label == "Exact Δx" }.value
    assertEquals(exactDx, area, 0.5)

    // M8 a-t area matches Δv
    val m8 = KinematicsLabEngine.evaluateLinearMotion(
      "M8",
      LinearKinematicsParams(x0M = 0.0, v0MPerS = 3.0, accelMPerS2 = 2.5, tMaxS = 8.0, tProbeS = 4.0),
    ).requireOk()
    val accArea = m8.metrics.first { it.label == "Area ∫a dt = Δv" }.value
    assertEquals(10.0, accArea, 0.5)

    // M9 SUVAT unreachable negative v^2 check
    val unreachable = KinematicsLabEngine.evaluateSuvat(0.0, 4.0, -2.0, 2.0, 20.0)
    assertNull(unreachable.speedFromDispMPerS)
    assertNotNull(unreachable.unreachableDetail)
  }

  @Test
  fun m10_relativeMotion_zeroDriftAndNoCrossingEdgeCases() {
    val ratio = 3.0 / 6.0
    val zeroDriftAngle = 90.0 + asin(ratio) * 180.0 / PI
    val zeroDrift = KinematicsLabEngine.evaluateRelativeMotion(
      RelativeMotionParams(
        bodySpeedMPerS = 6.0,
        bodyAngleDeg = zeroDriftAngle,
        frameSpeedMPerS = 3.0,
        frameAngleDeg = 0.0,
        riverWidthM = 60.0,
      ),
    ).requireOk()
    assertEquals(0.0, zeroDrift.metrics.first { it.label == "Downstream Drift" }.value, 1e-2)
    assertTrue(zeroDrift.edgeNote?.contains("Zero drift") == true)

    val noCross = KinematicsLabEngine.evaluateRelativeMotion(
      RelativeMotionParams(bodySpeedMPerS = 5.0, bodyAngleDeg = 180.0, frameSpeedMPerS = 3.0, frameAngleDeg = 0.0),
    ).requireOk()
    assertEquals("NO CROSSING (v_y ≤ 0)", noCross.regimeLabel)
    assertTrue(noCross.metrics.first { it.label == "Crossing Time" }.value.isNaN())
  }

  @Test
  fun m11_m12_m13_freeFallAndMultiDimensionalMotion() {
    val m11 = KinematicsLabEngine.evaluateLinearMotion(
      "M11",
      LinearKinematicsParams(x0M = 0.0, v0MPerS = 19.6133, tMaxS = 5.0, tProbeS = 2.0),
    ).requireOk()
    assertEquals(2.0, m11.metrics.first { it.label == "Time to Apex" }.value, 1e-3)
    assertEquals(19.6133, m11.metrics.first { it.label == "Max Height y_max" }.value, 1e-2)

    val m12 = KinematicsLabEngine.evaluateMultiDMotion(
      "M12",
      MultiDKinematicsParams(r0XM = 0.0, r0YM = 0.0, v0XMPerS = 4.0, v0YMPerS = 3.0, aXMPerS2 = 2.0, aYMPerS2 = -1.0, tMaxS = 5.0, tProbeS = 0.0),
    ).requireOk()
    val vx = m12.metrics.first { it.label == "v_x" }.value
    val vy = m12.metrics.first { it.label == "v_y" }.value
    assertEquals(4.0, vx, 1e-6)
    assertEquals(3.0, vy, 1e-6)
    assertEquals(hypot(vx, vy), m12.metrics.first { it.label == "Speed |v|" }.value, 1e-6)

    val m13 = KinematicsLabEngine.evaluateMultiDMotion(
      "M13",
      MultiDKinematicsParams(helixRadiusM = 5.0, helixOmegaRadPerS = 2.0, helixVzMPerS = 3.0, tMaxS = 4.0, tProbeS = 1.0),
    ).requireOk()
    val expectedPitch = 3.0 * PI
    assertEquals(expectedPitch, m13.metrics.first { it.label == "Helix Pitch" }.value, 1e-4)
  }

  @Test
  fun m14_m15_m16_projectiles_dragLossCliffTimeAndComplementarySymmetry() {
    val m14NoDrag = KinematicsLabEngine.evaluateProjectile(
      "M14",
      ProjectileLabParams(launchSpeedMPerS = 20.0, launchAngleDeg = 45.0, launchHeightM = 0.0, compareDrag = false),
    ).requireOk()
    assertEquals(SolutionOrigin.EXACT_ANALYTICAL, m14NoDrag.origin)

    val m14Drag = KinematicsLabEngine.evaluateProjectile(
      "M14",
      ProjectileLabParams(launchSpeedMPerS = 24.0, launchAngleDeg = 42.0, launchHeightM = 0.0, quadraticDragCoeffKgPerM = 0.05, compareDrag = true),
    ).requireOk()
    val vacR = m14Drag.metrics.first { it.label == "Range R" }.value
    val dragR = m14Drag.metrics.first { it.label == "Drag Range" }.value
    assertTrue("Expected drag range < vacuum range", dragR < vacR)
    assertEquals(SolutionOrigin.NUMERICAL_APPROXIMATION, m14Drag.origin)

    val m15 = KinematicsLabEngine.evaluateProjectile(
      "M15",
      ProjectileLabParams(launchSpeedMPerS = 18.0, launchHeightM = 20.0),
    ).requireOk()
    val expectedFallT = sqrt(2.0 * 20.0 / MechanicsUnits.DEFAULT_GRAVITY_M_S2)
    assertEquals(expectedFallT, m15.metrics.first { it.label == "Fall Time √(2h/g)" }.value, 1e-6)
    assertEquals(expectedFallT, m15.metrics.first { it.label == "Flight Time T" }.value, 1e-3)

    val m16 = KinematicsLabEngine.evaluateProjectile(
      "M16",
      ProjectileLabParams(launchSpeedMPerS = 25.0, launchAngleDeg = 30.0, launchHeightM = 0.0, compareComplementary = true),
    ).requireOk()
    assertEquals(
      m16.metrics.first { it.label == "Range R" }.value,
      m16.metrics.first { it.label == "Comp. Range" }.value,
      1e-4,
    )
  }

  @Test
  fun m17_to_m20_circularAndPolarKinematics_coriolisAndOriginWarning() {
    val ucm = KinematicsLabEngine.evaluateCircular(
      "M18",
      CircularLabParams(radiusM = 4.0, omega0RadPerS = 2.0, alphaRadPerS2 = 5.0, tMaxS = 6.0, tProbeS = 2.0),
    ).requireOk()
    assertEquals(0.0, ucm.polar.transverseAccelerationMPerS2, 1e-9)
    assertEquals(-16.0, ucm.polar.centripetalAccelerationTermMPerS2, 1e-6)

    val nonUcm = KinematicsLabEngine.evaluateCircular(
      "M19",
      CircularLabParams(radiusM = 4.0, omega0RadPerS = 2.0, alphaRadPerS2 = 1.5, tMaxS = 6.0, tProbeS = 0.0),
    ).requireOk()
    assertEquals(6.0, nonUcm.polar.transverseAccelerationMPerS2, 1e-6)
    assertTrue(nonUcm.accelLagDeg > 0.0)

    val polar = KinematicsLabEngine.evaluatePolar(
      PolarLabParams(r0M = 3.0, rDotMPerS = 2.0, rDDotMPerS2 = 0.0, thetaDotRadPerS = 1.5, thetaDDotRadPerS2 = 0.0, tMaxS = 4.0, tProbeS = 0.0),
    ).requireOk()
    assertEquals(6.0, polar.polar.coriolisAccelerationTermMPerS2, 1e-6)
    assertEquals(-6.75, polar.polar.centripetalAccelerationTermMPerS2, 1e-6)

    val nearOrigin = KinematicsLabEngine.evaluatePolar(
      PolarLabParams(r0M = 0.0, rDotMPerS = 0.0, rDDotMPerS2 = 0.0, thetaDotRadPerS = 1.0, tMaxS = 4.0, tProbeS = 0.0),
    ).requireOk()
    assertNotNull(nearOrigin.edgeNote)
    assertTrue(nearOrigin.edgeNote!!.contains("Origin singularity"))
  }
}
