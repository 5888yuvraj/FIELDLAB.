package com.example.physics.waves

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

// ---- DTOs & Presets for CI-14 Driven, Parametric, Nonlinear & Chaotic Oscillations (W29–W35) ----

data class ResonanceCurvesEval(
  val massKg: Double,
  val springConstantNPerM: Double,
  val forceAmplitudeN: Double,
  val zeta: Double,
  val omega0RadPerS: Double,
  val resonanceOmegaRadPerS: Double?,
  val peakAmplitudeM: Double?,
  val staticAmplitudeM: Double,
  val bandwidthDeltaOmega: Double,
  val primaryCurve: List<Pair<Double, Double>>, // (ω/ω₀, A/A_static)
  val lowDampCurve: List<Pair<Double, Double>>,
  val highDampCurve: List<Pair<Double, Double>>,
  val scopeNote: String,
)

data class ForcedPhaseEval(
  val massKg: Double,
  val springConstantNPerM: Double,
  val zeta: Double,
  val driveRatio: Double, // ω / ω₀
  val omega0RadPerS: Double,
  val driveOmegaRadPerS: Double,
  val phaseLagRad: Double,
  val phaseLagDeg: Double,
  val amplitudeM: Double,
  val regimeLabel: String,
  val ratioToPhaseDegCurve: List<Pair<Double, Double>>,
  val timeToForceNorm: List<Pair<Double, Double>>,
  val timeToDispNorm: List<Pair<Double, Double>>,
  val scopeNote: String,
)

data class MechanicalImpedanceEval(
  val massKg: Double,
  val springConstantNPerM: Double,
  val dampingB: Double,
  val driveOmegaRadPerS: Double,
  val forceAmplitudeN: Double,
  val resistanceR: Double,
  val massReactance: Double,
  val springReactance: Double,
  val netReactance: Double,
  val impedanceMag: Double,
  val impedancePhaseDeg: Double,
  val velocityAmpMPerS: Double,
  val avgPowerW: Double,
  val ratioToImpedanceMag: List<Pair<Double, Double>>,
  val ratioToAvgPower: List<Pair<Double, Double>>,
  val scopeNote: String,
)

data class ParametricResonanceEval(
  val omega0RadPerS: Double,
  val pumpRatio: Double, // ω_p / ω₀
  val modulationDepthH: Double,
  val dampingZeta: Double,
  val monodromyTrace: Double,
  val isUnstable: Boolean,
  val maxGrowthFactor: Double,
  val timeToX: List<Pair<Double, Double>>,
  val stabilityGrid: List<Triple<Double, Double, Boolean>>, // (pumpRatio, h, unstable)
  val scopeNote: String,
)

data class NonlinearOscEval(
  val omega0RadPerS: Double,
  val betaCubic: Double,
  val amplitudeM: Double,
  val linearPeriodS: Double,
  val estimatedNonlinearPeriodS: Double,
  val periodRatio: Double,
  val energyDriftRel: Double,
  val timeToXNonlinear: List<Pair<Double, Double>>,
  val timeToXLinear: List<Pair<Double, Double>>,
  val phasePortrait: List<Pair<Double, Double>>,
  val scopeNote: String,
)

enum class DuffingKindPreset(val label: String, val alpha: Double, val beta: Double) {
  HARDENING("Hardening (β > 0)", 1.0, 1.0),
  SOFTENING("Softening (β < 0)", 1.0, -0.22),
  DOUBLE_WELL("Double-Well (α < 0)", -1.0, 1.0),
}

data class DuffingOscEval(
  val kind: DuffingKindPreset,
  val dampingDelta: Double,
  val driveGamma: Double,
  val driveOmega: Double,
  val peakDisplacement: Double,
  val rmsDisplacement: Double,
  val timeToX: List<Pair<Double, Double>>,
  val phasePortrait: List<Pair<Double, Double>>,
  val potentialCurve: List<Pair<Double, Double>>,
  val scopeNote: String,
)

