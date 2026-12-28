package com.example.physics.waves

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.sin
import kotlin.math.sqrt

class Batch38WavePhysicsTest {

  private val eps = 1e-6

  // --- W42 / W61: Phase Velocity ---

  @Test
  fun phaseVelocity_mediaWaveguideAndPhaseDelayRelations() {
    val water = PhaseVelocityEngine(
      PhaseVelocityParameters(
        medium = PhaseVelocityMedium.WATER,
        frequencyHz = 0.8,
        referenceSpeedMps = 4.0,
        probeDeltaXMeters = 3.0,
      ),
    ).analyze()
    assertEquals(4.0 / PhaseVelocityParameters.N_WATER, water.phaseVelocityMps, eps)
    assertEquals(water.phaseVelocityMps * water.periodSeconds, water.wavelengthMeters, eps)
    assertEquals(3.0 / water.phaseVelocityMps, water.phaseDelaySeconds, eps)
    assertEquals(water.wavenumberRadPerM * 3.0, water.phaseDifferenceRad, eps)
    assertFalse(water.isSuperluminalPhase)

    val wg = PhaseVelocityEngine(
      PhaseVelocityParameters(
        medium = PhaseVelocityMedium.WAVEGUIDE,
        frequencyHz = 0.75,
        referenceSpeedMps = 4.0,
      ),
    ).analyze()
    assertTrue(wg.isSuperluminalPhase)
    assertTrue(wg.phaseVelocityMps > 4.0)
    assertTrue(wg.groupVelocityMps < 4.0)
    assertEquals(16.0, wg.phaseVelocityMps * wg.groupVelocityMps, 1e-5)

    val deep = PhaseVelocityEngine(
      PhaseVelocityParameters(medium = PhaseVelocityMedium.DEEP_WATER, frequencyHz = 0.75),
    ).analyze()
    assertEquals(0.5 * deep.phaseVelocityMps, deep.groupVelocityMps, 1e-6)
  }

  // --- W43 / W62: Dispersion ---

  @Test
  fun dispersion_cauchyIndexAbbeNumberAndSnellFan() {
    val nonDisp = DispersionEngine(
      DispersionParameters(material = DispersionMaterial.NON_DISPERSIVE, incidentAngleDeg = 45.0),
    ).analyze()
    assertNull(nonDisp.abbeNumber)
    assertEquals(0.0, nonDisp.angularSpreadDeg, eps)
    assertEquals(0.0, nonDisp.phaseSpeedSpreadMps, eps)

    val flint = DispersionEngine(
      DispersionParameters(material = DispersionMaterial.FLINT_GLASS, incidentAngleDeg = 50.0),
    ).analyze()
    assertNotNull(flint.abbeNumber)
    // Normal dispersion: n(violet) > n(green) > n(red), so violet bends closer to normal.
    assertTrue(flint.violetState.refractiveIndex > flint.greenState.refractiveIndex)
    assertTrue(flint.greenState.refractiveIndex > flint.redState.refractiveIndex)
    assertTrue(flint.redState.refractedAngleDeg > flint.violetState.refractedAngleDeg)
    assertTrue(flint.angularSpreadDeg > 0.0)
    assertTrue(flint.redState.phaseVelocityMps > flint.violetState.phaseVelocityMps)

    // Verify Snell's law directly for probe wavelength.
    val expectedSinTheta2 = sin(50.0 * PI / 180.0) / flint.probeState.refractiveIndex
    assertEquals(expectedSinTheta2, sin(flint.probeState.refractedAngleDeg * PI / 180.0), 1e-6)

    // Verify group index exceeds phase index under normal Cauchy dispersion.
    assertTrue(flint.probeState.groupIndex > flint.probeState.refractiveIndex)
  }

  // --- W44 / W64: Speed of Sound ---

  @Test
  fun speedOfSound_gasLiquidSolidAndTemperatureScaling() {
    val air20 = SpeedOfSoundEngine(
      SpeedOfSoundParameters(medium = SoundMediumPreset.DRY_AIR, temperatureC = 20.0, frequencyHz = 440.0, distanceMeters = 500.0),
    ).analyze()
    assertEquals(343.2, air20.speedMps, 0.5)
    assertEquals(air20.linearAirApproxMps!!, air20.speedMps, 0.6)
    assertEquals(500.0 / air20.speedMps, air20.transitTimeSeconds, eps)
    assertEquals(air20.speedMps / 440.0, air20.wavelengthMeters, eps)
    assertNull(air20.shearSpeedMps)

    val helium = SpeedOfSoundEngine(
      SpeedOfSoundParameters(medium = SoundMediumPreset.HELIUM, temperatureC = 20.0),
    ).analyze()
    assertTrue(helium.speedMps > 950.0 && helium.speedMps < 1050.0)

    val water = SpeedOfSoundEngine(
      SpeedOfSoundParameters(medium = SoundMediumPreset.FRESH_WATER, temperatureC = 20.0),
    ).analyze()
    assertTrue(water.speedMps > 1400.0 && water.speedMps < 1550.0)

    val steel = SpeedOfSoundEngine(
      SpeedOfSoundParameters(medium = SoundMediumPreset.STEEL, temperatureC = 20.0),
    ).analyze()
    assertNotNull(steel.shearSpeedMps)
    assertTrue(steel.speedMps > steel.shearSpeedMps!!)
    assertTrue(steel.speedMps > water.speedMps)
    assertTrue(water.speedMps > air20.speedMps)

    // Warmer air must be faster than colder air.
    val airCold = SpeedOfSoundEngine(SpeedOfSoundParameters(medium = SoundMediumPreset.DRY_AIR, temperatureC = -20.0)).analyze()
    assertTrue(air20.speedMps > airCold.speedMps)
  }

