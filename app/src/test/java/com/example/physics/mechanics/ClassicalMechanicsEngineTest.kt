package com.example.physics.mechanics

import com.example.physics.foundations.InertiaTensor
import com.example.physics.foundations.PhysicalConstants
import com.example.physics.math.Vec3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

class ClassicalMechanicsEngineTest {

  private fun assertVecClose(expected: Vec3, actual: Vec3, tol: Double = 1e-9) {
    val err = (expected - actual).magnitude()
    assertTrue("Vector mismatch: expected=$expected actual=$actual (err=$err > $tol)", err <= tol)
  }

  @Test
  fun kinematics_uniformProjectileDragAndPolar() {
    // Constant acceleration 3D SUVAT
    val r0 = Vec3(1.0, 2.0, -3.0)
    val v0 = Vec3(4.0, -1.0, 2.0)
    val a = Vec3(0.0, -9.8, 0.5)
    val u = (Kinematics.uniformAcceleration(r0, v0, a, 2.0) as MechanicsResult.Ok).value
    assertEquals(SolutionOrigin.EXACT_ANALYTICAL, u.origin)
    assertVecClose(Vec3(9.0, -19.6, 2.0), u.positionM, 1e-12)
    assertVecClose(Vec3(4.0, -20.6, 3.0), u.velocityMPerS, 1e-12)

    // Unreachable 1D displacement rejected
    val unreach = Kinematics.speedFromDisplacement1D(2.0, -5.0, 1.0)
    assertTrue(unreach is MechanicsResult.Err && unreach.failure is MechanicsFailure.PhysicalConstraintViolation)

    // Parametric trajectory arc length of unit circle over [0, pi/2] == pi/2
    val arc = (Kinematics.sampleParametricTrajectory(0.0, PI / 2.0, 11, positionAt = { t ->
      Vec3(cos(t), sin(t), 0.0)
    }) as MechanicsResult.Ok).value
    assertEquals(PI / 2.0, arc.last().cumulativeDistanceM, 1e-5)

    // Relative motion
    val vRel = (Kinematics.relativeVector(Vec3(10.0, 0.0, 0.0), Vec3(3.0, 4.0, 0.0)) as MechanicsResult.Ok).value
    assertVecClose(Vec3(7.0, -4.0, 0.0), vRel, 1e-12)

    // Vacuum projectile: level 45° launch -> R = v^2 / g, H = v^2 / (4g)
    val vLaunch = 20.0
    val g = PhysicalConstants.STANDARD_GRAVITY_G0
    val proj = (Kinematics.projectileVacuum(vLaunch, PI / 4.0) as MechanicsResult.Ok).value
    assertEquals(vLaunch * vLaunch / g, proj.horizontalRangeM, 1e-10)
    assertEquals(vLaunch * vLaunch / (4.0 * g), proj.maxHeightM, 1e-10)
    assertEquals(vLaunch, proj.impactSpeedMPerS, 1e-10)

    // Elevated horizontal projectile from h = 19.6 m with g = 9.8 -> t = 2 s
    val cliff = (Kinematics.projectileVacuum(10.0, 0.0, Vec3(0.0, 19.6, 0.0), 0.0, 9.8) as MechanicsResult.Ok).value
    assertEquals(2.0, cliff.timeOfFlightS, 1e-12)
    assertEquals(20.0, cliff.horizontalRangeM, 1e-12)

    // Drag projectile MUST fall short of vacuum range and apex height
    val drag = (Kinematics.projectileWithQuadraticDrag(
      massKg = 0.5,
      quadraticDragCoeffKgPerM = 0.01,
      launchSpeedMPerS = vLaunch,
      launchAngleRad = PI / 4.0,
    ) as MechanicsResult.Ok).value
    assertEquals(SolutionOrigin.NUMERICAL_APPROXIMATION, drag.origin)
    assertTrue("Drag range ${drag.horizontalRangeM} must be < vacuum ${proj.horizontalRangeM}", drag.horizontalRangeM < proj.horizontalRangeM)
    assertTrue("Drag maxH ${drag.maxHeightM} must be < vacuum ${proj.maxHeightM}", drag.maxHeightM < proj.maxHeightM)

    // Polar kinematics: uniform circular motion at r=2, omega=3 -> a_r = -18, a_t = 0
    val circ = (Kinematics.circularMotion(2.0, 0.0, 3.0) as MechanicsResult.Ok).value
    assertEquals(6.0, circ.transverseVelocityMPerS, 1e-12)
    assertEquals(-18.0, circ.radialAccelerationMPerS2, 1e-12)
    assertEquals(0.0, circ.transverseAccelerationMPerS2, 1e-12)

    // Coriolis term 2 rDot omega
    val pol = (Kinematics.polarKinematics(2.0, 0.0, 5.0, 3.0) as MechanicsResult.Ok).value
    assertEquals(30.0, pol.coriolisAccelerationTermMPerS2, 1e-12)
  }

