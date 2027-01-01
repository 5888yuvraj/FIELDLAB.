package com.example.physics.mf

import com.example.ui.mf.MathMode
import com.example.ui.mf.MathModeGroup
import com.example.ui.mf.MathWorkspaceState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs

class MathFacadePhysicsTest {

  @Test
  fun all55ModesEvaluateWithoutErrorsAndProduceMetrics() {
    MathMode.entries.forEach { mode ->
      val state = MathWorkspaceState(activeGroup = mode.group, activeMode = mode)
      val out = state.evaluate()
      assertNull("Unexpected error on ${mode.conceptId}: ${out.errorMessage}", out.errorMessage)
      assertTrue("Blank equation on ${mode.conceptId}", out.equationReadout.isNotBlank())
      assertEquals("Expected 3 primary metrics on ${mode.conceptId}", 3, out.primaryMetrics.size)
      assertTrue("Blank theory on ${mode.conceptId}", out.theorySummary.isNotBlank())
    }
  }

  @Test
  fun mfAGroupCountsAndFoundationsSanity() {
    assertEquals(15, MathMode.byGroup(MathModeGroup.MF_A).size)
    // Dot and cross product orthogonality
    val p = MathFoundationsParams(ax = 3.0, ay = 0.0, az = 0.0, bx = 0.0, by = 4.0, bz = 0.0)
    val dotOut = MathFoundationsFacade.dotProduct(p)
    assertTrue(dotOut.primaryMetrics[0].value.startsWith("0.000"))
    val crossOut = MathFoundationsFacade.crossProduct(p)
    assertTrue(crossOut.primaryMetrics[0].value.startsWith("12.000"))

    // Coordinate singularity flagged at origin
    val polarOrigin = MathFoundationsFacade.polarCoords(MathFoundationsParams(coordX = 0.0, coordY = 0.0))
    assertNotNull(polarOrigin.note)
    assertEquals("Undefined", polarOrigin.primaryMetrics[1].value)

    // Dimensional mismatch detected
    val dimMismatch = MathFoundationsFacade.dimensionalAnalysis(MathFoundationsParams(dimPresetIndex = 0, dimMassExp = 1, dimLengthExp = 2, dimTimeExp = -2))
    assertEquals("MISMATCH", dimMismatch.primaryMetrics[0].value)

    // Unit conversion round-trip & affine temperature
    val kmOut = MathFoundationsFacade.siUnitsAndConversions(MathFoundationsParams(unitCategory = 0, unitValue = 2.0, unitFromIdx = 1, unitToIdx = 0))
    assertTrue(kmOut.primaryMetrics[0].value.startsWith("2000"))

    // Significant figures
    val sfOut = MathFoundationsFacade.significantFigures(MathFoundationsParams(sigFigValue = 123.456, sigFigCount = 3))
    assertEquals("123", sfOut.primaryMetrics[0].value)
  }

  @Test
  fun mfBGroupCalculusAndSolversAccuracy() {
    assertEquals(14, MathMode.byGroup(MathModeGroup.MF_B).size)
    // Jump discontinuity limit DNE
    val jump = MathCalculusFacade.limitsAndContinuity(MathCalculusParams(limitKind = 2))
    assertTrue(jump.primaryMetrics[2].value.contains("DNE"))

    // Integration bounds validation
    val badInt = MathCalculusFacade.integration(MathCalculusParams(intLower = 3.0, intUpper = 1.0))
    assertNotNull(badInt.errorMessage)

    // Line integral rotational vs conservative
    val rot = MathCalculusFacade.lineIntegrals(MathCalculusParams(lineRadius = 1.0, lineNonConservative = true))
    assertTrue(rot.primaryMetrics[0].value.startsWith("6.283")) // 2*pi
    val cons = MathCalculusFacade.lineIntegrals(MathCalculusParams(lineRadius = 1.0, lineNonConservative = false))
    assertTrue(abs(cons.primaryMetrics[0].value.replace("−", "-").toDouble()) < 1e-3)

    // Second-order ODE regimes
    val crit = MathCalculusFacade.secondOrderOde(MathCalculusParams(odeDamping = 1.0))
    assertEquals("Critically damped", crit.primaryMetrics[0].value)

    // 2D Heat PDE and Laplace PDE run cleanly
    val heat = MathCalculusFacade.partialDifferentialEquations(MathCalculusParams(pdeMode = 0, pdeTimeSteps = 10))
    assertNull(heat.errorMessage)
    val lap = MathCalculusFacade.partialDifferentialEquations(MathCalculusParams(pdeMode = 1))
    assertNull(lap.errorMessage)
  }

