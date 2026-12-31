package com.example.physics.waves

import com.example.physics.wavepropagation.WavePropagationDirection
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.sqrt

// ---- DTOs & Presets for CI-14 W10–W12, W22–W26, W39 ----

enum class SpringArrangementPreset(val label: String) {
  SINGLE("Single Spring"),
  SERIES("Series (k₁, k₂)"),
  PARALLEL("Parallel (k₁, k₂)"),
}

data class ShmEnergyEval(
  val massKg: Double,
  val springConstantNPerM: Double,
  val amplitudeM: Double,
  val evalTimeS: Double,
  val omegaRadPerS: Double,
  val periodS: Double,
  val displacementM: Double,
  val velocityMPerS: Double,
  val kineticEnergyJ: Double,
  val potentialEnergyJ: Double,
  val totalEnergyJ: Double,
  val maxEnergyJ: Double,
  val timeToKE: List<Pair<Double, Double>>,
  val timeToPE: List<Pair<Double, Double>>,
  val timeToTE: List<Pair<Double, Double>>,
  val xToPE: List<Pair<Double, Double>>,
  val xToKE: List<Pair<Double, Double>>,
  val scopeNote: String,
)

data class MassSpringSystemEval(
  val arrangement: SpringArrangementPreset,
  val massKg: Double,
  val k1NPerM: Double,
  val k2NPerM: Double,
  val effectiveK: Double,
  val amplitudeM: Double,
  val omegaRadPerS: Double,
  val frequencyHz: Double,
  val periodS: Double,
  val evalTimeS: Double,
  val displacementM: Double,
  val velocityMPerS: Double,
  val timeToX: List<Pair<Double, Double>>,
  val scopeNote: String,
)

data class VerticalSpringEval(
  val massKg: Double,
  val springConstantNPerM: Double,
  val gravityMPerS2: Double,
  val staticExtensionM: Double,
  val amplitudeM: Double,
  val omegaRadPerS: Double,
  val periodS: Double,
  val periodHorizontalRefS: Double,
  val evalTimeS: Double,
  val dispFromEquilibriumM: Double,
  val totalExtensionM: Double,
  val springForceN: Double,
  val weightN: Double,
  val netForceN: Double,
  val totalEnergyShiftedJ: Double,
  val timeToTotalExt: List<Pair<Double, Double>>,
  val scopeNote: String,
)

data class DampedRegimeEval(
  val modeName: String,
  val massKg: Double,
  val springConstantNPerM: Double,
  val dampingB: Double,
  val zeta: Double,
  val gammaPerS: Double,
  val omega0RadPerS: Double,
  val omegaDRadPerS: Double,
  val regime: DampingRegime,
  val slowRootPerS: Double?,
  val fastRootPerS: Double?,
  val initialDispM: Double,
  val initialVelMPerS: Double,
  val timeWindowS: Double,
  val curveMain: List<Pair<Double, Double>>,
  val curveEnvPos: List<Pair<Double, Double>>,
  val curveEnvNeg: List<Pair<Double, Double>>,
  val curveRefCritical: List<Pair<Double, Double>>,
  val curveRefCompanion: List<Pair<Double, Double>>,
  val companionLabel: String,
  val curveMechanicalEnergy: List<Pair<Double, Double>>,
  val scopeNote: String,
)

data class LogDecrementEval(
  val massKg: Double,
  val springConstantNPerM: Double,
  val dampingB: Double,
  val zeta: Double,
  val gammaPerS: Double,
  val dampedPeriodS: Double,
  val logDecrementDelta: Double,
  val recoveredZetaFromPeaks: Double,
  val cyclesToHalfAmp: Double,
  val peakPoints: List<Pair<Double, Double>>,
  val curveX: List<Pair<Double, Double>>,
  val curveEnvPos: List<Pair<Double, Double>>,
  val curveEnvNeg: List<Pair<Double, Double>>,
  val scopeNote: String,
)

data class QualityFactorEval(
  val massKg: Double,
  val springConstantNPerM: Double,
  val dampingB: Double,
  val zeta: Double,
  val omega0RadPerS: Double,
  val qualityFactorQ: Double,
  val bandwidthDeltaOmega: Double,
  val fractionalEnergyLossPerCycle: Double,
  val amplitudeDecayCurve: List<Pair<Double, Double>>,
  val resonanceBandwidthCurve: List<Pair<Double, Double>>,
  val scopeNote: String,
)

