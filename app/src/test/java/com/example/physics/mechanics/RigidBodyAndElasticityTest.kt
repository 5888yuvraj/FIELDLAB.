package com.example.physics.mechanics

import com.example.physics.foundations.InertiaTensor
import com.example.physics.foundations.Quaternion
import com.example.physics.math.LinearAlgebraResult
import com.example.physics.math.Vec3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

class RigidBodyAndElasticityTest {

  private fun assertVecClose(expected: Vec3, actual: Vec3, tol: Double = 1e-9) {
    val err = (expected - actual).magnitude()
    assertTrue("Vector mismatch: expected=$expected actual=$actual (err=$err > $tol)", err <= tol)
  }

  @Test
  fun rigidBody_compositeTheoremsFrameTransformsAndEquilibrium() {
    // Radius of gyration of solid cylinder of mass M, radius R about Z: I = 0.5 M R^2 -> k = R / sqrt(2)
    val k = (RigidBodyMechanics.radiusOfGyration(0.5 * 4.0 * 9.0, 4.0) as MechanicsResult.Ok).value
    assertEquals(3.0 / sqrt(2.0), k, 1e-12)

    // Perpendicular-axis theorem for uniform thin disk (I_x = I_y = 0.25 M R^2 -> I_z = 0.5 M R^2)
    val iz = (RigidBodyMechanics.perpendicularAxisTheoremLamina(0.25 * 2.0 * 4.0, 0.25 * 2.0 * 4.0) as MechanicsResult.Ok).value
    assertEquals(4.0, iz, 1e-12)

    // Parallel-axis theorem for slender rod about its end: I_cm + M (L/2)^2 = M L^2 / 3
    val rod = InertiaTensor.thinRod(3.0, 2.0)
    val rodEnd = (RigidBodyMechanics.parallelAxisTheorem(rod, 3.0, Vec3(0.0, 0.0, 1.0)) as MechanicsResult.Ok).value
    // Rod lies along Z, shift along Z keeps I_xx = I_yy = M L^2 / 12 + M (1)^2 = 1 + 3 = 4
    assertEquals(4.0, rodEnd.matrix[0, 0], 1e-12)
    assertEquals(4.0, rodEnd.matrix[1, 1], 1e-12)

    // Composite dumbbell: two point-like spheres of mass 2 kg at x = -1 and x = +1
    val s1 = InertiaTensor.solidSphere(2.0, 0.1)
    val comp = (RigidBodyMechanics.assembleCompositeBody(
      listOf(
        CompositeBodyPart("left", 2.0, Vec3(-1.0, 0.0, 0.0), s1),
        CompositeBodyPart("right", 2.0, Vec3(1.0, 0.0, 0.0), s1),
      ),
    ) as MechanicsResult.Ok).value
    assertEquals(4.0, comp.totalMassKg, 1e-12)
    assertVecClose(Vec3.ZERO, comp.comPositionM, 1e-12)
    val iSphere = 0.4 * 2.0 * 0.01
    assertEquals(2.0 * iSphere, comp.inertiaAboutCom.matrix[0, 0], 1e-12)
    assertEquals(2.0 * (iSphere + 2.0 * 1.0), comp.inertiaAboutCom.matrix[1, 1], 1e-12)
    assertEquals(2.0 * (iSphere + 2.0 * 1.0), comp.inertiaAboutCom.matrix[2, 2], 1e-12)

    // Body <-> world quaternion transform round trip & angular momentum invariance
    val q = Quaternion.fromAxisAngle(Vec3(1.0, 2.0, -1.0), 0.85)
    val state = RigidBodyState(orientation = q, omegaBodyRadPerS = Vec3(0.5, -1.2, 2.0))
    val vBody = Vec3(3.0, -1.0, 0.7)
    assertVecClose(vBody, state.worldToBody(state.bodyToWorld(vBody)), 1e-12)
    val lWorldFromBody = state.angularMomentumWorld(comp.inertiaAboutCom)
    val lWorldDirect = state.worldInertia(comp.inertiaAboutCom).angularMomentum(state.omegaWorldRadPerS)
    assertVecClose(lWorldDirect, lWorldFromBody, 1e-12)

    // Static rotational equilibrium & simply supported beam reactions
    val eq = (RigidBodyMechanics.checkStaticEquilibrium3D(
      Vec3.ZERO,
      listOf(
        Pair(Vec3(0.0, 0.0, 0.0), Vec3(0.0, 50.0, 0.0)),
        Pair(Vec3(2.0, 0.0, 0.0), Vec3(0.0, -100.0, 0.0)),
        Pair(Vec3(4.0, 0.0, 0.0), Vec3(0.0, 50.0, 0.0)),
      ),
    ) as MechanicsResult.Ok).value
    assertTrue(eq.isStaticEquilibrium)

    val rxn = (RigidBodyMechanics.simplySupportedBeamReactions(4.0, listOf(Pair(1.0, 100.0))) as MechanicsResult.Ok).value
    assertEquals(75.0, rxn.leftReactionN, 1e-12)
    assertEquals(25.0, rxn.rightReactionN, 1e-12)
    assertEquals(0.0, rxn.forceBalanceResidualN, 1e-12)
    assertEquals(0.0, rxn.momentBalanceResidualNm, 1e-12)
  }

