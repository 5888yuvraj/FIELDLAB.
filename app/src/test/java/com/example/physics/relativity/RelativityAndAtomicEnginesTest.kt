package com.example.physics.relativity

import com.example.physics.atomic.AtomicFailure
import com.example.physics.atomic.AtomicModelTier
import com.example.physics.atomic.AtomicPhysicsEngine
import com.example.physics.atomic.AtomicQuantumNumbers
import com.example.physics.atomic.AtomicResult
import com.example.physics.atomic.ZeemanRegime
import com.example.physics.foundations.EmFieldTensor
import com.example.physics.foundations.FourMomentum
import com.example.physics.foundations.FourVector
import com.example.physics.foundations.IntervalClassification
import com.example.physics.foundations.LorentzBoost
import com.example.physics.foundations.PhysicalConstants
import com.example.physics.math.Quadrature
import com.example.physics.math.QuadratureResult
import com.example.physics.math.Vec3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sqrt

class RelativityAndAtomicEnginesTest {

  private fun <T> unwrapRel(r: RelativityResult<T>): T = when (r) {
    is RelativityResult.Ok -> r.value
    is RelativityResult.Err -> error("Unexpected RelativityResult.Err: ${r.failure}")
  }

  private fun <T> unwrapAtom(r: AtomicResult<T>): T = when (r) {
    is AtomicResult.Ok -> r.value
    is AtomicResult.Err -> error("Unexpected AtomicResult.Err: ${r.failure}")
  }

  @Test
  fun relativity_lorentzInvarianceTimeDilationAndVelocityAddition() {
    val c = PhysicalConstants.SPEED_OF_LIGHT_C
    val evA = FourVector.fromPosition(0.0, Vec3(0.0, 0.0, 0.0))
    val evB = FourVector.fromPosition(2.0e-6, Vec3(200.0, -50.0, 30.0))
    val boost = LorentzBoost.fromBeta(Vec3(0.6, -0.2, 0.1))

    val iv1 = unwrapRel(RelativityEngine.analyzeInterval(evA, evB))
    val evAP = unwrapRel(RelativityEngine.transformEvent(evA, boost))
    val evBP = unwrapRel(RelativityEngine.transformEvent(evB, boost))
    val iv2 = unwrapRel(RelativityEngine.analyzeInterval(evAP, evBP))

    assertEquals(IntervalClassification.TIMELIKE, iv1.classification)
    assertEquals(iv1.intervalSquaredM2, iv2.intervalSquaredM2, 1e-8 * iv1.intervalSquaredM2)
    assertEquals(iv1.properTimeS!!, iv2.properTimeS!!, 1e-11)

    // Cancellation-safe gamma - 1 at ultra-low beta: ~ beta^2 / 2
    val lowBeta = 1e-8
    val tdLow = unwrapRel(RelativityEngine.timeDilationAndLengthContraction(10.0, 5.0, lowBeta))
    assertEquals(0.5 * lowBeta * lowBeta, tdLow.gammaMinusOne, 1e-22)

    // Standard 0.6c check: gamma = 1.25
    val td = unwrapRel(RelativityEngine.timeDilationAndLengthContraction(4.0, 10.0, 0.6))
    assertEquals(1.25, td.gamma, 1e-12)
    assertEquals(5.0, td.dilatedTimeS, 1e-12)
    assertEquals(8.0, td.contractedLengthM, 1e-12)

    // Rapidity additivity & velocity addition bound |v| < c
    val phi1 = unwrapRel(RelativityEngine.rapidityFromBeta(0.6))
    val phi2 = unwrapRel(RelativityEngine.rapidityFromBeta(0.8))
    val betaSum = unwrapRel(RelativityEngine.betaFromRapidity(phi1 + phi2))
    val vAdded = unwrapRel(RelativityEngine.velocityAddition(Vec3(0.6 * c, 0.0, 0.0), Vec3(-0.8 * c, 0.0, 0.0)))
    assertEquals(betaSum * c, vAdded.x, 1e-6)
    assertTrue(vAdded.magnitude() < c)

    // Superluminal rejection
    val bad = RelativityEngine.timeDilationAndLengthContraction(1.0, 1.0, 1.0)
    assertTrue(bad is RelativityResult.Err && bad.failure is RelativityFailure.Superluminal)

    // Relativity of simultaneity offset: -gamma * beta * dx / c
    val dtSim = unwrapRel(RelativityEngine.relativityOfSimultaneityDeltaT(c, 0.6))
    assertEquals(-0.75, dtSim, 1e-12)
  }