data class ChaoticOscEval(
  val driveGamma: Double,
  val dampingDelta: Double,
  val driveOmega: Double,
  val regimeLabel: String,
  val finalLogSeparation: Double,
  val trajectoryPoints: List<Pair<Double, Double>>, // (x, v)
  val poincarePoints: List<Pair<Double, Double>>,   // stroboscopic (x, v)
  val divergenceCurve: List<Pair<Double, Double>>,  // (t, log10|Δx|)
  val scopeNote: String,
)

/**
 * Pure Kotlin/JVM facade covering CI-14 **`W29–W35`**.
 * Reuses [ResonanceAnalyzer] and [DampedOscillatorParameters] directly for linear frequency
 * response, phase lag, and impedance; uses bounded deterministic RK4/Verlet integrators for
 * parametric, anharmonic, Duffing, and double-well chaotic dynamics. Zero Android/Compose imports.
 */
object DrivenNonlinearCi14Facade {

  // ---- W29: Resonance curves ----
  fun evaluateResonanceCurves(
    massKg: Double = 1.0,
    springConstantNPerM: Double = 16.0,
    forceAmplitudeN: Double = 16.0,
    zeta: Double = 0.25,
  ): ResonanceCurvesEval {
    val m = massKg.coerceIn(0.2, 10.0)
    val k = springConstantNPerM.coerceIn(1.0, 100.0)
    val f0 = forceAmplitudeN.coerceIn(1.0, 100.0)
    val z = zeta.coerceIn(0.08, 1.5)
    val w0 = sqrt(k / m)
    val aStat = f0 / k

    fun buildCurve(zVal: Double): List<Pair<Double, Double>> {
      val b = 2.0 * zVal * sqrt(k * m)
      val params = DampedOscillatorParameters(ShmParameters(m, k, 0.0, 0.0), b)
      val analyzer = ResonanceAnalyzer(params, f0)
      val sweep = analyzer.sweep(FrequencySweepConfig(0.0, w0 * 2.5, 101, SweepSpacing.LINEAR))
      return sweep.samples.map { s ->
        val normA = when (val r = s.response) {
          is SteadyStateResponse.Bounded -> (r.amplitude / aStat).coerceAtMost(8.0)
          is SteadyStateResponse.UnboundedResonance -> 8.0
        }
        (s.angularFrequency / w0) to normA
      }
    }

    val primaryParams = DampedOscillatorParameters(ShmParameters(m, k, 0.0, 0.0), 2.0 * z * sqrt(k * m))
    val summary = ResonanceAnalyzer(primaryParams, f0).analyzeResonance()
    val resOmega = (summary.result as? ResonancePeakResult.NonzeroPeak)?.resonanceFrequency
    val peakAmp = (summary.result as? ResonancePeakResult.NonzeroPeak)?.peakAmplitude
    val bw = 2.0 * z * w0

    return ResonanceCurvesEval(
      massKg = m,
      springConstantNPerM = k,
      forceAmplitudeN = f0,
      zeta = z,
      omega0RadPerS = w0,
      resonanceOmegaRadPerS = resOmega,
      peakAmplitudeM = peakAmp,
      staticAmplitudeM = aStat,
      bandwidthDeltaOmega = bw,
      primaryCurve = buildCurve(z),
      lowDampCurve = buildCurve(0.15),
      highDampCurve = buildCurve(0.75),
      scopeNote = "Reuses ResonanceAnalyzer.sweep(): displacement peak ω_r = ω₀√(1−2ζ²) exists only for 0 < ζ < 1/√2 ≈ 0.707; heavier damping peaks at DC (ω = 0). Half-power width Δω ≈ 2ζω₀.",
    )
  }

