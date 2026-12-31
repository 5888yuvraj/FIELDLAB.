package com.example.physics.mechanics

import com.example.physics.Vec2
import com.example.physics.foundations.PhysicalConstants
import com.example.physics.math.ParametricCurve2D
import com.example.physics.math.ParametricCurve3D
import com.example.physics.math.SymplecticMethod
import com.example.physics.math.Vec3
import com.example.physics.math.VectorField2D
import com.example.physics.math.VectorField3D
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin

class WorkEnergyMomentumLabEngineTest {

  private fun <T> MechanicsResult<T>.requireOk(): T =
    when (this) {
      is MechanicsResult.Ok -> value
      is MechanicsResult.Err -> throw AssertionError("Expected Ok, got Err: $failure")
    }

  private fun assertVecClose(expected: Vec3, actual: Vec3, tol: Double = 1e-9) {
    val err = (expected - actual).magnitude()
    assertTrue("Vector mismatch: expected=$expected actual=$actual (err=$err > $tol)", err <= tol)
  }

  @Test
  fun m41_constantWork_positiveNegativePerpendicularAndZero() {
    val pos = WorkEnergyMomentumLabEngine.evaluateConstantWork(
      forceN = Vec3(10.0, 0.0, 0.0),
      displacementM = Vec3(3.0, 4.0, 0.0),
    ).requireOk()
    assertEquals(30.0, pos.workJ, 1e-12)
    assertEquals(WorkSignRegime.POSITIVE, pos.signRegime)
    assertEquals(10.0, pos.forceMagnitudeN, 1e-12)
    assertEquals(5.0, pos.displacementMagnitudeM, 1e-12)
    assertEquals(0.6, pos.cosTheta!!, 1e-12)
    assertEquals(6.0, pos.tangentialForceN!!, 1e-12)

    val neg = WorkEnergyMomentumLabEngine.evaluateConstantWork(
      forceN = Vec3(-8.0, 0.0, 0.0),
      displacementM = Vec3(2.5, 0.0, 0.0),
    ).requireOk()
    assertEquals(-20.0, neg.workJ, 1e-12)
    assertEquals(WorkSignRegime.NEGATIVE, neg.signRegime)
    assertEquals(180.0, neg.angleDeg!!, 1e-12)

    val perp = WorkEnergyMomentumLabEngine.evaluateConstantWork(
      forceN = Vec3(0.0, 5.0, 0.0),
      displacementM = Vec3(4.0, 0.0, 0.0),
    ).requireOk()
    assertEquals(0.0, perp.workJ, 1e-12)
    assertEquals(WorkSignRegime.ZERO_PERPENDICULAR, perp.signRegime)
    assertEquals(90.0, perp.angleDeg!!, 1e-12)

    val zeroVec = WorkEnergyMomentumLabEngine.evaluateConstantWork(Vec3.ZERO, Vec3(1.0, 2.0, 0.0)).requireOk()
    assertEquals(WorkSignRegime.ZERO_INPUT, zeroVec.signRegime)
    assertNull(zeroVec.angleRad)

    assertTrue(WorkEnergyMomentumLabEngine.evaluateConstantWork(Vec3(Double.NaN, 0.0, 0.0), Vec3.UNIT_X) is MechanicsResult.Err)
    assertTrue(WorkEnergyMomentumLabEngine.evaluateConstantWork(Vec3.UNIT_X, Vec3.UNIT_X, zeroTol = -1e-6) is MechanicsResult.Err)
  }

