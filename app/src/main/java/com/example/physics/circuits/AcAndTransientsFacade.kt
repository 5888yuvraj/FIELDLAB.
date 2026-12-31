package com.example.physics.circuits

import com.example.physics.math.Complex
import com.example.physics.math.Phasors
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure Kotlin/JVM facade for Branch C concepts `C43–C72` (CI-21).
 * Reuses [CircuitAnalysisEngine], [MnaCircuitSolver], [Complex], and [Phasors]
 * under the explicit `e^{+jωt}` engineering convention and Passive Sign Convention.
 */
object AcAndTransientsFacade {

  private const val TWO_PI = 2.0 * PI

  // --- C43–C44: RC circuits (series & parallel) + time constant ---
  data class RcCircuitSummary(
    val isParallel: Boolean,
    val tauS: Double,
    val timesTau: DoubleArray,
    val analyticVcV: DoubleArray,
    val mnaVcV: DoubleArray,
    val probeTimeS: Double,
    val probeVcV: Double,
    val probeCurrentMa: Double,
    val initialVcV: Double,
    val finalVcV: Double,
    val pctCompleteAtProbe: Double,
    val maxMnaErrorV: Double,
  )

  fun evaluateRcCircuit(
    isParallel: Boolean,
    rOhm: Double,
    cUf: Double,
    sourceValue: Double, // V_s for series, I_s (mA) for parallel
    vInitialV: Double,
    probeTau: Double,
  ): RcCircuitSummary {
    val r = rOhm.coerceIn(100.0, 50_000.0)
    val c = cUf.coerceIn(1.0, 1000.0) * 1e-6
    val tau = r * c
    val tStop = 5.0 * tau
    val steps = 80
    val dt = tStop / steps

    val vFinal = if (isParallel) (sourceValue * 1e-3) * r else sourceValue
    val circuit = if (isParallel) {
      MnaCircuit(
        listOf(
          MnaElement.CurrentSource("Is", 0, 1, sourceValue * 1e-3),
          MnaElement.Resistor("R", 1, 0, r),
          MnaElement.Capacitor("C", 1, 0, c, initialVoltageV = vInitialV),
        ),
      )
    } else {
      MnaCircuit(
        listOf(
          MnaElement.VoltageSource("Vs", 1, 0, sourceValue),
          MnaElement.Resistor("R", 1, 2, r),
          MnaElement.Capacitor("C", 2, 0, c, initialVoltageV = vInitialV),
        ),
      )
    }
    val probeNode = if (isParallel) 1 else 2
    val mna = (MnaCircuitSolver.solveTransient(circuit, tStop, dt, TransientMethod.TRAPEZOIDAL_BE_STARTUP) as CircuitResult.Ok).value
    val mnaTimes = mna.copyTimes()
    val mnaV = mna.copyNodeTrace(probeNode)
    val timesTau = DoubleArray(mnaTimes.size)
    val anaV = DoubleArray(mnaTimes.size)
    var maxErr = 0.0
    for (i in mnaTimes.indices) {
      val t = mnaTimes[i]
      timesTau[i] = t / tau
      val pt = (CircuitAnalysisEngine.rcStepResponse(r, c, vFinal, vInitialV, t) as CircuitResult.Ok).value
      anaV[i] = pt.capacitorVoltageOrInductorCurrent
      maxErr = max(maxErr, abs(anaV[i] - mnaV[i]))
    }

    val tProbe = probeTau.coerceIn(0.0, 5.0) * tau
    val probePt = (CircuitAnalysisEngine.rcStepResponse(r, c, vFinal, vInitialV, tProbe) as CircuitResult.Ok).value
    val deltaTotal = vFinal - vInitialV
    val pct = if (abs(deltaTotal) > 1e-9) ((probePt.capacitorVoltageOrInductorCurrent - vInitialV) / deltaTotal) * 100.0 else 100.0
    return RcCircuitSummary(
      isParallel = isParallel,
      tauS = tau,
      timesTau = timesTau,
      analyticVcV = anaV,
      mnaVcV = mnaV,
      probeTimeS = tProbe,
      probeVcV = probePt.capacitorVoltageOrInductorCurrent,
      probeCurrentMa = probePt.complementaryBranchQuantity * 1e3,
      initialVcV = vInitialV,
      finalVcV = vFinal,
      pctCompleteAtProbe = pct,
      maxMnaErrorV = maxErr,
    )
  }

  // --- C45–C46: RL circuits + time constant ---
  data class RlCircuitSummary(
    val tauS: Double,
    val timesTau: DoubleArray,
    val analyticIA: DoubleArray,
    val mnaIA: DoubleArray,
    val analyticVlV: DoubleArray,
    val probeTimeS: Double,
    val probeIA: Double,
    val probeVlV: Double,
    val storedEnergyMj: Double,
    val initialIA: Double,
    val finalIA: Double,
    val maxMnaErrorA: Double,
  )

