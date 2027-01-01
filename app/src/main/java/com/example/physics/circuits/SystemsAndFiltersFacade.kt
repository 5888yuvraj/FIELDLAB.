package com.example.physics.circuits

import com.example.physics.foundations.BodePoint
import com.example.physics.foundations.DcGainResult
import com.example.physics.foundations.LaplaceSolverStatus
import com.example.physics.foundations.PartialFractionResult
import com.example.physics.foundations.PoleZeroReport
import com.example.physics.foundations.Properness
import com.example.physics.foundations.RealPolynomial
import com.example.physics.foundations.RouthHurwitzResult
import com.example.physics.foundations.StabilityStatus
import com.example.physics.foundations.TimeResponseResult
import com.example.physics.foundations.TransferFunction
import com.example.physics.math.Complex
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Pure-JVM facade for Branch C (`C-F`) systems, Laplace analysis, Bode/frequency response,
 * filters, feedback, and PID control (`C103–C110`).
 *
 * Reuses [TransferFunction], [RealPolynomial], [CircuitAnalysisEngine], and [Complex].
 */
object SystemsAndFiltersFacade {

  enum class TfPreset(val label: String) {
    FIRST_ORDER("1st-Order Lag"),
    SECOND_ORDER("2nd-Order RLC"),
    LEAD_LAG("Lead-Lag"),
    NON_MIN_PHASE("Non-Min Phase"),
    INTEGRATOR_LAG("Integrator+Lag"),
  }

  data class TransferFunctionAnalysis(
    val preset: TfPreset,
    val tf: TransferFunction,
    val properness: Properness,
    val dcGain: DcGainResult,
    val poleZero: PoleZeroReport,
    val stepTimeS: DoubleArray,
    val stepOutput: DoubleArray,
    val impulseTimeS: DoubleArray,
    val impulseOutput: DoubleArray,
    val peakStepValue: Double,
    val settlingTimeS: Double,
    val partialFractions: PartialFractionResult,
  )

  enum class LaplaceCircuitKind(val label: String) {
    RC_LOWPASS("RC Low-Pass"),
    RL_CURRENT("RL Step"),
    SERIES_RLC("Series RLC"),
  }

  data class LaplaceCircuitResult(
    val kind: LaplaceCircuitKind,
    val tf: TransferFunction,
    val timeS: DoubleArray,
    val laplaceRk4: DoubleArray,
    val analyticalRef: DoubleArray,
    val maxAgreementError: Double,
    val partialFractions: PartialFractionResult,
    val dampingLabel: String,
    val poles: List<Complex>,
  )

  data class FrequencyResponseSummary(
    val freqsHz: DoubleArray,
    val magLinear: DoubleArray,
    val magDb: DoubleArray,
    val phaseDeg: DoubleArray,
    val realParts: DoubleArray,
    val imagParts: DoubleArray,
    val probeFreqHz: Double,
    val probePoint: BodePoint,
    val bandwidth3DbHz: Double?,
    val peakGainDb: Double,
    val peakFreqHz: Double,
    val qFactorEstimate: Double,
  )

  data class BodeSummary(
    val points: List<BodePoint>,
    val cornerFreqsHz: List<Double>,
    val hfSlopeDbPerDec: Double,
    val gainCrossoverHz: Double?,
    val phaseMarginDeg: Double?,
    val gainMarginDb: Double?,
  )

  enum class FilterResponseType(val label: String) {
    LOW_PASS("Low-Pass"),
    HIGH_PASS("High-Pass"),
    BAND_PASS("Band-Pass"),
    BAND_STOP("Band-Stop"),
  }

  data class FilterAnalysisResult(
    val type: FilterResponseType,
    val order: Int,
    val cutoffOrCenterHz: Double,
    val qFactor: Double,
    val points: List<BodePoint>,
    val dcGainDb: Double,
    val fcGainDb: Double,
    val hfGainDb: Double,
    val bandwidthHz: Double?,
    val rcCrossCheckError: Double?,
  )

  enum class ActiveAlignment(val label: String, val q: Double) {
    BESSEL("Bessel (Q=0.577)", 0.5774),
    BUTTERWORTH("Butterworth (Q=0.707)", 0.7071),
    CHEBYSHEV_1DB("Chebyshev (Q=0.956)", 0.9565),
  }

