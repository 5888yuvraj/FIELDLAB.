package com.example.physics.waves

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sqrt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Batch42WavePhysicsTest {

  @Test
  fun emWaveFundamentals_vacuumConstantsEquipartitionAndMediumScaling() {
    val engine = EmWaveFundamentalsEngine()

    val vac = engine.analyze(
      EmWaveParameters(medium = EmMediumPreset.VACUUM, electricAmplitudeVPerM = 100.0, log10FrequencyHz = 14.7),
    )
    assertEquals(1.0, vac.refractiveIndex, 1e-9)
    assertEquals(EmWaveFundamentalsEngine.SPEED_OF_LIGHT, vac.phaseSpeedMps, 1.0)
    assertEquals(376.7303, vac.waveImpedanceOhm, 1e-3)
    assertEquals(vac.electricAmplitudeVPerMOrDefault(), vac.magneticAmplitudeTesla * vac.phaseSpeedMps, 1e-6)
    // Equipartition: <u_E> == <u_B> and I == 2 * <u_E> * v
    assertEquals(vac.avgElectricEnergyDensityJPerM3, vac.avgMagneticEnergyDensityJPerM3, 1e-18)
    assertEquals(vac.timeAveragedIntensityWPerM2, 2.0 * vac.avgElectricEnergyDensityJPerM3 * vac.phaseSpeedMps, 1e-6)
    assertEquals("Visible", vac.bandLabel)

    val silicon = engine.analyze(
      EmWaveParameters(medium = EmMediumPreset.SILICON, electricAmplitudeVPerM = 100.0, log10FrequencyHz = 13.5),
    )
    assertEquals(sqrt(11.7), silicon.refractiveIndex, 1e-6)
    assertEquals(vac.phaseSpeedMps / sqrt(11.7), silicon.phaseSpeedMps, 1e2)
    assertEquals(vac.waveImpedanceOhm / sqrt(11.7), silicon.waveImpedanceOhm, 1e-2)
    assertEquals("Infrared", silicon.bandLabel)

    // Ferrite with mu_r = 4, eps_r = 10 -> n = sqrt(40), eta = eta_0 * sqrt(4/10)
    val ferrite = engine.analyze(
      EmWaveParameters(medium = EmMediumPreset.FERRITE, electricAmplitudeVPerM = 100.0, log10FrequencyHz = 9.0),
    )
    assertEquals(sqrt(40.0), ferrite.refractiveIndex, 1e-6)
    assertEquals(vac.waveImpedanceOhm * sqrt(0.4), ferrite.waveImpedanceOhm, 1e-2)
    assertEquals("Microwave", ferrite.bandLabel)

    // Poynting flux is strictly non-negative everywhere.
    for (i in 0..20) {
      val (_, _, s) = engine.normalizedFieldsAt(i / 20.0, 0.73)
      assertTrue(s >= 0.0)
    }
  }

  private fun EmWaveAnalysis.electricAmplitudeVPerMOrDefault(): Double = 100.0

  @Test
  fun seismicWaves_exactRayleighRootAndWadatiDistanceConsistency() {
    val engine = SeismicWavesEngine()

    // Exact textbook Poisson solid (nu = 0.25 -> v_P/v_S = sqrt(3), v_R/v_S = sqrt(2 - 2/sqrt(3)) ≈ 0.9194017)
    val expectedRayleigh = sqrt(2.0 - 2.0 / sqrt(3.0))
    assertEquals(expectedRayleigh, engine.solveRayleighRatio(0.25), 1e-6)

    val a = engine.analyze(
      SeismicWaveParameters(medium = SeismicMediumPreset.GRANITE, distanceKm = 240.0, focalDepthKm = 10.0),
    )
    assertTrue(a.pWaveSpeedKmPerS > a.sWaveSpeedKmPerS)
    assertTrue(a.sWaveSpeedKmPerS > a.rayleighSpeedKmPerS)
    assertEquals(240.0, a.inferredDistanceKm, 1e-6)
    assertTrue(a.pArrivalSeconds < a.sArrivalSeconds)
    assertTrue(a.sArrivalSeconds < a.rayleighArrivalSeconds)

    // Deep focus suppresses surface-wave weight relative to shallow focus.
    val shallow = engine.analyze(SeismicWaveParameters(focalDepthKm = 5.0))
    val deep = engine.analyze(SeismicWaveParameters(focalDepthKm = 140.0))
    assertTrue(shallow.surfaceWaveWeight > deep.surfaceWaveWeight * 3.0)

    val trace = engine.sampleSeismogram(SeismicWaveParameters(distanceKm = 240.0), tEndSeconds = 95.0)
    assertEquals(220, trace.size)
    assertTrue(trace.max() > 0.2)
  }

  @Test
  fun surfaceWaves_shallowDeepCapillaryLimitsAndBedOrbit() {
    val engine = SurfaceWavesEngine()

    // Deep gravity wave (lambda = 2 m, depth = 15 m, kh >> pi): vg/vp ≈ 0.5
    val deep = engine.analyze(
      SurfaceWaveParameters(liquid = SurfaceLiquidPreset.WATER, wavelengthMeters = 2.0, depthMeters = 15.0),
    )
    assertEquals(SurfaceWaveRegime.DEEP_GRAVITY, deep.regime)
    assertEquals(0.5, deep.vgOverVpRatio, 0.02)

    // Shallow gravity wave (lambda = 20 m, depth = 0.3 m, kh << 0.314): v_p ≈ v_g ≈ sqrt(gh)
    val shallow = engine.analyze(
      SurfaceWaveParameters(liquid = SurfaceLiquidPreset.WATER, wavelengthMeters = 20.0, depthMeters = 0.3),
    )
    assertEquals(SurfaceWaveRegime.SHALLOW_GRAVITY, shallow.regime)
    assertEquals(sqrt(SurfaceWavesEngine.GRAVITY * 0.3), shallow.phaseVelocityMps, 0.03)
    assertEquals(1.0, shallow.vgOverVpRatio, 0.02)

    // Pure capillary ripple (lambda = 0.005 m): vg/vp ≈ 1.5
    val cap = engine.analyze(
      SurfaceWaveParameters(liquid = SurfaceLiquidPreset.WATER, wavelengthMeters = 0.005, depthMeters = 0.5),
    )
    assertEquals(SurfaceWaveRegime.CAPILLARY, cap.regime)
    assertTrue(cap.vgOverVpRatio in 1.38..1.52)

    // Minimum speed wavelength for water is ~1.71 cm.
    assertEquals(0.0171, cap.minSpeedWavelengthM, 0.0005)

    // At seabed (depthFraction = 1.0), vertical semi-axis vanishes identically.
    val (axBed, azBed) = engine.orbitSemiAxesNormalized(
      SurfaceWaveParameters(wavelengthMeters = 4.0, depthMeters = 0.5),
      depthFraction = 1.0,
    )
    assertTrue(axBed > 0.0)
    assertEquals(0.0, azBed, 1e-9)
  }

  @Test
  fun periodicMedia_energyConservationZeroContrastAndBraggStopband() {
    val engine = PeriodicMediaEngine()

    // Zero index contrast -> no band gap and R = 0 everywhere for Z0 = n1 = n2 = 1.0.
    val hom = engine.analyze(
      PeriodicMediaParameters(index1 = 1.0, index2 = 1.0, dutyFraction1 = 0.5, cellCount = 8, normalizedFreqOmega = 0.45),
    )
    assertNull(hom.firstGapStartOmega)
    assertEquals(0.0, hom.probe.reflectance, 1e-9)
    assertEquals(1.0, hom.probe.transmittance, 1e-9)
    assertFalse(hom.probe.inBandGap)

    // High-contrast Bragg stack opens a stopband centered around quarter-wave Omega_B with R -> 1 as N grows.
    val p4 = PeriodicMediaParameters(index1 = 2.40, index2 = 1.46, dutyFraction1 = 0.38, cellCount = 4, normalizedFreqOmega = 0.27)
    val p12 = p4.copy(cellCount = 12)
    val a4 = engine.analyze(p4)
    val a12 = engine.analyze(p12)
    assertNotNull(a12.firstGapStartOmega)
    assertNotNull(a12.firstGapEndOmega)
    val midGap = 0.5 * (a12.firstGapStartOmega!! + a12.firstGapEndOmega!!)
    val probe4 = engine.evaluateAt(p4, midGap)
    val probe12 = engine.evaluateAt(p12, midGap)
    assertTrue(probe12.inBandGap)
    assertTrue(probe12.evanescentDecayPerCell > 0.1)
    assertTrue(probe12.reflectance > probe4.reflectance)
    assertTrue(probe12.reflectance > 0.99)

    // Lossless energy conservation R + T = 1 across the entire spectrum.
    a12.spectrum.forEach { s ->
      assertEquals(1.0, s.reflectance + s.transmittance, 1e-9)
    }
  }

  @Test
  fun phononLattice_gapMonatomicLimitAndAcousticOpticalPhases() {
    val engine = PhononLatticeEngine()

    val p = PhononLatticeParameters(mass1 = 4.0, mass2 = 1.0, springK = 1.0, qOverPi = 0.0, branch = PhononBranch.ACOUSTIC)
    val a0 = engine.analyze(p)
    assertEquals(0.0, a0.omegaAcoustic, 1e-9)
    assertEquals(sqrt(2.0 * 1.0 * (0.25 + 1.0)), a0.omegaOptical, 1e-6)
    // Gap edges at q = pi/a: sqrt(2/4) = sqrt(0.5), sqrt(2/1) = sqrt(2)
    assertEquals(sqrt(0.5), a0.gapLowerEdge, 1e-6)
    assertEquals(sqrt(2.0), a0.gapUpperEdge, 1e-6)
    assertTrue(a0.gapWidth > 0.7)
    // Acoustic branch at q -> 0 moves in phase (u2/u1 = +1).
    assertEquals(1.0, a0.amplitudeRatioU2OverU1, 1e-5)

    // Optical branch at q = 0 moves out of phase with M1 u1 + M2 u2 = 0 => u2/u1 = -M1/M2 = -4.0.
    val op0 = engine.analyze(p.copy(branch = PhononBranch.OPTICAL))
    assertEquals(-4.0, op0.amplitudeRatioU2OverU1, 1e-5)

    // Zone boundary matches gap edges exactly.
    val (wAcEdge, wOpEdge) = engine.omegaBranches(p, 1.0)
    assertEquals(a0.gapLowerEdge, wAcEdge, 1e-6)
    assertEquals(a0.gapUpperEdge, wOpEdge, 1e-6)

    // Equal masses close the forbidden gap identically (monatomic limit).
    val mono = engine.analyze(p.copy(mass1 = 1.5, mass2 = 1.5))
    assertTrue(mono.isMonatomicLimit)
    assertEquals(0.0, mono.gapWidth, 1e-9)
  }
}