  @Test
  fun m42_variableWork_1dAndLineIntegralDelegation() {
    val spring = WorkEnergyMomentumLabEngine.evaluateVariableWork1D(
      xStartM = 0.0,
      xEndM = 2.0,
      forceAtX = { x -> -10.0 * x },
    ).requireOk()
    assertEquals(-20.0, spring.workJ, 1e-10)
    assertEquals(VariableWorkMode.ONE_D_QUADRATURE, spring.mode)

    // Subdivided oscillatory work ∫_0^{2π} sin(x) dx = 0
    val osc = WorkEnergyMomentumLabEngine.evaluateVariableWork1D(
      xStartM = 0.0,
      xEndM = 2.0 * PI,
      forceAtX = { x -> sin(x) },
      subintervals = 8,
    ).requireOk()
    assertEquals(0.0, osc.workJ, 1e-10)
    assertEquals(8, osc.subintervalsUsed)

    // 2D line integral along unit semicircle from (1,0) to (-1,0) for F = (-y, x): W = π
    val w2d = WorkEnergyMomentumLabEngine.evaluateLineIntegralWork2D(
      field = VectorField2D { p -> Vec2(-p.y, p.x) },
      curve = ParametricCurve2D(0.0, PI, { t -> Vec2(cos(t), sin(t)) }, { t -> Vec2(-sin(t), cos(t)) }),
      subintervals = 4,
    ).requireOk()
    assertEquals(PI, w2d.workJ, 1e-10)
    assertEquals(VariableWorkMode.LINE_INTEGRAL_2D, w2d.mode)
    assertNotNull(w2d.evaluationCount)

    // 3D Gauss-Legendre & adaptive line integrals for conservative F = (2x, 2y, 2z), r: (0,0,0) -> (1,2,3)
    // W = (1² + 2² + 3²) = 14 J
    val w3dGl = WorkEnergyMomentumLabEngine.evaluateLineIntegralWork3D(
      field = VectorField3D { p -> Vec3(2.0 * p.x, 2.0 * p.y, 2.0 * p.z) },
      curve = ParametricCurve3D(0.0, 1.0, { t -> Vec3(t, 2.0 * t, 3.0 * t) }, { Vec3(1.0, 2.0, 3.0) }),
    ).requireOk()
    assertEquals(14.0, w3dGl.workJ, 1e-10)

    val w3dAd = WorkEnergyMomentumLabEngine.evaluateLineIntegralWork3DAdaptive(
      uStart = 0.0,
      uEnd = 1.0,
      positionAt = { t -> Vec3(t, 2.0 * t * t, 3.0 * t) },
      velocityAt = { t -> Vec3(1.0, 4.0 * t, 3.0) },
      forceAt = { p -> Vec3(2.0 * p.x, 2.0 * p.y, 2.0 * p.z) },
    ).requireOk()
    assertEquals(14.0, w3dAd.workJ, 1e-9)

    assertTrue(WorkEnergyMomentumLabEngine.evaluateVariableWork1D(0.0, 1.0, { it }, subintervals = 0) is MechanicsResult.Err)
    assertTrue(WorkEnergyMomentumLabEngine.evaluateVariableWork1D(0.0, 1.0, { it }, absTol = 0.0, relTol = 0.0) is MechanicsResult.Err)
  }