data class ProgressiveWaveEval(
  val amplitudeM: Double,
  val wavelengthM: Double,
  val frequencyHz: Double,
  val waveNumberRadPerM: Double,
  val angularFrequencyRadPerS: Double,
  val periodS: Double,
  val waveSpeedMPerS: Double,
  val signedVelocityMPerS: Double,
  val direction: WavePropagationDirection,
  val evalTimeS: Double,
  val maxParticleSpeedMPerS: Double,
  val trackedCrestXM: Double,
  val probe1XM: Double,
  val probe2XM: Double,
  val probe1YM: Double,
  val probe2YM: Double,
  val wrappedPhaseDiffRad: Double,
  val spatialProfile: List<Pair<Double, Double>>,
  val probe1History: List<Pair<Double, Double>>,
  val scopeNote: String,
)

/**
 * Pure Kotlin/JVM facade covering CI-14 **`W10–W12`**, **`W22–W26`**, and **`W39`**.
 * Reuses [OscillationEngine], [DampedOscillatorEngine], [ResonanceAnalyzer], and
 * [WavePropagationEngine] directly with zero Android/Compose dependencies.
 */
object OscillationSystemsCi14Facade {

  private const val G0 = 9.80665

  // ---- W10: Energy in SHM ----
  fun evaluateShmEnergy(
    massKg: Double = 1.0,
    springConstantNPerM: Double = 16.0,
    amplitudeM: Double = 1.0,
    evalTimeS: Double = 0.25,
  ): ShmEnergyEval {
    val m = massKg.coerceIn(0.2, 10.0)
    val k = springConstantNPerM.coerceIn(1.0, 100.0)
    val amp = amplitudeM.coerceIn(0.1, 2.5)
    val engine = OscillationEngine(ShmParameters(m, k, initialDisplacement = amp, initialVelocity = 0.0))
    val period = engine.periodSeconds
    val tEval = evalTimeS.coerceIn(0.0, max(period * 2.0, 3.0))
    val st = engine.analyticalStateAt(tEval)
    val ke = 0.5 * m * st.velocity * st.velocity
    val pe = 0.5 * k * st.displacement * st.displacement
    val te = engine.initialTotalEnergy

    val tWin = max(period * 2.0, 2.0).coerceAtMost(8.0)
    val kePts = ArrayList<Pair<Double, Double>>(81)
    val pePts = ArrayList<Pair<Double, Double>>(81)
    val tePts = ArrayList<Pair<Double, Double>>(81)
    for (i in 0..80) {
      val t = tWin * i / 80.0
      val s = engine.analyticalStateAt(t)
      val eK = 0.5 * m * s.velocity * s.velocity
      val eP = 0.5 * k * s.displacement * s.displacement
      kePts.add(t to eK)
      pePts.add(t to eP)
      tePts.add(t to (eK + eP))
    }
    val xPe = (0..40).map { i ->
      val x = -amp + 2.0 * amp * i / 40.0
      x to (0.5 * k * x * x)
    }
    val xKe = xPe.map { (x, p) -> x to max(0.0, te - p) }
    return ShmEnergyEval(
      massKg = m,
      springConstantNPerM = k,
      amplitudeM = amp,
      evalTimeS = tEval,
      omegaRadPerS = engine.omega0,
      periodS = period,
      displacementM = st.displacement,
      velocityMPerS = st.velocity,
      kineticEnergyJ = ke,
      potentialEnergyJ = pe,
      totalEnergyJ = ke + pe,
      maxEnergyJ = te,
      timeToKE = kePts,
      timeToPE = pePts,
      timeToTE = tePts,
      xToPE = xPe,
      xToKE = xKe,
      scopeNote = "Reuses OscillationEngine: K(t) = ½mv², U(t) = ½kx², E = K + U = ½kA² conserved in ideal undamped SHM. Energy oscillates at 2ω between kinetic and elastic forms.",
    )
  }

