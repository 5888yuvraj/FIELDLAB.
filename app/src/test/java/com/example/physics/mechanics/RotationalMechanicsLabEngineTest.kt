package com.example.physics.mechanics

import com.example.physics.foundations.InertiaTensor
import com.example.physics.foundations.Quaternion
import com.example.physics.math.Vec3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

class RotationalMechanicsLabEngineTest {

  private fun <T> MechanicsResult<T>.requireOk(): T =
    when (this) {
      is MechanicsResult.Ok -> value
      is MechanicsResult.Err -> throw AssertionError("Expected Ok, got Err: $failure")
    }

  private fun assertVecClose(expected: Vec3, actual: Vec3, tol: Double = 1e-9) {
    val err = (expected - actual).magnitude()
    assertTrue("Vector mismatch: expected=$expected actual=$actual (err=$err > $tol)", err <= tol)
  }

  // ---- M56: Two-dimensional collisions ----

  @Test
  fun m56_contactNormalFromImpactParameter_headOnObliqueAndGuards() {
    val headOn = WorkEnergyMomentumLabEngine.contactNormalFromImpactParameter2D(
      radius1M = 0.5,
      radius2M = 0.5,
      impactParameterM = 0.0,
    ).requireOk()
    assertVecClose(Vec3.UNIT_X, headOn, 1e-12)

    val oblique = WorkEnergyMomentumLabEngine.contactNormalFromImpactParameter2D(
      radius1M = 0.5,
      radius2M = 0.5,
      impactParameterM = 0.5,
      approachDirection = Vec3.UNIT_X,
    ).requireOk()
    assertEquals(1.0, oblique.magnitude(), 1e-12)
    assertEquals(0.5, oblique.y, 1e-12)
    assertEquals(sqrt(0.75), oblique.x, 1e-12)

    // Grazing / miss rejected
    assertTrue(
      WorkEnergyMomentumLabEngine.contactNormalFromImpactParameter2D(0.5, 0.5, 1.0) is MechanicsResult.Err,
    )
    assertTrue(
      WorkEnergyMomentumLabEngine.contactNormalFromImpactParameter2D(0.5, 0.5, -1.2) is MechanicsResult.Err,
    )
    // Non-planar approach direction rejected
    assertTrue(
      WorkEnergyMomentumLabEngine.contactNormalFromImpactParameter2D(0.5, 0.5, 0.1, Vec3(1.0, 0.0, 0.2)) is MechanicsResult.Err,
    )
    // Invalid radii rejected
    assertTrue(
      WorkEnergyMomentumLabEngine.contactNormalFromImpactParameter2D(0.0, 0.5, 0.1) is MechanicsResult.Err,
    )
  }

  @Test
  fun m56_collision2D_equalMassElasticAndGuards() {
    // Classic equal-mass billiard-ball glancing elastic collision: scattering angle between v1' and v2' is 90 deg
    val res = WorkEnergyMomentumLabEngine.evaluateCollision2DFromImpactParameter(
      m1Kg = 1.0,
      v1BeforeMPerS = Vec3(4.0, 0.0, 0.0),
      radius1M = 0.5,
      m2Kg = 1.0,
      v2BeforeMPerS = Vec3.ZERO,
      radius2M = 0.5,
      impactParameterM = 0.5,
      restitution = 1.0,
    ).requireOk()

    assertEquals(CollisionType.ELASTIC, res.collision.type)
    assertEquals(0.0, res.momentumResidualKgMPerS, 1e-10)
    assertEquals(0.0, res.collision.outcome.kineticEnergyLossJ, 1e-10)
    assertEquals(0.0, res.v1AfterMPerS.dot(res.v2AfterMPerS), 1e-10)
    assertNotNull(res.body1DeflectionAngleRad)
    assertNull(res.body2DeflectionAngleRad) // initially at rest
    assertEquals(0.5, res.impactParameterM!!, 1e-12)
    assertEquals(1.0, res.combinedRadiusM!!, 1e-12)

    // Non-planar velocity or normal rejected
    assertTrue(
      WorkEnergyMomentumLabEngine.evaluateCollision2D(
        1.0, Vec3(1.0, 0.0, 0.5), 1.0, Vec3.ZERO, Vec3.UNIT_X, 1.0,
      ) is MechanicsResult.Err,
    )
    assertTrue(
      WorkEnergyMomentumLabEngine.evaluateCollision2D(
        1.0, Vec3(1.0, 0.0, 0.0), 1.0, Vec3.ZERO, Vec3(1.0, 0.0, 0.5), 1.0,
      ) is MechanicsResult.Err,
    )
    // Zero relative velocity rejected for impact parameter adapter
    assertTrue(
      WorkEnergyMomentumLabEngine.evaluateCollision2DFromImpactParameter(
        1.0, Vec3(2.0, 1.0, 0.0), 0.5, 1.0, Vec3(2.0, 1.0, 0.0), 0.5, 0.1,
      ) is MechanicsResult.Err,
    )
  }