  // ---- W30: Phase difference in forced oscillations ----
  fun evaluateForcedPhaseDifference(
    massKg: Double = 1.0,
    springConstantNPerM: Double = 16.0,
    zeta: Double = 0.25,
    driveRatio: Double = 1.0,
  ): ForcedPhaseEval {
    val m = massKg.coerceIn(0.2, 10.0)
    val k = springConstantNPerM.coerceIn(1.0, 100.0)
    val z = zeta.coerceIn(0.05, 1.5)
    val r = driveRatio.coerceIn(0.1, 2.5)
    val w0 = sqrt(k / m)
    val w = r * w0
    val b = 2.0 * z * sqrt(k * m)
    val params = DampedOscillatorParameters(ShmParameters(m, k, 0.0, 0.0), b)
    val analyzer = ResonanceAnalyzer(params, forceAmplitude = 10.0)
    val pt = analyzer.evaluateAt(w) as SteadyStateResponse.Bounded
    val lagDeg = Math.toDegrees(pt.phaseLagRadians)
    val regime = when {
      r < 0.85 -> "STIFFNESS-CONTROLLED (δ < 90°)"
      r <= 1.15 -> "RESONANCE CROSSING (δ ≈ 90°)"
      else -> "MASS-CONTROLLED (δ → 180°)"
    }
    val sweep = analyzer.sweep(FrequencySweepConfig(0.05 * w0, 2.5 * w0, 81))
    val pCurve = sweep.samples.mapNotNull { s ->
      val resp = s.response as? SteadyStateResponse.Bounded ?: return@mapNotNull null
      (s.angularFrequency / w0) to Math.toDegrees(resp.phaseLagRadians)
    }
    val tWin = (2.5 * 2.0 * PI / w).coerceIn(1.5, 10.0)
    val fPts = (0..80).map { i -> val t = tWin * i / 80.0; t to cos(w * t) }
    val xPts = (0..80).map { i -> val t = tWin * i / 80.0; t to cos(w * t - pt.phaseLagRadians) }
    return ForcedPhaseEval(
      massKg = m,
      springConstantNPerM = k,
      zeta = z,
      driveRatio = r,
      omega0RadPerS = w0,
      driveOmegaRadPerS = w,
      phaseLagRad = pt.phaseLagRadians,
      phaseLagDeg = lagDeg,
      amplitudeM = pt.amplitude,
      regimeLabel = regime,
      ratioToPhaseDegCurve = pCurve,
      timeToForceNorm = fPts,
      timeToDispNorm = xPts,
      scopeNote = "Reuses ResonanceAnalyzer: δ(ω) = atan2(bω, k − mω²) ∈ [0, π]. Displacement lags driving force by exactly 90° (π/2) at ω = ω₀ regardless of damping.",
    )
  }

  // ---- W31: Mechanical impedance Z(ω) = b + i(mω − k/ω) ----
  fun evaluateMechanicalImpedance(
    massKg: Double = 1.0,
    springConstantNPerM: Double = 16.0,
    dampingB: Double = 2.0,
    driveOmegaRadPerS: Double = 4.0,
    forceAmplitudeN: Double = 12.0,
  ): MechanicalImpedanceEval {
    val m = massKg.coerceIn(0.2, 10.0)
    val k = springConstantNPerM.coerceIn(1.0, 100.0)
    val b = dampingB.coerceIn(0.2, 20.0)
    val f0 = forceAmplitudeN.coerceIn(1.0, 80.0)
    val w0 = sqrt(k / m)
    val w = driveOmegaRadPerS.coerceIn(0.3, w0 * 3.0)
    val xMass = m * w
    val xSpring = -k / w
    val xNet = xMass + xSpring
    val zMag = hypot(b, xNet)
    val phiDeg = Math.toDegrees(atan2(xNet, b))
    val vAmp = f0 / zMag
    val pAvg = 0.5 * f0 * f0 * b / (zMag * zMag)

    val zCurve = ArrayList<Pair<Double, Double>>(71)
    val pCurve = ArrayList<Pair<Double, Double>>(71)
    for (i in 0..70) {
      val ratio = 0.25 + 2.25 * i / 70.0
      val wi = ratio * w0
      val zm = hypot(b, m * wi - k / wi)
      zCurve.add(ratio to zm.coerceAtMost(max(b * 12.0, 40.0)))
      pCurve.add(ratio to (0.5 * f0 * f0 * b / (zm * zm)))
    }
    return MechanicalImpedanceEval(
      massKg = m,
      springConstantNPerM = k,
      dampingB = b,
      driveOmegaRadPerS = w,
      forceAmplitudeN = f0,
      resistanceR = b,
      massReactance = xMass,
      springReactance = xSpring,
      netReactance = xNet,
      impedanceMag = zMag,
      impedancePhaseDeg = phiDeg,
      velocityAmpMPerS = vAmp,
      avgPowerW = pAvg,
      ratioToImpedanceMag = zCurve,
      ratioToAvgPower = pCurve,
      scopeNote = "Mechanical velocity impedance Z(ω) = F̃/ṽ = b + i(mω − k/ω) [N·s/m] under e^(iωt) phasor convention. |Z| minimizes and power P_avg = ½F₀²b/|Z|² peaks strictly at ω = ω₀.",
    )
  }

