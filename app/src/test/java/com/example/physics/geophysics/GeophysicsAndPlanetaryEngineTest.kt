package com.example.physics.geophysics

import com.example.physics.foundations.PhysicalConstants
import com.example.physics.math.Quadrature
import com.example.physics.math.QuadratureResult
import com.example.physics.orbits.OrbitResult
import com.example.physics.orbits.OrbitalMechanicsEngine
import com.example.physics.plasma.PlasmaParameters
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sqrt

class GeophysicsAndPlanetaryEngineTest {

  @Test
  fun uniformSphereAnalyticalLimitsAndHydrostaticConsistency() {
    val r = 6.371e6
    val rho = 5_514.0
    val uniform = listOf(SphericalShell("Uniform", r, rho))
    val summary = GeophysicsAndPlanetaryEngine.summarizeLayeredInterior(uniform).getOrThrow()

    val mExact = (4.0 / 3.0) * PI * r.pow(3) * rho
    val gSurfExact = (PhysicalConstants.GRAVITATIONAL_CONSTANT_G * mExact) / (r * r)
    val pCenterExact = (2.0 / 3.0) * PI * PhysicalConstants.GRAVITATIONAL_CONSTANT_G * rho * rho * r * r

    assertEquals(mExact, summary.totalMassKg, 1e-6 * mExact)
    assertEquals(gSurfExact, summary.surfaceGravityMps2, 1e-9)
    assertEquals(pCenterExact, summary.centralPressurePa, 1e-6 * pCenterExact)
    assertEquals(0.4, summary.momentOfInertiaFactor, 1e-12) // exact uniform sphere 2/5

    // Interior linear gravity g(R/2) = g_surf / 2; exterior inverse-square g(2R) = g_surf / 4
    val sCenter = GeophysicsAndPlanetaryEngine.sampleLayeredInterior(uniform, 0.0).getOrThrow()
    val sMid = GeophysicsAndPlanetaryEngine.sampleLayeredInterior(uniform, 0.5 * r).getOrThrow()
    val sExt = GeophysicsAndPlanetaryEngine.sampleLayeredInterior(uniform, 2.0 * r).getOrThrow()
    assertEquals(0.0, sCenter.gravityMps2, 0.0)
    assertEquals(0.5 * gSurfExact, sMid.gravityMps2, 1e-9)
    assertEquals(0.25 * gSurfExact, sExt.gravityMps2, 1e-9)
    assertEquals(0.0, sExt.hydrostaticPressurePa, 0.0)
    assertEquals(0.75 * pCenterExact, sMid.hydrostaticPressurePa, 1e-6 * pCenterExact)
  }

  @Test
  fun layeredEarthFourShellModelAndQuadraturePressureCheck() {
    val shells = PlanetaryBody.EARTH_FOUR_LAYER_SHELLS
    val summary = GeophysicsAndPlanetaryEngine.summarizeLayeredInterior(shells).getOrThrow()
    // Illustrative 4-layer model approximates Earth bulk density (~5500 kg/m³), g (~9.8 m/s²), I/MR² (~0.33), P_c (~340-390 GPa)
    assertTrue("Bulk density ${summary.meanDensityKgM3}", summary.meanDensityKgM3 in 5200.0..5800.0)
    assertTrue("Surface gravity ${summary.surfaceGravityMps2}", summary.surfaceGravityMps2 in 9.4..10.2)
    assertTrue("MoI factor ${summary.momentOfInertiaFactor}", summary.momentOfInertiaFactor in 0.31..0.36)
    assertTrue("Central pressure ${summary.centralPressurePa}", summary.centralPressurePa in 3.0e11..4.2e11)

    // Independent quadrature check split at shell boundaries (avoids density jump discontinuities)
    val rCmb = 3.480e6
    val analyticalP = GeophysicsAndPlanetaryEngine.sampleLayeredInterior(shells, rCmb).getOrThrow().hydrostaticPressurePa
    var quadP = 0.0
    var rIn = 0.0
    for (shell in shells) {
      val a = maxOf(rCmb, rIn)
      val b = shell.outerRadiusM
      if (b > a) {
        val q = Quadrature.adaptiveSimpson(
          f = { rad ->
            val s = GeophysicsAndPlanetaryEngine.sampleLayeredInterior(shells, rad).getOrThrow()
            shell.densityKgM3 * s.gravityMps2
          },
          a = a,
          b = b,
          absTol = 1e4,
          relTol = 1e-8,
        )
        assertTrue("Quadrature failed on [$a, $b]: $q", q is QuadratureResult.Succeeded)
        quadP += (q as QuadratureResult.Succeeded).value
      }
      rIn = shell.outerRadiusM
    }
    assertEquals(analyticalP, quadP, 1e-6 * analyticalP)
  }