  // --- W45 / W65: Sound Intensity & Loudness ---

  @Test
  fun soundIntensity_inverseSquareMultiSourceAndLoudnessRule() {
    val base = SoundIntensityEngine(
      SoundIntensityParameters(sourcePowerWatts = 1.0e-5, distanceMeters = 2.0, sourceCount = 1),
    ).analyze()
    assertEquals(1.0e-5 / (4.0 * PI * 4.0), base.totalIntensityWPerM2, 1e-12)
    assertEquals(10.0 * log10(base.totalIntensityWPerM2 / 1e-12), base.totalLevelDb, 1e-6)
    // Doubling distance drops level by 20 log10(2) ≈ 6.0206 dB.
    assertEquals(20.0 * log10(2.0), base.dropPerDoublingDb, 1e-4)

    // Two identical incoherent sources add +3.0103 dB.
    val two = SoundIntensityEngine(
      SoundIntensityParameters(sourcePowerWatts = 1.0e-5, distanceMeters = 2.0, sourceCount = 2),
    ).analyze()
    assertEquals(10.0 * log10(2.0), two.multiSourceGainDb, 1e-4)
    assertEquals(base.totalLevelDb + 10.0 * log10(2.0), two.totalLevelDb, 1e-4)

    // Ten identical incoherent sources add +10 dB and double perceived loudness (sones).
    val ten = SoundIntensityEngine(
      SoundIntensityParameters(sourcePowerWatts = 1.0e-5, distanceMeters = 2.0, sourceCount = 10),
    ).analyze()
    assertEquals(10.0, ten.multiSourceGainDb, 1e-4)
    assertEquals(2.0 * base.perceivedLoudnessSones, ten.perceivedLoudnessSones, 1e-4)

    // Jet close-up triggers pain threshold flag.
    val jet = SoundIntensityEngine(
      SoundIntensityParameters(sourcePowerWatts = 1.0e4, distanceMeters = 5.0),
    ).analyze()
    assertTrue(jet.exceedsPainThreshold)
  }

  // --- W46 / W66: Sound Pressure ---

  @Test
  fun soundPressure_splImpedanceIntensityAndQuadrature() {
    val engine = SoundPressureEngine(
      SoundPressureParameters(medium = SoundPressureMedium.AIR_20C, splDb = 94.0, frequencyHz = 1000.0),
    )
    val a = engine.analyze()
    // 94 dB SPL in air corresponds to p_rms ≈ 1.0 Pa (since 20 log10(1 / 20e-6) = 93.98 dB).
    assertEquals(1.0, a.pRmsPa, 0.01)
    assertEquals(a.pRmsPa * sqrt(2.0), a.pPeakPa, 1e-6)
    assertEquals(a.pPeakPa * 2.0, a.pPeakToPeakPa, 1e-6)
    assertEquals(a.pPeakPa / a.acousticImpedanceRayl, a.particleVelocityPeakMps, 1e-9)
    assertEquals(a.particleVelocityPeakMps / a.angularFreqRadPerS, a.particleDisplacementPeakM, 1e-12)
    assertEquals((a.pRmsPa * a.pRmsPa) / a.acousticImpedanceRayl, a.intensityWPerM2, 1e-9)

    // 90° quadrature: at x/λ = 0.25, phase = 0 -> Δp = 1, u = 1, s = 0; at x/λ = 0 -> Δp = 0, s = -1.
    assertEquals(1.0, engine.normalizedPressureAt(0.25, 0.0), 1e-9)
    assertEquals(1.0, engine.normalizedVelocityAt(0.25, 0.0), 1e-9)
    assertEquals(0.0, engine.normalizedDisplacementAt(0.25, 0.0), 1e-9)
    assertEquals(0.0, engine.normalizedPressureAt(0.0, 0.0), 1e-9)
    assertEquals(-1.0, abs(engine.normalizedDisplacementAt(0.0, 0.0)) * -1.0, 1e-9)
    assertEquals(-1.0, engine.normalizedDisplacementAt(0.0, 0.0), 1e-9)

    // Water uses 1 µPa reference pressure and vastly higher acoustic impedance (~1.48 MRayl).
    val water = SoundPressureEngine(
      SoundPressureParameters(medium = SoundPressureMedium.WATER_20C, splDb = 120.0),
    ).analyze()
    assertEquals(1.0, water.pRmsPa, 1e-6)
    assertTrue(water.acousticImpedanceRayl > 1.4e6)
  }
}
