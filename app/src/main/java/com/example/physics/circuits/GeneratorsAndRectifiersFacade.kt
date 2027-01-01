package com.example.physics.circuits

import com.example.physics.electromagnetism.EmResult
import com.example.physics.electromagnetism.MagnetostaticsAndInductionEngine
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure Kotlin/JVM facade for C73–C75 (Generators, Rectification, Filtering & Smoothing)
 * and the extended circuit-level rectifier comparison for C85.
 *
 * Reuses [MagnetostaticsAndInductionEngine.generatorEmf], [MagnetostaticsAndInductionEngine.faradayInducedEmf],
 * and [CircuitAnalysisEngine.idealRectifierSummary] without duplicating core laws.
 */
object GeneratorsAndRectifiersFacade {

  enum class RectifierTopology(val label: String, val isFullWave: Boolean, val diodeDropCount: Int, val diodeCount: Int) {
    HALF_WAVE("Half-Wave (1D)", false, 1, 1),
    CENTER_TAP("Center-Tap (2D)", true, 1, 2),
    BRIDGE("Bridge (4D)", true, 2, 4),
  }

  enum class FilterTopology(val label: String) {
    CAPACITOR("C Shunt"),
    LC_CHOKE("LC Choke"),
    PI_FILTER("π (C–L–C)"),
  }

  data class GeneratorResult(
    val turns: Int,
    val bFieldT: Double,
    val coilAreaM2: Double,
    val polePairs: Int,
    val shaftRpm: Double,
    val mechanicalOmegaRadPerS: Double,
    val electricalFreqHz: Double,
    val electricalOmegaRadPerS: Double,
    val phaseRad: Double,
    val peakEmfV: Double,
    val rmsEmfV: Double,
    val maxFluxWb: Double,
    val maxFluxLinkageWbTurns: Double,
    val timesMs: DoubleArray,
    val fluxLinkageWbTurns: DoubleArray,
    val emfV: DoubleArray,
    val angleDeg: DoubleArray,
    val instantEmfV: Double,
    val instantDFluxDtWbPerS: Double,
  )

  data class RectifierResult(
    val topology: RectifierTopology,
    val vPeakInV: Double,
    val vPeakOutV: Double,
    val diodeDropTotalV: Double,
    val frequencyHz: Double,
    val rippleFreqHz: Double,
    val loadResistanceOhm: Double,
    val vDcV: Double,
    val vRmsOutV: Double,
    val iDcMa: Double,
    val formFactor: Double,
    val rippleFactor: Double,
    val rectificationEfficiencyPct: Double,
    val pivV: Double,
    val conductionAngleDeg: Double,
    val idealVdcV: Double,
    val idealVrmsV: Double,
    val idealRippleFactor: Double,
    val secondaryRmsV: Double,
    val transformerUtilFactor: Double,
    val peakDiodeSurgeRatio: Double,
    val phaseDeg: DoubleArray,
    val vInV: DoubleArray,
    val vOutV: DoubleArray,
    val activeDiodePath: IntArray, // +1 positive path, -1 negative full-wave path, 0 blocking
  )

  data class FilterResult(
    val rectifier: RectifierTopology,
    val filter: FilterTopology,
    val vPeakInV: Double,
    val diodeDropV: Double,
    val frequencyHz: Double,
    val rippleFreqHz: Double,
    val loadResistanceOhm: Double,
    val capacitanceUf: Double,
    val inductanceMh: Double,
    val vDcSteadyV: Double,
    val vRipplePpV: Double,
    val vRippleRmsV: Double,
    val rippleFactorPct: Double,
    val loadCurrentMa: Double,
    val rcTimeConstantMs: Double,
    val startupPeakV: Double,
    val analyticRcRippleV: Double,
    val lcAttenuationFactor: Double,
    val timesMs: DoubleArray,
    val vRectifiedV: DoubleArray,
    val vFilteredV: DoubleArray,
    val capChargingFlags: BooleanArray,
  )

  fun describeFailure(f: CircuitFailure): String = when (f) {
    is CircuitFailure.InvalidInput -> f.detail
    is CircuitFailure.NonFiniteInput -> f.detail
    is CircuitFailure.NonFiniteOutput -> f.detail
    is CircuitFailure.SingularNetwork -> f.detail
    is CircuitFailure.InvalidTopology -> f.detail
    is CircuitFailure.ConvergenceFailure -> f.detail
  }

  private fun invalid(msg: String): CircuitResult.Err =
    CircuitResult.Err(CircuitFailure.InvalidInput(msg))