  @Test
  fun relativity_collisionsThresholdsDecaysDopplerEmAndCompton() {
    val c = PhysicalConstants.SPEED_OF_LIGHT_C
    val mP = PhysicalConstants.PROTON_MASS_KG
    val c2 = c * c

    // Fixed-target p + p -> p + p + p + pbar threshold: K_th = 6 m_p c^2
    val th = unwrapRel(RelativityEngine.fixedTargetThresholdEnergy(mP, mP, 4.0 * mP))
    assertEquals(6.0 * mP * c2, th.thresholdKineticEnergyJ, 1e-12 * mP * c2)
    assertEquals(7.0 * mP * c2, th.thresholdTotalEnergyJ, 1e-12 * mP * c2)

    // Verify two-body collision invariant mass at threshold equals 4 m_p
    val pProj = FourMomentum.fromMassAndMomentum(mP, Vec3(th.thresholdMomentumKgMps, 0.0, 0.0))
    val pTarg = FourMomentum.fromMassAndVelocity(mP, Vec3.ZERO)
    val col = unwrapRel(RelativityEngine.twoBodyCollision(pProj, pTarg))
    assertEquals(4.0 * mP, col.invariantMassKg, 1e-11 * mP)

    // Two-body decay pi0 -> gamma + gamma in rest frame
    val mPi0 = 2.406e-28
    val decay = unwrapRel(RelativityEngine.twoBodyDecay(mPi0, 0.0, 0.0, Vec3(0.0, 1.0, 0.0)))
    assertEquals(0.5 * mPi0 * c2, decay.daughter1EnergyJ, 1e-12 * mPi0 * c2)
    assertEquals(decay.daughter1EnergyJ, decay.daughter2EnergyJ, 1e-12 * mPi0 * c2)
    val pSum = decay.daughter1FourMomentum + decay.daughter2FourMomentum
    assertEquals(mPi0, FourMomentum.invariantMassKg(pSum), 1e-12 * mPi0)

    // Kinematically forbidden decay rejected
    assertTrue(RelativityEngine.twoBodyDecay(1.0, 0.6, 0.5) is RelativityResult.Err)

    // Relativistic Doppler: approaching (0), transverse (pi/2), receding (pi)
    val f0 = 5.0e14
    val dApp = unwrapRel(RelativityEngine.dopplerAndAberration(f0, 0.6, 0.0))
    val dTr = unwrapRel(RelativityEngine.dopplerAndAberration(f0, 0.6, PI / 2.0))
    val dRec = unwrapRel(RelativityEngine.dopplerAndAberration(f0, 0.6, PI))
    assertEquals(2.0, dApp.frequencyRatio, 1e-12) // sqrt((1+0.6)/(1-0.6)) = 2
    assertEquals(0.8, dTr.frequencyRatio, 1e-12)  // 1/gamma = 0.8
    assertEquals(0.5, dRec.frequencyRatio, 1e-12)

    // EM tensor invariants preserved under boost
    val e0 = Vec3(1.2e5, -4.0e4, 2.5e4)
    val b0 = Vec3(0.002, 0.005, -0.001)
    val baseTensor = EmFieldTensor.fromFields(e0, b0)
    val emBoost = unwrapRel(RelativityEngine.boostEmFields(e0, b0, Vec3(0.5 * c, -0.3 * c, 0.1 * c)))
    assertEquals(baseTensor.invariantB2MinusE2OverC2(), emBoost.invariantB2MinusE2OverC2, 1e-15)
    assertEquals(baseTensor.invariantEDotB(), emBoost.invariantEDotB, 1e-6)

    // Hyperbolic constant proper acceleration: x = (c^2/a)(cosh(phi)-1), v < c
    val hyp = unwrapRel(RelativityEngine.constantProperAcceleration(9.80665, 3.15576e7))
    assertTrue(hyp.velocityMps > 0.7 * c && hyp.velocityMps < c)
    assertEquals(sqrt(1.0 + (hyp.coordinateTimeS * 9.80665 / c).pow(2)), hyp.gamma, 1e-10)

    // Compton shift: theta = pi -> 2 lambda_C
    val dLambda = unwrapRel(RelativityEngine.comptonWavelengthShiftM(PI))
    assertEquals(2.0 * PhysicalConstants.ELECTRON_COMPTON_WAVELENGTH_M, dLambda, 1e-22)
  }