  @Test
  fun rigidBody_torqueFreeEulerGyroscopeTopAndRollingSlip() {
    // Torque-free asymmetric rigid body (Dzhanibekov / intermediate-axis system) conserves L_world and T_rot
    val asym = InertiaTensor.fromComponents(1.0, 2.0, 3.0)
    val init = RigidBodyState(omegaBodyRadPerS = Vec3(0.1, 2.0, 0.15))
    val traj = (RigidBodyMechanics.simulateRotation(init, asym, durationS = 4.0, outputStepS = 0.05) as MechanicsResult.Ok).value
    assertTrue("World angular momentum drift ${traj.maxAngularMomentumDrift} too large", traj.maxAngularMomentumDrift < 1e-8)
    assertTrue("Rotational energy drift ${traj.maxRotationalEnergyDriftJ} too large", traj.maxRotationalEnergyDriftJ < 1e-8)
    assertTrue("Quaternion norm error ${traj.maxQuaternionNormError} too large", traj.maxQuaternionNormError < 1e-8)

    // Steady gyroscopic precession: Ω_p = τ / (I_s ω_s)
    val prec = (RigidBodyMechanics.steadyGyroscopicPrecession(0.2, 0.1, 50.0, 2.0) as MechanicsResult.Ok).value
    assertEquals(0.2, prec.precessionRateRadPerS, 1e-12)
    assertEquals(50.0, prec.bodyFramePrecessionRateRadPerS!!, 1e-12)

    // Heavy symmetric top exhibits bounded nutation and conserves total energy
    val top = (RigidBodyMechanics.simulateHeavySymmetricTop(
      massKg = 1.0,
      pivotToComM = 0.1,
      transverseInertiaI1KgM2 = 0.02,
      spinInertiaI3KgM2 = 0.01,
      initialThetaRad = Math.toRadians(30.0),
      initialThetaDotRadPerS = 0.0,
      initialPhiDotRadPerS = 0.0,
      initialSpinOmega3RadPerS = 80.0,
      durationS = 1.0,
      outputStepS = 0.02,
    ) as MechanicsResult.Ok).value
    assertTrue("Top should precess (Δφ=${top.totalPrecessionDeltaPhiRad})", abs(top.totalPrecessionDeltaPhiRad) > 0.1)
    assertTrue("Top should nutate (θ range=${top.minThetaRad}..${top.maxThetaRad})", top.maxThetaRad > top.minThetaRad)
    assertTrue("Top energy drift ${top.maxEnergyDriftJ} too large", top.maxEnergyDriftJ < 1e-8)

    // Rolling with slipping: solid cylinder (c = 0.5) launched with v0 = 6, w0 = 0 on mu_k = 0.2, g = 10
    // Final pure-rolling speed v = v0 / (1 + c) = 6 / 1.5 = 4 m/s!
    val slip = (RigidBodyMechanics.horizontalRollingWithSlipping(
      massKg = 2.0, radiusM = 0.5, momentAboutComKgM2 = 0.5 * 2.0 * 0.25,
      v0MPerS = 6.0, omega0RadPerS = 0.0, muKinetic = 0.2, gravityMPerS2 = 10.0,
    ) as MechanicsResult.Ok).value
    assertEquals(4.0, slip.pureRollingLinearSpeedMPerS, 1e-12)
    assertEquals(8.0, slip.pureRollingAngularSpeedRadPerS, 1e-12)
    assertEquals(1.0, slip.transitionTimeS, 1e-12) // (6 - 4) / (0.2 * 10) = 1.0 s
    assertEquals(slip.initialKineticEnergyJ - slip.finalKineticEnergyJ, slip.frictionWorkLostJ, 1e-12)
    assertTrue(slip.frictionWorkLostJ > 0.0)
  }

