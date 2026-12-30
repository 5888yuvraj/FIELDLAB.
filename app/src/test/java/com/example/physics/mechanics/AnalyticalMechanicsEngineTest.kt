package com.example.physics.mechanics

import com.example.physics.foundations.PhysicalConstants
import com.example.physics.math.AdaptiveOdeConfig
import com.example.physics.math.DenseMatrix
import com.example.physics.math.LinearAlgebraResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

class AnalyticalMechanicsEngineTest {

  private val g = PhysicalConstants.STANDARD_GRAVITY_G0

  @Test
  fun generalizedCoordinateMetricMatchesPolarMassMatrix() {
    val m = 2.5
    val r = 1.7
    val phi = 0.9
    val mapping = AnalyticalSystems.polarParticleMapping(m)
    val metric = (AnalyticalMechanicsEngine.inducedMassMatrix(mapping, doubleArrayOf(r, phi)) as MechanicsResult.Ok).value
    assertEquals(m, metric[0, 0], 1e-8)
    assertEquals(m * r * r, metric[1, 1], 1e-7)
    assertEquals(0.0, metric[0, 1], 1e-8)
    assertEquals(0.0, metric[1, 0], 1e-8)
  }

  @Test
  fun harmonicOscillatorMatchesExactSolutionAndSymplecticEnergyBounds() {
    val m = 2.0
    val k = 18.0
    val omega = sqrt(k / m) // 3 rad/s
    val x0 = 0.5
    val ho = AnalyticalSystems.harmonicOscillator(m, k)
    val tEnd = 2.0 * PI / omega // one full period

    val eval = (AnalyticalMechanicsEngine.evaluateLagrangian(ho, doubleArrayOf(x0), doubleArrayOf(1.2)) as MechanicsResult.Ok).value
    assertEquals(0.5 * m * 1.44 - 0.5 * k * 0.25, eval.lagrangianJ, 1e-9)
    assertEquals(m * 1.2, eval.copyMomentum()[0], 1e-8)
    assertEquals(-k * x0, eval.copyGeneralizedForce()[0], 1e-7)
    assertEquals(0.5 * m * 1.44 + 0.5 * k * 0.25, eval.jacobiEnergyJ, 1e-8)

    val traj = (AnalyticalMechanicsEngine.integrateLagrangian(ho, doubleArrayOf(x0), doubleArrayOf(0.0), 0.0, tEnd) as MechanicsResult.Ok).value
    assertEquals(x0 * cos(omega * tEnd), traj.copyQAt(traj.size - 1)[0], 1e-6)
    assertEquals(0.0, traj.copyQDotOrPAt(traj.size - 1)[0], 1e-6)
    assertTrue(traj.relativeEnergyDrift < 1e-6)

    // Symplectic Velocity Verlet over 20 periods keeps energy bounded
    val symp = (AnalyticalMechanicsEngine.integrateSeparableSymplectic(
      name = "HO Symplectic",
      q0 = doubleArrayOf(x0),
      v0 = doubleArrayOf(0.0),
      t0 = 0.0,
      tEnd = 20.0 * tEnd,
      stepCount = 2000,
      acceleration = { _, q -> doubleArrayOf(-(k / m) * q[0]) },
      totalEnergy = { q, v, _ -> 0.5 * m * v[0] * v[0] + 0.5 * k * q[0] * q[0] },
    ) as MechanicsResult.Ok).value
    assertTrue("Symplectic drift too high: ${symp.relativeEnergyDrift}", symp.relativeEnergyDrift < 1e-3)
  }

  @Test
  fun lagrangianAndHamiltonianAgreeOnCoupledDoublePendulum() {
    val dp = AnalyticalSystems.doublePendulum(m1Kg = 1.0, m2Kg = 1.5, l1M = 1.0, l2M = 0.8)
    val q0 = doubleArrayOf(0.7, -0.4)
    val qDot0 = doubleArrayOf(0.2, 0.5)

    // Legendre round-trip check
    val legFwd = (AnalyticalMechanicsEngine.legendreFromVelocity(dp, q0, qDot0) as MechanicsResult.Ok).value
    val p0 = legFwd.copyP()
    val legInv = (AnalyticalMechanicsEngine.legendreFromMomentum(dp, q0, p0) as MechanicsResult.Ok).value
    assertEquals(legFwd.hamiltonianJ, legInv.hamiltonianJ, 1e-12)
    assertTrue(legInv.inversionResidualNorm < 1e-12)
    assertEquals(qDot0[0], legInv.copyQDot()[0], 1e-12)
    assertEquals(qDot0[1], legInv.copyQDot()[1], 1e-12)

    // Integrate both formulations on identical initial state
    val cfg = AdaptiveOdeConfig(absTol = 1e-10, relTol = 1e-8)
    val tEnd = 2.0
    val lagTraj = (AnalyticalMechanicsEngine.integrateLagrangian(dp, q0, qDot0, 0.0, tEnd, cfg) as MechanicsResult.Ok).value
    val hamSys = AnalyticalMechanicsEngine.hamiltonianOf(dp)
    val hamTraj = (AnalyticalMechanicsEngine.integrateHamiltonian(hamSys, q0, p0, 0.0, tEnd, cfg) as MechanicsResult.Ok).value

    val qLag = lagTraj.copyQAt(lagTraj.size - 1)
    val qHam = hamTraj.copyQAt(hamTraj.size - 1)
    assertEquals(qLag[0], qHam[0], 1e-4)
    assertEquals(qLag[1], qHam[1], 1e-4)
    assertTrue("Lagrangian drift: ${lagTraj.relativeEnergyDrift}", lagTraj.relativeEnergyDrift < 1e-5)
    assertTrue("Hamiltonian drift: ${hamTraj.relativeEnergyDrift}", hamTraj.relativeEnergyDrift < 1e-5)
  }