  // ---- W32: Parametric resonance (Mathieu equation + Floquet monodromy trace) ----
  fun evaluateParametricResonance(
    omega0RadPerS: Double = 2.0,
    pumpRatio: Double = 2.0, // ω_p / ω₀ (primary instability tongue near 2.0)
    modulationDepthH: Double = 0.35,
    dampingZeta: Double = 0.02,
  ): ParametricResonanceEval {
    val w0 = omega0RadPerS.coerceIn(0.8, 5.0)
    val ratio = pumpRatio.coerceIn(0.5, 3.2)
    val h = modulationDepthH.coerceIn(0.0, 0.9)
    val zeta = dampingZeta.coerceIn(0.0, 0.25)
    val wp = ratio * w0

    fun mathieuTrace(pRatio: Double, hVal: Double, zVal: Double): Double {
      val wpLocal = pRatio * w0
      val tp = 2.0 * PI / wpLocal
      val steps = 48
      val dt = tp / steps
      fun evolve(xInit: Double, vInit: Double): Pair<Double, Double> {
        var x = xInit; var v = vInit
        for (i in 0 until steps) {
          val t = i * dt
          fun acc(ti: Double, xi: Double, vi: Double) =
            -2.0 * zVal * w0 * vi - w0 * w0 * (1.0 + hVal * cos(wpLocal * ti)) * xi
          val k1x = v; val k1v = acc(t, x, v)
          val k2x = v + 0.5 * dt * k1v; val k2v = acc(t + 0.5 * dt, x + 0.5 * dt * k1x, k2x)
          val k3x = v + 0.5 * dt * k2v; val k3v = acc(t + 0.5 * dt, x + 0.5 * dt * k2x, k3x)
          val k4x = v + dt * k3v; val k4v = acc(t + dt, x + dt * k3x, k4x)
          x += (dt / 6.0) * (k1x + 2 * k2x + 2 * k3x + k4x)
          v += (dt / 6.0) * (k1v + 2 * k2v + 2 * k3v + k4v)
        }
        return x to v
      }
      val (x1, _) = evolve(1.0, 0.0)
      val (_, v2) = evolve(0.0, 1.0)
      return x1 + v2
    }

    val trace = mathieuTrace(ratio, h, zeta)
    val detFactor = 1.0 + exp(-2.0 * PI * 2.0 * zeta * w0 / wp)
    val unstable = abs(trace) > detFactor

    // Integrate visible trajectory
    val tWin = 18.0
    val steps = 360
    val dt = tWin / steps
    var x = 0.25; var v = 0.0
    var maxAbs = abs(x)
    val pts = ArrayList<Pair<Double, Double>>(steps / 3 + 2)
    pts.add(0.0 to x)
    for (i in 1..steps) {
      val t = (i - 1) * dt
      fun acc(ti: Double, xi: Double, vi: Double) =
        -2.0 * zeta * w0 * vi - w0 * w0 * (1.0 + h * cos(wp * ti)) * xi
      val k1x = v; val k1v = acc(t, x, v)
      val k2x = v + 0.5 * dt * k1v; val k2v = acc(t + 0.5 * dt, x + 0.5 * dt * k1x, k2x)
      val k3x = v + 0.5 * dt * k2v; val k3v = acc(t + 0.5 * dt, x + 0.5 * dt * k2x, k3x)
      val k4x = v + dt * k3v; val k4v = acc(t + dt, x + dt * k3x, k4x)
      x = (x + (dt / 6.0) * (k1x + 2 * k2x + 2 * k3x + k4x)).coerceIn(-6.0, 6.0)
      v = (v + (dt / 6.0) * (k1v + 2 * k2v + 2 * k3v + k4v)).coerceIn(-25.0, 25.0)
      maxAbs = max(maxAbs, abs(x))
      if (i % 3 == 0) pts.add((i * dt) to x)
    }

    // Coarse 15×9 Ince–Strutt instability tongue map
    val grid = ArrayList<Triple<Double, Double, Boolean>>(135)
    for (ir in 0..14) {
      val pr = 0.7 + 2.1 * ir / 14.0
      val dBound = 1.0 + exp(-2.0 * PI * 2.0 * zeta * w0 / (pr * w0))
      for (ih in 0..8) {
        val hv = 0.9 * ih / 8.0
        val tr = mathieuTrace(pr, hv, zeta)
        grid.add(Triple(pr, hv, abs(tr) > dBound))
      }
    }

    return ParametricResonanceEval(
      omega0RadPerS = w0,
      pumpRatio = ratio,
      modulationDepthH = h,
      dampingZeta = zeta,
      monodromyTrace = trace,
      isUnstable = unstable,
      maxGrowthFactor = maxAbs / 0.25,
      timeToX = pts,
      stabilityGrid = grid,
      scopeNote = "Bounded RK4 damped Mathieu equation ẍ + 2ζω₀ẋ + ω₀²(1 + h cos(ω_p t))x = 0. Stability classified via Floquet monodromy trace |Tr(M)| > 1 + det(M); primary tongue peaks at ω_p ≈ 2ω₀. Display clamped at ±6.",
    )
  }