  // ---- M57: Explosions and recoil ----

  @Test
  fun m57_twoBodyRecoil_restMovingParentAndGuards() {
    val rest = WorkEnergyMomentumLabEngine.evaluateTwoBodyRecoil(
      m1Kg = 2.0,
      m2Kg = 6.0,
      releasedEnergyJ = 24.0,
      separationDirection = Vec3(3.0, 4.0, 0.0),
    ).requireOk()
    assertVecClose(Vec3.ZERO, rest.momentumBeforeKgMPerS, 1e-12)
    assertVecClose(Vec3.ZERO, rest.momentumAfterKgMPerS, 1e-10)
    assertEquals(24.0, rest.deltaKineticEnergyJ, 1e-10)
    assertEquals(3.0, rest.comSpeedRatioV1OverV2, 1e-12)

    val moving = WorkEnergyMomentumLabEngine.evaluateTwoBodyRecoil(
      m1Kg = 2.0,
      m2Kg = 6.0,
      releasedEnergyJ = 24.0,
      separationDirection = Vec3.UNIT_X,
      parentVelocityMPerS = Vec3(5.0, -2.0, 1.0),
    ).requireOk()
    assertVecClose(moving.momentumBeforeKgMPerS, moving.momentumAfterKgMPerS, 1e-10)
    assertEquals(24.0, moving.deltaKineticEnergyJ, 1e-10)

    // Invalid inputs
    assertTrue(WorkEnergyMomentumLabEngine.evaluateTwoBodyRecoil(1.0, 1.0, -5.0) is MechanicsResult.Err)
    assertTrue(WorkEnergyMomentumLabEngine.evaluateTwoBodyRecoil(Double.NaN, 1.0, 5.0) is MechanicsResult.Err)
    assertTrue(WorkEnergyMomentumLabEngine.evaluateTwoBodyRecoil(1.0, 1.0, Double.POSITIVE_INFINITY) is MechanicsResult.Err)
  }

  // ---- M58: Centre of mass ----

  @Test
  fun m58_centreOfMass_discreteAndCompositeBody() {
    val sys = ParticleSystem(
      listOf(
        ParticleState("a", massKg = 2.0, positionM = Vec3(-1.0, 0.0, 0.0), velocityMPerS = Vec3(3.0, 0.0, 0.0)),
        ParticleState("b", massKg = 6.0, positionM = Vec3(3.0, 4.0, 0.0), velocityMPerS = Vec3(-1.0, 2.0, 0.0)),
      ),
    )
    val res = WorkEnergyMomentumLabEngine.evaluateCentreOfMass(
      system = sys,
      externalNetForceN = Vec3(16.0, -8.0, 0.0),
    ).requireOk()

    assertNull(res.compositeRigidBody)
    assertEquals(8.0, res.comResult.totalMassKg, 1e-12)
    assertVecClose(Vec3(2.0, 3.0, 0.0), res.comResult.positionM, 1e-12)
    assertVecClose(Vec3(0.0, 1.5, 0.0), res.comResult.velocityMPerS, 1e-12)
    assertVecClose(Vec3(2.0, -1.0, 0.0), res.comAccelerationMPerS2, 1e-12)
    assertEquals(0.0, res.comResult.konigResidualJ, 1e-10)

    // Composite dumbbell: two 2 kg spheres of radius 0.2 m at x = ±1 m
    val partInertia = InertiaTensor.solidSphere(2.0, 0.2)
    val comp = WorkEnergyMomentumLabEngine.evaluateCompositeBodyCentreOfMass(
      parts = listOf(
        CompositeBodyPart("left", 2.0, Vec3(-1.0, 0.0, 0.0), partInertia),
        CompositeBodyPart("right", 2.0, Vec3(1.0, 0.0, 0.0), partInertia),
      ),
      externalNetForceN = Vec3(8.0, 0.0, 0.0),
    ).requireOk()
    assertNotNull(comp.compositeRigidBody)
    assertVecClose(Vec3.ZERO, comp.comResult.positionM, 1e-12)
    assertVecClose(Vec3(2.0, 0.0, 0.0), comp.comAccelerationMPerS2, 1e-12)
    val expectedIzz = 2.0 * (0.4 * 2.0 * 0.04 + 2.0 * 1.0)
    assertEquals(expectedIzz, comp.compositeRigidBody!!.inertiaAboutCom.matrix[2, 2], 1e-10)

    assertTrue(
      WorkEnergyMomentumLabEngine.evaluateCentreOfMass(sys, Vec3(Double.NaN, 0.0, 0.0)) is MechanicsResult.Err,
    )
  }