  @Test
  fun elasticity_isotropicConstantsHookeTensorsAxialThermalTorsionAndBeams() {
    // Steel-like material: E = 200 GPa, ν = 0.3, α = 12e-6 /K
    val steel = (IsotropicMaterial.fromYoungAndPoisson(200e9, 0.3, 12e-6, "steel") as MechanicsResult.Ok).value
    assertTrue(steel.isConstitutiveMatrixAdmissible())
    assertEquals(200e9 / (2.0 * 1.3), steel.shearModulusPa, 1.0)
    assertEquals(200e9 / (3.0 * 0.4), steel.bulkModulusPa, 1.0)

    // Pairwise conversions round-trip cleanly
    val fromBulkShear = (IsotropicMaterial.fromBulkAndShear(steel.bulkModulusPa, steel.shearModulusPa) as MechanicsResult.Ok).value
    assertEquals(steel.youngModulusPa, fromBulkShear.youngModulusPa, 1.0)
    assertEquals(steel.poissonRatio, fromBulkShear.poissonRatio, 1e-12)

    val fromLame = (IsotropicMaterial.fromLame(steel.lameFirstPa, steel.shearModulusPa) as MechanicsResult.Ok).value
    assertEquals(steel.youngModulusPa, fromLame.youngModulusPa, 1.0)
    assertEquals(steel.poissonRatio, fromLame.poissonRatio, 1e-12)

    // Voigt stiffness * compliance = I_6
    val c = steel.voigtStiffnessMatrix()
    val s = steel.voigtComplianceMatrix()
    val prod = (c.multiply(s) as LinearAlgebraResult.Ok).value
    for (i in 0 until 6) {
      for (j in 0 until 6) {
        val expVal = if (i == j) 1.0 else 0.0
        assertEquals(expVal, prod[i, j], 1e-12)
      }
    }

    // Invalid Poisson ratios (ν >= 0.5 or ν <= -1) rejected
    assertTrue(IsotropicMaterial.fromYoungAndPoisson(200e9, 0.5) is MechanicsResult.Err)
    assertTrue(IsotropicMaterial.fromYoungAndPoisson(200e9, -1.0) is MechanicsResult.Err)
    assertTrue(IsotropicMaterial.fromYoungAndPoisson(-1.0, 0.3) is MechanicsResult.Err)

    // Uniaxial stress σ_xx = 100 MPa -> ε_xx = σ/E, ε_yy = ε_zz = -ν σ/E, von Mises = 100 MPa
    val sig = SymmetricStress3D(100e6, 0.0, 0.0)
    assertEquals(100e6, sig.vonMisesPa, 1.0)
    assertEquals(50e6, sig.maxShearStressPa(), 1.0)
    val eps = ElasticityMechanics.strainFromStress(steel, sig)
    assertEquals(5e-4, eps.exx, 1e-12)
    assertEquals(-0.3 * 5e-4, eps.eyy, 1e-12)
    assertEquals(-0.3 * 5e-4, eps.ezz, 1e-12)
    // Hooke round trip
    val sigRt = ElasticityMechanics.stressFromStrain(steel, eps)
    assertEquals(100e6, sigRt.sxx, 1e-3)
    assertEquals(0.0, sigRt.syy, 1e-3)
    assertEquals(0.0, sigRt.szz, 1e-3)
    // Strain energy density u = 0.5 * sigma * eps = 0.5 * sigma^2 / E
    assertEquals(0.5 * 100e6 * 100e6 / 200e9, ElasticityMechanics.strainEnergyDensityJPerM3(sig, eps), 1e-6)

    // Pure shear: τ_xy = G γ_xy = 2 G ε_xy
    val shearStrain = SymmetricStrain3D(0.0, 0.0, 0.0, exy = 1e-3)
    val shearStress = ElasticityMechanics.stressFromStrain(steel, shearStrain)
    assertEquals(2.0 * steel.shearModulusPa * 1e-3, shearStress.sxy, 1.0)

    // Volumetric compression under pressure ΔP
    val dv = (ElasticityMechanics.volumetricStrainUnderPressure(steel, steel.bulkModulusPa * 1e-3) as MechanicsResult.Ok).value
    assertEquals(-1e-3, dv, 1e-12)

    // Composite axial bar: two identical segments == single double-length segment
    val bar = (ElasticityMechanics.axialCompositeBar(
      listOf(
        AxialBarSegment(1.0, 1e-3, steel),
        AxialBarSegment(1.0, 1e-3, steel),
      ),
      axialForceN = 100e3,
    ) as MechanicsResult.Ok).value
    val expectedDL = (100e3 * 2.0) / (1e-3 * 200e9) // 1 mm
    assertEquals(expectedDL, bar.totalElongationM, 1e-12)
    assertEquals(0.5 * 100e3 * expectedDL, bar.elasticStrainEnergyJ, 1e-9)

    // Thermal expansion & constrained stress
    val (dlTh, sigTh) = (ElasticityMechanics.thermalExpansion(steel, 2.0, 50.0) as MechanicsResult.Ok).value
    assertEquals(12e-6 * 2.0 * 50.0, dlTh, 1e-12)
    assertEquals(-200e9 * 12e-6 * 50.0, sigTh, 1.0)

    // Solid circular shaft torsion
    val r = 0.02
    val l = 1.5
    val t = 500.0
    val tor = (ElasticityMechanics.circularShaftTorsion(steel, r, l, t) as MechanicsResult.Ok).value
    val jExpected = 0.5 * PI * r.pow(4)
    assertEquals(jExpected, tor.polarMomentM4, 1e-16)
    assertEquals(t * r / jExpected, tor.maxShearStressPa, 1e-3)
    assertEquals(t * l / (steel.shearModulusPa * jExpected), tor.angleOfTwistRad, 1e-12)

    // Euler-Bernoulli cantilever end-load δ = P L^3 / (3 E I) & simply supported UDL δ = 5 w L^4 / (384 E I)
    val iBeam = 1e-5
    val cant = (ElasticityMechanics.beamDeflection(
      BeamLoadCase.CANTILEVER_END_POINT_LOAD, steel, 2.0, iBeam, 10e3, extremeFiberDistanceM = 0.1,
    ) as MechanicsResult.Ok).value
    val ei = steel.youngModulusPa * iBeam
    assertEquals((10e3 * 8.0) / (3.0 * ei), cant.maxDeflectionM, 1e-12)
    assertEquals(20e3, cant.maxBendingMomentNm, 1e-9)
    assertNotNull(cant.maxBendingStressPa)
    assertEquals(20e3 * 0.1 / iBeam, cant.maxBendingStressPa!!, 1e-3)

    val ssUdl = (ElasticityMechanics.beamDeflection(
      BeamLoadCase.SIMPLY_SUPPORTED_UNIFORM_DISTRIBUTED_LOAD, steel, 4.0, iBeam, 5e3,
    ) as MechanicsResult.Ok).value
    assertEquals((5.0 * 5e3 * 256.0) / (384.0 * ei), ssUdl.maxDeflectionM, 1e-12)
    assertEquals(5e3 * 16.0 / 8.0, ssUdl.maxBendingMomentNm, 1e-9)
  }
}