  // ---- W11: Mass-spring systems ----
  fun evaluateMassSpringSystem(
    arrangement: SpringArrangementPreset = SpringArrangementPreset.PARALLEL,
    massKg: Double = 1.5,
    k1NPerM: Double = 12.0,
    k2NPerM: Double = 24.0,
    amplitudeM: Double = 0.8,
    evalTimeS: Double = 0.35,
  ): MassSpringSystemEval {
    val m = massKg.coerceIn(0.2, 10.0)
    val k1 = k1NPerM.coerceIn(2.0, 80.0)
    val k2 = k2NPerM.coerceIn(2.0, 80.0)
    val amp = amplitudeM.coerceIn(0.1, 2.0)
    val kEff = when (arrangement) {
      SpringArrangementPreset.SINGLE -> k1
      SpringArrangementPreset.SERIES -> (k1 * k2) / (k1 + k2)
      SpringArrangementPreset.PARALLEL -> k1 + k2
    }
    val engine = OscillationEngine(ShmParameters(m, kEff, initialDisplacement = amp, initialVelocity = 0.0))
    val tEval = evalTimeS.coerceIn(0.0, 6.0)
    val st = engine.analyticalStateAt(tEval)
    val tWin = max(engine.periodSeconds * 2.5, 3.0).coerceAtMost(8.0)
    val pts = (0..80).map { i ->
      val t = tWin * i / 80.0
      t to engine.analyticalStateAt(t).displacement
    }
    return MassSpringSystemEval(
      arrangement = arrangement,
      massKg = m,
      k1NPerM = k1,
      k2NPerM = k2,
      effectiveK = kEff,
      amplitudeM = amp,
      omegaRadPerS = engine.omega0,
      frequencyHz = engine.frequencyHz,
      periodS = engine.periodSeconds,
      evalTimeS = tEval,
      displacementM = st.displacement,
      velocityMPerS = st.velocity,
      timeToX = pts,
      scopeNote = "Ideal massless Hookean springs (no damping) reusing OscillationEngine with k_eff: single k₁, series k₁k₂/(k₁+k₂), parallel k₁+k₂. Period T = 2π√(m/k_eff).",
    )
  }

  // ---- W12: Vertical spring oscillations ----
  fun evaluateVerticalSpring(
    massKg: Double = 1.2,
    springConstantNPerM: Double = 24.0,
    amplitudeM: Double = 0.25,
    gravityMPerS2: Double = G0,
    evalTimeS: Double = 0.3,
  ): VerticalSpringEval {
    val m = massKg.coerceIn(0.2, 8.0)
    val k = springConstantNPerM.coerceIn(5.0, 100.0)
    val amp = amplitudeM.coerceIn(0.05, 1.0)
    val g = gravityMPerS2.coerceIn(1.6, 25.0)
    val xEq = (m * g) / k
    val engine = OscillationEngine(ShmParameters(m, k, initialDisplacement = amp, initialVelocity = 0.0))
    val tEval = evalTimeS.coerceIn(0.0, 6.0)
    val st = engine.analyticalStateAt(tEval)
    val totalExt = xEq + st.displacement // positive downward
    val springF = k * totalExt
    val weight = m * g
    val netF = weight - springF // downward positive = -k * y
    val tWin = max(engine.periodSeconds * 2.5, 2.5).coerceAtMost(8.0)
    val pts = (0..80).map { i ->
      val t = tWin * i / 80.0
      t to (xEq + engine.analyticalStateAt(t).displacement)
    }
    return VerticalSpringEval(
      massKg = m,
      springConstantNPerM = k,
      gravityMPerS2 = g,
      staticExtensionM = xEq,
      amplitudeM = amp,
      omegaRadPerS = engine.omega0,
      periodS = engine.periodSeconds,
      periodHorizontalRefS = engine.periodSeconds,
      evalTimeS = tEval,
      dispFromEquilibriumM = st.displacement,
      totalExtensionM = totalExt,
      springForceN = springF,
      weightN = weight,
      netForceN = netF,
      totalEnergyShiftedJ = engine.initialTotalEnergy,
      timeToTotalExt = pts,
      scopeNote = "Gravity shifts the equilibrium downward by static sag x_eq = mg/k without changing period T = 2π√(m/k). Measured from x_eq, net force F_net = −k(x − x_eq) gives pure SHM.",
    )
  }