  // ---- M59–M61: Angular displacement, velocity & acceleration ----

  @Test
  fun m59_m61_uniformAverageAndSpeedFromDisplacement() {
    val u = RotationalMechanicsLabEngine.evaluateUniformAngularKinematics(
      initialThetaRad = 0.5,
      initialOmegaRadPerS = 2.0,
      alphaRadPerS2 = 1.5,
      timeS = 4.0,
      radiusM = 0.5,
    ).requireOk()
    // θ = 0.5 + 8 + 12 = 20.5 rad, ω = 2 + 6 = 8 rad/s
    assertEquals(20.5, u.thetaRad, 1e-12)
    assertEquals(20.0, u.deltaThetaRad, 1e-12)
    assertTrue(u.wrappedThetaRad >= 0.0 && u.wrappedThetaRad < 2.0 * PI)
    assertEquals(20.0 / (2.0 * PI), u.revolutions, 1e-12)
    assertEquals(8.0, u.omegaRadPerS, 1e-12)
    assertEquals(10.0, u.arcLengthM!!, 1e-12)
    assertEquals(4.0, u.tangentialSpeedMPerS!!, 1e-12)
    assertEquals(0.75, u.tangentialAccelMPerS2!!, 1e-12)
    assertEquals(-32.0, u.centripetalAccelMPerS2!!, 1e-12)

    val omegaFinal = RotationalMechanicsLabEngine.evaluateAngularSpeedFromDisplacement(
      omega0RadPerS = 3.0,
      alphaRadPerS2 = 2.0,
      deltaThetaRad = 4.0,
    ).requireOk()
    assertEquals(5.0, omegaFinal, 1e-12)
    assertTrue(
      RotationalMechanicsLabEngine.evaluateAngularSpeedFromDisplacement(2.0, -5.0, 1.0) is MechanicsResult.Err,
    )

    val avg = RotationalMechanicsLabEngine.evaluateAverageAngularKinematics(
      theta0Rad = 1.0,
      theta1Rad = 13.0,
      t0S = 2.0,
      t1S = 5.0,
      omega0RadPerS = 2.0,
      omega1RadPerS = 11.0,
    ).requireOk()
    assertEquals(4.0, avg.averageOmegaRadPerS, 1e-12)
    assertEquals(3.0, avg.averageAlphaRadPerS2!!, 1e-12)
    assertTrue(
      RotationalMechanicsLabEngine.evaluateAverageAngularKinematics(0.0, 1.0, 3.0, 3.0) is MechanicsResult.Err,
    )
  }

  @Test
  fun m59_m61_variableAngularKinematics_matchesExactCubicSolution() {
    // α(t) = c * t => ω(t) = ω₀ + ½ c t², θ(t) = θ₀ + ω₀ t + ⅙ c t³
    val theta0 = 0.25
    val omega0 = 1.2
    val c = 2.4
    val duration = 3.0
    val res = RotationalMechanicsLabEngine.evaluateVariableAngularKinematics(
      initialThetaRad = theta0,
      initialOmegaRadPerS = omega0,
      durationS = duration,
      sampleCount = 30,
      alphaAtTime = { t -> c * t },
    ).requireOk()

    val expectedOmega = omega0 + 0.5 * c * duration * duration
    val expectedTheta = theta0 + omega0 * duration + (c * duration * duration * duration) / 6.0
    assertEquals(31, res.samples.size)
    assertEquals(expectedOmega, res.finalOmegaRadPerS, 1e-8)
    assertEquals(expectedTheta, res.finalThetaRad, 1e-8)
    assertEquals(expectedTheta - theta0, res.netDisplacementRad, 1e-8)

    // Non-finite α(t) returns Err cleanly
    val bad = RotationalMechanicsLabEngine.evaluateVariableAngularKinematics(
      initialThetaRad = 0.0,
      initialOmegaRadPerS = 0.0,
      durationS = 1.0,
      sampleCount = 10,
      alphaAtTime = { t -> if (t > 0.4) Double.NaN else 1.0 },
    )
    assertTrue(bad is MechanicsResult.Err)
  }