  @Test
  fun m43_m44_kineticAndAllPotentialEnergyForms() {
    val cmp = WorkEnergyMomentumLabEngine.compareKineticEnergy(
      initialMassKg = 2.0,
      initialVelocityMPerS = Vec3(3.0, 4.0, 0.0), // v=5 -> K=25 J
      finalVelocityMPerS = Vec3(6.0, 8.0, 0.0),   // v=10 -> K=100 J
    ).requireOk()
    assertEquals(25.0, cmp.initial.kineticEnergyJ, 1e-12)
    assertEquals(100.0, cmp.final.kineticEnergyJ, 1e-12)
    assertEquals(75.0, cmp.deltaKineticJ, 1e-12)
    assertEquals(4.0, cmp.energyRatio!!, 1e-12)
    assertEquals(2.0, cmp.speedRatio!!, 1e-12)

    val fromRest = WorkEnergyMomentumLabEngine.compareKineticEnergy(2.0, Vec3.ZERO, Vec3(4.0, 0.0, 0.0)).requireOk()
    assertNull(fromRest.energyRatio)
    assertNull(fromRest.speedRatio)
    assertEquals(16.0, fromRest.deltaKineticJ, 1e-12)

    val uGrav = WorkEnergyMomentumLabEngine.evaluateUniformGravitationalPotential(2.0, 5.0, 9.8).requireOk()
    assertEquals(PotentialEnergyForm.UNIFORM_GRAVITY, uGrav.form)
    assertEquals(98.0, uGrav.potentialEnergyJ, 1e-12)
    assertEquals(49.0, uGrav.specificPotentialJPerKg!!, 1e-12)

    val uSpring = WorkEnergyMomentumLabEngine.evaluateSpringPotential(200.0, -0.3).requireOk()
    assertEquals(PotentialEnergyForm.HOOKE_SPRING, uSpring.form)
    assertEquals(9.0, uSpring.potentialEnergyJ, 1e-12)

    val mEarth = 5.97219e24
    val rEarth = 6.371e6
    val uNewt = WorkEnergyMomentumLabEngine.evaluateNewtonianGravitationalPotential(mEarth, 10.0, rEarth).requireOk()
    assertEquals(PotentialEnergyForm.NEWTONIAN_GRAVITY, uNewt.form)
    val expectedU = -(PhysicalConstants.GRAVITATIONAL_CONSTANT_G * mEarth * 10.0) / rEarth
    assertEquals(expectedU, uNewt.potentialEnergyJ, abs(expectedU) * 1e-12)
    assertEquals(expectedU / 10.0, uNewt.specificPotentialJPerKg!!, abs(expectedU / 10.0) * 1e-12)

    // Strict positive-mass consistency across M43 & M44
    assertTrue(WorkEnergyMomentumLabEngine.evaluateKineticEnergy(0.0, Vec3.UNIT_X) is MechanicsResult.Err)
    assertTrue(WorkEnergyMomentumLabEngine.evaluateUniformGravitationalPotential(0.0, 5.0) is MechanicsResult.Err)
    assertTrue(WorkEnergyMomentumLabEngine.evaluateNewtonianGravitationalPotential(mEarth, 0.0, rEarth) is MechanicsResult.Err)
    assertTrue(WorkEnergyMomentumLabEngine.evaluateNewtonianGravitationalPotential(mEarth, 1.0, 0.0) is MechanicsResult.Err)
    assertTrue(WorkEnergyMomentumLabEngine.evaluateSpringPotential(-1.0, 0.2) is MechanicsResult.Err)
  }

