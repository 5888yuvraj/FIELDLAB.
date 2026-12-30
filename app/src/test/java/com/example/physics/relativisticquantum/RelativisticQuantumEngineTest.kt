package com.example.physics.relativisticquantum

import com.example.physics.foundations.ComplexMatrix
import com.example.physics.foundations.FourMomentum
import com.example.physics.foundations.LorentzBoost
import com.example.physics.foundations.PhysicalConstants
import com.example.physics.math.Vec3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs

class RelativisticQuantumEngineTest {

  private val me = PhysicalConstants.ELECTRON_MASS_KG
  private val c = PhysicalConstants.SPEED_OF_LIGHT_C
  private val alpha = PhysicalConstants.FINE_STRUCTURE_ALPHA

  @Test
  fun cliffordAlgebraAndBasisTransformationHold() {
    for (rep in GammaRepresentation.entries) {
      val chk = RelativisticQuantumEngine.verifyCliffordAlgebra(rep)
      assertTrue("Clifford algebra check failed for $rep: $chk", chk.isValid)
      assertTrue(chk.maxAnticommutatorError < 1e-12)
      assertTrue(chk.maxHermiticityError < 1e-12)
      assertTrue(chk.gamma5SquareError < 1e-12)
      assertTrue(chk.gamma5MaxAnticommutatorError < 1e-12)
    }

    // Verify unitary similarity S γ_D S† = γ_W
    val s = RelativisticQuantumEngine.DIRAC_TO_WEYL_MATRIX
    assertTrue(s.isUnitary())
    val gD = RelativisticQuantumEngine.gammaMatrices(GammaRepresentation.DIRAC_STANDARD)
    val gW = RelativisticQuantumEngine.gammaMatrices(GammaRepresentation.WEYL_CHIRAL)
    for (mu in 0..3) {
      val mapped = s * gD.gamma(mu) * s.adjoint()
      assertTrue((mapped - gW.gamma(mu)).normFrobenius() < 1e-12)
    }
  }

  @Test
  fun kleinGordonDispersionAndBranchCurrentSignsHold() {
    val p = Vec3(0.6 * me * c, -0.3 * me * c, 0.2 * me * c)
    val pos = RelativisticQuantumEngine.kleinGordonPlaneWave(me, p, positiveFrequencyBranch = true).getOrThrow()
    val neg = RelativisticQuantumEngine.kleinGordonPlaneWave(me, p, positiveFrequencyBranch = false).getOrThrow()
    assertTrue(pos.pdeResidualNorm < 1e-13)
    assertTrue(neg.pdeResidualNorm < 1e-13)
    assertEquals(pos.energyJ, -neg.energyJ, 1e-28)
    assertEquals(c * c, pos.groupVelocityMps * pos.phaseVelocityMps, 1e-4 * c * c)
    assertTrue(pos.currentDensityFourVector.x0 > 0.0)
    assertTrue(neg.currentDensityFourVector.x0 < 0.0)
  }

  @Test
  fun diracFreeSpinorsNormalizationOrthogonalityAndCurrentComparison() {
    val p = Vec3(0.8 * me * c, 0.4 * me * c, -0.5 * me * c)
    val mc2 = me * c * c
    for (rep in GammaRepresentation.entries) {
      val gs = RelativisticQuantumEngine.gammaMatrices(rep)
      val uUp = RelativisticQuantumEngine.diracFreeSpinor(me, p, spinUp = true, antiparticle = false, representation = rep).getOrThrow()
      val vUp = RelativisticQuantumEngine.diracFreeSpinor(me, p, spinUp = true, antiparticle = true, representation = rep).getOrThrow()
      val uDn = RelativisticQuantumEngine.diracFreeSpinor(me, p, spinUp = false, antiparticle = false, representation = rep).getOrThrow()

      assertTrue(uUp.equationResidualNorm < 1e-13)
      assertTrue(vUp.equationResidualNorm < 1e-13)
      assertTrue(uDn.equationResidualNorm < 1e-13)
      assertEquals(2.0 * uUp.energyJ, uUp.hermitianNormSquared, 1e-12 * uUp.energyJ)
      assertEquals(2.0 * vUp.energyJ, vUp.hermitianNormSquared, 1e-12 * vUp.energyJ)
      assertEquals(2.0 * mc2, uUp.scalarBarPsiPsi, 1e-12 * mc2)
      assertEquals(-2.0 * mc2, vUp.scalarBarPsiPsi, 1e-12 * mc2)
      assertTrue(uUp.probabilityCurrentFourVector.x0 > 0.0)
      assertTrue(vUp.probabilityCurrentFourVector.x0 > 0.0)

      // Check orthogonality ū v = 0 and u_up† u_dn = 0
      val uBarMat = uUp.asColumnMatrix().adjoint() * gs.gamma0
      val uvOverlap = (uBarMat * vUp.asColumnMatrix())[0, 0]
      assertTrue(uvOverlap.abs() < 1e-12 * mc2)
    }

    val cmp = RelativisticQuantumEngine.compareScalarAndDiracCurrents(me, p).getOrThrow()
    assertTrue(cmp.kgPositiveBranchRho > 0.0)
    assertTrue(cmp.kgNegativeBranchRho < 0.0)
    assertTrue(cmp.diracPositiveBranchRho > 0.0)
    assertTrue(cmp.diracNegativeBranchRho > 0.0)
  }