  fun evaluateRlCircuit(
    rOhm: Double,
    lMh: Double,
    vSourceV: Double,
    iInitialA: Double,
    probeTau: Double,
  ): RlCircuitSummary {
    val r = rOhm.coerceIn(1.0, 500.0)
    val l = lMh.coerceIn(1.0, 2000.0) * 1e-3
    val tau = l / r
    val tStop = 5.0 * tau
    val steps = 80
    val dt = tStop / steps

    val circuit = MnaCircuit(
      listOf(
        MnaElement.VoltageSource("Vs", 1, 0, vSourceV),
        MnaElement.Resistor("R", 1, 2, r),
        MnaElement.Inductor("L", 2, 0, l, initialCurrentA = iInitialA),
      ),
    )
    val mna = (MnaCircuitSolver.solveTransient(circuit, tStop, dt, TransientMethod.TRAPEZOIDAL_BE_STARTUP) as CircuitResult.Ok).value
    val mnaTimes = mna.copyTimes()
    val mnaI = mna.copyBranchTrace("L")
    val timesTau = DoubleArray(mnaTimes.size)
    val anaI = DoubleArray(mnaTimes.size)
    val anaVl = DoubleArray(mnaTimes.size)
    var maxErr = 0.0
    for (i in mnaTimes.indices) {
      val t = mnaTimes[i]
      timesTau[i] = t / tau
      val pt = (CircuitAnalysisEngine.rlStepResponse(r, l, vSourceV, iInitialA, t) as CircuitResult.Ok).value
      anaI[i] = pt.capacitorVoltageOrInductorCurrent
      anaVl[i] = pt.complementaryBranchQuantity
      maxErr = max(maxErr, abs(anaI[i] - mnaI[i]))
    }

    val tProbe = probeTau.coerceIn(0.0, 5.0) * tau
    val p = (CircuitAnalysisEngine.rlStepResponse(r, l, vSourceV, iInitialA, tProbe) as CircuitResult.Ok).value
    return RlCircuitSummary(
      tauS = tau,
      timesTau = timesTau,
      analyticIA = anaI,
      mnaIA = mnaI,
      analyticVlV = anaVl,
      probeTimeS = tProbe,
      probeIA = p.capacitorVoltageOrInductorCurrent,
      probeVlV = p.complementaryBranchQuantity,
      storedEnergyMj = p.energyStoredJ * 1e3,
      initialIA = iInitialA,
      finalIA = vSourceV / r,
      maxMnaErrorA = maxErr,
    )
  }

  // --- C47: Ideal LC oscillations ---
  data class LcOscillationSummary(
    val resonantFreqHz: Double,
    val periodMs: Double,
    val timesMs: DoubleArray,
    val vcV: DoubleArray,
    val electricEnergyMj: DoubleArray,
    val magneticEnergyMj: DoubleArray,
    val probeTimeMs: Double,
    val probeVcV: Double,
    val probeIMa: Double,
    val totalEnergyMj: Double,
    val maxEnergyDriftMj: Double,
  )

  fun evaluateLcOscillation(
    lMh: Double,
    cUf: Double,
    vc0V: Double,
    i0Ma: Double = 0.0,
    probeFraction: Double = 0.25,
  ): LcOscillationSummary {
    val l = lMh.coerceIn(1.0, 500.0) * 1e-3
    val c = cUf.coerceIn(1.0, 500.0) * 1e-6
    val i0 = i0Ma * 1e-3
    val w0 = 1.0 / sqrt(l * c)
    val f0 = w0 / TWO_PI
    val period = 1.0 / f0
    val tStop = 2.0 * period
    val n = 120
    val timesMs = DoubleArray(n)
    val vcArr = DoubleArray(n)
    val uE = DoubleArray(n)
    val uM = DoubleArray(n)
    val e0 = 0.5 * c * vc0V * vc0V + 0.5 * l * i0 * i0
    var maxDrift = 0.0

    for (idx in 0 until n) {
      val t = tStop * idx / (n - 1)
      timesMs[idx] = t * 1e3
      val pt = (CircuitAnalysisEngine.seriesRlcStepResponse(0.0, l, c, 0.0, vc0V, i0, t) as CircuitResult.Ok).value
      vcArr[idx] = pt.capacitorVoltageAtTV
      val ue = 0.5 * c * pt.capacitorVoltageAtTV * pt.capacitorVoltageAtTV
      val um = 0.5 * l * pt.currentAtTA * pt.currentAtTA
      uE[idx] = ue * 1e3
      uM[idx] = um * 1e3
      maxDrift = max(maxDrift, abs((ue + um) - e0))
    }

    val tProbe = probeFraction.coerceIn(0.0, 1.0) * tStop
    val pp = (CircuitAnalysisEngine.seriesRlcStepResponse(0.0, l, c, 0.0, vc0V, i0, tProbe) as CircuitResult.Ok).value
    return LcOscillationSummary(
      resonantFreqHz = f0,
      periodMs = period * 1e3,
      timesMs = timesMs,
      vcV = vcArr,
      electricEnergyMj = uE,
      magneticEnergyMj = uM,
      probeTimeMs = tProbe * 1e3,
      probeVcV = pp.capacitorVoltageAtTV,
      probeIMa = pp.currentAtTA * 1e3,
      totalEnergyMj = e0 * 1e3,
      maxEnergyDriftMj = maxDrift * 1e3,
    )
  }