  @Test
  fun m45_conservativeVsNonConservativeDiagnostics_2dAnd3d() {
    // 2D conservative: F = (-2xy, -x²) = -∇(x²y) from (0,0) to (1,2) -> ΔU = +2 J
    val cons2d = WorkEnergyMomentumLabEngine.diagnoseConservative2D(
      field = VectorField2D { p -> Vec2(-2.0 * p.x * p.y, -p.x * p.x) },
      samplePoints = listOf(Vec2(0.5, 0.5), Vec2(1.0, -1.0)),
      pathA = ParametricCurve2D(0.0, 1.0, { t -> Vec2(t, 2.0 * t) }),
      pathB = ParametricCurve2D(0.0, 1.0, { t -> Vec2(t, 2.0 * t * t) }),
    ).requireOk()
    assertTrue(cons2d.isConsistentWithConservative)
    assertTrue(cons2d.localDiagnostics.isLocallyIrrotational)
    assertTrue(cons2d.pathComparison!!.withinTolerance)
    assertEquals(2.0, cons2d.recoveredDeltaPotentialJ!!, 1e-8)

    // 2D non-conservative vortex: F = (-y, x)
    val nonCons2d = WorkEnergyMomentumLabEngine.diagnoseConservative2D(
      field = VectorField2D { p -> Vec2(-p.y, p.x) },
      samplePoints = listOf(Vec2(0.0, 0.0), Vec2(1.0, 1.0)),
      pathA = ParametricCurve2D(0.0, 1.0, { t -> Vec2(t, t) }),
      pathB = ParametricCurve2D(0.0, 1.0, { t -> Vec2(t, t * t) }),
    ).requireOk()
    assertFalse(nonCons2d.isConsistentWithConservative)
    assertFalse(nonCons2d.localDiagnostics.isLocallyIrrotational)
    assertFalse(nonCons2d.pathComparison!!.withinTolerance)

    // 3D conservative: F = (-x, -y, -z) = -∇(½ r²) from (0,0,0) to (1,2,2) -> ΔU = 4.5 J
    val cons3d = WorkEnergyMomentumLabEngine.diagnoseConservative3D(
      field = VectorField3D { p -> -p },
      samplePoints = listOf(Vec3(1.0, 2.0, 3.0), Vec3(-0.5, 0.25, 1.5)),
      pathA = ParametricCurve3D(0.0, 1.0, { t -> Vec3(t, 2.0 * t, 2.0 * t) }),
      pathB = ParametricCurve3D(0.0, 1.0, { t -> Vec3(t * t, 2.0 * t, 2.0 * t * t) }),
    ).requireOk()
    assertTrue(cons3d.isConsistentWithConservative)
    assertEquals(4.5, cons3d.recoveredDeltaPotentialJ!!, 1e-8)

    // Mismatched path endpoints rejected explicitly
    val mismatch = WorkEnergyMomentumLabEngine.diagnoseConservative2D(
      field = VectorField2D { p -> Vec2(-p.x, -p.y) },
      samplePoints = listOf(Vec2(0.0, 0.0)),
      pathA = ParametricCurve2D(0.0, 1.0, { t -> Vec2(t, 0.0) }),
      pathB = ParametricCurve2D(0.0, 1.0, { t -> Vec2(t, 1.0) }),
    )
    assertTrue(mismatch is MechanicsResult.Err && mismatch.failure is MechanicsFailure.PhysicalConstraintViolation)

    // Only one path supplied rejected
    val onePath = WorkEnergyMomentumLabEngine.diagnoseConservative2D(
      field = VectorField2D { p -> Vec2(-p.x, -p.y) },
      samplePoints = listOf(Vec2(0.0, 0.0)),
      pathA = ParametricCurve2D(0.0, 1.0, { t -> Vec2(t, 0.0) }),
    )
    assertTrue(onePath is MechanicsResult.Err)

    // Pointwise 2D curl check delegation and negative tolerance rejection
    val (isConsPt, curlPt) = WorkEnergyMomentumLabEngine.checkLocalConservative2DPoint(
      fx = { x, y -> -2.0 * x * y },
      fy = { x, _ -> -x * x },
      xM = 1.2,
      yM = -0.7,
    ).requireOk()
    assertTrue(isConsPt && abs(curlPt) < 1e-8)
    assertTrue(WorkEnergyMomentumLabEngine.checkLocalConservative2DPoint({ _, _ -> 0.0 }, { _, _ -> 0.0 }, 0.0, 0.0, curlTol = -1.0) is MechanicsResult.Err)
  }