  @Test
  fun spinorLorentzCovarianceAndDoubleCoverRotationHold() {
    val boost = LorentzBoost.fromBeta(Vec3(0.4, -0.25, 0.15))
    for (rep in GammaRepresentation.entries) {
      val maxErr = RelativisticQuantumEngine.verifySpinorLorentzCovariance(boost, rep).getOrThrow()
      assertTrue("Spinor boost covariance error too large for $rep: $maxErr", maxErr < 1e-11)
    }

    // Check S(Λ) u(p) satisfies the boosted Dirac equation (p'_slash - mc) S(Λ) u(p) = 0
    val p = Vec3(0.5 * me * c, 0.2 * me * c, 0.0)
    val p4 = FourMomentum.fromMassAndMomentum(me, p)
    val pPrime = boost.apply(p4)
    val u = RelativisticQuantumEngine.diracFreeSpinor(me, p, spinUp = true, antiparticle = false).getOrThrow()
    val sMat = RelativisticQuantumEngine.diracSpinorBoostMatrix(boost).getOrThrow()
    val uBoosted = RelativisticQuantumEngine.applyMatrix4(sMat, u.copyComponents())
    val opPrime = RelativisticQuantumEngine.feynmanSlash(pPrime) - ComplexMatrix.identity(4).scale(me * c)
    val res = RelativisticQuantumEngine.applyMatrix4(opPrime, uBoosted)
    val resNorm = kotlin.math.sqrt(res.sumOf { it.absSquared() }) / (pPrime.x0 * kotlin.math.sqrt(uBoosted.sumOf { it.absSquared() }))
    assertTrue("Boosted spinor residual too large: $resNorm", resNorm < 1e-12)

    // Spin-1/2 double cover: 2π rotation gives -I₄
    val rot2Pi = RelativisticQuantumEngine.diracSpinorRotationMatrix(Vec3(0.0, 0.0, 1.0), 2.0 * PI).getOrThrow()
    assertTrue((rot2Pi + ComplexMatrix.identity(4)).normFrobenius() < 1e-11)
    assertTrue(rot2Pi.isUnitary(1e-11, 1e-11))
  }

  @Test
  fun diracCoulombSpectrumAndKleinStepRegimesHold() {
    val h1s = RelativisticQuantumEngine.diracCoulombEnergyLevel(principalN = 1, totalJ = 0.5, nuclearChargeZ = 1).getOrThrow()
    // Matches Bohr energy ~13.605693 eV + leading O(α⁴) relativistic shift α²/4 * 13.6057 eV ≈ 1.81e-4 eV
    assertEquals(13.605693, h1s.nonRelativisticBindingEv, 1e-4)
    val expectedLeadingShift = (alpha * alpha / 4.0) * h1s.nonRelativisticBindingEv
    assertTrue(abs(h1s.relativisticShiftEv - expectedLeadingShift) < 1e-7)

    // Fine-structure splitting between 2p_{3/2} and 2p_{1/2} is positive in binding
    val h2j12 = RelativisticQuantumEngine.diracCoulombEnergyLevel(2, 0.5, 1).getOrThrow()
    val h2j32 = RelativisticQuantumEngine.diracCoulombEnergyLevel(2, 1.5, 1).getOrThrow()
    assertTrue(h2j12.bindingEnergyEv > h2j32.bindingEnergyEv)

    // Klein step scattering: ordinary, evanescent gap, and Klein paradox
    val mc2 = me * c * c
    val ordinary = RelativisticQuantumEngine.kleinStepScattering(me, 2.5 * mc2, 0.5 * mc2).getOrThrow()
    assertTrue(ordinary.reflectionCoefficient in 0.0..1.0 && ordinary.transmissionCoefficient in 0.0..1.0)
    assertEquals(1.0, ordinary.unitaritySumRPlusT, 1e-12)

    val gap = RelativisticQuantumEngine.kleinStepScattering(me, 1.5 * mc2, 1.5 * mc2).getOrThrow()
    assertEquals(1.0, gap.reflectionCoefficient, 1e-12)
    assertEquals(0.0, gap.transmissionCoefficient, 1e-12)

    val klein = RelativisticQuantumEngine.kleinStepScattering(me, 1.5 * mc2, 4.0 * mc2).getOrThrow()
    assertTrue("Klein regime should show R > 1, got ${klein.reflectionCoefficient}", klein.reflectionCoefficient > 1.0)
    assertTrue("Klein regime should show T < 0, got ${klein.transmissionCoefficient}", klein.transmissionCoefficient < 0.0)
    assertEquals(1.0, klein.unitaritySumRPlusT, 1e-12)
  }

  @Test
  fun invalidInputsAndValidityDomainRejections() {
    assertTrue(RelativisticQuantumEngine.diracFreeSpinor(0.0, Vec3.ZERO) is RelativisticResult.Err)
    assertTrue(RelativisticQuantumEngine.diracCoulombEnergyLevel(1, 0.5, 138) is RelativisticResult.Err)
    assertTrue(RelativisticQuantumEngine.diracCoulombEnergyLevel(1, 1.5, 1) is RelativisticResult.Err)
    assertTrue(RelativisticQuantumEngine.kleinStepScattering(me, 0.5 * me * c * c, 0.0) is RelativisticResult.Err)
    assertTrue(RelativisticQuantumEngine.alphaMatrix(0) is RelativisticResult.Err)
    assertTrue(RelativisticQuantumEngine.spinTensorSigma(4, 0) is RelativisticResult.Err)
  }
}