  data class ActiveVsPassiveResult(
    val alignment: ActiveAlignment,
    val f0Hz: Double,
    val gbwHz: Double,
    val freqsHz: DoubleArray,
    val passiveDb: DoubleArray,
    val activeIdealDb: DoubleArray,
    val activeGbwLimitedDb: DoubleArray,
    val passiveRollOffDbDec: Double,
    val activeRollOffDbDec: Double,
    val passbandDroopAtHalfFcDb: Double,
    val gbwDegradationAt5FcDb: Double,
  )

  data class FeedbackAnalysisResult(
    val negativeFeedback: Boolean,
    val loopGainK: Double,
    val beta: Double,
    val closedLoopTf: TransferFunction,
    val routh: RouthHurwitzResult,
    val dcClosedLoopGain: Double?,
    val dcSensitivity: Double,
    val stepTimeS: DoubleArray,
    val stepOutput: DoubleArray,
    val closedLoopPoles: List<Complex>,
  )

  data class ControlSystemResult(
    val closedLoopTf: TransferFunction,
    val routh: RouthHurwitzResult,
    val timeS: DoubleArray,
    val response: DoubleArray,
    val reference: Double,
    val overshootPct: Double,
    val riseTimeS: Double,
    val settlingTime2PctS: Double,
    val steadyStateError: Double,
    val phaseMarginDeg: Double?,
    val gainMarginDb: Double?,
    val stability: StabilityStatus,
  )

  private fun logSpace(fMin: Double, fMax: Double, count: Int): DoubleArray {
    val lo = log10(fMin)
    val hi = log10(fMax)
    return DoubleArray(count) { i -> 10.0.pow(lo + (hi - lo) * i / (count - 1).toDouble()) }
  }

  /** C103 — Transfer function builder, poles/zeros, partial fractions, step & impulse responses. */
  fun evaluateTransferFunction(
    preset: TfPreset,
    gainK: Double = 1.0,
    omegaNRadPerS: Double = 10.0,
    zeta: Double = 0.45,
    zeroLoc: Double = 5.0,
  ): CircuitResult<TransferFunctionAnalysis> {
    if (!gainK.isFinite() || !omegaNRadPerS.isFinite() || omegaNRadPerS <= 0.0 ||
      !zeta.isFinite() || zeta < -0.5 || !zeroLoc.isFinite() || zeroLoc <= 0.0
    ) {
      return CircuitResult.Err(CircuitFailure.InvalidInput("Parameters out of valid range"))
    }
    val tf = when (preset) {
      TfPreset.FIRST_ORDER -> TransferFunction.firstOrder(gainK, 1.0 / omegaNRadPerS)
      TfPreset.SECOND_ORDER -> TransferFunction.secondOrder(gainK, omegaNRadPerS, zeta)
      TfPreset.LEAD_LAG -> {
        val tauP = 1.0 / omegaNRadPerS
        val tauZ = 1.0 / zeroLoc
        TransferFunction.of(doubleArrayOf(gainK * tauZ, gainK), doubleArrayOf(tauP, 1.0))
      }
      TfPreset.NON_MIN_PHASE -> {
        // K * (-s/z + 1) * ω_n² / (s² + 2ζω_n s + ω_n²)
        val wn2 = omegaNRadPerS * omegaNRadPerS
        val num = RealPolynomial.fromDescending(-gainK * wn2 / zeroLoc, gainK * wn2)
        val den = RealPolynomial.fromDescending(1.0, 2.0 * zeta * omegaNRadPerS, wn2)
        TransferFunction.of(num, den)
      }
      TfPreset.INTEGRATOR_LAG -> {
        // K * ω_n / (s (s + ω_n))
        val num = RealPolynomial.fromDescending(gainK * omegaNRadPerS)
        val den = RealPolynomial.fromDescending(1.0, omegaNRadPerS, 0.0)
        TransferFunction.of(num, den)
      }
    }
    val pz = tf.analyzePolesAndZeros()
    val tEnd = (10.0 / omegaNRadPerS).coerceIn(0.2, 20.0)
    val step = tf.stepResponse(tEnd, stepCount = 240)
    val (stT, stY, peak) = when (step) {
      is TimeResponseResult.Ok -> Triple(step.data.timeS, step.data.output, step.data.peakValue)
      is TimeResponseResult.Err -> Triple(doubleArrayOf(0.0, tEnd), doubleArrayOf(0.0, 0.0), 0.0)
    }
    val imp = tf.impulseResponse(tEnd, stepCount = 240)
    val (imT, imY) = when (imp) {
      is TimeResponseResult.Ok -> imp.data.timeS to imp.data.output
      is TimeResponseResult.Err -> doubleArrayOf(0.0, tEnd) to doubleArrayOf(0.0, 0.0)
    }
    val finalVal = when (val g = tf.dcGain()) {
      is DcGainResult.Finite -> g.gain
      is DcGainResult.PoleAtOrigin -> Double.NaN
    }
    val settling = if (finalVal.isFinite() && abs(finalVal) > 1e-6) {
      val band = 0.02 * abs(finalVal)
      var ts = tEnd
      for (i in stY.indices.reversed()) {
        if (abs(stY[i] - finalVal) > band) {
          ts = stT.getOrElse(i + 1) { tEnd }
          break
        }
      }
      ts
    } else Double.NaN

    return CircuitResult.Ok(
      TransferFunctionAnalysis(
        preset = preset,
        tf = tf,
        properness = tf.properness,
        dcGain = tf.dcGain(),
        poleZero = pz,
        stepTimeS = stT,
        stepOutput = stY,
        impulseTimeS = imT,
        impulseOutput = imY,
        peakStepValue = peak,
        settlingTimeS = settling,
        partialFractions = tf.partialFractions(),
      ),
    )
  }