  // --- C48–C50, C52: Series & Parallel RLC second-order transients ---
  data class RlcSecondOrderSummary(
    val isParallel: Boolean,
    val regime: RlcDampingRegime,
    val alphaNeperPerS: Double,
    val omega0RadPerS: Double,
    val dampedOmegaRadPerS: Double?,
    val zeta: Double,
    val qualityFactorQ: Double?,
    val logDecrement: Double?,
    val timesMs: DoubleArray,
    val responseCurve: DoubleArray, // V_C(t)
    val complementaryCurve: DoubleArray, // I_L(t) in mA
    val mnaComparisonV: DoubleArray,
    val maxMnaErrorV: Double,
  )

  fun evaluateRlcTransient(
    isParallel: Boolean,
    rOhm: Double,
    lMh: Double,
    cUf: Double,
    vSourceOrInitV: Double,
    stepMode: Boolean = true,
  ): RlcSecondOrderSummary {
    val r = rOhm.coerceIn(1.0, 2000.0)
    val l = lMh.coerceIn(1.0, 500.0) * 1e-3
    val c = cUf.coerceIn(1.0, 500.0) * 1e-6
    val w0 = 1.0 / sqrt(l * c)
    val period = TWO_PI / w0
    val alpha = if (isParallel) 1.0 / (2.0 * r * c) else r / (2.0 * l)
    val zeta = alpha / w0
    val q = if (isParallel) r * sqrt(c / l) else (1.0 / r) * sqrt(l / c)
    val logDec = if (zeta < 1.0) TWO_PI * zeta / sqrt(1.0 - zeta * zeta) else null

    val tStop = max(3.5 * period, if (alpha > 1.0) minOf(6.0 / alpha, 12.0 * period) else 4.0 * period)
    val steps = 100
    val dt = tStop / steps
    val timesMs = DoubleArray(steps + 1)
    val vcCurve = DoubleArray(steps + 1)
    val iCurveMa = DoubleArray(steps + 1)

    val vSrc = if (stepMode) vSourceOrInitV else 0.0
    val v0 = if (stepMode) 0.0 else vSourceOrInitV
    val regime: RlcDampingRegime
    val wd: Double?

    if (!isParallel) {
      val s0 = (CircuitAnalysisEngine.seriesRlcStepResponse(r, l, c, vSrc, v0, 0.0, 0.0) as CircuitResult.Ok).value
      regime = s0.regime
      wd = s0.dampedFreqRadPerS
      for (k in 0..steps) {
        val t = tStop * k / steps
        timesMs[k] = t * 1e3
        val pt = (CircuitAnalysisEngine.seriesRlcStepResponse(r, l, c, vSrc, v0, 0.0, t) as CircuitResult.Ok).value
        vcCurve[k] = pt.capacitorVoltageAtTV
        iCurveMa[k] = pt.currentAtTA * 1e3
      }
      val mnaCircuit = MnaCircuit(
        listOf(
          MnaElement.VoltageSource("Vs", 1, 0, vSrc),
          MnaElement.Resistor("R", 1, 2, r),
          MnaElement.Inductor("L", 2, 3, l, initialCurrentA = 0.0),
          MnaElement.Capacitor("C", 3, 0, c, initialVoltageV = v0),
        ),
      )
      val mna = (MnaCircuitSolver.solveTransient(mnaCircuit, tStop, dt, TransientMethod.TRAPEZOIDAL_BE_STARTUP) as CircuitResult.Ok).value
      val mnaV = mna.copyNodeTrace(3)
      var maxErr = 0.0
      for (k in 0..steps) maxErr = max(maxErr, abs(vcCurve[k] - mnaV[k]))
      return RlcSecondOrderSummary(false, regime, alpha, w0, wd, zeta, q, logDec, timesMs, vcCurve, iCurveMa, mnaV, maxErr)
    } else {
      // Source-free parallel RLC with initial V(0)=vSourceOrInitV, I_L(0)=0
      val vInit = vSourceOrInitV
      val dv0 = -vInit / (r * c)
      regime = when {
        abs(zeta - 1.0) <= 1e-6 -> RlcDampingRegime.CRITICALLY_DAMPED
        zeta < 1.0 -> RlcDampingRegime.UNDERDAMPED
        else -> RlcDampingRegime.OVERDAMPED
      }
      wd = if (regime == RlcDampingRegime.UNDERDAMPED) w0 * sqrt(1.0 - zeta * zeta) else null
      for (k in 0..steps) {
        val t = tStop * k / steps
        timesMs[k] = t * 1e3
        val v = when (regime) {
          RlcDampingRegime.CRITICALLY_DAMPED -> {
            val e = exp(-alpha * t)
            (vInit + (dv0 + alpha * vInit) * t) * e
          }
          RlcDampingRegime.UNDERDAMPED -> {
            val omegaD = wd!!
            val c1 = vInit
            val c2 = (dv0 + alpha * vInit) / omegaD
            exp(-alpha * t) * (c1 * cos(omegaD * t) + c2 * sin(omegaD * t))
          }
          else -> {
            val beta = sqrt(alpha * alpha - w0 * w0)
            val s1 = -alpha + beta
            val s2 = -alpha - beta
            val c1 = (dv0 - s2 * vInit) / (s1 - s2)
            val c2 = vInit - c1
            c1 * exp(s1 * t) + c2 * exp(s2 * t)
          }
        }
        vcCurve[k] = v
        iCurveMa[k] = (v / r) * 1e3
      }
      val mnaCircuit = MnaCircuit(
        listOf(
          MnaElement.Resistor("R", 1, 0, r),
          MnaElement.Inductor("L", 1, 0, l, initialCurrentA = 0.0),
          MnaElement.Capacitor("C", 1, 0, c, initialVoltageV = vInit),
        ),
      )
      val mna = (MnaCircuitSolver.solveTransient(mnaCircuit, tStop, dt, TransientMethod.TRAPEZOIDAL_BE_STARTUP) as CircuitResult.Ok).value
      val mnaV = mna.copyNodeTrace(1)
      var maxErr = 0.0
      for (k in 0..steps) maxErr = max(maxErr, abs(vcCurve[k] - mnaV[k]))
      return RlcSecondOrderSummary(true, regime, alpha, w0, wd, zeta, q, logDec, timesMs, vcCurve, iCurveMa, mnaV, maxErr)
    }
  }