  @Test
  fun newtonianDynamics_fbdFrictionInclinesPulleysPseudoForcesAndDrag() {
    // Equilibrium FBD
    val fbdEq = (NewtonianDynamics.analyzeFreeBody(
      2.0,
      listOf(
        ForceContribution("Weight", Vec3(0.0, -19.6, 0.0)),
        ForceContribution("Normal", Vec3(0.0, 19.6, 0.0)),
      ),
    ) as MechanicsResult.Ok).value
    assertTrue(fbdEq.isEquilibrium)
    assertVecClose(Vec3.ZERO, fbdEq.accelerationMPerS2, 1e-12)

    // Action-reaction pair
    val (ab, ba) = (NewtonianDynamics.actionReactionPair(Vec3(3.0, -4.0, 5.0)) as MechanicsResult.Ok).value
    assertVecClose(Vec3.ZERO, ab + ba, 1e-12)

    // Friction: static hold vs slip & invalid mu_k > mu_s
    val hold = (NewtonianDynamics.evaluateFriction(100.0, 0.5, 0.3, 40.0) as MechanicsResult.Ok).value
    assertTrue(hold.isStatic)
    assertEquals(-40.0, hold.frictionForceN, 1e-12)

    val slip = (NewtonianDynamics.evaluateFriction(100.0, 0.5, 0.3, 60.0) as MechanicsResult.Ok).value
    assertFalse(slip.isStatic)
    assertEquals(-30.0, slip.frictionForceN, 1e-12)
    assertEquals(30.0, slip.slipNetForceN, 1e-12)

    val badMu = NewtonianDynamics.evaluateFriction(100.0, 0.2, 0.4, 10.0)
    assertTrue(badMu is MechanicsResult.Err && badMu.failure is MechanicsFailure.PhysicalConstraintViolation)

    // Inclined plane: critical slip angle = atan(mu_s)
    val incStatic = (NewtonianDynamics.inclinedPlane(10.0, Math.toRadians(20.0), muStatic = 0.5, muKinetic = 0.3) as MechanicsResult.Ok).value
    assertFalse(incStatic.willSlip)
    assertEquals(0.0, incStatic.accelerationDownPlaneMPerS2, 1e-12)

    val incSlip = (NewtonianDynamics.inclinedPlane(10.0, Math.toRadians(45.0), muStatic = 0.5, muKinetic = 0.3, gravityMPerS2 = 10.0) as MechanicsResult.Ok).value
    assertTrue(incSlip.willSlip)
    val expectedA = 10.0 * (sin(PI / 4.0) - 0.3 * cos(PI / 4.0))
    assertEquals(expectedA, incSlip.accelerationDownPlaneMPerS2, 1e-12)

    // Atwood machine: m1=3, m2=1, g=10 -> a = 5 m/s^2, T = 15 N
    val atw = (NewtonianDynamics.atwoodMachine(3.0, 1.0, 10.0) as MechanicsResult.Ok).value
    assertEquals(5.0, atw.accelerationMPerS2, 1e-12)
    assertEquals(15.0, atw.tensionsN[0], 1e-12)

    // Table pulley: mTable=4, mHang=2, mu_s=0.6 -> static (0.6*40=24 > 20)
    val tpHold = (NewtonianDynamics.tablePulleySystem(4.0, 2.0, 0.6, 0.4, 10.0) as MechanicsResult.Ok).value
    assertTrue(tpHold.isStatic)
    assertEquals(20.0, tpHold.tensionsN[0], 1e-12)

    // Rotating frame pseudo forces
    val pf = (NewtonianDynamics.nonInertialPseudoForces(
      massKg = 2.0,
      posInFrameM = Vec3(3.0, 0.0, 0.0),
      velInFrameMPerS = Vec3(0.0, 4.0, 0.0),
      omegaRadPerS = Vec3(0.0, 0.0, 2.0),
    ) as MechanicsResult.Ok).value
    // Centrifugal: -m * omega x (omega x r) = +m * omega^2 * r = 2*4*3 = +24 x̂
    assertVecClose(Vec3(24.0, 0.0, 0.0), pf.centrifugalForceN, 1e-12)
    // Coriolis: -2m * (omega x v) = -4 * ((0,0,2) x (0,4,0)) = -4 * (-8, 0, 0) = +32 x̂
    assertVecClose(Vec3(32.0, 0.0, 0.0), pf.coriolisForceN, 1e-12)

    // Linear & quadratic drag terminal velocity limits
    val vtLin = (NewtonianDynamics.terminalSpeedLinearDrag(2.0, 0.5, 10.0) as MechanicsResult.Ok).value
    assertEquals(40.0, vtLin, 1e-12)
    val (vLateLin, _) = (NewtonianDynamics.verticalDropLinearDragFromRest(2.0, 0.5, 100.0, 10.0) as MechanicsResult.Ok).value
    assertEquals(vtLin, vLateLin, 1e-9)

    val vtQuad = (NewtonianDynamics.terminalSpeedQuadraticDrag(2.0, 0.2, 10.0) as MechanicsResult.Ok).value
    assertEquals(10.0, vtQuad, 1e-12)
    val (vLateQuad, _) = (NewtonianDynamics.verticalDropQuadraticDragFromRest(2.0, 0.2, 30.0, 10.0) as MechanicsResult.Ok).value
    assertEquals(vtQuad, vLateQuad, 1e-9)
  }