  /** C104 — Laplace-domain RC, RL, and series RLC analysis with analytical cross-check. */
  fun evaluateLaplaceCircuit(
    kind: LaplaceCircuitKind,
    rOhm: Double,
    lMh: Double,
    cUf: Double,
  ): CircuitResult<LaplaceCircuitResult> {
    if (!rOhm.isFinite() || rOhm <= 0.0 || !lMh.isFinite() || lMh <= 0.0 || !cUf.isFinite() || cUf <= 0.0) {
      return CircuitResult.Err(CircuitFailure.InvalidInput("R, L, C must be finite and > 0"))
    }
    val lH = lMh * 1e-3
    val cF = cUf * 1e-6
    val (tf, tEnd, dampingLabel) = when (kind) {
      LaplaceCircuitKind.RC_LOWPASS -> {
        val tau = rOhm * cF
        Triple(TransferFunction.firstOrder(1.0, tau), 6.0 * tau, "1st-order τ=${"%.2f".format(tau * 1e3)} ms")
      }
      LaplaceCircuitKind.RL_CURRENT -> {
        val tau = lH / rOhm
        Triple(TransferFunction.firstOrder(1.0 / rOhm, tau), 6.0 * tau, "1st-order τ=${"%.2f".format(tau * 1e3)} ms")
      }
      LaplaceCircuitKind.SERIES_RLC -> {
        val wn = 1.0 / sqrt(lH * cF)
        val alpha = rOhm / (2.0 * lH)
        val zeta = alpha / wn
        val label = when {
          abs(zeta - 1.0) < 0.03 -> "Critically damped (ζ=${"%.2f".format(zeta)})"
          zeta < 1.0 -> "Underdamped (ζ=${"%.2f".format(zeta)})"
          else -> "Overdamped (ζ=${"%.2f".format(zeta)})"
        }
        val tSpan = (12.0 / max(alpha, wn * 0.2)).coerceIn(1e-4, 0.5)
        Triple(TransferFunction.secondOrder(1.0, wn, zeta), tSpan, label)
      }
    }
    val rk = tf.stepResponse(tEnd, stepCount = 300)
    if (rk is TimeResponseResult.Err) {
      return CircuitResult.Err(CircuitFailure.ConvergenceFailure(rk.reason))
    }
    val data = (rk as TimeResponseResult.Ok).data
    val ref = DoubleArray(data.timeS.size) { i ->
      val t = data.timeS[i]
      when (kind) {
        LaplaceCircuitKind.RC_LOWPASS ->
          (CircuitAnalysisEngine.rcStepResponse(rOhm, cF, 1.0, 0.0, t) as CircuitResult.Ok).value.capacitorVoltageOrInductorCurrent
        LaplaceCircuitKind.RL_CURRENT ->
          (CircuitAnalysisEngine.rlStepResponse(rOhm, lH, 1.0, 0.0, t) as CircuitResult.Ok).value.capacitorVoltageOrInductorCurrent
        LaplaceCircuitKind.SERIES_RLC ->
          (CircuitAnalysisEngine.seriesRlcStepResponse(rOhm, lH, cF, 1.0, 0.0, 0.0, t) as CircuitResult.Ok).value.capacitorVoltageAtTV
      }
    }
    var maxErr = 0.0
    for (i in ref.indices) maxErr = max(maxErr, abs(data.output[i] - ref[i]))
    val pz = tf.analyzePolesAndZeros()
    return CircuitResult.Ok(
      LaplaceCircuitResult(
        kind = kind,
        tf = tf,
        timeS = data.timeS,
        laplaceRk4 = data.output,
        analyticalRef = ref,
        maxAgreementError = maxErr,
        partialFractions = tf.partialFractions(),
        dampingLabel = dampingLabel,
        poles = pz.poles.roots,
      ),
    )
  }