  private fun nonFinite(msg: String): CircuitResult.Err =
    CircuitResult.Err(CircuitFailure.NonFiniteInput(msg))

  /**
   * C73 — Idealized single-phase AC rotating-coil generator using Faraday's law via
   * [MagnetostaticsAndInductionEngine.generatorEmf] and [MagnetostaticsAndInductionEngine.faradayInducedEmf].
   * Electrical frequency `f_e = p_pairs * RPM / 60`.
   */
  fun evaluateGenerator(
    turns: Int,
    bFieldT: Double,
    coilAreaM2: Double,
    shaftRpm: Double,
    polePairs: Int = 1,
    phaseDeg: Double = 0.0,
    probePhaseDeg: Double = 90.0,
  ): CircuitResult<GeneratorResult> {
    if (turns !in 1..10_000) return invalid("Turns N must be in 1..10000")
    if (polePairs !in 1..24) return invalid("Pole pairs must be in 1..24")
    if (!bFieldT.isFinite() || !coilAreaM2.isFinite() || !shaftRpm.isFinite() ||
      !phaseDeg.isFinite() || !probePhaseDeg.isFinite()
    ) return nonFinite("Generator parameters must be finite")
    if (bFieldT <= 0.0 || coilAreaM2 <= 0.0 || shaftRpm <= 0.0) {
      return invalid("Require B > 0, A > 0, and shaft RPM > 0")
    }

    val omegaMech = 2.0 * PI * shaftRpm / 60.0
    val freqElec = polePairs * shaftRpm / 60.0
    val omegaElec = 2.0 * PI * freqElec
    val phi0 = phaseDeg * PI / 180.0
    val maxFlux = bFieldT * coilAreaM2
    val maxLinkage = turns * maxFlux
    val periodS = 1.0 / freqElec
    val totalS = 2.0 * periodS
    val samples = 161

    val timesMs = DoubleArray(samples)
    val linkage = DoubleArray(samples)
    val emf = DoubleArray(samples)
    val angles = DoubleArray(samples)

    for (i in 0 until samples) {
      val t = totalS * i / (samples - 1)
      val thetaElec = omegaElec * t + phi0
      val tShifted = thetaElec / omegaElec
      val em = MagnetostaticsAndInductionEngine.generatorEmf(
        turns = turns,
        bMagT = bFieldT,
        coilAreaM2 = coilAreaM2,
        omegaRadPerS = omegaElec,
        timeS = tShifted,
      )
      if (em !is EmResult.Ok) return invalid("Generator EMF evaluation failed")
      timesMs[i] = t * 1e3
      angles[i] = (omegaElec * t) * 180.0 / PI
      linkage[i] = maxLinkage * cos(thetaElec)
      emf[i] = em.value
    }

    val peakEmf = maxLinkage * omegaElec
    val rmsEmf = peakEmf / sqrt(2.0)
    val probeRad = probePhaseDeg * PI / 180.0 + phi0
    val dFluxDt = -maxFlux * omegaElec * sin(probeRad)
    val faraday = MagnetostaticsAndInductionEngine.faradayInducedEmf(turns, dFluxDt)
    if (faraday !is EmResult.Ok) return invalid("Faraday EMF evaluation failed")

    return CircuitResult.Ok(
      GeneratorResult(
        turns = turns,
        bFieldT = bFieldT,
        coilAreaM2 = coilAreaM2,
        polePairs = polePairs,
        shaftRpm = shaftRpm,
        mechanicalOmegaRadPerS = omegaMech,
        electricalFreqHz = freqElec,
        electricalOmegaRadPerS = omegaElec,
        phaseRad = phi0,
        peakEmfV = peakEmf,
        rmsEmfV = rmsEmf,
        maxFluxWb = maxFlux,
        maxFluxLinkageWbTurns = maxLinkage,
        timesMs = timesMs,
        fluxLinkageWbTurns = linkage,
        emfV = emf,
        angleDeg = angles,
        instantEmfV = faraday.value.emfV,
        instantDFluxDtWbPerS = dFluxDt,
      ),
    )
  }