  // ---- W22, W23, W24: Damped regime labs reusing DampedOscillatorEngine ----
  fun evaluateDampedRegime(
    targetRegime: DampingRegime,
    massKg: Double = 1.0,
    springConstantNPerM: Double = 16.0,
    zetaInput: Double = when (targetRegime) {
      DampingRegime.UNDERDAMPED -> 0.18
      DampingRegime.CRITICALLY_DAMPED -> 1.0
      DampingRegime.OVERDAMPED -> 1.8
    },
    initialDispM: Double = 1.0,
    initialVelMPerS: Double = 0.0,
  ): DampedRegimeEval {
    val m = massKg.coerceIn(0.2, 10.0)
    val k = springConstantNPerM.coerceIn(1.0, 100.0)
    val w0 = sqrt(k / m)
    val zeta = when (targetRegime) {
      DampingRegime.UNDERDAMPED -> zetaInput.coerceIn(0.02, 0.92)
      DampingRegime.CRITICALLY_DAMPED -> 1.0
      DampingRegime.OVERDAMPED -> zetaInput.coerceIn(1.08, 4.0)
    }
    val b = 2.0 * zeta * sqrt(k * m)
    val bCrit = 2.0 * sqrt(k * m)
    val bComp = when (targetRegime) {
      DampingRegime.UNDERDAMPED -> 1.0 * bCrit
      DampingRegime.CRITICALLY_DAMPED -> 0.35 * bCrit
      DampingRegime.OVERDAMPED -> 0.35 * bCrit
    }
    val compLabel = if (targetRegime == DampingRegime.UNDERDAMPED) "Critical (ζ = 1)" else "Underdamped (ζ = 0.35)"

    val shm = ShmParameters(m, k, initialDispM.coerceIn(-2.0, 2.0), initialVelMPerS.coerceIn(-8.0, 8.0))
    val mainEngine = DampedOscillatorEngine(DampedOscillatorParameters(shm, b))
    val critEngine = DampedOscillatorEngine(DampedOscillatorParameters(shm, bCrit))
    val compEngine = DampedOscillatorEngine(DampedOscillatorParameters(shm, bComp))

    val tWin = when (targetRegime) {
      DampingRegime.UNDERDAMPED -> (6.0 * (2.0 * PI / w0)).coerceIn(3.0, 12.0)
      DampingRegime.CRITICALLY_DAMPED -> (6.0 / w0).coerceIn(2.0, 8.0)
      DampingRegime.OVERDAMPED -> (8.0 * zeta / w0).coerceIn(3.0, 14.0)
    }

    val mainPts = ArrayList<Pair<Double, Double>>(101)
    val envPos = ArrayList<Pair<Double, Double>>(101)
    val envNeg = ArrayList<Pair<Double, Double>>(101)
    val critPts = ArrayList<Pair<Double, Double>>(101)
    val compPts = ArrayList<Pair<Double, Double>>(101)
    val ePts = ArrayList<Pair<Double, Double>>(101)
    val ampEnv0 = sqrt(shm.initialDisplacement * shm.initialDisplacement +
      ((shm.initialVelocity + mainEngine.gamma * shm.initialDisplacement) /
        max(1e-3, mainEngine.dampedAngularFrequency)).let { if (targetRegime == DampingRegime.UNDERDAMPED) it * it else 0.0 })

    for (i in 0..100) {
      val t = tWin * i / 100.0
      val st = mainEngine.analyticalStateAt(t)
      mainPts.add(t to st.displacement)
      val e = ampEnv0 * exp(-mainEngine.gamma * t)
      envPos.add(t to e)
      envNeg.add(t to -e)
      critPts.add(t to critEngine.analyticalStateAt(t).displacement)
      compPts.add(t to compEngine.analyticalStateAt(t).displacement)
      ePts.add(t to (0.5 * m * st.velocity * st.velocity + 0.5 * k * st.displacement * st.displacement))
    }

    val (r1, r2) = if (mainEngine.regime == DampingRegime.OVERDAMPED) {
      val beta = sqrt(max(0.0, mainEngine.gamma * mainEngine.gamma - w0 * w0))
      val fast = -mainEngine.gamma - beta
      val slow = (w0 * w0) / fast
      slow to fast
    } else if (mainEngine.regime == DampingRegime.CRITICALLY_DAMPED) {
      -w0 to -w0
    } else {
      null to null
    }

    val note = when (targetRegime) {
      DampingRegime.UNDERDAMPED -> "Reuses DampedOscillatorEngine (ζ < 1): oscillates at ω_d = ω₀√(1−ζ²) inside exponential envelope ±A₀e^(−γt)."
      DampingRegime.CRITICALLY_DAMPED -> "Reuses DampedOscillatorEngine (ζ = 1): fastest non-oscillatory return to equilibrium without overshoot (from rest)."
      DampingRegime.OVERDAMPED -> "Reuses DampedOscillatorEngine (ζ > 1): two real negative roots r₁, r₂ decay slower than critical damping."
    }
    return DampedRegimeEval(
      modeName = targetRegime.label,
      massKg = m,
      springConstantNPerM = k,
      dampingB = b,
      zeta = mainEngine.dampingRatio,
      gammaPerS = mainEngine.gamma,
      omega0RadPerS = w0,
      omegaDRadPerS = mainEngine.dampedAngularFrequency,
      regime = mainEngine.regime,
      slowRootPerS = r1,
      fastRootPerS = r2,
      initialDispM = shm.initialDisplacement,
      initialVelMPerS = shm.initialVelocity,
      timeWindowS = tWin,
      curveMain = mainPts,
      curveEnvPos = envPos,
      curveEnvNeg = envNeg,
      curveRefCritical = critPts,
      curveRefCompanion = compPts,
      companionLabel = compLabel,
      curveMechanicalEnergy = ePts,
      scopeNote = note,
    )
  }