  /** C105 — Steady-state sinusoidal frequency response `H(jω)` with Nyquist locus and -3 dB BW. */
  fun evaluateFrequencyResponse(
    f0Hz: Double,
    zeta: Double,
    probeFreqHz: Double,
  ): CircuitResult<FrequencyResponseSummary> {
    if (!f0Hz.isFinite() || f0Hz <= 0.0 || !zeta.isFinite() || zeta <= 0.0 || !probeFreqHz.isFinite() || probeFreqHz <= 0.0) {
      return CircuitResult.Err(CircuitFailure.InvalidInput("f0, zeta, probeFreq must be > 0"))
    }
    val w0 = 2.0 * PI * f0Hz
    val tf = TransferFunction.secondOrder(1.0, w0, zeta)
    val freqs = logSpace(f0Hz * 0.05, f0Hz * 20.0, 180)
    val omegas = DoubleArray(freqs.size) { 2.0 * PI * freqs[it] }
    val bode = tf.bodeSweep(omegas, unwrapPhase = true)
    val magLin = DoubleArray(bode.size) { bode[it].magnitudeLinear }
    val magDb = DoubleArray(bode.size) { bode[it].magnitudeDb }
    val phDeg = DoubleArray(bode.size) { bode[it].phaseDeg }
    val re = DoubleArray(bode.size) { bode[it].response.re }
    val im = DoubleArray(bode.size) { bode[it].response.im }

    var peakIdx = 0
    for (i in 1 until magDb.size) if (magDb[i] > magDb[peakIdx]) peakIdx = i
    val bwTarget = -3.0
    var bwHz: Double? = null
    for (i in 1 until magDb.size) {
      if (magDb[i - 1] >= bwTarget && magDb[i] < bwTarget) {
        val frac = (bwTarget - magDb[i - 1]) / (magDb[i] - magDb[i - 1])
        bwHz = freqs[i - 1] + frac * (freqs[i] - freqs[i - 1])
        break
      }
    }
    val probe = tf.bodeSweep(doubleArrayOf(2.0 * PI * probeFreqHz), unwrapPhase = false).first()
    return CircuitResult.Ok(
      FrequencyResponseSummary(
        freqsHz = freqs,
        magLinear = magLin,
        magDb = magDb,
        phaseDeg = phDeg,
        realParts = re,
        imagParts = im,
        probeFreqHz = probeFreqHz,
        probePoint = probe,
        bandwidth3DbHz = bwHz,
        peakGainDb = magDb[peakIdx],
        peakFreqHz = freqs[peakIdx],
        qFactorEstimate = 1.0 / (2.0 * zeta),
      ),
    )
  }

