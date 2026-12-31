package com.example.physics.waves

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

// ---- DTOs & Presets for CI-13 Oscillations W1–W9 (W5 reused) ----

enum class PeriodicWaveformPreset(val label: String) {
  SINE("Harmonic Sine"),
  TRIANGLE("Triangle"),
  SQUARE("Square"),
  SAWTOOTH("Sawtooth"),
}

data class PeriodicMotionEval(
  val waveform: PeriodicWaveformPreset,
  val amplitude: Double,
  val periodS: Double,
  val frequencyHz: Double,
  val angularFrequencyRadPerS: Double,
  val initialPhaseRad: Double,
  val isSimpleHarmonic: Boolean,
  val timeCurveToX: List<Pair<Double, Double>>,
  val cycleMarkersS: List<Double>,
  val scopeNote: String,
)

enum class RestoringKindPreset(val label: String) {
  IDEAL_SHM("Linear SHM (F = −kx)"),
  HARDENING("Hardening (F = −kx − αx³)"),
  SOFTENING("Softening (F = −kx + αx³)"),
}

data class OscillatoryMotionEval(
  val kind: RestoringKindPreset,
  val amplitudeM: Double,
  val baseOmegaRadPerS: Double,
  val isIdealShm: Boolean,
  val currentTimeS: Double,
  val currentDisplacementM: Double,
  val restoringForcePerKg: Double,
  val timeCurveToX: List<Pair<Double, Double>>,
  val scopeNote: String,
)

data class AmpPeriodFreqEval(
  val amplitudeM: Double,
  val periodS: Double,
  val frequencyHz: Double,
  val angularFrequencyRadPerS: Double,
  val periodMs: Double,
  val timeCurveToX: List<Pair<Double, Double>>,
  val scopeNote: String,
)

data class AngularFreqPhaseEval(
  val angularFrequencyRadPerS: Double,
  val frequencyHz: Double,
  val periodS: Double,
  val phase1Rad: Double,
  val phase2Rad: Double,
  val phaseDiffRad: Double,
  val wrappedPhaseDiffRad: Double, // in [-π, π]
  val wrappedPhaseDiffDeg: Double,
  val leadLagLabel: String,
  val wave1Points: List<Pair<Double, Double>>,
  val wave2Points: List<Pair<Double, Double>>,
  val scopeNote: String,
)

data class ShmKinematicsEval(
  val massKg: Double,
  val springConstantNPerM: Double,
  val amplitudeM: Double,
  val omegaRadPerS: Double,
  val periodS: Double,
  val frequencyHz: Double,
  val initialPhaseRad: Double,
  val evalTimeS: Double,
  val displacementM: Double,
  val velocityMPerS: Double,
  val accelerationMPerS2: Double,
  val restoringForceN: Double,
  val maxSpeedMPerS: Double,
  val maxAccelerationMPerS2: Double,
  val maxForceN: Double,
  val speedIdentityCheckMPerS: Double,
  val timeToX: List<Pair<Double, Double>>,
  val timeToV: List<Pair<Double, Double>>,
  val timeToA: List<Pair<Double, Double>>,
  val timeToF: List<Pair<Double, Double>>,
  val xToForceLine: List<Pair<Double, Double>>,
  val xToVelocityEllipse: List<Pair<Double, Double>>,
  val scopeNote: String,
)

/**
 * Pure Kotlin/JVM facade for **`W1–W4`** and **`W6–W9`** (reusing [OscillationEngine] &
 * [ShmParameters] directly for SHM kinematics and restoring force). Zero Android/Compose imports.
 *
 * Consistent cosine convention throughout:
 * - `x(t) = A cos(ω t + φ)`
 * - `v(t) = −A ω sin(ω t + φ)`
 * - `a(t) = −A ω² cos(ω t + φ) = −ω² x(t)`
 * - `F(t) = −k x(t) = −m ω² x(t)`
 *
 * **`W5` (Simple harmonic motion (SHM))** is already implemented and registered via
 * `OscillationsMode.SHM` (`OscillationEngine`) and is deliberately preserved unchanged.
 */
object OscillationFundamentalsFacade {