  // ---- W33: Nonlinear oscillations (undamped anharmonic Velocity Verlet) ----
  fun evaluateNonlinearOscillation(
    omega0RadPerS: Double = 2.0,
    betaCubic: Double = 2.0,
    amplitudeM: Double = 1.1,
  ): NonlinearOscEval {
    val w0 = omega0RadPerS.coerceIn(0.8, 5.0)
    val beta = betaCubic.coerceIn(-0.4 * w0 * w0, 8.0)
    val amp = amplitudeM.coerceIn(0.15, 1.8)
    val tLin = 2.0 * PI / w0
    val dt = 0.01
    val steps = 700
    var x = amp; var v = 0.0
    val e0 = 0.5 * v * v + 0.5 * w0 * w0 * x * x + 0.25 * beta * x * x * x * x
    var maxErr = 0.0
    var crossings = ArrayList<Double>(8)
    val nlPts = ArrayList<Pair<Double, Double>>(steps / 5 + 2)
    val linPts = ArrayList<Pair<Double, Double>>(steps / 5 + 2)
    val phasePts = ArrayList<Pair<Double, Double>>(steps / 5 + 2)
    nlPts.add(0.0 to x); linPts.add(0.0 to x); phasePts.add(x to v)
    var prevV = v

    for (i in 1..steps) {
      val a0 = -w0 * w0 * x - beta * x * x * x
      val xN = (x + v * dt + 0.5 * a0 * dt * dt).coerceIn(-3.5, 3.5)
      val a1 = -w0 * w0 * xN - beta * xN * xN * xN
      val vN = v + 0.5 * (a0 + a1) * dt
      if (prevV > 0.0 && vN <= 0.0 && xN > 0.0) {
        crossings.add(i * dt)
      }
      prevV = vN; x = xN; v = vN
      val e = 0.5 * v * v + 0.5 * w0 * w0 * x * x + 0.25 * beta * x * x * x * x
      if (abs(e0) > 1e-6) maxErr = max(maxErr, abs(e - e0) / abs(e0))
      if (i % 5 == 0) {
        val t = i * dt
        nlPts.add(t to x)
        linPts.add(t to (amp * cos(w0 * t)))
        phasePts.add(x to v)
      }
    }
    val estT = if (crossings.isNotEmpty()) crossings[0] else tLin
    return NonlinearOscEval(
      omega0RadPerS = w0,
      betaCubic = beta,
      amplitudeM = amp,
      linearPeriodS = tLin,
      estimatedNonlinearPeriodS = estT,
      periodRatio = estT / tLin,
      energyDriftRel = maxErr,
      timeToXNonlinear = nlPts,
      timeToXLinear = linPts,
      phasePortrait = phasePts,
      scopeNote = "Symplectic Velocity Verlet rollout of ẍ + ω₀²x + βx³ = 0. Unlike linear SHM, oscillation period T(A) shifts with amplitude (shorter for hardening β > 0, longer for softening β < 0).",
    )
  }