  @Test
  fun relativity_schwarzschildMetricRedshiftLensingAndHorizonGuards() {
    val solarMassKg = 1.988_47e30
    val solarRadiusM = 6.957e8

    val diag = unwrapRel(RelativityEngine.schwarzschildDiagnostics(solarMassKg))
    assertEquals(RelativityModelTier.SCHWARZSCHILD_EXACT, diag.modelTier)
    assertEquals(2953.34, diag.schwarzschildRadiusM, 1.0)
    assertEquals(1.5 * diag.schwarzschildRadiusM, diag.photonSphereRadiusM, 1e-9)
    assertEquals(3.0 * diag.schwarzschildRadiusM, diag.iscoRadiusM, 1e-9)
    assertTrue(diag.hawkingTemperatureK > 1e-9 && diag.hawkingTemperatureK < 1e-6)

    // Weak-field Sun limb deflection ~ 1.75 arcsec
    val lens = unwrapRel(RelativityEngine.gravitationalLensing(solarMassKg, solarRadiusM))
    assertEquals(RelativityModelTier.WEAK_FIELD_GR, lens.modelTier)
    assertTrue(lens.weakFieldValid)
    val arcsec = lens.deflectionAngleRad * (180.0 / PI) * 3600.0
    assertEquals(1.75, arcsec, 0.01)

    // Weak-field gravitational redshift matches exact Schwarzschild on solar surface
    val red = unwrapRel(RelativityEngine.gravitationalTimeDilationAndRedshift(solarMassKg, solarRadiusM))
    assertTrue(red.weakFieldValid)
    assertEquals(red.weakFieldApproxZ, red.redshiftZ, 1e-10)
    assertTrue(red.observedOverEmittedFreq < 1.0)

    // Exterior metric interval is timelike for static clock (dr = dtheta = dphi = 0)
    val ds2 = unwrapRel(RelativityEngine.schwarzschildMetricIntervalSquared(solarMassKg, solarRadiusM, 1.0, 0.0))
    assertTrue(ds2 > 0.0)

    // Event horizon & photon sphere guards
    val atHorizon = RelativityEngine.schwarzschildMetricIntervalSquared(solarMassKg, diag.schwarzschildRadiusM, 1.0, 0.0)
    assertTrue(atHorizon is RelativityResult.Err && atHorizon.failure is RelativityFailure.HorizonOrSingularity)
    val redHorizon = RelativityEngine.gravitationalTimeDilationAndRedshift(solarMassKg, 0.9 * diag.schwarzschildRadiusM)
    assertTrue(redHorizon is RelativityResult.Err && redHorizon.failure is RelativityFailure.HorizonOrSingularity)
    val lensInside = RelativityEngine.gravitationalLensing(solarMassKg, 1.4 * diag.schwarzschildRadiusM)
    assertTrue(lensInside is RelativityResult.Err && lensInside.failure is RelativityFailure.HorizonOrSingularity)
  }

  @Test
  fun atomic_rutherfordLevelsSpectraAndReducedMassScaling() {
    // Rutherford backscattering scaling: 1/sin^4(theta/2)
    val eAlphaJ = 5.0e6 * PhysicalConstants.ELECTRON_VOLT_IN_JOULES
    val s90 = unwrapAtom(AtomicPhysicsEngine.rutherfordDifferentialCrossSection(2, 79, eAlphaJ, PI / 2.0))
    val s180 = unwrapAtom(AtomicPhysicsEngine.rutherfordDifferentialCrossSection(2, 79, eAlphaJ, PI))
    assertEquals(4.0, s90.differentialCrossSectionM2PerSr / s180.differentialCrossSectionM2PerSr, 1e-11)

    // Hydrogen ground state (inf mass) ~ -13.605693 eV
    val h1 = unwrapAtom(AtomicPhysicsEngine.hydrogenicEnergyLevel(1, atomicNumberZ = 1))
    assertEquals(-13.605693, h1.energyEv, 1e-5)
    assertEquals(2, h1.totalDegeneracyWithSpin)

    // He+ Z^2 scaling
    val hePlus1 = unwrapAtom(AtomicPhysicsEngine.hydrogenicEnergyLevel(1, atomicNumberZ = 2))
    assertEquals(4.0 * h1.energyEv, hePlus1.energyEv, 1e-10)

    // Deuterium reduced-mass shift vs protium (more tightly bound)
    val mD = 3.343_583_772_4e-27
    val hProtium = unwrapAtom(AtomicPhysicsEngine.hydrogenicEnergyLevel(1, 1, PhysicalConstants.PROTON_MASS_KG))
    val hDeuterium = unwrapAtom(AtomicPhysicsEngine.hydrogenicEnergyLevel(1, 1, mD))
    assertTrue(hDeuterium.bindingEnergyEv > hProtium.bindingEnergyEv)

    // Positronium (m_N = m_e -> mu = m_e/2 -> half binding energy)
    val ps = unwrapAtom(AtomicPhysicsEngine.hydrogenicEnergyLevel(1, 1, PhysicalConstants.ELECTRON_MASS_KG))
    assertEquals(0.5 * h1.bindingEnergyEv, ps.bindingEnergyEv, 1e-10)

    // Lyman-alpha (vacuum ~121.567 nm) and Balmer-alpha (vacuum ~656.47 nm; 656.28 nm in standard air)
    val lya = unwrapAtom(AtomicPhysicsEngine.atomicTransition(2, 1, 1, PhysicalConstants.PROTON_MASS_KG))
    val ha = unwrapAtom(AtomicPhysicsEngine.atomicTransition(3, 2, 1, PhysicalConstants.PROTON_MASS_KG))
    assertEquals("Lyman", lya.spectralSeries)
    assertEquals(121.567, lya.wavelengthNm, 0.02)
    assertEquals("Balmer", ha.spectralSeries)
    assertEquals(656.47, ha.wavelengthNm, 0.02)
    assertTrue(lya.photonEnergyUncertaintyEv > 0.0)
  }