  @Test
  fun holonomicAtwoodConstraintMatchesExactAccelerationAndTension() {
    val m1 = 5.0
    val m2 = 3.0
    val ropeL = 4.0
    val atwood = AnalyticalSystems.unconstrainedAtwoodPair(m1, m2, g)
    val rope = AnalyticalSystems.atwoodRopeConstraint(ropeL)
    val q = doubleArrayOf(-1.5, -2.5) // satisfies y1 + y2 + 4 = 0
    val qDot = doubleArrayOf(0.0, 0.0)
    val res = (AnalyticalMechanicsEngine.computeConstrainedAcceleration(atwood, rope, q, qDot) as MechanicsResult.Ok).value
    val expectedA = (m1 - m2) * g / (m1 + m2)
    val expectedTension = (2.0 * m1 * m2 * g) / (m1 + m2)
    assertEquals(-expectedA, res.copyQDDot()[0], 1e-9)
    assertEquals(expectedA, res.copyQDDot()[1], 1e-9)
    assertEquals(expectedTension, res.copyMultipliers()[0], 1e-7)
    assertEquals(0.0, res.maxConstraintViolation, 1e-12)
  }

  @Test
  fun canonicalPoissonBracketsAndCentralForceSymmetryHold() {
    val q = doubleArrayOf(1.3, 0.7)
    val p = doubleArrayOf(-0.4, 2.2)
    val pbQ0P0 = (AnalyticalMechanicsEngine.poissonBracket(2, { qv, _, _ -> qv[0] }, { _, pv, _ -> pv[0] }, q, p) as MechanicsResult.Ok).value
    val pbQ0P1 = (AnalyticalMechanicsEngine.poissonBracket(2, { qv, _, _ -> qv[0] }, { _, pv, _ -> pv[1] }, q, p) as MechanicsResult.Ok).value
    val pbQ0Q1 = (AnalyticalMechanicsEngine.poissonBracket(2, { qv, _, _ -> qv[0] }, { qv, _, _ -> qv[1] }, q, p) as MechanicsResult.Ok).value
    assertEquals(1.0, pbQ0P0, 1e-8)
    assertEquals(0.0, pbQ0P1, 1e-8)
    assertEquals(0.0, pbQ0Q1, 1e-8)

    // Central force polar orbit: φ is cyclic, p_φ = m r² φ̇ is conserved, {p_φ, H} = 0
    val kKepler = 1.0
    val cf = AnalyticalSystems.centralForcePolar(massKg = 1.0) { r -> -kKepler / r }
    val hamCf = AnalyticalMechanicsEngine.hamiltonianOf(cf)
    val pbLzH = (AnalyticalMechanicsEngine.poissonBracket(
      2,
      { _, pv, _ -> pv[1] },
      { qv, pv, t -> hamCf.hamiltonian(qv, pv, t) },
      q, p,
    ) as MechanicsResult.Ok).value
    assertEquals(0.0, pbLzH, 1e-7)

    // Slightly elliptical orbit (r0 = 1, rDot0 = 0.1, phiDot0 = 1.0)
    val traj = (AnalyticalMechanicsEngine.integrateLagrangian(
      cf, doubleArrayOf(1.0, 0.0), doubleArrayOf(0.1, 1.0), 0.0, 6.0,
      AdaptiveOdeConfig(absTol = 1e-10, relTol = 1e-8),
    ) as MechanicsResult.Ok).value
    val cyclic = (AnalyticalMechanicsEngine.checkCyclicCoordinate(cf, traj, coordinateIndex = 1) as MechanicsResult.Ok).value
    assertTrue(cyclic.isCyclicCoordinate)
    assertTrue(cyclic.isConserved)
    assertTrue(cyclic.relativeInvariantDrift < 1e-6)

    // Noether charge for rotational symmetry δq = (0, 1) equals p_φ
    val noether = (AnalyticalMechanicsEngine.checkNoetherCharge(cf, traj, { doubleArrayOf(0.0, 1.0) }) as MechanicsResult.Ok).value
    assertTrue(noether.isConserved)
    assertEquals(1.0, noether.initialInvariant, 1e-12)
    assertTrue(noether.relativeInvariantDrift < 1e-6)
  }