  // ---- M62: Torque & angular impulse ----

  @Test
  fun m62_torqueAndAngularImpulse() {
    val tq = RotationalMechanicsLabEngine.evaluateTorque(
      leverArmM = Vec3(2.0, 0.0, 0.0),
      forceN = Vec3(0.0, 5.0, 0.0),
    ).requireOk()
    assertVecClose(Vec3(0.0, 0.0, 10.0), tq.torqueNm, 1e-12)
    assertEquals(10.0, tq.magnitudeNm, 1e-12)
    assertEquals(10.0, tq.signedTorqueZNm, 1e-12)
    assertEquals(2.0, tq.perpendicularLeverArmM!!, 1e-12)
    assertEquals(90.0, tq.angleDeg!!, 1e-12)

    val zero = RotationalMechanicsLabEngine.evaluateTorque(Vec3.ZERO, Vec3(1.0, 2.0, 3.0)).requireOk()
    assertNull(zero.angleRad)

    val j = RotationalMechanicsLabEngine.evaluateAngularImpulse(Vec3(0.0, 0.0, 4.0), 2.5).requireOk()
    assertVecClose(Vec3(0.0, 0.0, 10.0), j, 1e-12)
    assertTrue(RotationalMechanicsLabEngine.evaluateAngularImpulse(Vec3.UNIT_Z, -1.0) is MechanicsResult.Err)
  }

  // ---- M63–M64: Moment of inertia & radius of gyration ----

  @Test
  fun m63_m64_inertiaPresetsPointMassesAndRadiusOfGyration() {
    val hoop = RotationalMechanicsLabEngine.evaluateInertiaPreset(
      InertiaShapePreset.HOLLOW_CYLINDER_HOOP, massKg = 4.0, radiusM = 0.5, lengthM = 0.0,
    ).requireOk()
    assertEquals(1.0, hoop.tensor.matrix[2, 2], 1e-12) // M R^2
    assertTrue(hoop.isPositiveSemidefinite)
    assertTrue(hoop.isStrictlyPositiveDefinite)

    val annular = RotationalMechanicsLabEngine.evaluateInertiaPreset(
      InertiaShapePreset.ANNULAR_CYLINDER, massKg = 2.0, radiusM = 1.0, innerRadiusM = 0.5, lengthM = 0.0,
    ).requireOk()
    assertEquals(1.25, annular.tensor.matrix[2, 2], 1e-12) // 0.5 * 2 * (0.25 + 1)

    val disk = RotationalMechanicsLabEngine.evaluateInertiaPreset(
      InertiaShapePreset.THIN_DISK, massKg = 2.0, radiusM = 1.0,
    ).requireOk()
    assertEquals(1.0, disk.tensor.matrix[2, 2], 1e-12)

    val rod = RotationalMechanicsLabEngine.evaluateInertiaPreset(
      InertiaShapePreset.THIN_ROD, massKg = 3.0, lengthM = 2.0,
    ).requireOk()
    assertEquals(1.0, rod.tensor.matrix[0, 0], 1e-12) // M L^2 / 12 = 12/12
    assertEquals(0.0, rod.tensor.matrix[2, 2], 1e-12)
    assertTrue(rod.isPositiveSemidefinite)
    assertFalse(rod.isStrictlyPositiveDefinite)

    // Invalid annular radii rejected
    assertTrue(
      RotationalMechanicsLabEngine.evaluateInertiaPreset(
        InertiaShapePreset.ANNULAR_CYLINDER, massKg = 2.0, radiusM = 0.4, innerRadiusM = 0.5,
      ) is MechanicsResult.Err,
    )

    // Discrete point masses
    val pm = RotationalMechanicsLabEngine.evaluatePointMassInertia(
      listOf(1.0 to Vec3(1.0, 0.0, 0.0), 1.0 to Vec3(-1.0, 0.0, 0.0)),
    ).requireOk()
    assertEquals(2.0, pm.tensor.matrix[2, 2], 1e-12)
    assertFalse(pm.isStrictlyPositiveDefinite) // collinear masses along X -> I_xx = 0

    // Radius of gyration of thin disk: k = R / sqrt(2)
    val k = RotationalMechanicsLabEngine.evaluateRadiusOfGyration(disk.tensor.matrix[2, 2], 2.0).requireOk()
    assertEquals(1.0 / sqrt(2.0), k.radiusOfGyrationM, 1e-12)
  }

