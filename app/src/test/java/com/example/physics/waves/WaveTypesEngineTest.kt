package com.example.physics.waves

import com.example.physics.wavepropagation.WavePropagationDirection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sqrt

class WaveTypesEngineTest {

  @Test
  fun transverseWave_hasStrictlyPerpendicularDisplacementAndCorrectKinematics() {
    val params = WaveTypeParameters(
      waveType = WaveType.TRANSVERSE,
      amplitudeM = 0.4,
      wavelengthM = 4.0,
      frequencyHz = 0.5,
      direction = WavePropagationDirection.RIGHT,
    )
    val engine = WaveTypesEngine(params)
    assertEquals(ParticleTrajectoryKind.TRANSVERSE_LINE, params.trajectoryKind)
    assertEquals(2.0, params.waveSpeedMPerS, 1e-12)
    assertEquals(0.0, params.longitudinalAmplitudeM, 1e-12)
    assertEquals(0.4, params.transverseAmplitudeM, 1e-12)

    val x = 1.0 // kx = π/2
    val t = 0.0
    val s0 = engine.evaluateParticle(x, t)
    assertEquals(0.0, s0.longitudinalDisplacementM, 1e-12)
    assertEquals(0.0, s0.longitudinalVelocityMPerS, 1e-12)
    assertEquals(0.0, s0.strain, 1e-12)
    assertEquals(0.0, s0.relativeDensityChange, 1e-12)
    assertEquals(0.4, s0.transverseDisplacementM, 1e-12)
    assertEquals(-params.angularFrequencyRadPerS * params.angularFrequencyRadPerS * 0.4, s0.transverseAccelerationMPerS2, 1e-10)

    // Finite-difference velocity check at an oblique phase
    val dt = 1e-6
    val tp = 0.31
    val sMid = engine.evaluateParticle(0.7, tp)
    val fdVy = (engine.evaluateParticle(0.7, tp + dt).transverseDisplacementM -
      engine.evaluateParticle(0.7, tp - dt).transverseDisplacementM) / (2.0 * dt)
    assertEquals(fdVy, sMid.transverseVelocityMPerS, 1e-5)
  }

  @Test
  fun longitudinalWave_producesConsistentCompressionAndRarefaction() {
    val params = WaveTypeParameters(
      waveType = WaveType.LONGITUDINAL,
      amplitudeM = 0.25,
      wavelengthM = 4.0,
      frequencyHz = 0.5,
      direction = WavePropagationDirection.RIGHT,
    )
    val engine = WaveTypesEngine(params)
    assertTrue(params.isSmallAmplitudeValid)
    assertEquals(ParticleTrajectoryKind.LONGITUDINAL_LINE, params.trajectoryKind)

    // At t = 0, θ = kx. Compression maximum is at θ = π (x = 2.0 m): cos θ = -1 => Δρ/ρ0 = +kA > 0.
    val comp = engine.evaluateParticle(2.0, 0.0)
    assertTrue(comp.isCompression)
    assertEquals(params.maxLongitudinalStrain, comp.relativeDensityChange, 1e-12)
    assertEquals(0.0, comp.transverseDisplacementM, 1e-12)
    assertTrue(engine.localSpacingRatio(1.9, 2.1, 0.0) < 1.0)

    // Rarefaction maximum is at θ = 0 (x = 0.0 m): cos θ = +1 => Δρ/ρ0 = -kA < 0.
    val rare = engine.evaluateParticle(0.0, 0.0)
    assertTrue(rare.isRarefaction)
    assertEquals(-params.maxLongitudinalStrain, rare.relativeDensityChange, 1e-12)
    assertTrue(engine.localSpacingRatio(0.0, 0.2, 0.0) > 1.0)

    // Verify finite-difference ∂ξ/∂x matches analytical strain
    val dx = 1e-6
    val x = 1.3
    val fdStrain = (engine.evaluateParticle(x + dx, 0.2).longitudinalDisplacementM -
      engine.evaluateParticle(x - dx, 0.2).longitudinalDisplacementM) / (2.0 * dx)
    assertEquals(fdStrain, engine.evaluateParticle(x, 0.2).strain, 1e-5)

    // Tracked compression feature moves in +x at speed v = fλ
    val c0 = engine.trackedFeaturePosition(0.0, 4.0, 0.0)
    val c1 = engine.trackedFeaturePosition(0.0, 4.0, 0.5) // moves +1.0 m
    assertEquals(2.0, c0, 1e-12)
    assertEquals(3.0, c1, 1e-12)
  }