  @Test
  fun m46_dissipativeWork_curveTrajectoryAndFriction() {
    // Constant kinetic friction on flat surface: N = 100 N, μ_k = 0.25, Δx = 4 m -> W_f = -100 J
    val fw = WorkEnergyMomentumLabEngine.evaluateFrictionWork(
      normalForceN = 100.0,
      muStatic = 0.4,
      muKinetic = 0.25,
      appliedTangentForceN = 60.0,
      displacementM = 4.0,
    ).requireOk()
    assertFalse(fw.friction.isStatic)
    assertEquals(-100.0, fw.workByFrictionJ, 1e-12)
    assertEquals(100.0, fw.energyDissipatedJ, 1e-12)

    // Linear drag F = -b v along damped motion v(t) = v0 e^{-at}, b=2, v0=3, a=1, t in [0, 2]
    // Analytical W_nc = ∫_0^2 (-b v^2) dt = -b v0^2 (1 - e^{-2at}) / (2a) = -9 (1 - e^{-4})
    val b = 2.0
    val v0 = 3.0
    val a = 1.0
    val expectedW = -b * v0 * v0 * (1.0 - exp(-4.0 * a)) / (2.0 * a)
    val curveWork = WorkEnergyMomentumLabEngine.evaluateDissipativeWorkAlongCurve(
      uStart = 0.0,
      uEnd = 2.0,
      positionAt = { t -> Vec3((v0 / a) * (1.0 - exp(-a * t)), 0.0, 0.0) },
      velocityAt = { t -> Vec3(v0 * exp(-a * t), 0.0, 0.0) },
      nonConservativeForceAt = { _, _, v -> v * (-b) },
      subintervals = 4,
    ).requireOk()
    assertEquals(expectedW, curveWork.workNonConservativeJ, 1e-8)
    assertEquals(-expectedW, curveWork.energyDissipatedJ, 1e-8)
    assertEquals((v0 / a) * (1.0 - exp(-2.0 * a)), curveWork.totalPathLengthM, 1e-8)

    // Sampled trajectory from MechanicsSimulator with linear drag -> W_nc matches ΔK with O(Δt²) convergence
    val mass = 1.5
    fun runTrajErr(stepS: Double): Pair<Double, Double> {
      val sim = (MechanicsSimulator.simulate(
        initialState = ParticleState("drag", mass, Vec3.ZERO, Vec3(6.0, 0.0, 0.0)),
        durationS = 1.5,
        outputStepS = stepS,
        forceModel = { _, _, v -> v * (-b) },
      ) as MechanicsResult.Ok).value
      val trajWork = WorkEnergyMomentumLabEngine.evaluateDissipativeWorkAlongTrajectory(
        states = sim.states,
        nonConservativeForceAt = { _, _, v -> v * (-b) },
      ).requireOk()
      val deltaK = sim.states.last().kineticEnergyJ - sim.states.first().kineticEnergyJ
      assertTrue(trajWork.workNonConservativeJ < 0.0)
      return trajWork.workNonConservativeJ to abs(trajWork.workNonConservativeJ - deltaK)
    }
    val (_, errCoarse) = runTrajErr(0.04)
    val (_, errFine) = runTrajErr(0.02)
    assertTrue("Expected O(dt²) error reduction: coarse=$errCoarse fine=$errFine", errFine < errCoarse * 0.3)
    assertTrue("Expected fine trapezoidal error < 1e-2 J, got $errFine", errFine < 1e-2)

    // Bad timestamps rejected
    val badStates = listOf(
      ParticleState("p", 1.0, Vec3.ZERO, Vec3.UNIT_X, timeS = 1.0),
      ParticleState("p", 1.0, Vec3.UNIT_X, Vec3.UNIT_X, timeS = 0.5),
    )
    assertTrue(WorkEnergyMomentumLabEngine.evaluateDissipativeWorkAlongTrajectory(badStates) { _, _, _ -> Vec3.ZERO } is MechanicsResult.Err)
  }

  @Test
  fun m47_m48_workEnergyTheoremAndConservationWithSymplecticCheck() {
    // Non-conservative case: theorem SATISFIED while mechanical energy NOT conserved
    val withNc = WorkEnergyMomentumLabEngine.evaluateWorkEnergyTheorem(
      initialKineticJ = 100.0,
      finalKineticJ = 35.0,
      initialPotentialJ = 20.0,
      finalPotentialJ = 60.0,
      nonConservativeWorkJ = -25.0, // ΔK=-65, ΔU=+40 -> ΔK+ΔU=-25 == W_nc
      toleranceJ = 1e-6,
    ).requireOk()
    assertTrue(withNc.theoremSatisfied)
    assertFalse(withNc.mechanicalEnergyConserved)
    assertEquals(0.0, withNc.budget.workEnergyResidualJ, 1e-12)
    assertEquals(-25.0, withNc.budget.mechanicalEnergyDriftJ, 1e-12)

    // Inconsistent budget fails theorem check even if ΔE = 0
    val badRes = WorkEnergyMomentumLabEngine.evaluateWorkEnergyTheorem(
      initialKineticJ = 50.0,
      finalKineticJ = 30.0,
      initialPotentialJ = 0.0,
      finalPotentialJ = 20.0,
      nonConservativeWorkJ = 5.0, // ΔK+ΔU=0 != 5
      toleranceJ = 1e-6,
    ).requireOk()
    assertFalse(badRes.theoremSatisfied)
    assertTrue(badRes.mechanicalEnergyConserved)

    // M48: harmonic oscillator conservation + EF-18 symplectic Velocity Verlet cross-check
    val k = 4.0
    val m = 1.0
    val cons = WorkEnergyMomentumLabEngine.evaluateMechanicalEnergyConservation(
      initialState = ParticleState("sho", m, Vec3(1.0, 0.0, 0.0), Vec3.ZERO),
      durationS = PI,
      outputStepS = PI / 40.0,
      conservativeForceModel = { _, r, _ -> Vec3(-k * r.x, 0.0, 0.0) },
      potentialEnergyAt = { r -> 0.5 * k * r.x * r.x },
      toleranceJ = 1e-5,
      symplecticCrossCheck = SymplecticCrossCheckSpec(
        name = "SHO Symplectic",
        q0 = doubleArrayOf(1.0),
        v0 = doubleArrayOf(0.0),
        stepCount = 200,
        acceleration = { _, q -> doubleArrayOf(-(k / m) * q[0]) },
        totalEnergy = { q, v, _ -> 0.5 * m * v[0] * v[0] + 0.5 * k * q[0] * q[0] },
        method = SymplecticMethod.VELOCITY_VERLET,
      ),
    ).requireOk()
    assertTrue(cons.isConservedWithinTolerance)
    assertEquals(2.0, cons.initialEnergyJ, 1e-12)
    assertNotNull(cons.symplecticComparison)
    assertTrue(cons.symplecticComparison!!.maxEnergyDriftJ < 1e-2)
  }