  // ---- M65–M66: Angular momentum & conservation ----

  @Test
  fun m65_m66_angularMomentumAndConservation() {
    val sys = ParticleSystem(
      listOf(
        ParticleState("p1", 2.0, Vec3(1.0, 0.0, 0.0), Vec3(0.0, 3.0, 0.0)),
        ParticleState("p2", 2.0, Vec3(-1.0, 0.0, 0.0), Vec3(0.0, 3.0, 0.0)),
      ),
    )
    val lSys = RotationalMechanicsLabEngine.evaluateSystemAngularMomentum(sys).requireOk()
    assertVecClose(Vec3.ZERO, lSys.totalAngularMomentum, 1e-12) // cancels exactly

    val bodyI = InertiaTensor.solidBox(3.0, 1.0, 2.0, 3.0)
    val state = RigidBodyState(
      orientation = Quaternion.IDENTITY,
      omegaBodyRadPerS = Vec3(0.5, 1.8, 0.7),
    )
    val lBody = RotationalMechanicsLabEngine.evaluateRigidBodyAngularMomentum(state, bodyI).requireOk()
    assertTrue(lBody.magnitude() > 0.0)

    val cons = RotationalMechanicsLabEngine.evaluateAngularMomentumConservation(
      initialState = state,
      inertiaBody = bodyI,
      durationS = 1.5,
      outputStepS = 0.05,
      tolerance = 1e-4,
    ).requireOk()
    assertTrue(cons.isConservedWithinTolerance)
    assertTrue(cons.scopeNote.contains("fixed-COM", ignoreCase = true))

    // Thin rod (non-SPD) cleanly rejected before Cholesky Euler integration
    val rodI = InertiaTensor.thinRod(2.0, 1.5)
    assertTrue(
      RotationalMechanicsLabEngine.evaluateAngularMomentumConservation(
        initialState = state,
        inertiaBody = rodI,
        durationS = 1.0,
        outputStepS = 0.1,
      ) is MechanicsResult.Err,
    )
  }

  // ---- M67–M68: Rotational kinetic energy, work & power ----

  @Test
  fun m67_m68_rotationalEnergyWorkAndPower() {
    val sphere = InertiaTensor.solidSphere(5.0, 1.0) // I = 2 kg·m²
    val e = RotationalMechanicsLabEngine.evaluateRotationalKineticEnergy(
      inertia = sphere,
      omegaRadPerS = Vec3(0.0, 0.0, 3.0),
      massKg = 5.0,
      comVelocityMPerS = Vec3(3.0, 0.0, 0.0),
    ).requireOk()
    assertEquals(9.0, e.rotationalKineticEnergyJ, 1e-12)
    assertEquals(22.5, e.translationalKineticEnergyJ!!, 1e-12)
    assertEquals(31.5, e.totalKineticEnergyJ, 1e-12)
    assertEquals(2.0 / 7.0, e.rotationalFraction!!, 1e-12)

    val wConst = RotationalMechanicsLabEngine.evaluateConstantRotationalWork(
      Vec3(0.0, 0.0, 6.0),
      Vec3(0.0, 0.0, PI),
    ).requireOk()
    assertEquals(6.0 * PI, wConst.workJ, 1e-12)
    assertFalse(wConst.isVariableTorque)

    // Signed variable torque work: ∫_0^{π/2} 4 cos(θ) dθ = 4, reversed = -4
    val wFwd = RotationalMechanicsLabEngine.evaluateVariableRotationalWork(0.0, PI / 2.0, { 4.0 * cos(it) }).requireOk()
    val wRev = RotationalMechanicsLabEngine.evaluateVariableRotationalWork(PI / 2.0, 0.0, { 4.0 * cos(it) }).requireOk()
    assertEquals(4.0, wFwd.workJ, 1e-9)
    assertEquals(-4.0, wRev.workJ, 1e-9)
    assertTrue(wFwd.isVariableTorque)

    val pInst = RotationalMechanicsLabEngine.evaluateRotationalPower(Vec3(0.0, 0.0, 5.0), Vec3(0.0, 0.0, 12.0)).requireOk()
    assertEquals(60.0, pInst, 1e-12)
    val pAvg = RotationalMechanicsLabEngine.evaluateAverageRotationalPower(120.0, 4.0).requireOk()
    assertEquals(30.0, pAvg, 1e-12)
  }