  // ---- W25: Logarithmic decrement ----
  fun evaluateLogDecrement(
    massKg: Double = 1.0,
    springConstantNPerM: Double = 16.0,
    zeta: Double = 0.12,
  ): LogDecrementEval {
    val m = massKg.coerceIn(0.2, 10.0)
    val k = springConstantNPerM.coerceIn(1.0, 100.0)
    val z = zeta.coerceIn(0.02, 0.70)
    val b = 2.0 * z * sqrt(k * m)
    val engine = DampedOscillatorEngine(DampedOscillatorParameters(ShmParameters(m, k, 1.0, 0.0), b))
    val td = (2.0 * PI) / engine.dampedAngularFrequency
    val delta = (2.0 * PI * z) / sqrt(1.0 - z * z)
    val peaks = (0..5).map { n ->
      val t = n * td
      t to engine.analyticalStateAt(t).displacement
    }
    val deltaSample = if (peaks[0].second > 0.0 && peaks[1].second > 0.0) {
      ln(peaks[0].second / peaks[1].second)
    } else delta
    val zRecovered = deltaSample / sqrt(4.0 * PI * PI + deltaSample * deltaSample)
    val nHalf = ln(2.0) / delta
    val tWin = td * 5.2
    val xPts = ArrayList<Pair<Double, Double>>(101)
    val envP = ArrayList<Pair<Double, Double>>(101)
    val envN = ArrayList<Pair<Double, Double>>(101)
    val amp0 = 1.0 / sqrt(1.0 - z * z)
    for (i in 0..100) {
      val t = tWin * i / 100.0
      xPts.add(t to engine.analyticalStateAt(t).displacement)
      val e = amp0 * exp(-engine.gamma * t)
      envP.add(t to e)
      envN.add(t to -e)
    }
    return LogDecrementEval(
      massKg = m,
      springConstantNPerM = k,
      dampingB = b,
      zeta = z,
      gammaPerS = engine.gamma,
      dampedPeriodS = td,
      logDecrementDelta = delta,
      recoveredZetaFromPeaks = zRecovered,
      cyclesToHalfAmp = nHalf,
      peakPoints = peaks,
      curveX = xPts,
      curveEnvPos = envP,
      curveEnvNeg = envN,
      scopeNote = "Reuses DampedOscillatorEngine (underdamped 0 < ζ < 1). Logarithmic decrement δ = ln(xₙ / xₙ₊₁) = 2πζ/√(1−ζ²) recovers ζ = δ/√(4π²+δ²).",
    )
  }