  @Test
  fun principleOfLeastActionIdentifiesTruePathAsLocalMinimum() {
    val ho = AnalyticalSystems.harmonicOscillator(massKg = 1.0, springConstantNPerM = 1.0) // ω = 1 rad/s
    // Use interval T = 2.0 < π so the harmonic oscillator action is a strict local minimum (no conjugate point)
    val trueCheck = (AnalyticalMechanicsEngine.verifyLeastActionStationarity(
      system = ho,
      qOfT = { t -> doubleArrayOf(cos(t)) },
      qDotOfT = { t -> doubleArrayOf(-sin(t)) },
      tStartS = 0.0,
      tEndS = 2.0,
      epsilon = 1e-2,
      harmonicK = 1,
      subintervals = 200,
    ) as MechanicsResult.Ok).value
    assertTrue("True path must be stationary: $trueCheck", trueCheck.isStationary)
    assertTrue("True path must be local minimum for ωT < π: $trueCheck", trueCheck.isLocalMinimum)

    // Non-extremal straight-line path q(t) = 1 + (cos(2)-1)/2 * t with same endpoints fails stationarity
    val slope = (cos(2.0) - 1.0) / 2.0
    val wrongCheck = (AnalyticalMechanicsEngine.verifyLeastActionStationarity(
      system = ho,
      qOfT = { t -> doubleArrayOf(1.0 + slope * t) },
      qDotOfT = { _ -> doubleArrayOf(slope) },
      tStartS = 0.0,
      tEndS = 2.0,
      epsilon = 1e-2,
      harmonicK = 1,
      subintervals = 200,
      firstVarRelTol = 1e-3,
    ) as MechanicsResult.Ok).value
    assertFalse("Non-physical straight path should not be stationary", wrongCheck.isStationary)
    assertTrue(abs(wrongCheck.estimatedFirstVariation) > 0.05)
  }

  @Test
  fun singularMassMatrixRedundantConstraintsAndInvalidInputsRejected() {
    val singularSys = object : NaturalMechanicalSystem {
      override val name = "Singular"
      override val dof = 2
      override fun massMatrix(q: DoubleArray, t: Double): DenseMatrix =
        (DenseMatrix.fromRows(arrayOf(doubleArrayOf(1.0, 0.0), doubleArrayOf(0.0, 0.0))) as LinearAlgebraResult.Ok).value
      override fun potentialEnergy(q: DoubleArray, t: Double): Double = 0.0
    }
    assertTrue(AnalyticalMechanicsEngine.computeNaturalAcceleration(singularSys, doubleArrayOf(0.0, 0.0), doubleArrayOf(0.0, 0.0)) is MechanicsResult.Err)
    assertTrue(AnalyticalMechanicsEngine.legendreFromMomentum(singularSys, doubleArrayOf(0.0, 0.0), doubleArrayOf(1.0, 1.0)) is MechanicsResult.Err)

    // Redundant constraint count >= dof rejected cleanly
    val atwood = AnalyticalSystems.unconstrainedAtwoodPair(2.0, 1.0)
    val badConstraint = object : HolonomicConstraints {
      override val dof = 2
      override val constraintCount = 2
      override fun evaluate(q: DoubleArray, t: Double): DoubleArray = doubleArrayOf(q[0] + q[1], 2.0 * q[0] + 2.0 * q[1])
    }
    assertTrue(AnalyticalMechanicsEngine.computeConstrainedAcceleration(atwood, badConstraint, doubleArrayOf(0.0, 0.0), doubleArrayOf(0.0, 0.0)) is MechanicsResult.Err)

    // Non-finite input rejected
    val ho = AnalyticalSystems.harmonicOscillator(1.0, 1.0)
    assertTrue(AnalyticalMechanicsEngine.evaluateLagrangian(ho, doubleArrayOf(Double.NaN), doubleArrayOf(0.0)) is MechanicsResult.Err)
    assertTrue(AnalyticalMechanicsEngine.computeAction(ho, { doubleArrayOf(0.0) }, { doubleArrayOf(0.0) }, 2.0, 1.0) is MechanicsResult.Err)
  }
}