  // ---- M69–M70: Rolling without & with slipping ----

  @Test
  fun m69_rollingWithoutSlipping_sphereFasterThanCylinderAndGuards() {
    val m = 2.0
    val r = 0.5
    val angle = PI / 6.0
    val sphere = RotationalMechanicsLabEngine.evaluateRollingWithoutSlippingOnIncline(
      massKg = m, radiusM = r, momentAboutAxisKgM2 = 0.4 * m * r * r, angleRad = angle, muStatic = 0.5, travelDistanceM = 3.0,
    ).requireOk()
    val cylinder = RotationalMechanicsLabEngine.evaluateRollingWithoutSlippingOnIncline(
      massKg = m, radiusM = r, momentAboutAxisKgM2 = 0.5 * m * r * r, angleRad = angle, muStatic = 0.5, travelDistanceM = 3.0,
    ).requireOk()

    assertTrue(sphere.incline.pureRollingMaintained)
    assertTrue(cylinder.incline.pureRollingMaintained)
    assertTrue(sphere.incline.accelerationMPerS2 > cylinder.incline.accelerationMPerS2)
    assertEquals(0.0, sphere.energyResidualJ, 1e-10)
    assertEquals(0.0, cylinder.energyResidualJ, 1e-10)

    // Zero inertia rejected cleanly instead of returning Infinity
    assertTrue(
      RotationalMechanicsLabEngine.evaluateRollingWithoutSlippingOnIncline(
        massKg = m, radiusM = r, momentAboutAxisKgM2 = 0.0, angleRad = angle, muStatic = 0.5,
      ) is MechanicsResult.Err,
    )
  }

  @Test
  fun m70_rollingWithSlipping_horizontalAndIncline() {
    val m = 2.0
    val r = 0.25
    val iDisk = 0.5 * m * r * r
    val horiz = RotationalMechanicsLabEngine.evaluateHorizontalRollingWithSlipping(
      massKg = m, radiusM = r, momentAboutComKgM2 = iDisk, v0MPerS = 6.0, omega0RadPerS = 0.0, muKinetic = 0.2, sampleCount = 24,
    ).requireOk()
    assertEquals(25, horiz.samples.size)
    assertEquals(0.0, horiz.samples.last().slipSpeedMPerS, 1e-9)
    assertEquals(4.0, horiz.transition.pureRollingLinearSpeedMPerS, 1e-9) // 2/3 * v0 for uniform disk

    // NaN and μ_k = 0 rejected
    assertTrue(
      RotationalMechanicsLabEngine.evaluateHorizontalRollingWithSlipping(
        Double.NaN, r, iDisk, 6.0, 0.0, 0.2,
      ) is MechanicsResult.Err,
    )
    assertTrue(
      RotationalMechanicsLabEngine.evaluateHorizontalRollingWithSlipping(
        m, r, iDisk, 6.0, 0.0, 0.0,
      ) is MechanicsResult.Err,
    )

    // Slipping incline: μ_s = 0.1 < required for disk at 30 deg
    val slip = RotationalMechanicsLabEngine.evaluateInclineRollingWithSlipping(
      massKg = m, radiusM = r, momentAboutAxisKgM2 = iDisk, angleRad = PI / 6.0,
      muStatic = 0.1, muKinetic = 0.08, durationS = 1.5, sampleCount = 20,
    ).requireOk()
    assertTrue(slip.isSlipping)
    assertTrue(slip.frictionEnergyLostJ > 0.0)
    assertEquals(0.0, slip.energyResidualJ, 1e-9)

    // Non-slipping incline via same API
    val noSlip = RotationalMechanicsLabEngine.evaluateInclineRollingWithSlipping(
      massKg = m, radiusM = r, momentAboutAxisKgM2 = iDisk, angleRad = PI / 6.0,
      muStatic = 0.5, muKinetic = 0.4, durationS = 1.5, sampleCount = 20,
    ).requireOk()
    assertFalse(noSlip.isSlipping)
    assertEquals(0.0, noSlip.frictionEnergyLostJ, 1e-12)
    assertEquals(0.0, noSlip.energyResidualJ, 1e-9)

    // μ_k > μ_s rejected
    assertTrue(
      RotationalMechanicsLabEngine.evaluateInclineRollingWithSlipping(
        m, r, iDisk, PI / 6.0, muStatic = 0.2, muKinetic = 0.3, durationS = 1.0,
      ) is MechanicsResult.Err,
    )
  }