  // --- C51: First-order piecewise-constant pulse response (RC or RL) ---
  data class FirstOrderPulseResult(
    val isRl: Boolean,
    val tauS: Double,
    val pulseWidthTau: Double,
    val timesTau: DoubleArray,
    val stateValues: DoubleArray, // V_C (V) for RC, I_L (A) for RL
    val valueAtEdge: Double,
    val finalValue: Double,
    val isContinuousAcrossEdge: Boolean,
  )

  fun evaluateFirstOrderPulse(
    isRl: Boolean,
    rOhm: Double,
    reactiveScaled: Double, // C in µF for RC, L in mH for RL
    amplitude: Double,
    pulseWidthTau: Double,
  ): FirstOrderPulseResult {
    val r = rOhm.coerceIn(10.0, 20_000.0)
    val tau = if (isRl) (reactiveScaled * 1e-3) / r else r * (reactiveScaled * 1e-6)
    val pw = pulseWidthTau.coerceIn(0.3, 4.0)
    val tEdge = pw * tau
    val tStop = max(5.0, pw + 3.5) * tau
    val n = 100
    val timesTau = DoubleArray(n)
    val values = DoubleArray(n)

    val edgeVal = if (isRl) {
      (CircuitAnalysisEngine.rlStepResponse(r, reactiveScaled * 1e-3, amplitude, 0.0, tEdge) as CircuitResult.Ok).value.capacitorVoltageOrInductorCurrent
    } else {
      (CircuitAnalysisEngine.rcStepResponse(r, reactiveScaled * 1e-6, amplitude, 0.0, tEdge) as CircuitResult.Ok).value.capacitorVoltageOrInductorCurrent
    }

    for (i in 0 until n) {
      val t = tStop * i / (n - 1)
      timesTau[i] = t / tau
      values[i] = if (t <= tEdge) {
        if (isRl) {
          (CircuitAnalysisEngine.rlStepResponse(r, reactiveScaled * 1e-3, amplitude, 0.0, t) as CircuitResult.Ok).value.capacitorVoltageOrInductorCurrent
        } else {
          (CircuitAnalysisEngine.rcStepResponse(r, reactiveScaled * 1e-6, amplitude, 0.0, t) as CircuitResult.Ok).value.capacitorVoltageOrInductorCurrent
        }
      } else {
        if (isRl) {
          (CircuitAnalysisEngine.rlStepResponse(r, reactiveScaled * 1e-3, 0.0, edgeVal, t - tEdge) as CircuitResult.Ok).value.capacitorVoltageOrInductorCurrent
        } else {
          (CircuitAnalysisEngine.rcStepResponse(r, reactiveScaled * 1e-6, 0.0, edgeVal, t - tEdge) as CircuitResult.Ok).value.capacitorVoltageOrInductorCurrent
        }
      }
    }
    return FirstOrderPulseResult(isRl, tau, pw, timesTau, values, edgeVal, values.last(), true)
  }