  // ---- W1: Periodic motion ----
  fun evaluatePeriodicMotion(
    waveform: PeriodicWaveformPreset = PeriodicWaveformPreset.TRIANGLE,
    amplitude: Double = 1.0,
    periodS: Double = 2.0,
    initialPhaseRad: Double = 0.0,
  ): PeriodicMotionEval {
    val safeA = amplitude.coerceIn(0.1, 5.0)
    val safeT = periodS.coerceIn(0.25, 10.0)
    val f = 1.0 / safeT
    val omega = 2.0 * PI * f
    val tWindow = safeT * 3.0
    val samples = 120
    val pts = (0..samples).map { i ->
      val t = tWindow * i / samples
      val phaseCycles = ((t / safeT) + initialPhaseRad / (2.0 * PI))
      val frac = phaseCycles - floor(phaseCycles)
      val y = when (waveform) {
        PeriodicWaveformPreset.SINE -> safeA * sin(2.0 * PI * frac)
        PeriodicWaveformPreset.TRIANGLE -> safeA * (1.0 - 4.0 * abs(frac - 0.5))
        PeriodicWaveformPreset.SQUARE -> if (frac < 0.5) safeA else -safeA
        PeriodicWaveformPreset.SAWTOOTH -> safeA * (2.0 * frac - 1.0)
      }
      t to y
    }
    val markers = listOf(0.0, safeT, 2.0 * safeT, 3.0 * safeT)
    return PeriodicMotionEval(
      waveform = waveform,
      amplitude = safeA,
      periodS = safeT,
      frequencyHz = f,
      angularFrequencyRadPerS = omega,
      initialPhaseRad = initialPhaseRad,
      isSimpleHarmonic = waveform == PeriodicWaveformPreset.SINE,
      timeCurveToX = pts,
      cycleMarkersS = markers,
      scopeNote = "All periodic motions repeat identically every period T, but only pure sinusoidal motion satisfies a = −ω²x (SHM). Triangle, square, and sawtooth waves are periodic yet non-SHM.",
    )
  }

  // ---- W2: Oscillatory motion ----
  fun evaluateOscillatoryMotion(
    kind: RestoringKindPreset = RestoringKindPreset.HARDENING,
    amplitudeM: Double = 1.0,
    baseOmegaRadPerS: Double = 2.0 * PI * 0.5,
    evalTimeS: Double = 0.4,
  ): OscillatoryMotionEval {
    val safeA = amplitudeM.coerceIn(0.2, 2.5)
    val safeW = baseOmegaRadPerS.coerceIn(0.5, 10.0)
    val kOverM = safeW * safeW
    val alpha = when (kind) {
      RestoringKindPreset.IDEAL_SHM -> 0.0
      RestoringKindPreset.HARDENING -> 0.65 * kOverM
      RestoringKindPreset.SOFTENING -> -0.18 * kOverM
    }
    // Deterministic symplectic Velocity Verlet rollout (pure unit-mass oscillator)
    val tWindow = 6.0
    val dt = 0.01
    val steps = (tWindow / dt).toInt()
    var x = safeA; var v = 0.0
    fun acc(pos: Double): Double = -kOverM * pos - alpha * pos * pos * pos
    val pts = ArrayList<Pair<Double, Double>>(steps / 3 + 2)
    pts.add(0.0 to x)
    var xEval = x; var aEval = acc(x)
    val evalIdx = (evalTimeS.coerceIn(0.0, tWindow) / dt).toInt()
    for (i in 1..steps) {
      val a0 = acc(x)
      val xN = (x + v * dt + 0.5 * a0 * dt * dt).coerceIn(-safeA * 1.6, safeA * 1.6)
      val a1 = acc(xN)
      val vN = v + 0.5 * (a0 + a1) * dt
      x = xN; v = vN
      if (i == evalIdx) { xEval = x; aEval = a1 }
      if (i % 3 == 0) pts.add((i * dt) to x)
    }
    return OscillatoryMotionEval(
      kind = kind,
      amplitudeM = safeA,
      baseOmegaRadPerS = safeW,
      isIdealShm = kind == RestoringKindPreset.IDEAL_SHM,
      currentTimeS = evalTimeS.coerceIn(0.0, tWindow),
      currentDisplacementM = xEval,
      restoringForcePerKg = aEval,
      timeCurveToX = pts,
      scopeNote = "To-and-fro motion about a stable equilibrium driven by a restoring force. Ideal SHM is the special linear case F = −kx; nonlinear hardening/softening terms remain oscillatory with amplitude-dependent period.",
    )
  }

  // ---- W3: Amplitude, period and frequency ----
  fun evaluateAmpPeriodFreq(
    amplitudeM: Double = 1.2,
    periodS: Double = 2.0,
  ): AmpPeriodFreqEval {
    val safeA = amplitudeM.coerceIn(0.1, 4.0)
    val safeT = periodS.coerceIn(0.25, 8.0)
    val f = 1.0 / safeT
    val omega = 2.0 * PI * f
    val tWindow = 6.0
    val pts = (0..120).map { i ->
      val t = tWindow * i / 120.0
      t to safeA * cos(omega * t)
    }
    return AmpPeriodFreqEval(
      amplitudeM = safeA,
      periodS = safeT,
      frequencyHz = f,
      angularFrequencyRadPerS = omega,
      periodMs = safeT * 1_000.0,
      timeCurveToX = pts,
      scopeNote = "Exact SI relations: f = 1/T (Hz), ω = 2πf = 2π/T (rad/s). Increasing amplitude scales vertical height only; changing period or frequency stretches or compresses time.",
    )
  }