  @Test
  fun workEnergyPower_andConservativeDiagnostics() {
    // Variable spring force work W = ∫_0^2 (-k x) dx = -½ k (2^2) = -20 J for k = 10
    val wSpring = (WorkEnergyEngine.workVariableForce1D(0.0, 2.0, forceAtX = { x -> -10.0 * x }) as MechanicsResult.Ok).value
    assertEquals(-20.0, wSpring, 1e-10)

    // Line integral work of conservative force F = (-x, -y, 0) over semicircle from (1,0) to (-1,0) = 0
    val wLoop = (WorkEnergyEngine.workLineIntegral3D(
      0.0, PI,
      positionAt = { u -> Vec3(cos(u), sin(u), 0.0) },
      velocityAt = { u -> Vec3(-sin(u), cos(u), 0.0) },
      forceAt = { r -> -r },
    ) as MechanicsResult.Ok).value
    assertEquals(0.0, wLoop, 1e-9)

    // Curl check: conservative vs non-conservative
    val (isCons, curlCons) = (WorkEnergyEngine.isConservative2D({ x, y -> -2.0 * x * y }, { x, _ -> -x * x }, 1.2, -0.7) as MechanicsResult.Ok).value
    assertTrue(isCons && abs(curlCons) < 1e-8)
    val (isNonCons, curlNon) = (WorkEnergyEngine.isConservative2D({ _, y -> -y }, { x, _ -> x }, 0.0, 0.0) as MechanicsResult.Ok).value
    assertFalse(isNonCons)
    assertEquals(2.0, curlNon, 1e-7)

    // Work-energy budget
    val budget = (WorkEnergyEngine.evaluateEnergyBudget(100.0, 40.0, 0.0, 50.0, -10.0) as MechanicsResult.Ok).value
    assertEquals(0.0, budget.workEnergyResidualJ, 1e-12)
    assertEquals(-10.0, budget.mechanicalEnergyDriftJ, 1e-12)

    // Power and efficiency
    assertEquals(14.0, (WorkEnergyEngine.instantaneousPower(Vec3(2.0, 3.0, 0.0), Vec3(4.0, 2.0, 0.0)) as MechanicsResult.Ok).value, 1e-12)
    assertEquals(50.0, (WorkEnergyEngine.averagePower(250.0, 5.0) as MechanicsResult.Ok).value, 1e-12)
    assertEquals(0.75, (WorkEnergyEngine.efficiency(75.0, 100.0) as MechanicsResult.Ok).value, 1e-12)
  }