  // --- C53–C56: AC Fundamentals, Sinusoids, Peak/RMS & Frequency/Phase ---
  data class SinusoidalAcSummary(
    val frequencyHz: Double,
    val periodMs: Double,
    val omegaRadPerS: Double,
    val vPeakV: Double,
    val vPeakToPeakV: Double,
    val vRmsV: Double,
    val vFullCycleAvgV: Double,
    val vHalfCycleRectAvgV: Double,
    val iPeakA: Double,
    val iRmsA: Double,
    val phaseDeg: Double,
    val phaseRelationshipLabel: String,
    val timesMs: DoubleArray,
    val voltageTraceV: DoubleArray,
    val currentTraceScaledV: DoubleArray,
  )

  fun evaluateSinusoidalAc(
    vPeakV: Double,
    iPeakA: Double,
    frequencyHz: Double,
    phaseDeg: Double,
    dcOffsetV: Double = 0.0,
  ): SinusoidalAcSummary {
    val f = frequencyHz.coerceIn(1.0, 1000.0)
    val w = TWO_PI * f
    val tPer = 1.0 / f
    val phiRad = phaseDeg * PI / 180.0
    val vRms = sqrt(dcOffsetV * dcOffsetV + 0.5 * vPeakV * vPeakV)
    val iRms = CircuitAnalysisEngine.peakToRms(iPeakA)
    val rectAvg = (2.0 * vPeakV) / PI
    val rel = when {
      abs(phaseDeg) < 0.5 -> "In phase"
      phaseDeg > 0.0 -> "V leads I by %.0f°".format(phaseDeg)
      else -> "I leads V by %.0f°".format(-phaseDeg)
    }

    val n = 96
    val ts = DoubleArray(n)
    val vs = DoubleArray(n)
    val isScaled = DoubleArray(n)
    val scale = if (iPeakA > 1e-6) (vPeakV * 0.75) / iPeakA else 1.0
    for (k in 0 until n) {
      val t = 2.0 * tPer * k / (n - 1)
      ts[k] = t * 1e3
      vs[k] = dcOffsetV + vPeakV * sin(w * t)
      isScaled[k] = iPeakA * sin(w * t - phiRad) * scale
    }
    return SinusoidalAcSummary(f, tPer * 1e3, w, vPeakV, 2.0 * vPeakV, vRms, dcOffsetV, rectAvg, iPeakA, iRms, phaseDeg, rel, ts, vs, isScaled)
  }

  // --- C57–C61: AC through R, C, L & Reactances ---
  enum class AcComponentType(val label: String) {
    RESISTOR("Resistor (R)"),
    CAPACITOR("Capacitor (C)"),
    INDUCTOR("Inductor (L)"),
  }

  data class SingleComponentAcResult(
    val component: AcComponentType,
    val impedance: Complex,
    val magnitudeOhm: Double,
    val reactanceOhm: Double,
    val phaseDeg: Double,
    val iRmsA: Double,
    val phaseRelation: String,
    val freqsHz: DoubleArray,
    val zMagSweepOhm: DoubleArray,
    val timesMs: DoubleArray,
    val vWave: DoubleArray,
    val iWaveScaled: DoubleArray,
  )

  fun evaluateSingleComponentAc(
    component: AcComponentType,
    vRmsV: Double,
    frequencyHz: Double,
    rOhm: Double,
    cUf: Double,
    lMh: Double,
  ): SingleComponentAcResult {
    val f = frequencyHz.coerceIn(5.0, 2000.0)
    val w = TWO_PI * f
    val z = when (component) {
      AcComponentType.RESISTOR -> Complex(rOhm.coerceAtLeast(1.0), 0.0)
      AcComponentType.CAPACITOR -> (CircuitAnalysisEngine.capacitorImpedance(cUf.coerceAtLeast(0.5) * 1e-6, w) as CircuitResult.Ok).value
      AcComponentType.INDUCTOR -> CircuitAnalysisEngine.inductorImpedance(lMh.coerceAtLeast(0.5) * 1e-3, w)
    }
    val iRms = vRmsV / z.abs()
    val phaseDeg = z.arg() * 180.0 / PI
    val rel = when (component) {
      AcComponentType.RESISTOR -> "In phase (φ = 0°)"
      AcComponentType.CAPACITOR -> "I leads V by 90° (φ = −90°)"
      AcComponentType.INDUCTOR -> "V leads I by 90° (φ = +90°)"
    }

    val nf = 40
    val freqs = DoubleArray(nf)
    val zSweep = DoubleArray(nf)
    for (k in 0 until nf) {
      val fk = 10.0.pow(1.0 + 2.3 * k / (nf - 1))
      freqs[k] = fk
      val wk = TWO_PI * fk
      val zk = when (component) {
        AcComponentType.RESISTOR -> rOhm.coerceAtLeast(1.0)
        AcComponentType.CAPACITOR -> 1.0 / (wk * cUf.coerceAtLeast(0.5) * 1e-6)
        AcComponentType.INDUCTOR -> wk * lMh.coerceAtLeast(0.5) * 1e-3
      }
      zSweep[k] = zk.coerceAtMost(5000.0)
    }

    val nw = 72
    val tPer = 1.0 / f
    val ts = DoubleArray(nw)
    val vs = DoubleArray(nw)
    val isS = DoubleArray(nw)
    val phiRad = z.arg()
    for (k in 0 until nw) {
      val t = 1.5 * tPer * k / (nw - 1)
      ts[k] = t * 1e3
      vs[k] = sin(w * t)
      isS[k] = 0.8 * sin(w * t - phiRad)
    }
    return SingleComponentAcResult(component, z, z.abs(), z.im, phaseDeg, iRms, rel, freqs, zSweep, ts, vs, isS)
  }