  // ---- W4: Angular frequency and phase ----
  fun evaluateAngularFreqPhase(
    angularFrequencyRadPerS: Double = 2.0 * PI * 0.5,
    phase1Rad: Double = 0.0,
    phase2Rad: Double = PI / 2.0,
  ): AngularFreqPhaseEval {
    val omega = angularFrequencyRadPerS.coerceIn(0.5, 12.0)
    val f = omega / (2.0 * PI)
    val period = 2.0 * PI / omega
    val rawDiff = phase2Rad - phase1Rad
    // Wrap into [-π, π]
    var wrapped = (rawDiff + PI) % (2.0 * PI)
    if (wrapped < 0.0) wrapped += 2.0 * PI
    wrapped -= PI
    val label = when {
      abs(wrapped) < 0.04 -> "IN PHASE"
      abs(abs(wrapped) - PI) < 0.06 -> "ANTIPHASE (π)"
      wrapped > 0.0 -> "WAVE 2 LEADS"
      else -> "WAVE 2 LAGS"
    }
    val tWindow = max(4.0, period * 2.5).coerceAtMost(8.0)
    val w1 = (0..120).map { i -> val t = tWindow * i / 120.0; t to cos(omega * t + phase1Rad) }
    val w2 = (0..120).map { i -> val t = tWindow * i / 120.0; t to cos(omega * t + phase2Rad) }
    return AngularFreqPhaseEval(
      angularFrequencyRadPerS = omega,
      frequencyHz = f,
      periodS = period,
      phase1Rad = phase1Rad,
      phase2Rad = phase2Rad,
      phaseDiffRad = rawDiff,
      wrappedPhaseDiffRad = wrapped,
      wrappedPhaseDiffDeg = Math.toDegrees(wrapped),
      leadLagLabel = label,
      wave1Points = w1,
      wave2Points = w2,
      scopeNote = "Phase θ(t) = ωt + φ determines oscillation state modulo 2π. Positive Δφ = φ₂ − φ₁ (wrapped to [−π, π]) means wave 2 reaches its peak earlier (leads).",
    )
  }

  // ---- W6–W9: SHM displacement, velocity, acceleration & force (reuses OscillationEngine) ----
  fun evaluateShmKinematics(
    massKg: Double = 1.0,
    springConstantNPerM: Double = 16.0,
    amplitudeM: Double = 1.0,
    initialPhaseRad: Double = 0.0,
    evalTimeS: Double = 0.35,
  ): ShmKinematicsEval {
    val m = massKg.coerceIn(0.2, 10.0)
    val k = springConstantNPerM.coerceIn(1.0, 100.0)
    val amp = amplitudeM.coerceIn(0.1, 2.5)
    val omega = sqrt(k / m)
    val x0 = amp * cos(initialPhaseRad)
    val v0 = -amp * omega * sin(initialPhaseRad)
    // Directly reuse the accepted EF/Wave OscillationEngine closed-form analytical state!
    val params = ShmParameters(
      mass = m,
      springConstant = k,
      initialDisplacement = x0,
      initialVelocity = v0,
    )
    val engine = OscillationEngine(params)
    val period = engine.periodSeconds
    val freq = engine.frequencyHz
    val tEval = evalTimeS.coerceIn(0.0, max(period * 2.0, 4.0))
    val state = engine.analyticalStateAt(tEval)
    val x = state.displacement
    val v = state.velocity
    val a = engine.accelerationAt(x)
    val force = -k * x
    val vMax = amp * omega
    val aMax = amp * omega * omega
    val fMax = k * amp
    val vIdentity = omega * sqrt((amp * amp - x * x).coerceAtLeast(0.0))

    val tWin = max(period * 2.0, 2.0).coerceAtMost(8.0)
    val xs = ArrayList<Pair<Double, Double>>(101)
    val vs = ArrayList<Pair<Double, Double>>(101)
    val acs = ArrayList<Pair<Double, Double>>(101)
    val fs = ArrayList<Pair<Double, Double>>(101)
    for (i in 0..100) {
      val t = tWin * i / 100.0
      val st = engine.analyticalStateAt(t)
      val ac = engine.accelerationAt(st.displacement)
      xs.add(t to st.displacement)
      vs.add(t to st.velocity)
      acs.add(t to ac)
      fs.add(t to (-k * st.displacement))
    }
    val forceLine = listOf(-amp to (k * amp), 0.0 to 0.0, amp to (-k * amp))
    val ellipse = (0..64).map { i ->
      val th = 2.0 * PI * i / 64.0
      (amp * cos(th)) to (-vMax * sin(th))
    }
    return ShmKinematicsEval(
      massKg = m,
      springConstantNPerM = k,
      amplitudeM = amp,
      omegaRadPerS = omega,
      periodS = period,
      frequencyHz = freq,
      initialPhaseRad = initialPhaseRad,
      evalTimeS = tEval,
      displacementM = x,
      velocityMPerS = v,
      accelerationMPerS2 = a,
      restoringForceN = force,
      maxSpeedMPerS = vMax,
      maxAccelerationMPerS2 = aMax,
      maxForceN = fMax,
      speedIdentityCheckMPerS = vIdentity,
      timeToX = xs,
      timeToV = vs,
      timeToA = acs,
      timeToF = fs,
      xToForceLine = forceLine,
      xToVelocityEllipse = ellipse,
      scopeNote = "Reuses OscillationEngine (mẍ = −kx): x = A cos(ωt+φ), v = −Aω sin(ωt+φ), a = −ω²x, F = −kx. Valid for small-amplitude linear elastic restoring force with zero damping.",
    )
  }
}