  @Test
  fun atomic_selectionRulesOrbitalNormalizationAndAufbau() {
    val s1 = AtomicQuantumNumbers(1, 0, 0, 0.5, 0.5)
    val p2 = AtomicQuantumNumbers(2, 1, 0, 0.5, 1.5)
    val s2 = AtomicQuantumNumbers(2, 0, 0, 0.5, 0.5)
    val p2Flip = AtomicQuantumNumbers(2, 1, 0, -0.5, 0.5)

    assertTrue(unwrapAtom(AtomicPhysicsEngine.checkElectricDipoleSelectionRule(s1, p2)).allowedE1)
    assertFalse(unwrapAtom(AtomicPhysicsEngine.checkElectricDipoleSelectionRule(s1, s2)).allowedE1)
    assertFalse(unwrapAtom(AtomicPhysicsEngine.checkElectricDipoleSelectionRule(s1, p2Flip)).allowedE1)

    // Verify radial probability normalization ∫_0^∞ r² |R_{nl}(r)|² dr = 1 for 1s, 2p, 3d via EF-2 Quadrature
    val a0 = PhysicalConstants.BOHR_RADIUS_A0
    val cases = listOf(Triple(1, 0, 30.0 * a0), Triple(2, 1, 45.0 * a0), Triple(3, 2, 70.0 * a0))
    for ((n, l, rMax) in cases) {
      val res = Quadrature.adaptiveSimpson(
        f = { r -> unwrapAtom(AtomicPhysicsEngine.hydrogenicRadialProbabilityDensity(n, l, r)) },
        a = 0.0,
        b = rMax,
        absTol = 1e-8,
        relTol = 1e-8,
      )
      assertTrue("Quadrature failed for n=$n, l=$l", res is QuadratureResult.Succeeded)
      assertEquals("Radial normalization failed for n=$n, l=$l", 1.0, (res as QuadratureResult.Succeeded).value, 1e-6)
    }

    // Full wavefunction probability density matches |R|^2 * |Y|^2
    val psi = unwrapAtom(AtomicPhysicsEngine.hydrogenicWavefunction(p2, 2.0 * a0, PI / 3.0, 0.7))
    assertEquals(AtomicModelTier.SCHRODINGER_HYDROGENIC, psi.modelTier)
    assertEquals(
      psi.psiMNeg3Halves.re * psi.psiMNeg3Halves.re + psi.psiMNeg3Halves.im * psi.psiMNeg3Halves.im,
      psi.probabilityDensityPerM3,
      1e-24 * psi.probabilityDensityPerM3,
    )

    // Idealized Aufbau configuration check (Ar: Z=18)
    val ar = unwrapAtom(AtomicPhysicsEngine.electronConfigurationAufbau(18))
    assertEquals("1s2 2s2 2p6 3s2 3p6", ar.notation)
    assertEquals(18, ar.subshells.sumOf { it.electrons })
  }