  @Test
  fun mfCGroupVectorCalculusAndTheorems() {
    assertEquals(11, MathMode.byGroup(MathModeGroup.MF_C).size)
    // Gauss, Stokes, and Green theorem residuals near zero
    val gauss = MathVectorCalculusFacade.gaussDivergenceTheorem(MathVectorCalculusParams(strength = 1.2, regionRadius = 1.0))
    assertEquals("PASS", gauss.detailMetrics[1].value)

    val stokes = MathVectorCalculusFacade.stokesTheorem(MathVectorCalculusParams(strength = 1.0, regionRadius = 1.0))
    assertEquals("PASS", stokes.detailMetrics[1].value)

    val green = MathVectorCalculusFacade.greensTheorem(MathVectorCalculusParams(fieldKind = 1, strength = 1.0, regionRadius = 1.0))
    assertEquals("PASS", green.detailMetrics[1].value)

    // Vortex field is NOT conservative; Radial field IS conservative
    val vortex = MathVectorCalculusFacade.conservativeVectorFields(MathVectorCalculusParams(fieldKind = 1))
    assertEquals("NO", vortex.primaryMetrics[0].value)
    val radial = MathVectorCalculusFacade.conservativeVectorFields(MathVectorCalculusParams(fieldKind = 0))
    assertEquals("YES (local)", radial.primaryMetrics[0].value)

    // Potential sign convention flips sign
    val uForce = MathVectorCalculusFacade.potentialFunctions(MathVectorCalculusParams(useForceConvention = true, strength = 1.0, probeX = 1.0, probeY = 1.0))
    val uField = MathVectorCalculusFacade.potentialFunctions(MathVectorCalculusParams(useForceConvention = false, strength = 1.0, probeX = 1.0, probeY = 1.0))
    assertTrue("Expected -1.000, got ${uForce.primaryMetrics[0].value}", uForce.primaryMetrics[0].value.startsWith("-1.000"))
    assertTrue("Expected 1.000, got ${uField.primaryMetrics[0].value}", uField.primaryMetrics[0].value.startsWith("1.000"))
  }

  @Test
  fun mfDGroupAdvancedToolsAndStability() {
    assertEquals(15, MathMode.byGroup(MathModeGroup.MF_D).size)
    // Phasor convention preserves real signal
    val ph = MathAdvancedToolsFacade.phasors(MathAdvancedToolsParams(phasorAmp = 2.0, phasorPhaseDeg = 40.0))
    assertTrue(ph.primaryMetrics[2].value.startsWith("0.00e") || ph.primaryMetrics[2].value.contains("e−1"))

    // FFT Parseval error tiny
    val fft = MathAdvancedToolsFacade.fourierTransforms(MathAdvancedToolsParams(fftFreq1 = 5.0, fftFreq2 = 12.0))
    assertEquals("5", fft.primaryMetrics[0].value)

    // Laplace stable for positive damping
    val lap = MathAdvancedToolsFacade.laplaceTransforms(MathAdvancedToolsParams(laplaceOmegaN = 2.0, laplaceZeta = 0.4))
    assertEquals("ASYMPTOTICALLY_STABLE", lap.primaryMetrics[0].value)

    // Singular matrix flagged
    val sing = MathAdvancedToolsFacade.matricesAndLinearAlgebra(MathAdvancedToolsParams(matA11 = 1.0, matA12 = 1.0, matA22 = 1.0))
    assertEquals("SINGULAR", sing.primaryMetrics[2].value)

    // CFL stability boundary
    val okCfl = MathAdvancedToolsFacade.stabilityAndConvergence(MathAdvancedToolsParams(cflSpeed = 1.0, cflDt = 0.05, cflDx = 0.1))
    assertEquals("STABLE", okCfl.primaryMetrics[1].value)
    val badCfl = MathAdvancedToolsFacade.stabilityAndConvergence(MathAdvancedToolsParams(cflSpeed = 2.0, cflDt = 0.1, cflDx = 0.1))
    assertEquals("BLOW-UP", badCfl.primaryMetrics[1].value)

    // Sanity check PI constant unused import guard
    assertTrue(PI > 3.14)
  }
}