  // --- C62–C63: Complex Impedance & Phasors (cross-checked with MNA solveAc!) ---
  data class ImpedancePhasorResult(
    val isParallel: Boolean,
    val impedance: Complex,
    val admittance: Complex,
    val magnitudeOhm: Double,
    val phaseDeg: Double,
    val sourceCurrentRms: Complex,
    val phasorArrows: List<Pair<String, Complex>>,
    val mnaErrorA: Double,
  )

  fun evaluateImpedanceAndPhasors(
    isParallel: Boolean,
    vRmsV: Double,
    frequencyHz: Double,
    rOhm: Double,
    lMh: Double,
    cUf: Double,
  ): ImpedancePhasorResult {
    val r = rOhm.coerceIn(1.0, 2000.0)
    val l = lMh.coerceIn(0.5, 500.0) * 1e-3
    val c = cUf.coerceIn(0.5, 500.0) * 1e-6
    val f = frequencyHz.coerceIn(5.0, 2000.0)
    val w = TWO_PI * f
    val z = if (isParallel) {
      (CircuitAnalysisEngine.parallelRlcImpedance(r, l, c, w) as CircuitResult.Ok).value
    } else {
      (CircuitAnalysisEngine.seriesRlcImpedance(r, l, c, w) as CircuitResult.Ok).value
    }
    val y = z.reciprocal()
    val vPhasor = Complex(vRmsV, 0.0)
    val iPhasor = vPhasor / z

    val arrows = if (!isParallel) {
      listOf(
        "V_R" to iPhasor * r,
        "V_L" to iPhasor * CircuitAnalysisEngine.inductorImpedance(l, w),
        "V_C" to iPhasor * (CircuitAnalysisEngine.capacitorImpedance(c, w) as CircuitResult.Ok).value,
        "V_tot" to vPhasor,
      )
    } else {
      listOf(
        "I_R" to vPhasor / r,
        "I_L" to vPhasor / CircuitAnalysisEngine.inductorImpedance(l, w),
        "I_C" to vPhasor / (CircuitAnalysisEngine.capacitorImpedance(c, w) as CircuitResult.Ok).value,
        "I_tot" to iPhasor,
      )
    }

    val mnaCircuit = if (isParallel) {
      MnaCircuit(
        listOf(
          MnaElement.VoltageSource("Vs", 1, 0, 0.0, acPhasorV = vPhasor),
          MnaElement.Resistor("R", 1, 0, r),
          MnaElement.Inductor("L", 1, 0, l),
          MnaElement.Capacitor("C", 1, 0, c),
        ),
      )
    } else {
      MnaCircuit(
        listOf(
          MnaElement.VoltageSource("Vs", 1, 0, 0.0, acPhasorV = vPhasor),
          MnaElement.Resistor("R", 1, 2, r),
          MnaElement.Inductor("L", 2, 3, l),
          MnaElement.Capacitor("C", 3, 0, c),
        ),
      )
    }
    val ac = (MnaCircuitSolver.solveAc(mnaCircuit, f) as CircuitResult.Ok).value
    val iMna = ac.branchCurrent("Vs") * -1.0
    val err = (iMna - iPhasor).abs()

    return ImpedancePhasorResult(isParallel, z, y, z.abs(), z.arg() * 180.0 / PI, iPhasor, arrows, err)
  }

