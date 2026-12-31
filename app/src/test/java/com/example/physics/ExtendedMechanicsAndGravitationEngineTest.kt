package com.example.physics

import com.example.physics.gravitation.GravitationLabEngine
import com.example.physics.math.Vec3
import com.example.physics.mechanics.AdvancedMechanicsLabEngine
import com.example.physics.mechanics.MechanicsResult
import com.example.physics.waves.CoupledOscillatorsParameters
import com.example.physics.waves.CoupledPendulumsParameters
import com.example.physics.waves.PendulumParameters
import com.example.physics.waves.PhysicalPendulumParameters
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sqrt

class ExtendedMechanicsAndGravitationEngineTest {

  @Test
  fun m76_coupledMechanicalSystem_matchesSymmetricNormalModeFrequencies() {
    val params = CoupledOscillatorsParameters(
      mass1Kg = 1.0,
      mass2Kg = 1.0,
      spring1NPerM = 16.0,
      spring2NPerM = 4.0,
      spring3NPerM = 16.0,
      initialX1M = 0.5,
      initialX2M = 0.0,
    )
    val res = AdvancedMechanicsLabEngine.evaluateCoupledMechanicalSystem(params, durationS = 6.0)
    assertTrue(res is MechanicsResult.Ok)
    val eval = (res as MechanicsResult.Ok).value
    assertEquals(sqrt(16.0), eval.eigenSolution.mode1.angularFrequencyRadPerS, 1e-6)
    assertEquals(sqrt(24.0), eval.eigenSolution.mode2.angularFrequencyRadPerS, 1e-6)
    assertTrue(eval.maxEnergyDriftJ < 1e-2)
    assertTrue(AdvancedMechanicsLabEngine.evaluateCoupledMechanicalSystem(params, durationS = -1.0) is MechanicsResult.Err)
  }

  @Test
  fun m77_coupledPendulums_producesValidEigenmodesAndRejectsZeroDuration() {
    val params = CoupledPendulumsParameters(
      mass1Kg = 1.0,
      mass2Kg = 1.0,
      length1M = 1.0,
      length2M = 1.0,
      couplingSpringNPerM = 2.0,
      initialTheta1Rad = 0.2,
      initialTheta2Rad = 0.0,
    )
    val res = AdvancedMechanicsLabEngine.evaluateCoupledPendulums(params, durationS = 6.0)
    assertTrue(res is MechanicsResult.Ok)
    val eval = (res as MechanicsResult.Ok).value
    assertTrue(eval.eigenSolution.mode2.angularFrequencyRadPerS > eval.eigenSolution.mode1.angularFrequencyRadPerS)
    assertTrue(AdvancedMechanicsLabEngine.evaluateCoupledPendulums(params, durationS = 0.0) is MechanicsResult.Err)
  }

  @Test
  fun m78_simplePendulum_showsNonlinearPeriodIncreaseOverSmallAngle() {
    val params = PendulumParameters(lengthM = 1.0, gravityMPerS2 = 9.81, massKg = 1.0, initialAngleRad = PI / 2.0)
    val res = AdvancedMechanicsLabEngine.evaluateSimplePendulum(params, durationS = 5.0)
    assertTrue(res is MechanicsResult.Ok)
    val pe = (res as MechanicsResult.Ok).value.periodEstimate
    assertEquals(2.0 * PI * sqrt(1.0 / 9.81), pe.smallAnglePeriodSeconds, 1e-5)
    assertTrue((pe.nonlinearPeriodSeconds ?: 0.0) > pe.smallAnglePeriodSeconds * 1.15)
  }