  // ---- W34: Duffing oscillator ----
  fun evaluateDuffingOscillator(
    kind: DuffingKindPreset = DuffingKindPreset.HARDENING,
    dampingDelta: Double = 0.25,
    driveGamma: Double = 0.45,
    driveOmega: Double = 1.25,
  ): DuffingOscEval {
    val d = dampingDelta.coerceIn(0.05, 0.8)
    val gam = driveGamma.coerceIn(0.05, 1.2)
    val w = driveOmega.coerceIn(0.4, 2.8)
    val alpha = kind.alpha
    val beta = kind.beta
    val dt = 0.025
    val totalSteps = 1200 // 30 s
    val transientSteps = 560 // discard first 14 s
    var x = 0.2; var v = 0.0
    var peak = 0.0; var sumSq = 0.0; var count = 0
    val tPts = ArrayList<Pair<Double, Double>>(140)
    val phPts = ArrayList<Pair<Double, Double>>(140)
    for (i in 1..totalSteps) {
      val t = (i - 1) * dt
      fun acc(ti: Double, xi: Double, vi: Double) =
        gam * cos(w * ti) - d * vi - alpha * xi - beta * xi * xi * xi
      val k1x = v; val k1v = acc(t, x, v)
      val k2x = v + 0.5 * dt * k1v; val k2v = acc(t + 0.5 * dt, x + 0.5 * dt * k1x, k2x)
      val k3x = v + 0.5 * dt * k2v; val k3v = acc(t + 0.5 * dt, x + 0.5 * dt * k2x, k3x)
      val k4x = v + dt * k3v; val k4v = acc(t + dt, x + dt * k3x, k4x)
      x = (x + (dt / 6.0) * (k1x + 2 * k2x + 2 * k3x + k4x)).coerceIn(-4.0, 4.0)
      v = (v + (dt / 6.0) * (k1v + 2 * k2v + 2 * k3v + k4v)).coerceIn(-8.0, 8.0)
      if (i > transientSteps) {
        peak = max(peak, abs(x))
        sumSq += x * x; count++
        if (i % 5 == 0) {
          tPts.add((i * dt) to x)
          phPts.add(x to v)
        }
      }
    }
    val pot = (0..48).map { i ->
      val px = -1.8 + 3.6 * i / 48.0
      px to (0.5 * alpha * px * px + 0.25 * beta * px * px * px * px)
    }
    return DuffingOscEval(
      kind = kind,
      dampingDelta = d,
      driveGamma = gam,
      driveOmega = w,
      peakDisplacement = peak,
      rmsDisplacement = if (count > 0) sqrt(sumSq / count) else 0.0,
      timeToX = tPts,
      phasePortrait = phPts,
      potentialCurve = pot,
      scopeNote = "Bounded fixed-step RK4 integration of ẍ + δẋ + αx + βx³ = γ cos(ωt) showing post-transient trajectory, phase portrait, and single- or double-well potential U(x). Softening escapes are clamped.",
    )
  }