  // --- C64–C66: Series / Parallel RLC AC Response & Resonance ---
  data class RlcResonanceSweepResult(
    val isParallel: Boolean,
    val resonance: RlcResonanceSummary,
    val operatingFreqHz: Double,
    val operatingZMagOhm: Double,
    val operatingPhaseDeg: Double,
    val operatingCurrentA: Double,
    val sweepFreqsHz: DoubleArray,
    val sweepZMagOhm: DoubleArray,
    val sweepCurrentA: DoubleArray,
    val sweepPhaseDeg: DoubleArray,
  )

  fun evaluateRlcResonanceSweep(
    isParallel: Boolean,
    vRmsV: Double,
    rOhm: Double,
    lMh: Double,
    cUf: Double,
    operatingFreqHz: Double,
  ): RlcResonanceSweepResult {
    val r = rOhm.coerceIn(1.0, 2000.0)
    val l = lMh.coerceIn(0.5, 500.0) * 1e-3
    val c = cUf.coerceIn(0.5, 500.0) * 1e-6
    val res = (CircuitAnalysisEngine.rlcResonance(r, l, c, isParallel) as CircuitResult.Ok).value
    val fOp = operatingFreqHz.coerceIn(res.resonantFreqHz * 0.2, res.resonantFreqHz * 4.0)
    val zOp = if (isParallel) {
      (CircuitAnalysisEngine.parallelRlcImpedance(r, l, c, TWO_PI * fOp) as CircuitResult.Ok).value
    } else {
      (CircuitAnalysisEngine.seriesRlcImpedance(r, l, c, TWO_PI * fOp) as CircuitResult.Ok).value
    }

    val n = 61
    val fLogMin = log10(res.resonantFreqHz * 0.2)
    val fLogMax = log10(res.resonantFreqHz * 4.0)
    val freqs = DoubleArray(n)
    val zs = DoubleArray(n)
    val currs = DoubleArray(n)
    val phases = DoubleArray(n)
    for (k in 0 until n) {
      val fk = 10.0.pow(fLogMin + (fLogMax - fLogMin) * k / (n - 1))
      freqs[k] = fk
      val zk = if (isParallel) {
        (CircuitAnalysisEngine.parallelRlcImpedance(r, l, c, TWO_PI * fk) as CircuitResult.Ok).value
      } else {
        (CircuitAnalysisEngine.seriesRlcImpedance(r, l, c, TWO_PI * fk) as CircuitResult.Ok).value
      }
      zs[k] = zk.abs()
      currs[k] = vRmsV / zk.abs()
      phases[k] = zk.arg() * 180.0 / PI
    }
    return RlcResonanceSweepResult(isParallel, res, fOp, zOp.abs(), zOp.arg() * 180.0 / PI, vRmsV / zOp.abs(), freqs, zs, currs, phases)
  }

  // --- C67–C70: AC Power, Power Factor, Power Triangle & PFC ---
  data class AcPowerAndPfcResult(
    val power: AcPowerSummary,
    val pfc: PowerFactorCorrectionResult?,
    val timesMs: DoubleArray,
    val instantPowerW: DoubleArray,
    val statusNote: String,
  )

  fun evaluateAcPowerAndPfc(
    vRmsV: Double,
    iRmsA: Double,
    phaseDeg: Double, // + = lagging (inductive load), - = leading (capacitive load)
    frequencyHz: Double,
    targetLaggingPf: Double = 0.95,
  ): AcPowerAndPfcResult {
    val conv = CircuitConventions.PHASOR_CONVENTION
    val vPh = Phasors.fromPolar(vRmsV, 0.0, conv)
    val iPh = Phasors.fromPolar(iRmsA, -phaseDeg * PI / 180.0, conv)
    val pwr = CircuitAnalysisEngine.acPowerFromRmsPhasors(vPh, iPh)

    val pfc = if (pwr.isLaggingInductive && pwr.realPowerW > 1e-6 && pwr.powerFactor in 0.01..targetLaggingPf) {
      when (val r = CircuitAnalysisEngine.powerFactorCorrection(pwr.realPowerW, vRmsV, frequencyHz, pwr.powerFactor, targetLaggingPf)) {
        is CircuitResult.Ok -> r.value
        is CircuitResult.Err -> null
      }
    } else null

    val w = TWO_PI * frequencyHz
    val tPer = 1.0 / frequencyHz
    val n = 72
    val ts = DoubleArray(n)
    val ps = DoubleArray(n)
    val vp = pwr.voltagePeakV
    val ip = pwr.currentPeakA
    val phiRad = phaseDeg * PI / 180.0
    for (k in 0 until n) {
      val t = 2.0 * tPer * k / (n - 1)
      ts[k] = t * 1e3
      ps[k] = vp * sin(w * t) * ip * sin(w * t - phiRad)
    }

    val note = when {
      pwr.reactivePowerVar > 1e-6 -> "Lagging (inductive) load: Q > 0; ideal shunt C reduces I_rms."
      pwr.reactivePowerVar < -1e-6 -> "Leading (capacitive) load: Q < 0."
      else -> "Unity power factor (purely resistive)."
    }
    return AcPowerAndPfcResult(pwr, pfc, ts, ps, note)
  }