  @Test
  fun m79_m80_physicalAndCompoundPendulum_verifyReciprocalPivotSymmetry() {
    val m = 2.0
    val l = 1.2
    val d1 = 0.3
    val iCm = (1.0 / 12.0) * m * l * l
    val iPivot = iCm + m * d1 * d1
    val params = PhysicalPendulumParameters(massKg = m, comDistanceM = d1, momentOfInertiaKgM2 = iPivot, initialAngleRad = 0.25)
    val res = AdvancedMechanicsLabEngine.evaluatePhysicalPendulum(params, durationS = 4.0, compoundFocus = true)
    assertTrue(res is MechanicsResult.Ok)
    val eval = (res as MechanicsResult.Ok).value
    assertEquals(params.equivalentLengthM - d1, eval.conjugatePivotDistanceM, 1e-6)
    assertEquals(sqrt(iCm / m), eval.minimumPeriodOffsetM, 1e-6)
    // Invalid non-finite duration rejected
    assertTrue(AdvancedMechanicsLabEngine.evaluatePhysicalPendulum(params, durationS = Double.NaN) is MechanicsResult.Err)
  }

  @Test
  fun m81_to_m86_elasticityEvaluators_matchAnalyticalBenchmarksAndRejectInvalidPoisson() {
    val e = 200e9
    val nu = 0.30
    assertTrue(AdvancedMechanicsLabEngine.evaluateElasticityDeformation(e, nu, 12e-6, 2.0, 0.05, 0.08, 10e3, 20.0) is MechanicsResult.Ok)
    assertTrue(AdvancedMechanicsLabEngine.evaluateElasticityDeformation(e, 0.55, 12e-6, 2.0, 0.05, 0.08, 10e3, 20.0) is MechanicsResult.Err)

    val ss = AdvancedMechanicsLabEngine.evaluateStressStrain(e, nu, 100e6, 0.0, 0.0, 0.0)
    assertTrue(ss is MechanicsResult.Ok)
    assertEquals(100e6, (ss as MechanicsResult.Ok).value.vonMisesPa, 1e2)

    val ym = AdvancedMechanicsLabEngine.evaluateYoungsModulus(e, nu, 2.0, 1e-4, 20e3)
    assertTrue(ym is MechanicsResult.Ok)
    assertEquals(2e-3, (ym as MechanicsResult.Ok).value.axialResult.totalElongationM, 1e-8)

    val bm = AdvancedMechanicsLabEngine.evaluateBulkModulus(70e9, 0.33, 0.01, 50e6)
    assertTrue(bm is MechanicsResult.Ok)
    assertEquals(70e9 / (3.0 * (1.0 - 2.0 * 0.33)), (bm as MechanicsResult.Ok).value.bulkModulusPa, 1e3)
    assertTrue(AdvancedMechanicsLabEngine.evaluateBulkModulus(70e9, 0.50, 0.01, 50e6) is MechanicsResult.Err)

    val sm = AdvancedMechanicsLabEngine.evaluateShearModulus(e, nu, 0.03, 0.0, 1.0, 300.0)
    assertTrue(sm is MechanicsResult.Ok)
    assertEquals(e / (2.0 * (1.0 + nu)), (sm as MechanicsResult.Ok).value.shearModulusPa, 1e3)
    assertTrue(AdvancedMechanicsLabEngine.evaluateShearModulus(e, nu, 0.02, 0.025, 1.0, 300.0) is MechanicsResult.Err)

    val hk = AdvancedMechanicsLabEngine.evaluateHookesLaw3D(e, nu, 1e-3, -0.3e-3, -0.3e-3, 0.8e-3)
    assertTrue(hk is MechanicsResult.Ok)
    assertTrue((hk as MechanicsResult.Ok).value.roundTripMaxError < 1e-9)
  }