  @Test
  fun m49_powerAndEfficiencyEdgeCases() {
    assertEquals(26.0, WorkEnergyMomentumLabEngine.evaluateInstantaneousPower(Vec3(2.0, 5.0, 0.0), Vec3(3.0, 4.0, 0.0)).requireOk(), 1e-12)
    assertEquals(40.0, WorkEnergyMomentumLabEngine.evaluateAveragePower(200.0, 5.0).requireOk(), 1e-12)
    assertTrue(WorkEnergyMomentumLabEngine.evaluateAveragePower(100.0, 0.0) is MechanicsResult.Err)

    val conv = WorkEnergyMomentumLabEngine.evaluateEfficiency(75.0, 100.0).requireOk()
    assertEquals(0.75, conv.efficiency, 1e-12)
    assertEquals(EfficiencyRegime.CONVENTIONAL, conv.regime)

    val ideal = WorkEnergyMomentumLabEngine.evaluateEfficiency(100.0, 100.0).requireOk()
    assertEquals(EfficiencyRegime.UNIT_IDEAL, ideal.regime)

    val zeroOut = WorkEnergyMomentumLabEngine.evaluateEfficiency(0.0, 100.0).requireOk()
    assertEquals(EfficiencyRegime.ZERO_OUTPUT, zeroOut.regime)

    val negOut = WorkEnergyMomentumLabEngine.evaluateEfficiency(-10.0, 100.0).requireOk()
    assertEquals(-0.1, negOut.efficiency, 1e-12)
    assertEquals(EfficiencyRegime.NEGATIVE_OUTPUT, negOut.regime)

    val over = WorkEnergyMomentumLabEngine.evaluateEfficiency(150.0, 100.0).requireOk()
    assertEquals(1.5, over.efficiency, 1e-12)
    assertEquals(150.0, over.efficiencyPercent, 1e-12)
    assertEquals(EfficiencyRegime.OVER_UNITY, over.regime)
    assertNotNull(over.note)

    assertTrue(WorkEnergyMomentumLabEngine.evaluateEfficiency(10.0, 0.0) is MechanicsResult.Err)
    assertTrue(WorkEnergyMomentumLabEngine.evaluateEfficiency(10.0, -5.0) is MechanicsResult.Err)
  }