  /** C106 — Log-frequency Bode magnitude & phase plot with corner frequencies and margins. */
  fun evaluateBodePlot(
    gainK: Double,
    corner1Hz: Double,
    corner2Hz: Double,
    addZero: Boolean,
  ): CircuitResult<BodeSummary> {
    if (!gainK.isFinite() || gainK <= 0.0 || corner1Hz <= 0.0 || corner2Hz <= 0.0) {
      return CircuitResult.Err(CircuitFailure.InvalidInput("Gain and corner frequencies must be > 0"))
    }
    val w1 = 2.0 * PI * corner1Hz
    val w2 = 2.0 * PI * corner2Hz
    val p1 = RealPolynomial.fromDescending(1.0 / w1, 1.0)
    val p2 = RealPolynomial.fromDescending(1.0 / w2, 1.0)
    val num = if (addZero) RealPolynomial.fromDescending(gainK / (w1 * 0.25), gainK) else RealPolynomial.fromDescending(gainK)
    val tf = TransferFunction.of(num, p1 * p2)
    val fMin = minOf(corner1Hz, corner2Hz) * 0.01
    val fMax = maxOf(corner1Hz, corner2Hz) * 100.0
    val freqs = logSpace(fMin, fMax, 200)
    val pts = tf.bodeSweep(DoubleArray(freqs.size) { 2.0 * PI * freqs[it] }, unwrapPhase = true)
    val hfSlope = (pts.last().magnitudeDb - pts[pts.size - 15].magnitudeDb) /
      (log10(pts.last().frequencyHz) - log10(pts[pts.size - 15].frequencyHz))
    val (wGc, pm, gm) = computeMargins(pts)
    val corners = buildList {
      add(corner1Hz)
      add(corner2Hz)
      if (addZero) add(corner1Hz * 0.25)
    }.sorted()
    return CircuitResult.Ok(
      BodeSummary(
        points = pts,
        cornerFreqsHz = corners,
        hfSlopeDbPerDec = hfSlope,
        gainCrossoverHz = wGc,
        phaseMarginDeg = pm,
        gainMarginDb = gm,
      ),
    )
  }

  /** C107 — Low-pass, High-pass, Band-pass, and Band-stop (notch) filters. */
  fun evaluateFilter(
    type: FilterResponseType,
    order: Int,
    fcHz: Double,
    qFactor: Double,
  ): CircuitResult<FilterAnalysisResult> {
    if (fcHz <= 0.0 || qFactor <= 0.05 || order !in 1..2) {
      return CircuitResult.Err(CircuitFailure.InvalidInput("Require fc > 0, Q > 0.05, order in {1,2}"))
    }
    val effOrder = if (type == FilterResponseType.BAND_PASS || type == FilterResponseType.BAND_STOP) 2 else order
    val w0 = 2.0 * PI * fcHz
    val w02 = w0 * w0
    val tf = when (type) {
      FilterResponseType.LOW_PASS -> if (effOrder == 1) {
        TransferFunction.firstOrder(1.0, 1.0 / w0)
      } else {
        TransferFunction.of(doubleArrayOf(w02), doubleArrayOf(1.0, w0 / qFactor, w02))
      }
      FilterResponseType.HIGH_PASS -> if (effOrder == 1) {
        TransferFunction.of(doubleArrayOf(1.0, 0.0), doubleArrayOf(1.0, w0))
      } else {
        TransferFunction.of(doubleArrayOf(1.0, 0.0, 0.0), doubleArrayOf(1.0, w0 / qFactor, w02))
      }
      FilterResponseType.BAND_PASS ->
        TransferFunction.of(doubleArrayOf(w0 / qFactor, 0.0), doubleArrayOf(1.0, w0 / qFactor, w02))
      FilterResponseType.BAND_STOP ->
        TransferFunction.of(doubleArrayOf(1.0, 0.0, w02), doubleArrayOf(1.0, w0 / qFactor, w02))
    }
    val freqs = logSpace(fcHz * 0.02, fcHz * 50.0, 180)
    val pts = tf.bodeSweep(DoubleArray(freqs.size) { 2.0 * PI * freqs[it] }, unwrapPhase = true)
    val fcPt = tf.bodeSweep(doubleArrayOf(w0), unwrapPhase = false).first()
    val bw = if (type == FilterResponseType.BAND_PASS || type == FilterResponseType.BAND_STOP) fcHz / qFactor else fcHz
    // Cross-check 1st-order LP/HP against CircuitAnalysisEngine.rcFilterResponse
    val crossErr = if (effOrder == 1 && (type == FilterResponseType.LOW_PASS || type == FilterResponseType.HIGH_PASS)) {
      val r = 1000.0
      val c = 1.0 / (2.0 * PI * fcHz * r)
      val ref = (CircuitAnalysisEngine.rcFilterResponse(r, c, fcHz, highPass = type == FilterResponseType.HIGH_PASS) as CircuitResult.Ok).value
      abs(fcPt.magnitudeLinear - ref.magnitude)
    } else null

    return CircuitResult.Ok(
      FilterAnalysisResult(
        type = type,
        order = effOrder,
        cutoffOrCenterHz = fcHz,
        qFactor = qFactor,
        points = pts,
        dcGainDb = pts.first().magnitudeDb.coerceAtLeast(-80.0),
        fcGainDb = fcPt.magnitudeDb.coerceAtLeast(-80.0),
        hfGainDb = pts.last().magnitudeDb.coerceAtLeast(-80.0),
        bandwidthHz = bw,
        rcCrossCheckError = crossErr,
      ),
    )
  }