  @Test
  fun m87_to_m92_analyticalAndRigidBodyEvaluators_passConservationChecks() {
    val lag = AdvancedMechanicsLabEngine.evaluateLagrangianSystem(0, 1.0, 1.0, 0.5, 0.0, 3.0)
    assertTrue(lag is MechanicsResult.Ok)
    assertTrue((lag as MechanicsResult.Ok).value.trajectory.maxEnergyDriftJ < 1e-3)

    val ham = AdvancedMechanicsLabEngine.evaluateHamiltonianSystem(1.0, 4.0, 1.0, 0.0, 3.0, false)
    assertTrue(ham is MechanicsResult.Ok)
    val hVal = (ham as MechanicsResult.Ok).value
    assertEquals(1.0, hVal.poissonQP, 1e-6)
    assertTrue(hVal.trajectory.maxEnergyDriftJ < 1e-3)

    val gen = AdvancedMechanicsLabEngine.evaluateGeneralizedCoordinates(2.0, 1.5, PI / 4.0, 3.0, 1.5)
    assertTrue(gen is MechanicsResult.Ok)
    assertEquals(2.0, (gen as MechanicsResult.Ok).value.massMatrix[0, 0], 1e-6)
    assertEquals(2.0 * 1.5 * 1.5, gen.value.massMatrix[1, 1], 1e-6)

    val act = AdvancedMechanicsLabEngine.evaluateLeastAction(1.0, 9.81, 2.0, 0.05, 1, true)
    assertTrue(act is MechanicsResult.Ok)
    assertTrue((act as MechanicsResult.Ok).value.check.isStationary)
    assertTrue(act.value.check.isLocalMinimum)

    val sym = AdvancedMechanicsLabEngine.evaluateSymmetryConservation(1.5, 1.6, 1.8, 3.0, 4.0)
    assertTrue(sym is MechanicsResult.Ok)
    assertTrue((sym as MechanicsResult.Ok).value.cyclicResult.isCyclicCoordinate)
    assertTrue(sym.value.noetherResult.isConserved)

    val rb = AdvancedMechanicsLabEngine.evaluateRigidBodyDynamics(3.0, 0.7, 1.3, 2.0, 0.6, 2.4, 0.8, 0.0, 3.0)
    assertTrue(rb is MechanicsResult.Ok)
    assertTrue((rb as MechanicsResult.Ok).value.trajectory.maxAngularMomentumDrift < 1e-3)
    assertTrue(rb.value.trajectory.maxQuaternionNormError < 1e-6)
  }

  @Test
  fun g1_to_g3_gravitationEvaluators_obeyInverseSquareThirdLawAndSuperposition() {
    val g1 = GravitationLabEngine.evaluateUniversalGravitation(1e6, 1e4, 10.0)
    assertTrue(g1 is MechanicsResult.Ok)
    val uVal = (g1 as MechanicsResult.Ok).value
    assertEquals(4.0, uVal.inverseSquareRatio, 1e-9)
    assertTrue(GravitationLabEngine.evaluateUniversalGravitation(1e6, 1e4, 0.0) is MechanicsResult.Err)

    val g2 = GravitationLabEngine.evaluateTwoBodyForce(1e8, Vec3(-2.0, 0.0, 0.0), 1e5, Vec3(2.0, 0.0, 0.0))
    assertTrue(g2 is MechanicsResult.Ok)
    val tVal = (g2 as MechanicsResult.Ok).value
    assertEquals(4.0, tVal.separationM, 1e-9)
    assertTrue(tVal.thirdLawResidualN < 1e-12)
    assertTrue(tVal.escapeSpeedMPerS > tVal.circularOrbitSpeedMPerS)
    assertEquals(sqrt(2.0), tVal.escapeSpeedMPerS / tVal.circularOrbitSpeedMPerS, 1e-6)
    // Coincident bodies rejected
    assertTrue(GravitationLabEngine.evaluateTwoBodyForce(1e8, Vec3.ZERO, 1e5, Vec3.ZERO) is MechanicsResult.Err)

    val g3 = GravitationLabEngine.evaluateGravitationalField(
      source1MassKg = 1e11,
      source1PosM = Vec3(-3.0, 0.0, 0.0),
      probePosM = Vec3(0.0, 0.0, 0.0),
      source2MassKg = 1e11,
      source2PosM = Vec3(3.0, 0.0, 0.0),
    )
    assertTrue(g3 is MechanicsResult.Ok)
    val fVal = (g3 as MechanicsResult.Ok).value
    // Exact midpoint between two equal masses cancels field to zero
    assertTrue(fVal.fieldMagnitudeMPerS2 < 1e-12)
    assertTrue(fVal.potentialAtProbeJPerKg < 0.0)
    assertEquals(49, fVal.samples.size)
  }
}
