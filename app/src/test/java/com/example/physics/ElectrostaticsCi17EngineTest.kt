package com.example.physics

import com.example.physics.electromagnetism.ElectrostaticsChargeFacade
import com.example.physics.electromagnetism.ElectrostaticsChargeFacade.MaterialClass
import com.example.physics.electromagnetism.ElectrostaticsChargeFacade.TriboelectricPair
import com.example.physics.electromagnetism.ElectrostaticsFieldFacade
import com.example.physics.electromagnetism.ElectrostaticsFieldFacade.DistributionKind
import com.example.physics.electromagnetism.ElectrostaticsFieldFacade.FieldLinePreset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.sqrt

class ElectrostaticsCi17EngineTest {

  @Test
  fun chargeConservationAndQuantization_obeyExact2019SiLaws() {
    val cons = ElectrostaticsChargeFacade.evaluateConservation(q1BeforeNc = 12.0, q2BeforeNc = -5.0, transferNc = 4.5)
    assertTrue(cons.conserved)
    assertEquals(7.0e-9, cons.totalBeforeC, 1e-18)
    assertEquals(7.0e-9, cons.totalAfterC, 1e-18)
    assertEquals(0.0, cons.residualC, 1e-18)

    val qInt = ElectrostaticsChargeFacade.evaluateQuantization(3.0)
    assertTrue(qInt.result.isQuantized)
    assertEquals(3L, qInt.result.nearestIntegerCount)

    val qFrac = ElectrostaticsChargeFacade.evaluateQuantization(2.4)
    assertFalse(qFrac.result.isQuantized)
  }

  @Test
  fun polarityConductionInductionAndEquilibrium_behavePhysically() {
    val unlike = ElectrostaticsChargeFacade.evaluatePolarityInteraction(10.0, -5.0, 0.5)
    assertTrue(unlike.isAttractive)
    assertTrue(unlike.signedForceOn2N < 0.0)

    val like = ElectrostaticsChargeFacade.evaluatePolarityInteraction(10.0, 5.0, 0.5)
    assertFalse(like.isAttractive)
    assertTrue(like.signedForceOn2N > 0.0)

    val matCu = ElectrostaticsChargeFacade.evaluateMaterial(MaterialClass.COPPER)
    val matPtfe = ElectrostaticsChargeFacade.evaluateMaterial(MaterialClass.TEFLON)
    assertTrue(matCu.conductivitySPerM > 1e20 * matPtfe.conductivitySPerM)

    val fric = ElectrostaticsChargeFacade.evaluateFriction(TriboelectricPair.GLASS_SILK, strokes = 4)
    assertEquals(0.0, fric.netChargeC, 1e-18)
    assertTrue(fric.chargeAC > 0.0 && fric.chargeBC < 0.0)

    val cond = ElectrostaticsChargeFacade.evaluateConduction(q1BeforeNc = 18.0, q2BeforeNc = 0.0, r1Cm = 4.0, r2Cm = 8.0)
    assertEquals(6.0e-9, cond.q1AfterC, 1e-15)
    assertEquals(12.0e-9, cond.q2AfterC, 1e-15)
    assertTrue(cond.sigma1AfterCPerM2 > cond.sigma2AfterCPerM2)

    val indStep4 = ElectrostaticsChargeFacade.evaluateInduction(step = 4, rodChargeNc = -20.0)
    assertFalse(indStep4.rodPresent)
    assertFalse(indStep4.grounded)
    assertTrue(indStep4.netSphereChargeC > 0.0)

    val eq = ElectrostaticsChargeFacade.evaluateEquilibrium(totalChargeNc = 10.0, radiusCm = 10.0)
    assertEquals(0.0, eq.interiorFieldVPerM, 1e-12)
    assertEquals(0.0, eq.profileFieldVPerM.first(), 1e-12)
    assertTrue(eq.electrostaticPressurePa > 0.0)
  }