  /** C108 — Passive cascaded RC (2nd-order, Q<=0.5) vs Active Sallen-Key filter with op-amp GBW limit. */
  fun evaluateActiveVsPassive(
    alignment: ActiveAlignment,
    f0Hz: Double,
    gbwMhz: Double,
  ): CircuitResult<ActiveVsPassiveResult> {
    if (f0Hz <= 0.0 || gbwMhz <= 0.0) {
      return CircuitResult.Err(CircuitFailure.InvalidInput("f0Hz and gbwMhz must be > 0"))
    }
    val w0 = 2.0 * PI * f0Hz
    val w02 = w0 * w0
    // Two identical buffered-free cascaded RC stages: 1 / (s² + 3 w0 s + w0²) (Q = 1/3)
    val passiveTf = TransferFunction.of(doubleArrayOf(w02), doubleArrayOf(1.0, 3.0 * w0, w02))
    val activeTf = TransferFunction.of(doubleArrayOf(w02), doubleArrayOf(1.0, w0 / alignment.q, w02))
    val gbwHz = gbwMhz * 1e6
    val freqs = logSpace(f0Hz * 0.05, f0Hz * 20.0, 160)
    val pDb = DoubleArray(freqs.size)
    val aIdealDb = DoubleArray(freqs.size)
    val aGbwDb = DoubleArray(freqs.size)
    for (i in freqs.indices) {
      val f = freqs[i]
      val w = 2.0 * PI * f
      val hp = passiveTf.frequencyResponse(w).abs()
      val ha = activeTf.frequencyResponse(w).abs()
      // First-order op-amp open-loop pole factor A(jf) = GBW / (jf) reduces high-freq Sallen-Key gain
      val opAmpGain = gbwHz / f
      val loopFactor = opAmpGain / sqrt(1.0 + opAmpGain * opAmpGain)
      pDb[i] = if (hp > 0.0) 20.0 * log10(hp) else -80.0
      aIdealDb[i] = if (ha > 0.0) 20.0 * log10(ha) else -80.0
      val hLim = ha * loopFactor
      aGbwDb[i] = if (hLim > 0.0) 20.0 * log10(hLim) else -80.0
    }
    val idxHalf = freqs.indexOfFirst { it >= f0Hz * 0.5 }.coerceAtLeast(0)
    val idx5 = freqs.indexOfFirst { it >= f0Hz * 5.0 }.coerceAtLeast(freqs.lastIndex)
    val pSlope = (pDb.last() - pDb[pDb.size - 15]) / (log10(freqs.last()) - log10(freqs[freqs.size - 15]))
    val aSlope = (aIdealDb.last() - aIdealDb[aIdealDb.size - 15]) / (log10(freqs.last()) - log10(freqs[freqs.size - 15]))
    return CircuitResult.Ok(
      ActiveVsPassiveResult(
        alignment = alignment,
        f0Hz = f0Hz,
        gbwHz = gbwHz,
        freqsHz = freqs,
        passiveDb = pDb,
        activeIdealDb = aIdealDb,
        activeGbwLimitedDb = aGbwDb,
        passiveRollOffDbDec = pSlope,
        activeRollOffDbDec = aSlope,
        passbandDroopAtHalfFcDb = aIdealDb[idxHalf] - pDb[idxHalf],
        gbwDegradationAt5FcDb = aIdealDb[idx5] - aGbwDb[idx5],
      ),
    )
  }

