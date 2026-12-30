package com.example.physics.fusion

import com.example.physics.foundations.PhysicalConstants
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sqrt

class LaserPlasmaInteractionEngineTest {

  @Test
  fun laserPulseIntensityFieldStrengthAndRelativisticParameter() {
    // 1 μm laser, 10 J in 1 ps on 10 μm radius spot → P = 10 TW, I ≈ 3.18e22 W/m² (3.18e18 W/cm²)
    val pulse = LaserPlasmaInteractionEngine.analyzeLaserPulse(
      wavelengthM = 1.0e-6,
      pulseEnergyJ = 10.0,
      pulseDurationS = 1.0e-12,
      spotRadiusM = 10.0e-6,
      reflectivityR = 0.5,
    ).getOrThrow()
    assertEquals(1.0e13, pulse.peakPowerW, 1e3)
    val expectedI = 1.0e13 / (PI * 1.0e-10)
    assertEquals(expectedI, pulse.peakIntensityWPerM2, 1e14)
    assertEquals(expectedI * 1e-4, pulse.peakIntensityWPerCm2, 1e10)
    // E_0 = c * B_0 exact identity
    assertEquals(pulse.electricFieldVPerM, pulse.magneticFieldT * PhysicalConstants.SPEED_OF_LIGHT_C, 1e-2)
    // Standard rule of thumb at 1 μm: I ≈ 1.37e18 W/cm² corresponds to a_0 ≈ 1 → 3.18e18 W/cm² gives a_0 ≈ 1.52
    assertTrue("Expected a_0 ≈ 1.52, got ${pulse.normalizedVectorPotentialA0}", pulse.normalizedVectorPotentialA0 in 1.4..1.65)
    assertTrue(pulse.isRelativisticRegime)
    // Radiation pressure P_rad = (1 + R) I / c
    assertEquals(1.5 * expectedI / PhysicalConstants.SPEED_OF_LIGHT_C, pulse.radiationPressurePa, 1e6)
    // Relativistic ponderomotive energy must be strictly less than non-relativistic (1/4 m c² a0²) for a0 > 0
    val uPNonRelEv = pulse.ponderomotiveEnergyNonRelJ / PhysicalConstants.ELEMENTARY_CHARGE_E
    assertTrue(pulse.ponderomotiveEnergyRelEv < uPNonRelEv)

    // Weak laser (1 mJ, 1 ns, 100 μm spot) → non-relativistic a_0 << 1
    val weak = LaserPlasmaInteractionEngine.analyzeLaserPulse(1.0e-6, 1.0e-3, 1.0e-9, 100.0e-6).getOrThrow()
    assertFalse(weak.isRelativisticRegime)
    assertTrue(weak.normalizedVectorPotentialA0 < 1e-3)
  }

  @Test
  fun criticalDensityRegimeClassificationAndEf12Delegation() {
    // At λ = 1.0 μm, n_c ≈ 1.115e27 m⁻³ (1.115e21 cm⁻³)
    val nC1um = LaserPlasmaInteractionEngine.criticalElectronDensityM3(1.0e-6).getOrThrow()
    assertEquals(1.115e27, nC1um, 0.01e27)
    // Inverse-square wavelength scaling: n_c(0.5 μm) = 4 * n_c(1.0 μm)
    val nC05um = LaserPlasmaInteractionEngine.criticalElectronDensityM3(0.5e-6).getOrThrow()
    assertEquals(4.0 * nC1um, nC05um, 1e18)

    // Underdense (0.1 n_c): propagating, eps_r ≈ 0.9, no skin depth, positive inverse-bremsstrahlung κ_ib
    val under = LaserPlasmaInteractionEngine.analyzeLaserPlasmaCoupling(1.0e-6, 0.1 * nC1um, 500.0).getOrThrow()
    assertEquals(PlasmaDensityRegime.UNDERDENSE, under.regime)
    assertFalse(under.isCutoff)
    assertEquals(0.9, under.dielectricEpsReal, 1e-6)
    assertNull(under.skinDepthM)
    assertNotNull(under.inverseBremsstrahlungCoeffPerM)
    assertTrue(under.inverseBremsstrahlungCoeffPerM!! > 0.0)

    // Critical (1.0 n_c)
    val crit = LaserPlasmaInteractionEngine.analyzeLaserPlasmaCoupling(1.0e-6, nC1um, 500.0).getOrThrow()
    assertEquals(PlasmaDensityRegime.CRITICAL, crit.regime)
    assertEquals(0.0, crit.dielectricEpsReal, 1e-6)

    // Overdense (4.0 n_c): cutoff, eps_r = -3.0, finite skin depth = c / (√3 ω_0)
    val over = LaserPlasmaInteractionEngine.analyzeLaserPlasmaCoupling(1.0e-6, 4.0 * nC1um, 500.0).getOrThrow()
    assertEquals(PlasmaDensityRegime.OVERDENSE, over.regime)
    assertTrue(over.isCutoff)
    assertEquals(-3.0, over.dielectricEpsReal, 1e-6)
    assertNotNull(over.skinDepthM)
    val omega0 = 2.0 * PI * PhysicalConstants.SPEED_OF_LIGHT_C / 1.0e-6
    assertEquals(PhysicalConstants.SPEED_OF_LIGHT_C / (sqrt(3.0) * omega0), over.skinDepthM!!, 1e-12)
    assertNull(over.inverseBremsstrahlungCoeffPerM)
  }

  @Test
  fun wilksTemperatureAndInvalidLaserInputs() {
    assertEquals(0.0, LaserPlasmaInteractionEngine.wilksPonderomotiveTempEv(0.0).getOrThrow(), 0.0)
    // At a_0 = √2, T_hot = (√2 - 1) m_e c² ≈ 0.4142 * 511 keV ≈ 211.7 keV
    val tHot = LaserPlasmaInteractionEngine.wilksPonderomotiveTempEv(sqrt(2.0)).getOrThrow()
    assertEquals(211_660.0, tHot, 200.0)

    assertTrue(LaserPlasmaInteractionEngine.analyzeLaserPulse(0.0, 1.0, 1e-12, 1e-5) is FusionResult.Err)
    assertTrue(LaserPlasmaInteractionEngine.analyzeLaserPulse(1e-6, Double.NaN, 1e-12, 1e-5) is FusionResult.Err)
    assertTrue(LaserPlasmaInteractionEngine.analyzeLaserPulse(1e-6, 1.0, 1e-12, 1e-5, reflectivityR = 1.5) is FusionResult.Err)
    assertTrue(LaserPlasmaInteractionEngine.criticalElectronDensityM3(-1e-6) is FusionResult.Err)
    assertTrue(LaserPlasmaInteractionEngine.analyzeLaserPlasmaCoupling(1e-6, -1e25, 100.0) is FusionResult.Err)
    assertTrue(LaserPlasmaInteractionEngine.wilksPonderomotiveTempEv(-0.1) is FusionResult.Err)
  }
}