  // ---- M71–M73: Equilibrium, parallel-axis & perpendicular-axis theorems ----

  @Test
  fun m71_m73_equilibriumAndAxisTheorems() {
    val eq = RotationalMechanicsLabEngine.evaluateStaticEquilibrium3D(
      pivotM = Vec3.ZERO,
      appliedForces = listOf(
        Vec3(-1.0, 0.0, 0.0) to Vec3(0.0, -10.0, 0.0),
        Vec3(1.0, 0.0, 0.0) to Vec3(0.0, -10.0, 0.0),
        Vec3(0.0, 0.0, 0.0) to Vec3(0.0, 20.0, 0.0),
      ),
    ).requireOk()
    assertTrue(eq.isStaticEquilibrium)

    val beam = RotationalMechanicsLabEngine.evaluateSimplySupportedBeam(
      lengthM = 4.0,
      pointLoads = listOf(1.0 to 100.0),
    ).requireOk()
    assertEquals(75.0, beam.leftReactionN, 1e-9)
    assertEquals(25.0, beam.rightReactionN, 1e-9)

    // Thin rod along Z shifted by L/2 along X -> I_yy increases by M (L/2)^2 => M L^2 / 3
    val rod = InertiaTensor.thinRod(3.0, 2.0)
    val shifted = RotationalMechanicsLabEngine.evaluateParallelAxisTheorem(rod, 3.0, Vec3(1.0, 0.0, 0.0)).requireOk()
    assertEquals(4.0, shifted.shiftedInertia.matrix[1, 1], 1e-12) // 3*4/3 = 4
    assertEquals(3.0, shifted.deltaIzzKgM2, 1e-12)
    assertTrue(shifted.comOriginAssumption.contains("COM", ignoreCase = true))

    // Thin disk: I_x = I_y = 0.25 M R^2 => I_z = 0.5 M R^2
    val perp = RotationalMechanicsLabEngine.evaluatePerpendicularAxisTheorem(0.25, 0.25).requireOk()
    assertEquals(0.5, perp.izKgM2, 1e-12)
    assertTrue(perp.laminaAssumption.contains("lamina", ignoreCase = true))
  }

  // ---- M74–M75: Gyroscopic precession & heavy symmetric top ----

  @Test
  fun m74_steadyGyroscopicPrecession_fastSpinWeakSpinAndTorqueFree() {
    val fast = RotationalMechanicsLabEngine.evaluateSteadyGyroscopicPrecession(
      spinMomentKgM2 = 0.05,
      transverseMomentKgM2 = 0.08,
      spinRateRadPerS = 100.0,
      torqueMagnitudeNm = 2.0,
    ).requireOk()
    assertEquals(2.0 / 5.0, fast.forcedPrecessionRateRadPerS, 1e-12)
    assertNull(fast.torqueFreeBodyPrecessionRateRadPerS)
    assertTrue(fast.isFastSpinApproximationValid)
    assertNull(fast.validityWarning)

    val weak = RotationalMechanicsLabEngine.evaluateSteadyGyroscopicPrecession(
      spinMomentKgM2 = 0.05,
      transverseMomentKgM2 = 0.08,
      spinRateRadPerS = 5.0,
      torqueMagnitudeNm = 2.0,
    ).requireOk()
    assertFalse(weak.isFastSpinApproximationValid)
    assertNotNull(weak.validityWarning)
    assertNull(weak.torqueFreeBodyPrecessionRateRadPerS)

    val torqueFree = RotationalMechanicsLabEngine.evaluateSteadyGyroscopicPrecession(
      spinMomentKgM2 = 0.05,
      transverseMomentKgM2 = 0.08,
      spinRateRadPerS = 50.0,
      torqueMagnitudeNm = 0.0,
    ).requireOk()
    assertEquals(0.0, torqueFree.forcedPrecessionRateRadPerS, 1e-12)
    assertNotNull(torqueFree.torqueFreeBodyPrecessionRateRadPerS)

    // Overflow guard on tiny spin rate
    assertTrue(
      RotationalMechanicsLabEngine.evaluateSteadyGyroscopicPrecession(
        spinMomentKgM2 = 1.0,
        transverseMomentKgM2 = 1.0,
        spinRateRadPerS = 1e-320,
        torqueMagnitudeNm = 1e10,
      ) is MechanicsResult.Err,
    )
  }