  @Test
  fun momentumComCollisionsAndRecoil() {
    // Variable impulse ∫_0^pi sin(t) dt = 2 N*s
    val jVar = (MomentumAndCom.impulseVariableForce(0.0, PI, forceAtTime = { t -> Vec3(sin(t), 0.0, 0.0) }) as MechanicsResult.Ok).value
    assertVecClose(Vec3(2.0, 0.0, 0.0), jVar, 1e-9)

    // Centre of mass & König's theorem
    val sys = ParticleSystem(
      listOf(
        ParticleState("a", 2.0, Vec3(0.0, 0.0, 0.0), Vec3(4.0, 0.0, 0.0)),
        ParticleState("b", 6.0, Vec3(4.0, 0.0, 0.0), Vec3(0.0, 2.0, 0.0)),
      ),
    )
    val com = (MomentumAndCom.computeCentreOfMass(sys) as MechanicsResult.Ok).value
    assertEquals(8.0, com.totalMassKg, 1e-12)
    assertVecClose(Vec3(3.0, 0.0, 0.0), com.positionM, 1e-12)
    assertVecClose(Vec3(1.0, 1.5, 0.0), com.velocityMPerS, 1e-12)
    assertEquals(0.0, com.konigResidualJ, 1e-12)

    // 1D elastic equal-mass collision exchanges velocities with 0 KE loss
    val el = (CollisionSolver.solve1D(2.0, 5.0, 2.0, -3.0, restitution = 1.0) as MechanicsResult.Ok).value
    assertEquals(-3.0, el.v1AfterMPerS.x, 1e-12)
    assertEquals(5.0, el.v2AfterMPerS.x, 1e-12)
    assertEquals(0.0, el.kineticEnergyLossJ, 1e-12)
    assertEquals(0.0, el.momentumResidualKgMPerS, 1e-12)

    // 1D perfectly inelastic collision (e = 0)
    val inel = (CollisionSolver.solve1D(2.0, 6.0, 4.0, 0.0, restitution = 0.0) as MechanicsResult.Ok).value
    assertEquals(2.0, inel.v1AfterMPerS.x, 1e-12)
    assertEquals(2.0, inel.v2AfterMPerS.x, 1e-12)
    assertEquals(24.0, inel.kineticEnergyLossJ, 1e-12) // 36 - 12

    // 2D oblique elastic collision
    val obl = (CollisionSolver.solveOblique(
      1.0, Vec3(4.0, 3.0, 0.0),
      1.0, Vec3(0.0, -1.0, 0.0),
      contactNormal = Vec3(1.0, 0.0, 0.0),
      restitution = 1.0,
    ) as MechanicsResult.Ok).value
    assertVecClose(Vec3(0.0, 3.0, 0.0), obl.v1AfterMPerS, 1e-12)
    assertVecClose(Vec3(4.0, -1.0, 0.0), obl.v2AfterMPerS, 1e-12)
    assertEquals(0.0, obl.kineticEnergyLossJ, 1e-12)

    // Invalid restitution rejected
    val badE = CollisionSolver.solve1D(1.0, 1.0, 1.0, 0.0, restitution = 1.2)
    assertTrue(badE is MechanicsResult.Err)

    // Two-body explosion/recoil
    val rec = (CollisionSolver.twoBodyRecoil(1.0, 3.0, releasedEnergyJ = 600.0) as MechanicsResult.Ok).value
    assertEquals(0.0, rec.momentumResidualKgMPerS, 1e-12)
    val ke = 0.5 * 1.0 * rec.v1AfterMPerS.magnitudeSquared() + 0.5 * 3.0 * rec.v2AfterMPerS.magnitudeSquared()
    assertEquals(600.0, ke, 1e-10)
  }