  // --- C71: Transformers (Ideal + clearly separated Practical Approximation) ---
  data class TransformerEvalResult(
    val isPractical: Boolean,
    val turnsRatio: Double,
    val vSecondaryRmsV: Double,
    val iPrimaryRmsA: Double,
    val iSecondaryRmsA: Double,
    val reflectedZOhm: Double,
    val inputPowerW: Double,
    val outputPowerW: Double,
    val efficiencyPct: Double,
    val voltageRegulationPct: Double,
  )

  fun evaluateTransformer(
    isPractical: Boolean,
    n1: Double,
    n2: Double,
    vPrimaryRmsV: Double,
    rLoadOhm: Double,
    rWindingOhm: Double = 2.0,
    xLeakOhm: Double = 3.0,
  ): TransformerEvalResult {
    val a = (n2 / n1).coerceIn(0.1, 10.0)
    if (!isPractical) {
      val res = (CircuitAnalysisEngine.idealTransformer(n1, n2, Complex(vPrimaryRmsV, 0.0), Complex(rLoadOhm, 0.0)) as CircuitResult.Ok).value
      val pOut = res.secondaryVoltageV.abs() * res.secondaryCurrentA.abs()
      return TransformerEvalResult(false, a, res.secondaryVoltageV.abs(), res.primaryCurrentA.abs(), res.secondaryCurrentA.abs(), res.reflectedPrimaryImpedanceOhm.abs(), pOut, pOut, 100.0, 0.0)
    }
    // Simplified practical series-referred equivalent (Z_eq = R_w + j X_l) + shunt core loss R_c = 1500 Ω
    val zLoadRef = Complex(rLoadOhm / (a * a), 0.0)
    val zSeries = Complex(rWindingOhm, xLeakOhm)
    val zTot = zSeries + zLoadRef
    val i1Load = Complex(vPrimaryRmsV, 0.0) / zTot
    val iCore = vPrimaryRmsV / 1500.0
    val i1 = i1Load + Complex(iCore, 0.0)
    val v2Ref = i1Load * zLoadRef
    val v2 = v2Ref.abs() * a
    val i2 = v2 / rLoadOhm
    val pOut = i2 * i2 * rLoadOhm
    val pLoss = i1Load.abs().pow(2) * rWindingOhm + (vPrimaryRmsV * vPrimaryRmsV / 1500.0)
    val pIn = pOut + pLoss
    val v2NoLoad = vPrimaryRmsV * a
    val vReg = ((v2NoLoad - v2) / max(1e-6, v2)) * 100.0
    return TransformerEvalResult(true, a, v2, i1.abs(), i2, zTot.abs(), pIn, pOut, (pOut / pIn) * 100.0, vReg)
  }

  // --- C72: Mutual induction & coupled coils (with passivity/energy check) ---
  data class MutualInductionResult(
    val coupled: CoupledInductorsResult,
    val isAiding: Boolean,
    val effectiveSeriesH: Double,
    val inducedEmf2PeakV: Double,
    val minQuadraticEnergyJ: Double,
    val isPassiveAndStable: Boolean,
  )

  fun evaluateMutualInduction(
    l1Mh: Double,
    l2Mh: Double,
    couplingK: Double,
    frequencyHz: Double,
    i1PeakA: Double,
    isAiding: Boolean,
  ): MutualInductionResult {
    val l1 = l1Mh.coerceIn(1.0, 500.0) * 1e-3
    val l2 = l2Mh.coerceIn(1.0, 500.0) * 1e-3
    val k = couplingK.coerceIn(0.0, 1.0)
    val w = TWO_PI * frequencyHz.coerceIn(1.0, 2000.0)
    val c = (CircuitAnalysisEngine.coupledInductors(l1, l2, k, w) as CircuitResult.Ok).value
    val m = c.mutualInductanceH
    val lEq = if (isAiding) c.seriesAidingH else c.seriesOpposingH
    val e2Peak = m * w * i1PeakA

    // Energy passivity check: U = 1/2 (L1 I1^2 + L2 I2^2 ± 2 M I1 I2) >= 0 <=> det(L) = L1*L2 - M^2 >= 0
    val detL = l1 * l2 - m * m
    val passive = detL >= -1e-18
    // Minimum energy for I1=1 A over I2 = ∓ (M/L2) I1
    val i2Worst = (if (isAiding) -1.0 else 1.0) * (m / l2) * i1PeakA
    val minU = 0.5 * (l1 * i1PeakA * i1PeakA + l2 * i2Worst * i2Worst + (if (isAiding) 2.0 else -2.0) * m * i1PeakA * i2Worst)

    return MutualInductionResult(c, isAiding, lEq, e2Peak, max(0.0, minU), passive)
  }
}