  @Test
  fun gravityAnomaliesFreeAirBouguerAndBuriedSphere() {
    val fa = GeophysicsAndPlanetaryEngine.freeAirCorrection(1000.0, 9.80665, 6.371e6).getOrThrow()
    // Standard free-air gradient ≈ 0.3086 mGal/m → 308.6 mGal for 1000 m
    assertEquals(307.9, fa.anomalyMgal, 2.0)

    val boug = GeophysicsAndPlanetaryEngine.bouguerSlabAnomaly(2_670.0, 1000.0).getOrThrow()
    // Standard Bouguer slab for ρ=2670 kg/m³ ≈ 0.1119 mGal/m → 111.9 mGal for 1000 m
    assertEquals(111.9, boug.anomalyMgal, 0.5)

    val center = GeophysicsAndPlanetaryEngine.buriedSphereGravityAnomaly(100.0, 500.0, 500.0, 0.0).getOrThrow()
    val off = GeophysicsAndPlanetaryEngine.buriedSphereGravityAnomaly(100.0, 500.0, 500.0, 500.0).getOrThrow()
    // At x = z_c, Δg_z(z_c) = Δg_z(0) / 2^(3/2)
    assertEquals(1.0 / 2.0.pow(1.5), off.anomalyMps2 / center.anomalyMps2, 1e-12)
  }

  @Test
  fun geomagneticDipoleInverseCubeScalingPoleEquatorAndVectorPotential() {
    val rE = PlanetaryBody.EARTH.meanRadiusM
    val eq1 = GeophysicsAndPlanetaryEngine.geomagneticDipoleField(rE, PI / 2.0).getOrThrow()
    val eq2 = GeophysicsAndPlanetaryEngine.geomagneticDipoleField(2.0 * rE, PI / 2.0).getOrThrow()
    val pole = GeophysicsAndPlanetaryEngine.geomagneticDipoleField(rE, 0.0).getOrThrow()

    // Surface equatorial field ≈ 30.0 μT, polar field = 2 × equatorial field
    assertEquals(3.005e-5, eq1.bMagnitudeT, 1e-6)
    assertEquals(0.0, eq1.inclinationRad, 1e-12)
    assertEquals(2.0 * eq1.bMagnitudeT, pole.bMagnitudeT, 1e-12)
    assertEquals(PI / 2.0, pole.inclinationRad, 1e-12)
    // Inverse-cube distance scaling: B(2R) = B(R) / 8
    assertEquals(1.0 / 8.0, eq2.bMagnitudeT / eq1.bMagnitudeT, 1e-12)
    assertEquals(1.0, eq1.mcIlwainLShell!!, 1e-12)
    assertNull(pole.mcIlwainLShell)
    val vecA = eq1.vectorPotentialAtAzimuthZeroTm
    assertNotNull(vecA)
    // At equator φ=0 (x=r, y=0, z=0) with +z dipole, A points strictly in +y
    assertTrue(vecA!!.y > 0.0)
    assertEquals(0.0, vecA.x, 1e-12)
    assertEquals(0.0, vecA.z, 1e-12)
  }