  @Test
  fun coulombSuperpositionAndContinuousForce_satisfyInverseSquareAndQuadrature() {
    val c = ElectrostaticsChargeFacade.evaluateCoulombLaw(10.0, 5.0, distanceM = 1.0, relativePermittivity = 1.0)
    assertEquals(4.0, c.forceAtHalfR / c.forceMagnitudeN, 1e-6)
    assertEquals(0.25, c.forceAtDoubleR / c.forceMagnitudeN, 1e-6)

    val cMedium = ElectrostaticsChargeFacade.evaluateCoulombLaw(10.0, 5.0, distanceM = 1.0, relativePermittivity = 4.0)
    assertEquals(0.25, cMedium.forceMagnitudeN / c.forceMagnitudeN, 1e-6)

    // Symmetric dipole-like sources on x-axis with target at (0, -0.35) should have Fx = 0
    val sup = ElectrostaticsChargeFacade.evaluateSuperposition(
      q1Nc = 10.0,
      q2Nc = 10.0,
      q3Nc = 0.0,
      targetChargeNc = 2.0,
      targetXM = 0.0,
      targetYM = -0.35,
    )
    assertEquals(0.0, sup.netForceN.x, 1e-10)
    assertTrue(sup.netMagnitudeN >= 0.0)

    val cont = ElectrostaticsChargeFacade.evaluateContinuousForce(lengthM = 4.0, totalLineChargeNc = 20.0, testChargeNc = 2.0, probeXM = 0.0, probeYM = 0.25)
    assertTrue(cont.forceMagnitudeN > 0.0)
    assertTrue(cont.relativeDiffPercent < 5.0) // near long wire midplane approaches infinite-line limit
  }

  @Test
  fun fieldDefinitionStrengthAndDipoleLaws_verifyExactLimits() {
    val def1 = ElectrostaticsFieldFacade.evaluateFieldDefinition(sourceChargeNc = 12.0, testChargeNc = 1.0, distanceM = 0.8)
    val def2 = ElectrostaticsFieldFacade.evaluateFieldDefinition(sourceChargeNc = 12.0, testChargeNc = 6.0, distanceM = 0.8)
    assertEquals(def1.fieldMagnitudeVPerM, def2.fieldMagnitudeVPerM, 1e-9)
    assertEquals(0.0, def1.consistencyErrorPercent, 1e-8)

    val strength = ElectrostaticsFieldFacade.evaluateFieldStrength(sourceChargeNc = 10.0, distanceM = 1.0)
    assertEquals(4.0, strength.fieldAtHalfR / strength.fieldMagnitudeVPerM, 1e-6)

    val geom = ElectrostaticsFieldFacade.evaluateDipoleGeometry(chargeNc = 5.0, separationCm = 10.0, orientationDeg = 0.0)
    assertEquals(5e-10, geom.momentMagnitudeCm, 1e-18)

    val farAx = ElectrostaticsFieldFacade.evaluateDipoleField(chargeNc = 5.0, separationCm = 5.0, distanceOverD = 8.0, isAxial = true)
    val farEq = ElectrostaticsFieldFacade.evaluateDipoleField(chargeNc = 5.0, separationCm = 5.0, distanceOverD = 8.0, isAxial = false)
    assertTrue(farAx.relativeErrorPercent < 2.0)
    assertTrue(farEq.relativeErrorPercent < 2.0)
    assertEquals(2.0, farAx.farFieldApproxVPerM / farEq.farFieldApproxVPerM, 1e-6)

    val t0 = ElectrostaticsFieldFacade.evaluateDipoleUniformField(momentNcm = 4.0, fieldVPerM = 500.0, angleDeg = 0.0)
    val t90 = ElectrostaticsFieldFacade.evaluateDipoleUniformField(momentNcm = 4.0, fieldVPerM = 500.0, angleDeg = 90.0)
    val t180 = ElectrostaticsFieldFacade.evaluateDipoleUniformField(momentNcm = 4.0, fieldVPerM = 500.0, angleDeg = 180.0)
    assertEquals(0.0, t0.torqueMagnitudeNm, 1e-15)
    assertTrue(t0.potentialEnergyJ < t90.potentialEnergyJ && t90.potentialEnergyJ < t180.potentialEnergyJ)
    assertEquals(2.0e-6, t90.torqueMagnitudeNm, 1e-12)
  }