  @Test
  fun m50_m51_m52_momentumOscillatoryImpulseAndBalance() {
    val sys = ParticleSystem(
      listOf(
        ParticleState("a", 2.0, Vec3.ZERO, Vec3(3.0, 0.0, 0.0)),
        ParticleState("b", 4.0, Vec3(1.0, 0.0, 0.0), Vec3(-1.0, 2.0, 0.0)),
      ),
    )
    val sysMom = WorkEnergyMomentumLabEngine.evaluateSystemMomentum(sys).requireOk()
    assertEquals(6.0, sysMom.totalMassKg, 1e-12)
    assertVecClose(Vec3(2.0, 8.0, 0.0), sysMom.totalMomentumKgMPerS, 1e-12)
    assertVecClose(Vec3(1.0 / 3.0, 4.0 / 3.0, 0.0), sysMom.centreOfMassVelocityMPerS, 1e-12)

    val jConst = WorkEnergyMomentumLabEngine.evaluateConstantImpulse(Vec3(5.0, -2.0, 0.0), 3.0).requireOk()
    assertVecClose(Vec3(15.0, -6.0, 0.0), jConst.impulseNs, 1e-12)
    assertVecClose(Vec3(5.0, -2.0, 0.0), jConst.averageForceN!!, 1e-12)

    val jZeroDur = WorkEnergyMomentumLabEngine.evaluateConstantImpulse(Vec3(5.0, 0.0, 0.0), 0.0).requireOk()
    assertVecClose(Vec3.ZERO, jZeroDur.impulseNs, 1e-12)
    assertNull(jZeroDur.averageForceN)

    // Cancellation-sensitive multi-cycle oscillatory impulse: ∫_0^4 sin(2π t) dt = 0
    val jCancel = WorkEnergyMomentumLabEngine.evaluateOscillatoryImpulse(
      tStartS = 0.0,
      tEndS = 4.0,
      frequencyHz = 1.0,
      forceAtTime = { t -> Vec3(10.0 * sin(2.0 * PI * t), 0.0, 0.0) },
    ).requireOk()
    assertVecClose(Vec3.ZERO, jCancel.impulseNs, 1e-9)
    assertTrue(jCancel.subintervalsUsed >= 32)

    // Non-zero net half-cycle on top of full cycles: ∫_0^{2.5} 10 sin(2π t) dt = 10 / π
    val jNet = WorkEnergyMomentumLabEngine.evaluateOscillatoryImpulse(
      tStartS = 0.0,
      tEndS = 2.5,
      frequencyHz = 1.0,
      forceAtTime = { t -> Vec3(10.0 * sin(2.0 * PI * t), 0.0, 0.0) },
    ).requireOk()
    assertEquals(10.0 / PI, jNet.impulseNs.x, 1e-9)

    // Reversed bounds preserve signed integral
    val jRev = WorkEnergyMomentumLabEngine.evaluateVariableImpulse(
      tStartS = 0.5,
      tEndS = 0.0,
      forceAtTime = { t -> Vec3(10.0 * sin(2.0 * PI * t), 0.0, 0.0) },
      subintervals = 4,
    ).requireOk()
    assertEquals(-10.0 / PI, jRev.impulseNs.x, 1e-9)
    assertNull(jRev.averageForceN)

    // M52: isolated momentum conservation & non-zero external impulse
    val balZero = WorkEnergyMomentumLabEngine.evaluateMomentumBalance(
      initialMomentumKgMPerS = Vec3(4.0, -3.0, 1.0),
      finalMomentumKgMPerS = Vec3(4.0, -3.0, 1.0),
    ).requireOk()
    assertTrue(balZero.isBalancedWithinTolerance)
    assertEquals(0.0, balZero.residualMagnitudeKgMPerS, 1e-12)

    val balExt = WorkEnergyMomentumLabEngine.evaluateMomentumBalance(
      initialMomentumKgMPerS = Vec3(2.0, 1.0, 0.0),
      finalMomentumKgMPerS = Vec3(7.0, -1.0, 0.0),
      externalImpulseNs = Vec3(5.0, -2.0, 0.0),
    ).requireOk()
    assertTrue(balExt.isBalancedWithinTolerance)
    assertVecClose(Vec3(7.0, -1.0, 0.0), balExt.predictedFinalMomentumKgMPerS, 1e-12)

    val balFail = WorkEnergyMomentumLabEngine.evaluateMomentumBalance(
      initialMomentumKgMPerS = Vec3(2.0, 0.0, 0.0),
      finalMomentumKgMPerS = Vec3(5.0, 0.0, 0.0),
      externalImpulseNs = Vec3.ZERO,
      toleranceKgMPerS = 1e-3,
    ).requireOk()
    assertFalse(balFail.isBalancedWithinTolerance)
    assertEquals(3.0, balFail.residualMagnitudeKgMPerS, 1e-12)

    val sysAfter = ParticleSystem(
      listOf(
        ParticleState("a", 2.0, Vec3.ZERO, Vec3(1.0, 2.0, 0.0)),
        ParticleState("b", 4.0, Vec3(1.0, 0.0, 0.0), Vec3(0.0, 1.0, 0.0)),
      ),
    )
    val sysBal = WorkEnergyMomentumLabEngine.evaluateSystemMomentumBalance(
      before = sys,
      after = sysAfter,
      externalImpulseNs = Vec3.ZERO,
    ).requireOk()
    assertTrue(sysBal.isBalancedWithinTolerance)
  }