  @Test
  fun planetaryComparisonMagnetopauseAndIonosphereDelegation() {
    val earth = GeophysicsAndPlanetaryEngine.comparePlanetaryBody(PlanetaryBody.EARTH).getOrThrow()
    val mars = GeophysicsAndPlanetaryEngine.comparePlanetaryBody(PlanetaryBody.MARS).getOrThrow()
    val vEscRef = (OrbitalMechanicsEngine.escapeVelocityFromMass(PlanetaryBody.EARTH.massKg, PlanetaryBody.EARTH.meanRadiusM) as OrbitResult.Ok).value
    assertEquals(vEscRef, earth.escapeSpeedMps, 0.0)
    assertTrue("Earth scale height ≈ 8.4 km", earth.atmosphericScaleHeightM in 8000.0..8800.0)
    assertTrue("Earth holds N2 much better than Mars", earth.jeansParameterH > mars.jeansParameterH)

    // Typical Earth solar wind: n = 5e6 m⁻³, v = 4e5 m/s → standoff ≈ 10 R_E
    val mp = GeophysicsAndPlanetaryEngine.magnetopauseStandoff(3.07e-5, PlanetaryBody.EARTH.meanRadiusM, 5e6, 4e5).getOrThrow()
    assertTrue("Earth magnetopause standoff ${mp.standoffInPlanetaryRadii} R_E", mp.standoffInPlanetaryRadii in 9.0..11.5)
    // Faster solar wind compresses standoff distance as v^(-1/3)
    val mpFast = GeophysicsAndPlanetaryEngine.magnetopauseStandoff(3.07e-5, PlanetaryBody.EARTH.meanRadiusM, 5e6, 8e5).getOrThrow()
    assertEquals(2.0.pow(-1.0 / 3.0), mpFast.standoffInPlanetaryRadii / mp.standoffInPlanetaryRadii, 1e-10)

    // EF-12 Ionosphere plasma scale delegation
    val iono = GeophysicsAndPlanetaryEngine.ionospherePlasmaDiagnostics(
      PlasmaParameters(electronDensityM3 = 1e12, electronTempK = 2000.0, ionMassKg = 16.0 * PhysicalConstants.ATOMIC_MASS_CONSTANT_KG, bFieldMagT = 3e-5),
    ).getOrThrow()
    assertTrue(iono.plasmaScales.electronDebyeLengthM > 0.0)
    assertTrue(iono.plasmaScales.isWeaklyCoupledPlasma)
  }

  @Test
  fun invalidGeometryAndPhysicalParametersRejected() {
    assertTrue(GeophysicsAndPlanetaryEngine.summarizeLayeredInterior(emptyList()) is GeophysicsResult.Err)
    assertTrue(
      GeophysicsAndPlanetaryEngine.summarizeLayeredInterior(
        listOf(SphericalShell("A", 100.0, 5000.0), SphericalShell("B", 50.0, 3000.0)),
      ) is GeophysicsResult.Err,
    )
    assertTrue(GeophysicsAndPlanetaryEngine.sampleLayeredInterior(PlanetaryBody.EARTH_FOUR_LAYER_SHELLS, -1.0) is GeophysicsResult.Err)
    assertTrue(GeophysicsAndPlanetaryEngine.buriedSphereGravityAnomaly(100.0, 500.0, 80.0) is GeophysicsResult.Err)
    assertTrue(GeophysicsAndPlanetaryEngine.freeAirCorrection(2e6, 9.8, 6.371e6) is GeophysicsResult.Err)
    assertTrue(GeophysicsAndPlanetaryEngine.geomagneticDipoleField(0.0, PI / 2.0) is GeophysicsResult.Err)
    assertTrue(GeophysicsAndPlanetaryEngine.geomagneticDipoleField(6.371e6, 4.0) is GeophysicsResult.Err)
    assertTrue(GeophysicsAndPlanetaryEngine.magnetopauseStandoff(0.0, 6.371e6, 5e6, 4e5) is GeophysicsResult.Err)
  }
}