  /**
   * C74 & C85 — Ideal and practical piecewise-constant diode-drop rectifier model.
   * Reuses [CircuitAnalysisEngine.idealRectifierSummary] for ideal analytical baselines.
   */
  fun evaluateRectifier(
    topology: RectifierTopology,
    vPeakInV: Double,
    frequencyHz: Double,
    loadResistanceOhm: Double = 1000.0,
    diodeForwardDropV: Double = 0.7,
    idealMode: Boolean = false,
  ): CircuitResult<RectifierResult> {
    if (!vPeakInV.isFinite() || !frequencyHz.isFinite() ||
      !loadResistanceOhm.isFinite() || !diodeForwardDropV.isFinite()
    ) return nonFinite("Rectifier inputs must be finite")
    if (vPeakInV <= 0.0 || frequencyHz <= 0.0 || loadResistanceOhm <= 0.0) {
      return invalid("Require V_p > 0, f > 0, and R_L > 0")
    }
    if (diodeForwardDropV < 0.0 || diodeForwardDropV > 3.0) {
      return invalid("Diode forward drop must be in [0, 3] V")
    }

    val idealRes = CircuitAnalysisEngine.idealRectifierSummary(
      vPeakV = vPeakInV,
      frequencyHz = frequencyHz,
      isFullWave = topology.isFullWave,
    )
    val ideal = when (idealRes) {
      is CircuitResult.Ok -> idealRes.value
      is CircuitResult.Err -> return idealRes
    }

    val vDropTotal = if (idealMode) 0.0 else diodeForwardDropV * topology.diodeDropCount
    val vPeakOut = max(0.0, vPeakInV - vDropTotal)
    val n = 360 // 2 full cycles (0..720 deg)
    val phaseDeg = DoubleArray(n + 1)
    val vIn = DoubleArray(n + 1)
    val vOut = DoubleArray(n + 1)
    val path = IntArray(n + 1)

    var sumOut = 0.0
    var sumOutSq = 0.0
    var sumInSqConduct = 0.0
    var conductingCount = 0

    for (i in 0..n) {
      val deg = 720.0 * i / n
      val rad = deg * PI / 180.0
      val vs = vPeakInV * sin(rad)
      phaseDeg[i] = deg
      vIn[i] = vs

      val out: Double
      val pCode: Int
      if (vs > vDropTotal) {
        out = vs - vDropTotal
        pCode = 1
      } else if (topology.isFullWave && -vs > vDropTotal) {
        out = -vs - vDropTotal
        pCode = -1
      } else {
        out = 0.0
        pCode = 0
      }
      vOut[i] = out
      path[i] = pCode
      if (pCode != 0) conductingCount++

      val w = if (i == 0 || i == n) 0.5 else 1.0
      sumOut += w * out
      sumOutSq += w * out * out
      if (pCode != 0) {
        val powerIn = vs * out / loadResistanceOhm
        sumInSqConduct += w * powerIn
      }
    }

    val vDc = sumOut / n
    val vRmsOut = sqrt(max(0.0, sumOutSq / n))
    val ff = if (vDc > 1e-12) vRmsOut / vDc else Double.POSITIVE_INFINITY
    val rf = if (ff.isFinite()) sqrt(max(0.0, ff * ff - 1.0)) else Double.POSITIVE_INFINITY
    val pDc = vDc * vDc / loadResistanceOhm
    val pAcIn = sumInSqConduct / n
    val efficiencyPct = if (pAcIn > 1e-15) (100.0 * pDc / pAcIn).coerceIn(0.0, 100.0) else 0.0
    val condAngle = if (vDropTotal >= vPeakInV) {
      0.0
    } else {
      val thetaStart = kotlin.math.asin((vDropTotal / vPeakInV).coerceIn(0.0, 1.0))
      val perHalf = (PI - 2.0 * thetaStart) * 180.0 / PI
      if (topology.isFullWave) perHalf * 2.0 else perHalf
    }
    val piv = when (topology) {
      RectifierTopology.HALF_WAVE -> vPeakInV
      RectifierTopology.CENTER_TAP -> 2.0 * vPeakInV - (if (idealMode) 0.0 else diodeForwardDropV)
      RectifierTopology.BRIDGE -> vPeakInV - (if (idealMode) 0.0 else diodeForwardDropV)
    }
    val secondaryRms = when (topology) {
      RectifierTopology.CENTER_TAP -> 2.0 * vPeakInV / sqrt(2.0) // full end-to-end winding
      else -> vPeakInV / sqrt(2.0)
    }
    val tuf = when (topology) {
      RectifierTopology.HALF_WAVE -> 0.287
      RectifierTopology.CENTER_TAP -> 0.693
      RectifierTopology.BRIDGE -> 0.812
    }
    val surgeRatio = if (vPeakOut > 0.0) vPeakInV / vPeakOut else 0.0

    return CircuitResult.Ok(
      RectifierResult(
        topology = topology,
        vPeakInV = vPeakInV,
        vPeakOutV = vPeakOut,
        diodeDropTotalV = vDropTotal,
        frequencyHz = frequencyHz,
        rippleFreqHz = if (topology.isFullWave) 2.0 * frequencyHz else frequencyHz,
        loadResistanceOhm = loadResistanceOhm,
        vDcV = vDc,
        vRmsOutV = vRmsOut,
        iDcMa = (vDc / loadResistanceOhm) * 1e3,
        formFactor = ff,
        rippleFactor = rf,
        rectificationEfficiencyPct = efficiencyPct,
        pivV = piv,
        conductionAngleDeg = condAngle,
        idealVdcV = ideal.dcAverageVoltageV,
        idealVrmsV = ideal.rmsVoltageV,
        idealRippleFactor = ideal.rippleFactor,
        secondaryRmsV = secondaryRms,
        transformerUtilFactor = tuf,
        peakDiodeSurgeRatio = surgeRatio,
        phaseDeg = phaseDeg,
        vInV = vIn,
        vOutV = vOut,
        activeDiodePath = path,
      ),
    )
  }