  @Test
  fun m53_m54_m55_collisionsAndValidation() {
    val el = WorkEnergyMomentumLabEngine.evaluateElasticCollision1D(2.0, 5.0, 2.0, -3.0).requireOk()
    assertEquals(CollisionType.ELASTIC, el.type)
    assertEquals(-3.0, el.outcome.v1AfterMPerS.x, 1e-12)
    assertEquals(5.0, el.outcome.v2AfterMPerS.x, 1e-12)
    assertEquals(0.0, el.outcome.kineticEnergyLossJ, 1e-12)
    assertEquals(0.0, el.fractionalEnergyLoss!!, 1e-12)
    assertEquals(-el.relativeNormalSpeedBeforeMPerS, el.relativeNormalSpeedAfterMPerS, 1e-12)

    val part = WorkEnergyMomentumLabEngine.evaluatePartiallyInelasticCollision1D(2.0, 6.0, 4.0, 0.0, restitution = 0.5).requireOk()
    assertEquals(CollisionType.PARTIALLY_INELASTIC, part.type)
    assertEquals(0.0, part.outcome.momentumResidualKgMPerS, 1e-12)
    assertTrue(part.outcome.kineticEnergyLossJ > 0.0)
    assertEquals(-0.5 * part.relativeNormalSpeedBeforeMPerS, part.relativeNormalSpeedAfterMPerS, 1e-12)

    val perf = WorkEnergyMomentumLabEngine.evaluatePerfectlyInelasticCollision1D(2.0, 6.0, 4.0, 0.0).requireOk()
    assertEquals(CollisionType.PERFECTLY_INELASTIC, perf.type)
    assertEquals(2.0, perf.outcome.v1AfterMPerS.x, 1e-12)
    assertEquals(2.0, perf.outcome.v2AfterMPerS.x, 1e-12)
    assertEquals(24.0, perf.outcome.kineticEnergyLossJ, 1e-12)
    assertEquals(2.0 / 3.0, perf.fractionalEnergyLoss!!, 1e-12)
    assertEquals(0.0, perf.relativeNormalSpeedAfterMPerS, 1e-12)

    // Strict restitution bounds for partially inelastic helper
    assertTrue(WorkEnergyMomentumLabEngine.evaluatePartiallyInelasticCollision1D(1.0, 2.0, 1.0, 0.0, 0.0) is MechanicsResult.Err)
    assertTrue(WorkEnergyMomentumLabEngine.evaluatePartiallyInelasticCollision1D(1.0, 2.0, 1.0, 0.0, 1.0) is MechanicsResult.Err)
    assertTrue(WorkEnergyMomentumLabEngine.evaluateElasticCollision1D(0.0, 1.0, 1.0, 0.0) is MechanicsResult.Err)
    assertTrue(WorkEnergyMomentumLabEngine.evaluateCollisionOblique(1.0, Vec3.UNIT_X, 1.0, Vec3.ZERO, Vec3.ZERO, 0.5) is MechanicsResult.Err)
  }
}