  // ---- W26: Quality factor ----
  fun evaluateQualityFactor(
    massKg: Double = 1.0,
    springConstantNPerM: Double = 16.0,
    zeta: Double = 0.08,
  ): QualityFactorEval {
    val m = massKg.coerceIn(0.2, 10.0)
    val k = springConstantNPerM.coerceIn(1.0, 100.0)
    val z = zeta.coerceIn(0.02, 0.8)
    val b = 2.0 * z * sqrt(k * m)
    val params = DampedOscillatorParameters(ShmParameters(m, k, 1.0, 0.0), b)
    val engine = DampedOscillatorEngine(params)
    val analyzer = ResonanceAnalyzer(params, forceAmplitude = 10.0)
    val w0 = params.omega0
    val q = 1.0 / (2.0 * z)
    val bw = w0 / q
    val fracLoss = 1.0 - exp(-2.0 * PI / q)

    val tWin = ((2.0 * PI / w0) * max(4.0, q * 0.9)).coerceAtMost(18.0)
    val decayPts = (0..100).map { i ->
      val t = tWin * i / 100.0
      t to engine.analyticalStateAt(t).displacement
    }
    val wMax = w0 * 2.2
    val bwPts = (1..80).map { i ->
      val w = wMax * i / 80.0
      val resp = analyzer.evaluateAt(w)
      val amp = (resp as? SteadyStateResponse.Bounded)?.amplitude ?: 0.0
      (w / w0) to amp
    }
    return QualityFactorEval(
      massKg = m,
      springConstantNPerM = k,
      dampingB = b,
      zeta = z,
      omega0RadPerS = w0,
      qualityFactorQ = q,
      bandwidthDeltaOmega = bw,
      fractionalEnergyLossPerCycle = fracLoss,
      amplitudeDecayCurve = decayPts,
      resonanceBandwidthCurve = bwPts,
      scopeNote = "Convention: Q = ω₀/(2γ) = 1/(2ζ) = √(km)/b. High Q means slow decay and sharp bandwidth Δω = ω₀/Q. Note: 2πE/|ΔE| ≈ Q holds strictly in the high-Q limit.",
    )
  }

  // ---- W39: Progressive waves (reusing WavePropagationEngine) ----
  fun evaluateProgressiveWave(
    amplitudeM: Double = 0.8,
    wavelengthM: Double = 4.0,
    frequencyHz: Double = 0.5,
    direction: WavePropagationDirection = WavePropagationDirection.RIGHT,
    evalTimeS: Double = 0.4,
    probe1XM: Double = 1.0,
    probe2XM: Double = 2.5,
  ): ProgressiveWaveEval {
    val params = WavePropagationParameters(
      amplitudeM = amplitudeM.coerceIn(0.1, 1.8),
      wavelengthM = wavelengthM.coerceIn(1.0, 10.0),
      frequencyHz = frequencyHz.coerceIn(0.15, 2.5),
      initialPhaseRad = 0.0,
      direction = direction,
    )
    val engine = WavePropagationEngine(params)
    val tEval = evalTimeS.coerceIn(0.0, 10.0)
    val xSpan = 10.0
    val profile = engine.sampleProfile(0.0, xSpan, sampleCount = 100, tSeconds = tEval)
    val p1 = engine.evaluateParticle(probe1XM.coerceIn(0.0, xSpan), tEval)
    val p2 = engine.evaluateParticle(probe2XM.coerceIn(0.0, xSpan), tEval)
    val phaseCmp = engine.comparePhase(p1.positionXM, p2.positionXM)
    val hist = engine.sampleParticleHistory(p1.positionXM, 0.0, params.periodSeconds * 2.0, sampleCount = 80)
    return ProgressiveWaveEval(
      amplitudeM = params.amplitudeM,
      wavelengthM = params.wavelengthM,
      frequencyHz = params.frequencyHz,
      waveNumberRadPerM = params.waveNumberRadPerM,
      angularFrequencyRadPerS = params.angularFrequencyRadPerS,
      periodS = params.periodSeconds,
      waveSpeedMPerS = params.waveSpeedMPerS,
      signedVelocityMPerS = params.signedWaveVelocityMPerS,
      direction = direction,
      evalTimeS = tEval,
      maxParticleSpeedMPerS = params.maxParticleSpeedMPerS,
      trackedCrestXM = engine.trackedCrestPosition(0.0, xSpan, tEval),
      probe1XM = p1.positionXM,
      probe2XM = p2.positionXM,
      probe1YM = p1.displacementYM,
      probe2YM = p2.displacementYM,
      wrappedPhaseDiffRad = phaseCmp.wrappedPhaseDiffRad,
      spatialProfile = profile.map { it.xM to it.yM },
      probe1History = hist.map { it.tSeconds to it.yM },
      scopeNote = "Reuses WavePropagationEngine: y(x,t) = A sin(kx ∓ ωt). The crest advances at phase speed v = fλ = ω/k while each medium particle oscillates vertically in place at peak speed Aω.",
    )
  }
}