  // ---- W35: Chaotic oscillations (double-well Duffing, Poincaré + sensitivity) ----
  fun evaluateChaoticOscillator(
    driveGamma: Double = 0.39,
    dampingDelta: Double = 0.25,
    driveOmega: Double = 1.2,
  ): ChaoticOscEval {
    val gam = driveGamma.coerceIn(0.18, 0.52)
    val d = dampingDelta.coerceIn(0.15, 0.40)
    val w = driveOmega.coerceIn(1.0, 1.4)
    val tDrive = (2.0 * PI) / w
    val stepsPerPeriod = 80
    val dt = tDrive / stepsPerPeriod
    val warmupPeriods = 16
    val totalPeriods = 80

    fun acc(ti: Double, xi: Double, vi: Double) =
      gam * cos(w * ti) - d * vi + xi - xi * xi * xi // α = −1, β = +1

    fun stepRk4(t: Double, x: Double, v: Double): Pair<Double, Double> {
      val k1x = v; val k1v = acc(t, x, v)
      val k2x = v + 0.5 * dt * k1v; val k2v = acc(t + 0.5 * dt, x + 0.5 * dt * k1x, k2x)
      val k3x = v + 0.5 * dt * k2v; val k3v = acc(t + 0.5 * dt, x + 0.5 * dt * k2x, k3x)
      val k4x = v + dt * k3v; val k4v = acc(t + dt, x + dt * k3x, k4x)
      return (x + (dt / 6.0) * (k1x + 2 * k2x + 2 * k3x + k4x)) to
        (v + (dt / 6.0) * (k1v + 2 * k2v + 2 * k3v + k4v))
    }

    var x1 = 0.1; var v1 = 0.0
    var x2 = 0.1 + 1e-4; var v2 = 0.0
    val traj = ArrayList<Pair<Double, Double>>(220)
    val poincare = ArrayList<Pair<Double, Double>>(totalPeriods)
    val div = ArrayList<Pair<Double, Double>>(totalPeriods)

    var t = 0.0
    var sumLogAfter = 0.0
    var countLog = 0
    for (p in 0 until totalPeriods) {
      for (s in 0 until stepsPerPeriod) {
        val (nx1, nv1) = stepRk4(t, x1, v1)
        val (nx2, nv2) = stepRk4(t, x2, v2)
        x1 = nx1; v1 = nv1; x2 = nx2; v2 = nv2
        t += dt
        if (p in warmupPeriods until warmupPeriods + 8 && s % 3 == 0) {
          traj.add(x1 to v1)
        }
      }
      if (p >= warmupPeriods) {
        poincare.add(x1 to v1)
      }
      val sep = hypot(x2 - x1, v2 - v1).coerceAtLeast(1e-8)
      val logSep = kotlin.math.log10(sep)
      div.add(t to logSep)
      if (p in warmupPeriods until warmupPeriods + 16) {
        sumLogAfter += logSep; countLog++
      }
    }
    val finalLog = div.lastOrNull()?.second ?: -4.0
    val avgLog = if (countLog > 0) sumLogAfter / countLog else -4.0
    val label = if (avgLog > -1.4 || finalLog > -0.8) {
      "SENSITIVE / APERIODIC REGIME"
    } else {
      "PERIODIC / CONVERGING ATTRACTOR"
    }
    return ChaoticOscEval(
      driveGamma = gam,
      dampingDelta = d,
      driveOmega = w,
      regimeLabel = label,
      finalLogSeparation = finalLog,
      trajectoryPoints = traj,
      poincarePoints = poincare,
      divergenceCurve = div,
      scopeNote = "Double-well Duffing ODE (α=−1, β=1) via deterministic RK4 ($stepsPerPeriod steps/period). Shows stroboscopic Poincaré section (sampled every T=2π/ω) & Δx₀=10⁻⁴ separation. Finite-time numerical divergence is illustrative evidence, not a formal proof of chaos.",
    )
  }
}