  @Test
  fun atomic_fineStructureHyperfineZeemanStarkBoltzmannAndGuards() {
    // Hydrogen n=2 fine structure: 2p_{3/2} - 2p_{1/2} ~ 4.528e-5 eV (~10.95 GHz)
    val p12 = unwrapAtom(AtomicPhysicsEngine.fineStructureCorrection(2, 1, 0.5, 1))
    val p32 = unwrapAtom(AtomicPhysicsEngine.fineStructureCorrection(2, 1, 1.5, 1))
    assertTrue(p12.perturbationValid && p32.perturbationValid)
    val splitEv = p32.totalShiftEv - p12.totalShiftEv
    val splitGHz = (p32.totalShiftHz - p12.totalShiftHz) / 1e9
    assertEquals(4.528e-5, splitEv, 2e-7)
    assertEquals(10.95, splitGHz, 0.05)

    // Heavy hydrogenic ion Z=80 flags perturbative breakdown (Z*alpha ~ 0.58 > 0.5)
    val heavy = unwrapAtom(AtomicPhysicsEngine.fineStructureCorrection(2, 1, 0.5, 80))
    assertFalse(heavy.perturbationValid)

    // Hydrogen 21 cm hyperfine line
    val h21 = AtomicPhysicsEngine.hydrogenGroundStateHyperfine()
    assertEquals(1_420_405_751.768, h21.frequencyHz, 1e-3)
    assertEquals(0.21106114, h21.wavelengthM!!, 1e-6)

    // General hyperfine consistency with F=1 minus F=0 = A
    val aH = PhysicalConstants.PLANCK_CONSTANT_H * h21.frequencyHz
    val f1 = unwrapAtom(AtomicPhysicsEngine.hyperfineSplitting(aH, 0.5, 0.5, 1.0))
    val f0 = unwrapAtom(AtomicPhysicsEngine.hyperfineSplitting(aH, 0.5, 0.5, 0.0))
    assertEquals(h21.frequencyHz, f1.frequencyHz - f0.frequencyHz, 1e-3)

    // Zeeman Landé g_J for 2P_{3/2} (l=1, s=1/2, j=3/2) ~ 4/3, weak-field vs Paschen-Back
    val zWeak = unwrapAtom(AtomicPhysicsEngine.zeemanEffect(l = 1, s = 0.5, j = 1.5, mJ = 1.5, bFieldT = 0.01, fineStructureScaleJ = aH * 100.0))
    assertEquals(4.0 / 3.0, zWeak.landeGJ, 2e-3)
    assertEquals(ZeemanRegime.WEAK_FIELD_ANOMALOUS, zWeak.regime)
    val zStrong = unwrapAtom(AtomicPhysicsEngine.zeemanEffect(l = 1, s = 0.5, j = 1.5, mJ = 1.5, bFieldT = 10.0, mL = 1, mS = 0.5, fineStructureScaleJ = aH))
    assertEquals(ZeemanRegime.STRONG_FIELD_PASCHEN_BACK, zStrong.regime)
    assertTrue(zStrong.energyShiftJ > 0.0)

    // Stark effect: ground-state quadratic polarizability alpha_0 = (9/2)(4 pi eps_0) a_0^3
    val eField = 1.0e7
    val st1 = unwrapAtom(AtomicPhysicsEngine.starkEffect(1, eField, 1))
    assertEquals(AtomicModelTier.STARK_QUADRATIC, st1.modelTier)
    assertNotNull(st1.polarizabilitySI)
    assertTrue(st1.energyShiftJ < 0.0)

    // Excited-state n=2 linear Stark symmetric splitting (n1=1,n2=0 vs n1=0,n2=1)
    val st2Pos = unwrapAtom(AtomicPhysicsEngine.starkEffect(2, eField, 1, n1 = 1, n2 = 0, mAbs = 0))
    val st2Neg = unwrapAtom(AtomicPhysicsEngine.starkEffect(2, eField, 1, n1 = 0, n2 = 1, mAbs = 0))
    assertEquals(AtomicModelTier.STARK_LINEAR, st2Pos.modelTier)
    assertEquals(-st2Neg.energyShiftJ, st2Pos.energyShiftJ, 1e-28)

    // Boltzmann two-level populations: gap=0 -> equal degeneracy ratio, huge gap -> ~0 upper
    val bEq = unwrapAtom(AtomicPhysicsEngine.boltzmannTwoLevelPopulation(0.0, 300.0, gUpper = 3.0, gLower = 1.0))
    assertEquals(3.0, bEq.upperOverLowerRatio, 1e-12)
    assertEquals(0.75, bEq.upperFraction, 1e-12)
    val bCold = unwrapAtom(AtomicPhysicsEngine.boltzmannTwoLevelPopulation(10.0 * PhysicalConstants.ELECTRON_VOLT_IN_JOULES, 300.0))
    assertEquals(0.0, bCold.upperFraction, 1e-12)

    // Invalid quantum number rejection
    val badQ = AtomicPhysicsEngine.hydrogenicRadialWavefunction(n = 2, l = 2, rM = 1e-10)
    assertTrue(badQ is AtomicResult.Err && badQ.failure is AtomicFailure.InvalidQuantumNumbers)
  }
}