  @Test
  fun rotationRollingAndGravitation() {
    // Solid sphere vs solid cylinder vs hoop rolling down incline
    val theta = PI / 6.0 // sin = 0.5
    val g = 10.0
    val sphere = (RotationalMechanics.rollingOnIncline(1.0, 0.2, 0.4 * 1.0 * 0.04, theta, muStatic = 0.5, gravityMPerS2 = g) as MechanicsResult.Ok).value
    assertTrue(sphere.pureRollingMaintained)
    assertEquals(g * 0.5 / 1.4, sphere.accelerationMPerS2, 1e-12)

    val cyl = (RotationalMechanics.rollingOnIncline(1.0, 0.2, 0.5 * 1.0 * 0.04, theta, muStatic = 0.5, gravityMPerS2 = g) as MechanicsResult.Ok).value
    assertTrue(cyl.pureRollingMaintained)
    assertEquals(g * 0.5 / 1.5, cyl.accelerationMPerS2, 1e-12)
    assertTrue(sphere.accelerationMPerS2 > cyl.accelerationMPerS2)

    // Low friction forces slipping
    val slipRoll = (RotationalMechanics.rollingOnIncline(1.0, 0.2, 0.5 * 1.0 * 0.04, theta, muStatic = 0.05, gravityMPerS2 = g) as MechanicsResult.Ok).value
    assertFalse(slipRoll.pureRollingMaintained)

    // Euler rigid-body angular acceleration reusing InertiaTensor
    val box = InertiaTensor.solidBox(12.0, 1.0, 2.0, 3.0)
    val omega = Vec3(1.0, 2.0, -1.0)
    val tau = Vec3(3.0, -2.0, 5.0)
    val alpha = (RotationalMechanics.eulerAngularAcceleration(box, omega, tau) as MechanicsResult.Ok).value
    // Verify residual: I * alpha + omega x (I * omega) == tau
    val lhs = box.angularMomentum(alpha) + omega.cross(box.angularMomentum(omega))
    assertVecClose(tau, lhs, 1e-12)

    // Newtonian gravitation: Earth surface g, escape speed, circular orbit
    val mEarth = 5.97219e24
    val rEarth = 6.371e6
    val gField = (NewtonianGravitation.fieldAt(mEarth, Vec3.ZERO, Vec3(rEarth, 0.0, 0.0)) as MechanicsResult.Ok).value
    assertTrue("Expected surface g ~ -9.82 m/s^2, got $gField", gField.x in -9.85..-9.79)
    val vEsc = (NewtonianGravitation.escapeSpeed(mEarth, rEarth) as MechanicsResult.Ok).value
    val (vCirc, tCirc) = (NewtonianGravitation.circularOrbit(mEarth, rEarth) as MechanicsResult.Ok).value
    assertEquals(sqrt(2.0), vEsc / vCirc, 1e-12)
    assertTrue(tCirc in 5000.0..5120.0) // ~84.5 min LEO

    // Zero separation rejected
    val zeroSep = NewtonianGravitation.forceOnBody2(1.0, Vec3.ZERO, 1.0, Vec3.ZERO)
    assertTrue(zeroSep is MechanicsResult.Err && zeroSep.failure is MechanicsFailure.DegenerateGeometry)
  }