  @Test
  fun mixedWave_phaseControlsLinearEllipticalCircularAndRotationSense() {
    val circularCw = WaveTypeParameters.mixedCircular()
    assertEquals(ParticleTrajectoryKind.CIRCULAR_CW, circularCw.trajectoryKind)
    val engine = WaveTypesEngine(circularCw)
    val orbit = engine.sampleParticleTrajectory(1.2, 64)
    val radius0 = circularCw.amplitudeM
    for (pt in orbit) {
      val r = sqrt(pt.xiM * pt.xiM + pt.etaM * pt.etaM)
      assertEquals(radius0, r, 1e-10)
    }

    // Reversing δ to -π/2 reverses sense to CCW (retrograde for +x wave)
    val circularCcw = WaveTypeParameters.mixedRetrograde()
    assertEquals(ParticleTrajectoryKind.CIRCULAR_CCW, circularCcw.trajectoryKind)

    // Reversing propagation direction flips CW <-> CCW for fixed δ = +π/2
    val circularLeft = circularCw.copy(direction = WavePropagationDirection.LEFT)
    assertEquals(ParticleTrajectoryKind.CIRCULAR_CCW, circularLeft.trajectoryKind)

    // Unequal amplitudes with δ = π/2 produce an ellipse
    val elliptical = WaveTypeParameters.mixedElliptical()
    assertEquals(ParticleTrajectoryKind.ELLIPTICAL_CW, elliptical.trajectoryKind)

    // δ = 0 gives linear in-phase diagonal motion (ξ == η when ratio == 1)
    val linearIn = WaveTypeParameters.mixedLinearDiagonal()
    assertEquals(ParticleTrajectoryKind.DIAGONAL_IN_PHASE, linearIn.trajectoryKind)
    val linEngine = WaveTypesEngine(linearIn)
    val sIn = linEngine.evaluateParticle(0.8, 0.35)
    assertEquals(sIn.transverseDisplacementM, sIn.longitudinalDisplacementM, 1e-12)

    // δ = π gives linear anti-phase diagonal motion (ξ == -η when ratio == 1)
    val linearAnti = linearIn.copy(mixedPhaseDiffRad = PI)
    assertEquals(ParticleTrajectoryKind.DIAGONAL_ANTI_PHASE, linearAnti.trajectoryKind)
    val antiEngine = WaveTypesEngine(linearAnti)
    val sAnti = antiEngine.evaluateParticle(0.8, 0.35)
    assertEquals(-sAnti.transverseDisplacementM, sAnti.longitudinalDisplacementM, 1e-12)
  }

  @Test
  fun propagationDirection_preservesConstantPhaseAlongVelocity() {
    val rightParams = WaveTypeParameters.longitudinalSound()
    val rightEngine = WaveTypesEngine(rightParams)
    val dt = 0.35
    val v = rightParams.waveSpeedMPerS
    val s0 = rightEngine.evaluateParticle(1.5, 0.0)
    val s1 = rightEngine.evaluateParticle(1.5 + v * dt, dt)
    assertEquals(s0.longitudinalDisplacementM, s1.longitudinalDisplacementM, 1e-12)
    assertEquals(s0.relativeDensityChange, s1.relativeDensityChange, 1e-12)

    val leftParams = rightParams.copy(direction = WavePropagationDirection.LEFT)
    val leftEngine = WaveTypesEngine(leftParams)
    val l0 = leftEngine.evaluateParticle(3.5, 0.0)
    val l1 = leftEngine.evaluateParticle(3.5 - v * dt, dt)
    assertEquals(l0.longitudinalDisplacementM, l1.longitudinalDisplacementM, 1e-12)
  }

  @Test
  fun determinismSmallAmplitudeFlagAndInvalidInputs() {
    val large = WaveTypeParameters(
      waveType = WaveType.LONGITUDINAL,
      amplitudeM = 0.6,
      wavelengthM = 2.0,
      frequencyHz = 0.5,
    )
    assertFalse(large.isSmallAmplitudeValid) // kA = 2π/2 * 0.6 = 1.88 > 1

    val e1 = WaveTypesEngine(WaveTypeParameters.mixedElliptical())
    val e2 = WaveTypesEngine(WaveTypeParameters.mixedElliptical())
    repeat(30) {
      assertTrue(e1.step(1.0 / 60.0))
      assertTrue(e2.step(1.0 / 60.0))
    }
    assertEquals(e1.evaluateParticle(2.2), e2.evaluateParticle(2.2))

    assertFalse(e1.step(0.0))
    assertFalse(e1.step(-0.1))
    assertFalse(e1.step(Double.NaN))
    assertFalse(e1.step(Double.POSITIVE_INFINITY))

    e1.reset()
    assertEquals(0.0, e1.simulationTimeSeconds, 0.0)

    // Invalid parameter rejections
    val invalidBuilders = listOf(
      { WaveTypeParameters(amplitudeM = -0.1) },
      { WaveTypeParameters(wavelengthM = 0.0) },
      { WaveTypeParameters(frequencyHz = -1.0) },
      { WaveTypeParameters(mixedLongitudinalRatio = -0.5) },
      { WaveTypeParameters(initialPhaseRad = Double.NaN) },
      { WaveTypeParameters(mixedPhaseDiffRad = Double.POSITIVE_INFINITY) },
    )
    for (build in invalidBuilders) {
      var threw = false
      try {
        build()
      } catch (_: IllegalArgumentException) {
        threw = true
      }
      assertTrue("Expected IllegalArgumentException for invalid parameter", threw)
    }

    // Spatial range validation
    var rangeThrew = false
    try {
      e1.sampleMediumParticles(4.0, 2.0)
    } catch (_: IllegalArgumentException) {
      rangeThrew = true
    }
    assertTrue(rangeThrew)
    assertTrue(abs(e1.evaluateParticle(0.0, 0.0).transverseDisplacementM) <= 1e-12)
  }
}