  @Test
  fun ringDiscLineSheetComparisonFieldLinesFluxAndGauss_verifyCoreIdentities() {
    val line = ElectrostaticsFieldFacade.evaluateLineChargeField(lengthM = 6.0, linearDensityNcPerM = 10.0, radialDistanceM = 0.2)
    assertTrue(line.relativeDiffPercent < 2.0)

    val ringCenter = ElectrostaticsFieldFacade.evaluateRingField(totalChargeNc = 10.0, radiusM = 0.8, zM = 0.0)
    assertEquals(0.0, ringCenter.ezVPerM, 1e-12)
    val ringPeak = ElectrostaticsFieldFacade.evaluateRingField(totalChargeNc = 10.0, radiusM = 0.8, zM = 0.8 / sqrt(2.0))
    assertEquals(ringPeak.peakFieldVPerM, ringPeak.ezVPerM, 1e-6)

    val discNear = ElectrostaticsFieldFacade.evaluateDiscField(sigmaNcPerM2 = 20.0, radiusM = 2.0, zM = 0.02)
    assertTrue(discNear.ratioToSheet > 0.98)

    val sheetPos = ElectrostaticsFieldFacade.evaluatePlaneSheetField(sigmaNcPerM2 = 20.0, zM = 0.5)
    val sheetNeg = ElectrostaticsFieldFacade.evaluatePlaneSheetField(sigmaNcPerM2 = 20.0, zM = -0.5)
    val sheetFar = ElectrostaticsFieldFacade.evaluatePlaneSheetField(sigmaNcPerM2 = 20.0, zM = 2.0)
    assertEquals(sheetPos.ezVPerM, sheetFar.ezVPerM, 1e-9)
    assertEquals(-sheetPos.ezVPerM, sheetNeg.ezVPerM, 1e-9)

    val cmp = ElectrostaticsFieldFacade.evaluateContinuousComparison(DistributionKind.RING, 10.0, 0.6, 0.5)
    assertTrue(cmp.ringE > 0.0 && cmp.discE > 0.0 && cmp.sheetE > 0.0)

    val fl = ElectrostaticsFieldFacade.evaluateFieldLines(FieldLinePreset.DIPOLE, 10.0, 0.0, 0.35)
    assertTrue(fl.streamlines.size >= 8)
    assertTrue(fl.probeFieldVPerM.magnitude() > 0.0)

    val flux0 = ElectrostaticsFieldFacade.evaluateElectricFlux(fieldVPerM = 400.0, areaM2 = 2.0, angleDeg = 0.0)
    val flux90 = ElectrostaticsFieldFacade.evaluateElectricFlux(fieldVPerM = 400.0, areaM2 = 2.0, angleDeg = 90.0)
    val flux180 = ElectrostaticsFieldFacade.evaluateElectricFlux(fieldVPerM = 400.0, areaM2 = 2.0, angleDeg = 180.0)
    assertEquals(800.0, flux0.analyticFluxNm2PerC, 1e-9)
    assertEquals(0.0, flux0.residualNm2PerC, 1e-9)
    assertEquals(0.0, flux90.analyticFluxNm2PerC, 1e-9)
    assertEquals(-800.0, flux180.analyticFluxNm2PerC, 1e-9)

    val gauss = ElectrostaticsFieldFacade.evaluateGaussLaw(enclosedChargeNc = 12.0, outsideChargeNc = -25.0, sphereRadiusM = 0.8)
    assertTrue(
      "Expected numerical spherical integral to match Q_enc/eps0 closely, got err=${gauss.relativeErrorPercent}%",
      abs(gauss.relativeErrorPercent) < 2.5,
    )
    assertEquals(0.0, gauss.solidSphereE.first(), 1e-12)
  }
}