  @Test
  fun mechanicsSimulator_harmonicOscillatorEnergyAndProjectileEvent() {
    // 1D simple harmonic oscillator F = -k x, m = 1, k = 4 -> omega = 2, x(t) = cos(2t)
    val k = 4.0
    val sim = (MechanicsSimulator.simulate(
      initialState = ParticleState("sho", 1.0, Vec3(1.0, 0.0, 0.0), Vec3.ZERO),
      durationS = PI, // 1 full period
      outputStepS = PI / 40.0,
      forceModel = { _, r, _ -> Vec3(-k * r.x, 0.0, 0.0) },
      potentialEnergyAt = { r -> 0.5 * k * r.x * r.x },
      integrator = MechanicsIntegrator.ADAPTIVE_DOPRI5,
    ) as MechanicsResult.Ok).value

    assertEquals(SolutionOrigin.NUMERICAL_APPROXIMATION, sim.origin)
    assertEquals(1.0, sim.states.last().positionM.x, 1e-7)
    assertEquals(0.0, sim.states.last().velocityMPerS.x, 1e-7)
    assertNotNull(sim.maxAbsEnergyDriftJ)
    assertTrue("Energy drift ${sim.maxAbsEnergyDriftJ} too large", sim.maxAbsEnergyDriftJ!! < 1e-7)

    // Projectile ground-impact event detection compared against exact analytical time of flight
    val g = 9.8
    val v0 = 15.0
    val angle = PI / 3.0
    val exactProj = (Kinematics.projectileVacuum(v0, angle, Vec3.ZERO, 0.0, g) as MechanicsResult.Ok).value
    val eventSim = (MechanicsSimulator.simulate(
      initialState = ParticleState("ball", 2.0, Vec3.ZERO, Vec3(v0 * cos(angle), v0 * sin(angle), 0.0)),
      durationS = 5.0,
      outputStepS = 0.05,
      forceModel = { _, _, _ -> Vec3(0.0, -2.0 * g, 0.0) },
      potentialEnergyAt = { r -> 2.0 * g * r.y },
      event = SimulationEventSpec("ground", { _, r, _ -> r.y }, stopOnTrigger = true),
    ) as MechanicsResult.Ok).value

    assertNotNull(eventSim.triggeredEvent)
    assertEquals(exactProj.timeOfFlightS, eventSim.triggeredEvent!!.timeS, 1e-6)
    assertEquals(exactProj.horizontalRangeM, eventSim.triggeredEvent!!.state.positionM.x, 1e-5)
    assertEquals(0.0, eventSim.triggeredEvent!!.state.positionM.y, 1e-6)
    assertTrue(eventSim.maxAbsEnergyDriftJ!! < 1e-6)

    // Free particle conserves linear momentum strictly
    val freeSim = (MechanicsSimulator.simulate(
      initialState = ParticleState("free", 3.0, Vec3.ZERO, Vec3(2.0, -1.0, 4.0)),
      durationS = 2.0,
      outputStepS = 0.25,
      forceModel = { _, _, _ -> Vec3.ZERO },
      integrator = MechanicsIntegrator.FIXED_RK4,
    ) as MechanicsResult.Ok).value
    assertEquals(0.0, freeSim.maxAbsMomentumDriftKgMPerS, 1e-12)
    assertVecClose(Vec3(4.0, -2.0, 8.0), freeSim.states.last().positionM, 1e-12)
  }
}