  /** C109 — Closed-loop feedback G / (1 ± GH) with sensitivity and Routh–Hurwitz stability. */
  fun evaluateFeedback(
    loopGainK: Double,
    beta: Double,
    negativeFeedback: Boolean,
    thirdOrderPlant: Boolean = true,
  ): CircuitResult<FeedbackAnalysisResult> {
    if (!loopGainK.isFinite() || loopGainK <= 0.0 || !beta.isFinite() || beta < 0.0) {
      return CircuitResult.Err(CircuitFailure.InvalidInput("Require K > 0 and beta >= 0"))
    }
    // Plant: K / (s+1)^3 (can go unstable at K*beta >= 8) or K / (s+1)^2
    val den = if (thirdOrderPlant) {
      RealPolynomial.fromDescending(1.0, 3.0, 3.0, 1.0)
    } else {
      RealPolynomial.fromDescending(1.0, 2.0, 1.0)
    }
    val g = TransferFunction.of(RealPolynomial.fromDescending(loopGainK), den)
    val h = TransferFunction.of(RealPolynomial.fromDescending(beta), RealPolynomial.ONE)
    val cl = g.feedback(h, negativeFeedback = negativeFeedback)
    val routh = cl.routhHurwitzAnalysis()
    val pz = cl.analyzePolesAndZeros()
    val dcCl = when (val dc = cl.dcGain()) {
      is DcGainResult.Finite -> dc.gain
      is DcGainResult.PoleAtOrigin -> null
    }
    val l0 = loopGainK * beta
    val sens = if (negativeFeedback) 1.0 / (1.0 + l0) else 1.0 / (1.0 - l0).let { if (abs(it) < 1e-6) 1e-6 else it }
    val step = cl.stepResponse(10.0, stepCount = 240)
    val (stT, stY) = when (step) {
      is TimeResponseResult.Ok -> step.data.timeS to step.data.output.map { it.coerceIn(-25.0, 25.0) }.toDoubleArray()
      is TimeResponseResult.Err -> doubleArrayOf(0.0, 10.0) to doubleArrayOf(0.0, 0.0)
    }
    return CircuitResult.Ok(
      FeedbackAnalysisResult(
        negativeFeedback = negativeFeedback,
        loopGainK = loopGainK,
        beta = beta,
        closedLoopTf = cl,
        routh = routh,
        dcClosedLoopGain = dcCl,
        dcSensitivity = sens,
        stepTimeS = stT,
        stepOutput = stY,
        closedLoopPoles = pz.poles.roots,
      ),
    )
  }