  /**
   * C75 — Bounded time-domain RC capacitor smoothing simulation over multiple line cycles
   * (showing startup from 0 V and steady-state ripple), plus analytical LC-choke and π-filter
   * steady-state ripple estimates.
   *
   * Note: Capacitor charging assumes a small finite source+diode dynamic resistance
   * `R_src = 2 Ω` when `v_rect(t) > v_C(t)`; LC and π filter outputs apply frequency-domain
   * fundamental-ripple attenuation to the rectified waveform for clear educational comparison.
   */
  fun evaluateFilteredRectifier(
    topology: RectifierTopology,
    filter: FilterTopology,
    vPeakInV: Double,
    frequencyHz: Double,
    loadResistanceOhm: Double,
    capacitanceUf: Double,
    inductanceMh: Double = 200.0,
    diodeForwardDropV: Double = 0.7,
    cyclesToPlot: Int = 5,
  ): CircuitResult<FilterResult> {
    if (!vPeakInV.isFinite() || !frequencyHz.isFinite() || !loadResistanceOhm.isFinite() ||
      !capacitanceUf.isFinite() || !inductanceMh.isFinite() || !diodeForwardDropV.isFinite()
    ) return nonFinite("Filter parameters must be finite")
    if (vPeakInV <= 0.0 || frequencyHz <= 0.0 || loadResistanceOhm <= 0.0 ||
      capacitanceUf <= 0.0 || inductanceMh <= 0.0 || diodeForwardDropV < 0.0
    ) return invalid("Require V_p, f, R_L, C, L > 0 and V_f >= 0")

    val nCycles = cyclesToPlot.coerceIn(2, 10)
    val cF = capacitanceUf * 1e-6
    val lH = inductanceMh * 1e-3
    val vDrop = diodeForwardDropV * topology.diodeDropCount
    val vPeakOut = max(0.0, vPeakInV - vDrop)
    val fRipple = if (topology.isFullWave) 2.0 * frequencyHz else frequencyHz
    val wRipple = 2.0 * PI * fRipple
    val tauS = loadResistanceOhm * cF
    val rSource = 2.0 // finite series diode + source resistance during charging

    val stepsPerCycle = 120
    val totalSteps = nCycles * stepsPerCycle
    val tEnd = nCycles / frequencyHz
    val dt = tEnd / totalSteps

    val timesMs = DoubleArray(totalSteps + 1)
    val vRect = DoubleArray(totalSteps + 1)
    val vCap = DoubleArray(totalSteps + 1)
    val charging = BooleanArray(totalSteps + 1)

    var vc = 0.0
    var maxStartup = 0.0
    for (i in 0..totalSteps) {
      val t = i * dt
      val vs = vPeakInV * sin(2.0 * PI * frequencyHz * t)
      val vr = when {
        vs > vDrop -> vs - vDrop
        topology.isFullWave && -vs > vDrop -> -vs - vDrop
        else -> 0.0
      }
      timesMs[i] = t * 1e3
      vRect[i] = vr
      val isCharge = vr > vc && vr > 0.0
      charging[i] = isCharge
      vCap[i] = vc
      if (vc > maxStartup) maxStartup = vc

      if (i < totalSteps) {
        vc = if (isCharge) {
          // Parallel charging/discharging node solved with exact exponential step
          val rEq = (rSource * loadResistanceOhm) / (rSource + loadResistanceOhm)
          val vTarget = vr * loadResistanceOhm / (rSource + loadResistanceOhm)
          val decay = exp(-dt / (rEq * cF))
          vTarget + (vc - vTarget) * decay
        } else {
          vc * exp(-dt / tauS)
        }
      }
    }

    // Estimate attenuation of fundamental ripple component for LC / pi filters
    val xL = wRipple * lH
    val xC = 1.0 / (wRipple * cF)
    val lcAtten = when (filter) {
      FilterTopology.CAPACITOR -> 1.0
      FilterTopology.LC_CHOKE -> {
        val ratio = xC / max(1e-6, xL)
        ratio.coerceIn(0.002, 1.0)
      }
      FilterTopology.PI_FILTER -> {
        val rPi = (xC / max(1e-6, xL)) * (xC / max(1e-6, loadResistanceOhm))
        (rPi * 0.85).coerceIn(0.0005, 1.0)
      }
    }

    val vFilt = DoubleArray(totalSteps + 1)
    // Measure steady-state window over the last cycle
    val startSteady = totalSteps - stepsPerCycle
    var vMin = Double.POSITIVE_INFINITY
    var vMax = Double.NEGATIVE_INFINITY
    var vSum = 0.0
    var count = 0
    for (i in startSteady..totalSteps) {
      val v = vCap[i]
      if (v < vMin) vMin = v
      if (v > vMax) vMax = v
      vSum += v
      count++
    }
    val vDcCap = vSum / count
    val vMeanFilt = if (filter == FilterTopology.LC_CHOKE) {
      val dcDropFactor = loadResistanceOhm / (loadResistanceOhm + 2.0)
      vDcCap * dcDropFactor * 0.96
    } else {
      vDcCap
    }

    for (i in 0..totalSteps) {
      vFilt[i] = when (filter) {
        FilterTopology.CAPACITOR -> vCap[i]
        FilterTopology.LC_CHOKE,
        FilterTopology.PI_FILTER -> {
          val env = (vCap[i] - vDcCap) * lcAtten
          val track = if (i < stepsPerCycle) (i.toDouble() / stepsPerCycle) else 1.0
          val raw = vMeanFilt * track + env
          raw.coerceAtLeast(0.0)
        }
      }
    }

    var vfMin = Double.POSITIVE_INFINITY
    var vfMax = Double.NEGATIVE_INFINITY
    var vfSum = 0.0
    var vfSqSum = 0.0
    for (i in startSteady..totalSteps) {
      val v = vFilt[i]
      if (v < vfMin) vfMin = v
      if (v > vfMax) vfMax = v
      vfSum += v
      vfSqSum += v * v
    }
    val vDcSteady = vfSum / count
    val vRipPp = max(0.0, vfMax - vfMin)
    val acVar = max(0.0, (vfSqSum / count) - vDcSteady * vDcSteady)
    val vRipRms = sqrt(acVar)
    val rfPct = if (vDcSteady > 1e-6) 100.0 * vRipRms / vDcSteady else 0.0

    val analyticRes = CircuitAnalysisEngine.idealRectifierSummary(
      vPeakV = vPeakOut.coerceAtLeast(1e-6),
      frequencyHz = frequencyHz,
      isFullWave = topology.isFullWave,
      loadResistanceOhm = loadResistanceOhm,
      filterCapacitanceF = cF,
    )
    val analyticRcRipple = (analyticRes as? CircuitResult.Ok)?.value?.peakToPeakRippleWithCapV ?: 0.0

    return CircuitResult.Ok(
      FilterResult(
        rectifier = topology,
        filter = filter,
        vPeakInV = vPeakInV,
        diodeDropV = vDrop,
        frequencyHz = frequencyHz,
        rippleFreqHz = fRipple,
        loadResistanceOhm = loadResistanceOhm,
        capacitanceUf = capacitanceUf,
        inductanceMh = inductanceMh,
        vDcSteadyV = vDcSteady,
        vRipplePpV = vRipPp,
        vRippleRmsV = vRipRms,
        rippleFactorPct = rfPct,
        loadCurrentMa = (vDcSteady / loadResistanceOhm) * 1e3,
        rcTimeConstantMs = tauS * 1e3,
        startupPeakV = maxStartup,
        analyticRcRippleV = analyticRcRipple,
        lcAttenuationFactor = lcAtten,
        timesMs = timesMs,
        vRectifiedV = vRect,
        vFilteredV = vFilt,
        capChargingFlags = charging,
      ),
    )
  }
}