  @Test
  fun m75_heavySymmetricTop_precessionNutationAndGuards() {
    val res = RotationalMechanicsLabEngine.evaluateHeavySymmetricTop(
      massKg = 0.5,
      pivotToComM = 0.1,
      transverseInertiaI1KgM2 = 0.01,
      spinInertiaI3KgM2 = 0.005,
      initialThetaRad = 0.4,
      initialThetaDotRadPerS = 0.0,
      initialPhiDotRadPerS = 0.0,
      initialSpinOmega3RadPerS = 60.0,
      durationS = 0.8,
      outputStepS = 0.02,
    ).requireOk()

    assertTrue(res.trajectory.samples.size > 10)
    assertTrue(res.trajectory.maxEnergyDriftJ < 1e-4)
    assertTrue(abs(res.trajectory.totalPrecessionDeltaPhiRad) > 0.0)
    assertTrue(res.angleConventionNote.contains("θ = 0"))
    assertTrue(res.singularityNote.contains("singularit", ignoreCase = true))

    // NaN guard on any parameter
    assertTrue(
      RotationalMechanicsLabEngine.evaluateHeavySymmetricTop(
        massKg = 0.5,
        pivotToComM = 0.1,
        transverseInertiaI1KgM2 = 0.01,
        spinInertiaI3KgM2 = 0.005,
        initialThetaRad = Double.NaN,
        initialThetaDotRadPerS = 0.0,
        initialPhiDotRadPerS = 0.0,
        initialSpinOmega3RadPerS = 60.0,
        durationS = 0.5,
        outputStepS = 0.05,
      ) is MechanicsResult.Err,
    )

    // Pole singularity rejected
    assertTrue(
      RotationalMechanicsLabEngine.evaluateHeavySymmetricTop(
        massKg = 0.5,
        pivotToComM = 0.1,
        transverseInertiaI1KgM2 = 0.01,
        spinInertiaI3KgM2 = 0.005,
        initialThetaRad = 0.0,
        initialThetaDotRadPerS = 0.0,
        initialPhiDotRadPerS = 0.0,
        initialSpinOmega3RadPerS = 60.0,
        durationS = 0.5,
        outputStepS = 0.05,
      ) is MechanicsResult.Err,
    )
  }

  // ---- Determinism ----

  @Test
  fun determinism_repeatCallsMatchExactly() {
    val a = RotationalMechanicsLabEngine.evaluateVariableAngularKinematics(
      0.1, 0.5, 2.0, 20, { t -> sin(t) },
    ).requireOk()
    val b = RotationalMechanicsLabEngine.evaluateVariableAngularKinematics(
      0.1, 0.5, 2.0, 20, { t -> sin(t) },
    ).requireOk()
    assertEquals(a.finalThetaRad, b.finalThetaRad, 0.0)
    assertEquals(a.finalOmegaRadPerS, b.finalOmegaRadPerS, 0.0)

    val c1 = WorkEnergyMomentumLabEngine.evaluateCollision2DFromImpactParameter(
      1.5, Vec3(3.0, 1.0, 0.0), 0.4, 2.0, Vec3(-1.0, 0.5, 0.0), 0.6, 0.25, 0.8,
    ).requireOk()
    val c2 = WorkEnergyMomentumLabEngine.evaluateCollision2DFromImpactParameter(
      1.5, Vec3(3.0, 1.0, 0.0), 0.4, 2.0, Vec3(-1.0, 0.5, 0.0), 0.6, 0.25, 0.8,
    ).requireOk()
    assertEquals(c1, c2)
  }
}