  /** C110 — PID control of a 2nd-order plant `1 / (s² + 2ζω_n s + ω_n²)` with margins & metrics. */
  fun evaluateControlSystem(
    kp: Double,
    ki: Double,
    kd: Double,
    zeta: Double = 0.35,
    omegaN: Double = 2.0,
    tEndS: Double = 8.0,
  ): CircuitResult<ControlSystemResult> {
    if (!kp.isFinite() || kp < 0.0 || !ki.isFinite() || ki < 0.0 || !kd.isFinite() || kd < 0.0 ||
      !zeta.isFinite() || zeta < 0.0 || !omegaN.isFinite() || omegaN <= 0.0
    ) {
      return CircuitResult.Err(CircuitFailure.InvalidInput("PID gains must be >= 0, zeta >= 0, omegaN > 0"))
    }
    // Filtered PID: C(s) = (K_d N s² + (K_p N + K_i) s + K_i N) / (s (s + N))?
    // Keep strictly proper & clean for degree-4 RK4: C(s) = ((Kp + Kd*N)*s² + (Ki + Kp*N)*s + Ki*N) / (s*(s + N))
    // Wait: with plant ω_n²/(s² + 2ζω_n s + ω_n²), total degree is 4 (strictly proper!).
    val nFilt = 10.0
    val cNum = RealPolynomial.fromDescending(kp + kd * nFilt, ki + kp * nFilt, ki * nFilt)
    val cDen = RealPolynomial.fromDescending(1.0, nFilt, 0.0)
    val controller = TransferFunction.of(cNum, cDen)
    val wn2 = omegaN * omegaN
    val plant = TransferFunction.of(
      RealPolynomial.fromDescending(wn2),
      RealPolynomial.fromDescending(1.0, 2.0 * zeta * omegaN, wn2),
    )
    val openLoop = controller.series(plant)
    val closedLoop = openLoop.feedback(TransferFunction.UNITY, negativeFeedback = true)
    val routh = closedLoop.routhHurwitzAnalysis()
    val step = closedLoop.stepResponse(tEndS, stepCount = 300)
    val (ts, ys) = when (step) {
      is TimeResponseResult.Ok -> step.data.timeS to step.data.output.map { it.coerceIn(-4.0, 4.0) }.toDoubleArray()
      is TimeResponseResult.Err -> doubleArrayOf(0.0, tEndS) to doubleArrayOf(0.0, 0.0)
    }
    val finalVal = ys.last()
    val peak = ys.maxOrNull() ?: 0.0
    val overshoot = if (peak > 1.0 && routh.status == StabilityStatus.ASYMPTOTICALLY_STABLE) {
      ((peak - 1.0) * 100.0).coerceAtLeast(0.0)
    } else 0.0
    val t10 = ts.indices.firstOrNull { ys[it] >= 0.1 }?.let { ts[it] } ?: tEndS
    val t90 = ts.indices.firstOrNull { ys[it] >= 0.9 }?.let { ts[it] } ?: tEndS
    val rise = max(0.0, t90 - t10)
    var settle = tEndS
    for (i in ys.indices.reversed()) {
      if (abs(ys[i] - 1.0) > 0.02) {
        settle = ts.getOrElse(i + 1) { tEndS }
        break
      }
    }
    val olFreqs = logSpace(0.05, 50.0, 220)
    val olPts = openLoop.bodeSweep(DoubleArray(olFreqs.size) { 2.0 * PI * olFreqs[it] }, unwrapPhase = true)
    val (_, pm, gm) = computeMargins(olPts)
    return CircuitResult.Ok(
      ControlSystemResult(
        closedLoopTf = closedLoop,
        routh = routh,
        timeS = ts,
        response = ys,
        reference = 1.0,
        overshootPct = overshoot,
        riseTimeS = rise,
        settlingTime2PctS = settle,
        steadyStateError = abs(1.0 - finalVal),
        phaseMarginDeg = pm,
        gainMarginDb = gm,
        stability = routh.status,
      ),
    )
  }

  private fun computeMargins(points: List<BodePoint>): Triple<Double?, Double?, Double?> {
    var gcHz: Double? = null
    var pmDeg: Double? = null
    for (i in 1 until points.size) {
      val a = points[i - 1]
      val b = points[i]
      if (a.magnitudeDb >= 0.0 && b.magnitudeDb < 0.0) {
        val frac = a.magnitudeDb / (a.magnitudeDb - b.magnitudeDb)
        gcHz = a.frequencyHz + frac * (b.frequencyHz - a.frequencyHz)
        val ph = a.phaseDeg + frac * (b.phaseDeg - a.phaseDeg)
        pmDeg = 180.0 + ph
        break
      }
    }
    var gmDb: Double? = null
    for (i in 1 until points.size) {
      val a = points[i - 1]
      val b = points[i]
      if (a.phaseDeg >= -180.0 && b.phaseDeg < -180.0) {
        val frac = (-180.0 - a.phaseDeg) / (b.phaseDeg - a.phaseDeg)
        val magDb = a.magnitudeDb + frac * (b.magnitudeDb - a.magnitudeDb)
        gmDb = -magDb
        break
      }
    }
    return Triple(gcHz, pmDeg, gmDb)
  }
}
