package com.example.physics.circuits

import com.example.physics.foundations.PhysicalConstants
import com.example.physics.math.Complex
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure-JVM facade for Branch C (`C-F`) PWM, switching, power electronics, three-phase AC,
 * transmission/distribution, circuit noise, signal integrity, and live SPICE-style MNA
 * simulation (`C111–C118`).
 *
 * Reuses [MnaCircuitSolver], [CircuitAnalysisEngine], [ShockleyDiodeDevice], [PhysicalConstants],
 * and [Complex].
 */
object PowerSignalAndSpiceFacade {

  // --- C111: Pulse-Width Modulation ---
  data class PwmResult(
    val dutyCycle: Double,
    val frequencyHz: Double,
    val vHighV: Double,
    val avgVoltageV: Double,
    val rmsVoltageV: Double,
    val ripplePkPkV: Double,
    val timesMs: DoubleArray,
    val pwmWaveV: DoubleArray,
    val filteredWaveV: DoubleArray,
    val harmonicsV: DoubleArray,
  )

  // --- C112: Switching Circuits (MNA Transient) ---
  enum class SwitchLoad(val label: String) {
    RC_CAP("RC Load"),
    RL_IND("RL Load"),
  }

  data class SwitchingResult(
    val load: SwitchLoad,
    val timesUs: DoubleArray,
    val gateWaveV: DoubleArray,
    val loadOutV: DoubleArray,
    val riseTimeUs: Double,
    val switchingLossW: Double,
    val conductionLossW: Double,
    val loadPowerW: Double,
    val efficiencyPct: Double,
    val mnaStatus: MnaStatus,
  )

  // --- C113: Power Electronics (Buck, Boost, Buck-Boost) ---
  enum class ConverterTopology(val label: String) {
    BUCK("Buck"),
    BOOST("Boost"),
    BUCK_BOOST("Buck-Boost"),
  }

  data class PowerConverterResult(
    val topology: ConverterTopology,
    val vInV: Double,
    val dutyCycle: Double,
    val idealVOutV: Double,
    val practicalVOutV: Double,
    val inductorCurrentAvgA: Double,
    val inductorRippleA: Double,
    val capRippleMv: Double,
    val lCritUh: Double,
    val isCcm: Boolean,
    val efficiencyPct: Double,
    val phaseAxis: DoubleArray,
    val inductorCurrentWaveA: DoubleArray,
  )

  // --- C114: Three-Phase AC Systems ---
  data class ThreePhaseLabResult(
    val summary: ThreePhaseSummary,
    val anglesDeg: DoubleArray,
    val vA: DoubleArray,
    val vB: DoubleArray,
    val vC: DoubleArray,
    val neutralCurrentA: Double,
  )

  // --- C115: Electrical Transmission & Distribution ---
  data class TransmissionLineResult(
    val lineLengthKm: Double,
    val sendingVoltageKv: Double,
    val receivingVoltageKv: Double,
    val lineCurrentA: Double,
    val voltageRegulationPct: Double,
    val lineLossKw: Double,
    val deliveredPowerKw: Double,
    val efficiencyPct: Double,
    val pfCorrectionCapUf: Double,
    val correctedCurrentA: Double,
    val profileKm: DoubleArray,
    val voltageProfileKv: DoubleArray,
    val lossVsKvSweep: DoubleArray,
    val voltageSweepKv: DoubleArray,
  )

  // --- C116: Circuit Noise ---
  data class CircuitNoiseResult(
    val thermalVrmsUv: Double,
    val shotIrmsPa: Double,
    val flickerNoiseUv: Double,
    val totalInputNoiseUv: Double,
    val snrDb: Double,
    val noiseFigureDb: Double,
    val friisTotalNfDb: Double,
    val freqsHz: DoubleArray,
    val densityNvPerRootHz: DoubleArray,
  )

  // --- C117: Signal Integrity ---
  enum class TerminationMode(val label: String) {
    NONE("Unterminated"),
    SERIES_SOURCE("Series R_s = Z₀"),
    PARALLEL_LOAD("Parallel R_L = Z₀"),
  }

  data class SignalIntegrityResult(
    val z0Ohm: Double,
    val delayNs: Double,
    val gammaSource: Double,
    val gammaLoad: Double,
    val rcRiseTimeNs: Double,
    val maxOvershootPct: Double,
    val timesNs: DoubleArray,
    val loadVoltageV: DoubleArray,
    val sourceVoltageV: DoubleArray,
  )

  // --- C118: SPICE-Style Circuit Simulation (Live MNA Solver) ---
  enum class SpiceNetlist(val label: String, val analysisLabel: String) {
    DIVIDER_DC("Resistor Divider", "DC OP"),
    RC_STEP_TRAN("RC Step Response", "Transient"),
    RLC_RING_TRAN("RLC Ringing", "Transient"),
    DIODE_CLIPPER_DC("Diode Clipper", "Nonlinear DC"),
    RC_FILTER_AC("RC Low-Pass", "AC Sweep"),
  }

  data class SpiceSimulationResult(
    val netlist: SpiceNetlist,
    val status: MnaStatus,
    val nodeCount: Int,
    val elementCount: Int,
    val iterations: Int,
    val maxResidual: Double,
    val summaryValue: String,
    val secondaryValue: String,
    val xAxis: DoubleArray,
    val primaryTrace: DoubleArray,
    val secondaryTrace: DoubleArray,
    val netlistLines: List<String>,
  )

  /** C111 — Pulse-Width Modulation waveform, harmonic spectrum & 1st-order filtered ripple. */
  fun evaluatePwm(
    dutyCycle: Double,
    frequencyHz: Double,
    vHighV: Double = 5.0,
    filterCutHz: Double = 200.0,
  ): CircuitResult<PwmResult> {
    if (dutyCycle !in 0.01..0.99 || frequencyHz <= 0.0 || vHighV <= 0.0 || filterCutHz <= 0.0) {
      return CircuitResult.Err(CircuitFailure.InvalidInput("Duty in [0.01,0.99], f,V,fc > 0"))
    }
    val avg = vHighV * dutyCycle
    val rms = vHighV * sqrt(dutyCycle)
    val periodS = 1.0 / frequencyHz
    val tau = 1.0 / (2.0 * PI * filterCutHz)
    val samples = 240
    val cycles = 3
    val tEnd = cycles * periodS
    val dt = tEnd / (samples - 1)
    val tMs = DoubleArray(samples)
    val wave = DoubleArray(samples)
    val filt = DoubleArray(samples)
    var y = avg
    for (i in 0 until samples) {
      val t = i * dt
      tMs[i] = t * 1e3
      val ph = (t % periodS) / periodS
      val v = if (ph < dutyCycle) vHighV else 0.0
      wave[i] = v
      val alpha = dt / (tau + dt)
      y += alpha * (v - y)
      filt[i] = y
    }
    val tail = filt.sliceArray((samples / 2) until samples)
    val ripple = (tail.maxOrNull() ?: 0.0) - (tail.minOrNull() ?: 0.0)
    // Fourier coefficients |c_k| = (2 V_high / (k π)) |sin(k π D)|
    val harmonics = DoubleArray(8) { idx ->
      val k = idx + 1
      abs((2.0 * vHighV / (k * PI)) * sin(k * PI * dutyCycle))
    }
    return CircuitResult.Ok(PwmResult(dutyCycle, frequencyHz, vHighV, avg, rms, ripple, tMs, wave, filt, harmonics))
  }

  /** C112 — Switched RC/RL circuit solved directly with [MnaCircuitSolver.solveTransient]. */
  fun evaluateSwitching(
    load: SwitchLoad,
    vSupplyV: Double,
    switchFreqKhz: Double,
    rOnOhm: Double,
    rLoadOhm: Double,
    cUfOrLMh: Double,
  ): CircuitResult<SwitchingResult> {
    if (vSupplyV <= 0.0 || switchFreqKhz <= 0.0 || rOnOhm <= 0.0 || rLoadOhm <= 0.0 || cUfOrLMh <= 0.0) {
      return CircuitResult.Err(CircuitFailure.InvalidInput("All switching parameters must be > 0"))
    }
    val fHz = switchFreqKhz * 1e3
    val period = 1.0 / fHz
    val waveFn: (Double) -> Double = { t -> if ((t % period) < 0.5 * period) vSupplyV else 0.0 }
    val elements = when (load) {
      SwitchLoad.RC_CAP -> listOf(
        MnaElement.VoltageSource("Vs", 1, 0, vSupplyV, waveform = waveFn),
        MnaElement.Resistor("Ron", 1, 2, rOnOhm),
        MnaElement.Resistor("Rload", 2, 0, rLoadOhm),
        MnaElement.Capacitor("Cload", 2, 0, cUfOrLMh * 1e-6),
      )
      SwitchLoad.RL_IND -> listOf(
        MnaElement.VoltageSource("Vs", 1, 0, vSupplyV, waveform = waveFn),
        MnaElement.Resistor("Ron", 1, 2, rOnOhm),
        MnaElement.Inductor("Lload", 2, 3, cUfOrLMh * 1e-3),
        MnaElement.Resistor("Rload", 3, 0, rLoadOhm),
      )
    }
    val tStop = 2.5 * period
    val dt = tStop / 180.0
    val tr = when (val res = MnaCircuitSolver.solveTransient(MnaCircuit(elements), tStop, dt, TransientMethod.TRAPEZOIDAL_BE_STARTUP)) {
      is CircuitResult.Ok -> res.value
      is CircuitResult.Err -> return res
    }
    val times = tr.copyTimes()
    val gate = DoubleArray(times.size) { waveFn(times[it]) }
    val out = tr.copyNodeTrace(if (load == SwitchLoad.RC_CAP) 2 else 3)
    val t10 = times.indices.firstOrNull { out[it] >= 0.1 * vSupplyV }?.let { times[it] } ?: 0.0
    val t90 = times.indices.firstOrNull { out[it] >= 0.9 * vSupplyV }?.let { times[it] } ?: times.last()
    val riseUs = max(0.0, (t90 - t10) * 1e6)
    val iRms = (vSupplyV / (rOnOhm + rLoadOhm)) * sqrt(0.5)
    val pCond = iRms * iRms * rOnOhm
    val pLoad = iRms * iRms * rLoadOhm
    val pSw = if (load == SwitchLoad.RC_CAP) {
      0.5 * (cUfOrLMh * 1e-6) * vSupplyV * vSupplyV * fHz
    } else {
      0.5 * (cUfOrLMh * 1e-3) * iRms * iRms * fHz
    }
    val eff = (pLoad / max(1e-9, pLoad + pCond + pSw) * 100.0).coerceIn(0.0, 100.0)
    return CircuitResult.Ok(
      SwitchingResult(
        load = load,
        timesUs = DoubleArray(times.size) { times[it] * 1e6 },
        gateWaveV = gate,
        loadOutV = out,
        riseTimeUs = riseUs,
        switchingLossW = pSw,
        conductionLossW = pCond,
        loadPowerW = pLoad,
        efficiencyPct = eff,
        mnaStatus = tr.status,
      ),
    )
  }

  /** C113 — Buck, Boost, and Buck-Boost DC-DC converter model (CCM/DCM boundary & ripple). */
  fun evaluateConverter(
    topology: ConverterTopology,
    vInV: Double,
    dutyCycle: Double,
    lUh: Double,
    cUf: Double,
    loadOhm: Double,
    freqKhz: Double,
    rSwitchOhm: Double = 0.15,
  ): CircuitResult<PowerConverterResult> {
    if (vInV <= 0.0 || dutyCycle !in 0.05..0.90 || lUh <= 0.0 || cUf <= 0.0 || loadOhm <= 0.0 || freqKhz <= 0.0) {
      return CircuitResult.Err(CircuitFailure.InvalidInput("Invalid converter parameter range"))
    }
    val lH = lUh * 1e-6
    val cF = cUf * 1e-6
    val fHz = freqKhz * 1e3
    val ts = 1.0 / fHz
    val d = dutyCycle
    val oneMinusD = 1.0 - d
    val idealVo = when (topology) {
      ConverterTopology.BUCK -> vInV * d
      ConverterTopology.BOOST -> vInV / oneMinusD
      ConverterTopology.BUCK_BOOST -> vInV * d / oneMinusD // magnitude
    }
    val iOut = idealVo / loadOhm
    val iL = when (topology) {
      ConverterTopology.BUCK -> iOut
      ConverterTopology.BOOST -> iOut / oneMinusD
      ConverterTopology.BUCK_BOOST -> iOut / oneMinusD
    }
    val deltaIL = when (topology) {
      ConverterTopology.BUCK -> (vInV - idealVo) * d * ts / lH
      ConverterTopology.BOOST -> vInV * d * ts / lH
      ConverterTopology.BUCK_BOOST -> vInV * d * ts / lH
    }
    val lCritH = when (topology) {
      ConverterTopology.BUCK -> (oneMinusD * loadOhm) / (2.0 * fHz)
      ConverterTopology.BOOST -> (d * oneMinusD * oneMinusD * loadOhm) / (2.0 * fHz)
      ConverterTopology.BUCK_BOOST -> (oneMinusD * oneMinusD * loadOhm) / (2.0 * fHz)
    }
    val capRippleV = when (topology) {
      ConverterTopology.BUCK -> deltaIL / (8.0 * fHz * cF)
      ConverterTopology.BOOST -> (iOut * d) / (fHz * cF)
      ConverterTopology.BUCK_BOOST -> (iOut * d) / (fHz * cF)
    }
    val isCcm = lH >= lCritH
    val vDiode = 0.45
    val pLoss = iL * iL * rSwitchOhm + iOut * vDiode * (if (topology == ConverterTopology.BUCK) oneMinusD else 1.0)
    val pOut = idealVo * iOut
    val eff = (pOut / max(1e-9, pOut + pLoss) * 100.0).coerceIn(0.0, 99.9)
    val practicalVo = idealVo * (eff / 100.0)

    val pts = 120
    val phase = DoubleArray(pts) { it.toDouble() / (pts - 1) * 2.0 } // 2 switching periods
    val iWave = DoubleArray(pts) { i ->
      val p = phase[i] % 1.0
      val iMin = max(0.0, iL - 0.5 * deltaIL)
      val iMax = iL + 0.5 * deltaIL
      if (p < d) iMin + (iMax - iMin) * (p / d) else iMax - (iMax - iMin) * ((p - d) / oneMinusD)
    }
    return CircuitResult.Ok(
      PowerConverterResult(
        topology = topology,
        vInV = vInV,
        dutyCycle = d,
        idealVOutV = idealVo,
        practicalVOutV = practicalVo,
        inductorCurrentAvgA = iL,
        inductorRippleA = deltaIL,
        capRippleMv = capRippleV * 1e3,
        lCritUh = lCritH * 1e6,
        isCcm = isCcm,
        efficiencyPct = eff,
        phaseAxis = phase,
        inductorCurrentWaveA = iWave,
      ),
    )
  }

  /** C114 — Balanced 3-phase Y/Δ AC system delegating to [CircuitAnalysisEngine.balancedThreePhase]. */
  fun evaluateThreePhase(
    connection: ThreePhaseConnection,
    lineVoltageRmsV: Double,
    rPhaseOhm: Double,
    xPhaseOhm: Double,
  ): CircuitResult<ThreePhaseLabResult> {
    val summary = when (val res = CircuitAnalysisEngine.balancedThreePhase(connection, lineVoltageRmsV, Complex(rPhaseOhm, xPhaseOhm))) {
      is CircuitResult.Ok -> res.value
      is CircuitResult.Err -> return res
    }
    val vPk = summary.phaseVoltageRmsV * sqrt(2.0)
    val degs = DoubleArray(181) { it * 2.0 }
    val vA = DoubleArray(181) { vPk * sin(degs[it] * PI / 180.0) }
    val vB = DoubleArray(181) { vPk * sin((degs[it] - 120.0) * PI / 180.0) }
    val vC = DoubleArray(181) { vPk * sin((degs[it] + 120.0) * PI / 180.0) }
    return CircuitResult.Ok(ThreePhaseLabResult(summary, degs, vA, vB, vC, 0.0))
  }

  /** C115 — Medium nominal-π transmission line & PF correction via [CircuitAnalysisEngine.powerFactorCorrection]. */
  fun evaluateTransmissionLine(
    lineVoltageKv: Double,
    deliveredPowerMw: Double,
    loadPf: Double,
    lengthKm: Double,
    targetPf: Double = 0.96,
    freqHz: Double = 60.0,
  ): CircuitResult<TransmissionLineResult> {
    if (lineVoltageKv <= 0.0 || deliveredPowerMw <= 0.0 || loadPf !in 0.3..0.99 || lengthKm <= 0.0) {
      return CircuitResult.Err(CircuitFailure.InvalidInput("Transmission parameters out of range"))
    }
    val effTargetPf = targetPf.coerceIn(loadPf, 1.0)
    val vRLine = lineVoltageKv * 1e3
    val vRPhase = vRLine / sqrt(3.0)
    val pTot = deliveredPowerMw * 1e6
    val iRMag = pTot / (sqrt(3.0) * vRLine * loadPf)
    val phi = -kotlin.math.acos(loadPf)
    val iR = Complex(iRMag * cos(phi), iRMag * sin(phi))
    // Typical ACSR line parameters: r = 0.08 Ω/km, x = 0.40 Ω/km, b = 3.0 μS/km
    val z = Complex(0.08 * lengthKm, 0.40 * lengthKm)
    val yHalf = Complex(0.0, 0.5 * 3.0e-6 * lengthKm)
    val a = Complex.ONE + z * yHalf
    val b = z
    val vSPhase = a * vRPhase + b * iR
    val vSLine = vSPhase.abs() * sqrt(3.0)
    val regPct = ((vSPhase.abs() / a.abs() - vRPhase) / vRPhase) * 100.0
    val lineLossW = 3.0 * iRMag * iRMag * z.re
    val eff = (pTot / (pTot + lineLossW) * 100.0).coerceIn(0.0, 100.0)
    val pfc = (CircuitAnalysisEngine.powerFactorCorrection(pTot / 3.0, vRPhase, freqHz, loadPf, effTargetPf) as CircuitResult.Ok).value

    val profKm = DoubleArray(40) { lengthKm * it / 39.0 }
    val profKv = DoubleArray(40) { (vSLine + (vRLine - vSLine) * (it / 39.0)) * 1e-3 }
    val vSweepKv = doubleArrayOf(11.0, 33.0, 66.0, 132.0, 220.0, 400.0)
    val lossSweepKw = DoubleArray(vSweepKv.size) { k ->
      val i = pTot / (sqrt(3.0) * vSweepKv[k] * 1e3 * loadPf)
      (3.0 * i * i * z.re) * 1e-3
    }
    return CircuitResult.Ok(
      TransmissionLineResult(
        lineLengthKm = lengthKm,
        sendingVoltageKv = vSLine * 1e-3,
        receivingVoltageKv = lineVoltageKv,
        lineCurrentA = iRMag,
        voltageRegulationPct = regPct,
        lineLossKw = lineLossW * 1e-3,
        deliveredPowerKw = deliveredPowerMw * 1e3,
        efficiencyPct = eff,
        pfCorrectionCapUf = pfc.capacitanceF * 1e6,
        correctedCurrentA = pfc.correctedCurrentRmsA,
        profileKm = profKm,
        voltageProfileKv = profKv,
        lossVsKvSweep = lossSweepKw,
        voltageSweepKv = vSweepKv,
      ),
    )
  }

  /** C116 — Thermal (Johnson–Nyquist), shot, 1/f flicker noise, SNR, NF & Friis cascade. */
  fun evaluateCircuitNoise(
    resistanceOhm: Double,
    bandwidthKhz: Double,
    tempK: Double,
    dcCurrentMa: Double,
    signalMv: Double,
    flickerCornerHz: Double = 500.0,
  ): CircuitResult<CircuitNoiseResult> {
    if (resistanceOhm <= 0.0 || bandwidthKhz <= 0.0 || tempK <= 0.0 || dcCurrentMa < 0.0 || signalMv <= 0.0) {
      return CircuitResult.Err(CircuitFailure.InvalidInput("Noise parameters must be positive"))
    }
    val kB = PhysicalConstants.BOLTZMANN_CONSTANT_KB
    val q = PhysicalConstants.ELEMENTARY_CHARGE_E
    val bwHz = bandwidthKhz * 1e3
    val eThV = sqrt(4.0 * kB * tempK * resistanceOhm * bwHz)
    val iShA = sqrt(2.0 * q * (dcCurrentMa * 1e-3) * bwHz)
    val vShV = iShA * resistanceOhm
    val eWhiteDensity = sqrt(4.0 * kB * tempK * resistanceOhm + (2.0 * q * dcCurrentMa * 1e-3) * resistanceOhm * resistanceOhm)
    val eFlickerV = eWhiteDensity * sqrt(flickerCornerHz * kotlin.math.ln(max(1.1, bwHz / 1.0)))
    val eTotV = sqrt(eThV * eThV + vShV * vShV + eFlickerV * eFlickerV)
    val snrDb = 20.0 * log10((signalMv * 1e-3) / max(1e-15, eTotV))
    val fStage1 = max(1.0, (eTotV * eTotV) / max(1e-30, eThV * eThV))
    val nfDb = 10.0 * log10(fStage1)
    // Example 2-stage Friis cascade: Stage 1 gain = 10 (20 dB), Stage 2 NF = 6 dB (F2 = 3.98)
    val fFriis = fStage1 + (3.981 - 1.0) / 10.0
    val friisDb = 10.0 * log10(fFriis)

    val freqs = DoubleArray(100) { i -> 10.0.let { 10.0 * (bwHz / 10.0).let { r -> Math.pow(r, i / 99.0) } } }
    val density = DoubleArray(100) { i ->
      eWhiteDensity * sqrt(1.0 + flickerCornerHz / freqs[i]) * 1e9 // nV/√Hz
    }
    return CircuitResult.Ok(
      CircuitNoiseResult(
        thermalVrmsUv = eThV * 1e6,
        shotIrmsPa = iShA * 1e12,
        flickerNoiseUv = eFlickerV * 1e6,
        totalInputNoiseUv = eTotV * 1e6,
        snrDb = snrDb,
        noiseFigureDb = nfDb,
        friisTotalNfDb = friisDb,
        freqsHz = freqs,
        densityNvPerRootHz = density,
      ),
    )
  }

  /** C117 — Transmission-line reflection bounce lattice & termination comparison. */
  fun evaluateSignalIntegrity(
    z0Ohm: Double,
    rSourceOhm: Double,
    rLoadOhm: Double,
    lengthCm: Double,
    termination: TerminationMode,
  ): CircuitResult<SignalIntegrityResult> {
    if (z0Ohm <= 0.0 || rSourceOhm < 0.0 || rLoadOhm <= 0.0 || lengthCm <= 0.0) {
      return CircuitResult.Err(CircuitFailure.InvalidInput("Impedances and length must be valid"))
    }
    val rs = if (termination == TerminationMode.SERIES_SOURCE) z0Ohm else rSourceOhm
    val rl = if (termination == TerminationMode.PARALLEL_LOAD) z0Ohm else rLoadOhm
    val gammaS = (rs - z0Ohm) / (rs + z0Ohm)
    val gammaL = (rl - z0Ohm) / (rl + z0Ohm)
    // FR-4 microstrip propagation velocity ~ 1.5e8 m/s (≈ 6.67 ns/m)
    val delayNs = (lengthCm * 1e-2) / 1.5e8 * 1e9
    val tEndNs = max(5.0, 12.0 * delayNs)
    val pts = 180
    val times = DoubleArray(pts) { tEndNs * it / (pts - 1) }
    val vSrc = DoubleArray(pts)
    val vLoad = DoubleArray(pts)
    val vInit = z0Ohm / (rs + z0Ohm) // unit 1 V step launched
    for (i in 0 until pts) {
      val t = times[i]
      // Sum forward and reflected waves arriving at source (x=0) and load (x=L)
      var vs = vInit
      var vl = 0.0
      for (k in 0..10) {
        val tLoad = (2 * k + 1) * delayNs
        if (t >= tLoad) {
          val amp = vInit * Math.pow(gammaL * gammaS, k.toDouble())
          vl += amp * (1.0 + gammaL)
        }
        val tSrc = (2 * k + 2) * delayNs
        if (t >= tSrc) {
          val amp = vInit * gammaL * Math.pow(gammaS * gammaL, k.toDouble())
          vs += amp * (1.0 + gammaS)
        }
      }
      vSrc[i] = vs
      vLoad[i] = vl
    }
    val vFinal = rl / (rs + rl)
    val peak = vLoad.maxOrNull() ?: vFinal
    val overshoot = if (vFinal > 1e-6 && peak > vFinal) ((peak - vFinal) / vFinal) * 100.0 else 0.0
    val rcRiseNs = 2.2 * rs * (lengthCm * 1.2e-12) * 1e9 // ~1.2 pF/cm FR-4 rule of thumb
    return CircuitResult.Ok(
      SignalIntegrityResult(
        z0Ohm = z0Ohm,
        delayNs = delayNs,
        gammaSource = gammaS,
        gammaLoad = gammaL,
        rcRiseTimeNs = rcRiseNs,
        maxOvershootPct = overshoot,
        timesNs = times,
        loadVoltageV = vLoad,
        sourceVoltageV = vSrc,
      ),
    )
  }

  /** C118 — Live SPICE-style netlist execution using [MnaCircuitSolver]. */
  fun evaluateSpice(
    netlist: SpiceNetlist,
    rOhm: Double = 1000.0,
    cUf: Double = 1.0,
    lMh: Double = 10.0,
    vSourceV: Double = 5.0,
  ): CircuitResult<SpiceSimulationResult> {
    if (rOhm <= 0.0 || cUf <= 0.0 || lMh <= 0.0 || vSourceV <= 0.0) {
      return CircuitResult.Err(CircuitFailure.InvalidInput("Netlist parameters must be > 0"))
    }
    return when (netlist) {
      SpiceNetlist.DIVIDER_DC -> {
        val els = listOf(
          MnaElement.VoltageSource("V1", 1, 0, vSourceV),
          MnaElement.Resistor("R1", 1, 2, rOhm),
          MnaElement.Resistor("R2", 2, 0, rOhm * 2.0),
        )
        val circuit = MnaCircuit(els)
        val sol = (MnaCircuitSolver.solveDcOperatingPoint(circuit) as CircuitResult.Ok).value
        val v1 = sol.nodeVoltage(1)
        val v2 = sol.nodeVoltage(2)
        CircuitResult.Ok(
          SpiceSimulationResult(
            netlist, sol.status, circuit.nonGroundNodes.size, els.size, sol.iterations, sol.residualInfNorm,
            "V(2) = ${"%.3f".format(v2)} V", "I(V1) = ${"%.3f".format(-sol.branchCurrent("V1") * 1e3)} mA",
            doubleArrayOf(0.0, 1.0, 2.0), doubleArrayOf(0.0, v1, v2), doubleArrayOf(0.0, v2, v2),
            listOf("V1 1 0 DC ${"%.1f".format(vSourceV)}", "R1 1 2 ${rOhm.toInt()}", "R2 2 0 ${(rOhm * 2).toInt()}", ".op"),
          ),
        )
      }
      SpiceNetlist.RC_STEP_TRAN -> {
        val cF = cUf * 1e-6
        val tau = rOhm * cF
        val els = listOf(
          MnaElement.VoltageSource("V1", 1, 0, vSourceV),
          MnaElement.Resistor("R1", 1, 2, rOhm),
          MnaElement.Capacitor("C1", 2, 0, cF, initialVoltageV = 0.0),
        )
        val circuit = MnaCircuit(els)
        val tStop = 5.0 * tau
        val sol = (MnaCircuitSolver.solveTransient(circuit, tStop, tStop / 120.0, TransientMethod.TRAPEZOIDAL_BE_STARTUP) as CircuitResult.Ok).value
        val t = sol.copyTimes()
        val v2 = sol.copyNodeTrace(2)
        val v1 = sol.copyNodeTrace(1)
        CircuitResult.Ok(
          SpiceSimulationResult(
            netlist, sol.status, circuit.nonGroundNodes.size, els.size, sol.maxNewtonIterationsPerStep, sol.maxResidualInfNorm,
            "V(2,end) = ${"%.3f".format(v2.last())} V", "τ = ${"%.2f".format(tau * 1e3)} ms",
            DoubleArray(t.size) { t[it] * 1e3 }, v2, v1,
            listOf("V1 1 0 PULSE(0 ${"%.1f".format(vSourceV)})", "R1 1 2 ${rOhm.toInt()}", "C1 2 0 ${"%.1f".format(cUf)}u", ".tran 0 ${"%.2f".format(tStop * 1e3)}ms"),
          ),
        )
      }
      SpiceNetlist.RLC_RING_TRAN -> {
        val lH = lMh * 1e-3
        val cF = cUf * 1e-6
        val els = listOf(
          MnaElement.VoltageSource("V1", 1, 0, vSourceV),
          MnaElement.Resistor("R1", 1, 2, rOhm * 0.05),
          MnaElement.Inductor("L1", 2, 3, lH),
          MnaElement.Capacitor("C1", 3, 0, cF),
        )
        val circuit = MnaCircuit(els)
        val tStop = 10.0 * 2.0 * PI * sqrt(lH * cF)
        val sol = (MnaCircuitSolver.solveTransient(circuit, tStop, tStop / 160.0, TransientMethod.TRAPEZOIDAL_BE_STARTUP) as CircuitResult.Ok).value
        val t = sol.copyTimes()
        val v3 = sol.copyNodeTrace(3)
        CircuitResult.Ok(
          SpiceSimulationResult(
            netlist, sol.status, circuit.nonGroundNodes.size, els.size, sol.maxNewtonIterationsPerStep, sol.maxResidualInfNorm,
            "Peak V(3) = ${"%.2f".format(v3.maxOrNull() ?: 0.0)} V", "f₀ = ${"%.0f".format(1.0 / (2.0 * PI * sqrt(lH * cF)))} Hz",
            DoubleArray(t.size) { t[it] * 1e3 }, v3, sol.copyNodeTrace(1),
            listOf("V1 1 0 DC ${"%.1f".format(vSourceV)}", "R1 1 2 ${(rOhm * 0.05).toInt()}", "L1 2 3 ${"%.1f".format(lMh)}m", "C1 3 0 ${"%.1f".format(cUf)}u", ".tran"),
          ),
        )
      }
      SpiceNetlist.DIODE_CLIPPER_DC -> {
        val diode = ShockleyDiodeDevice(saturationCurrentA = 1e-12, idealityFactorN = 1.6)
        val els = listOf(
          MnaElement.VoltageSource("V1", 1, 0, vSourceV),
          MnaElement.Resistor("R1", 1, 2, rOhm),
          MnaElement.NonlinearBranch("D1", 2, 0, diode),
        )
        val circuit = MnaCircuit(els)
        val vSweep = DoubleArray(30) { -vSourceV + 2.0 * vSourceV * it / 29.0 }
        val vOut = DoubleArray(30)
        var maxIter = 0
        var maxRes = 0.0
        var lastStatus = MnaStatus.CONVERGED
        for (i in vSweep.indices) {
          val sweepEls = listOf(
            MnaElement.VoltageSource("V1", 1, 0, vSweep[i]),
            MnaElement.Resistor("R1", 1, 2, rOhm),
            MnaElement.NonlinearBranch("D1", 2, 0, diode),
          )
          when (val r = MnaCircuitSolver.solveDcOperatingPoint(MnaCircuit(sweepEls))) {
            is CircuitResult.Ok -> {
              vOut[i] = r.value.nodeVoltage(2)
              maxIter = max(maxIter, r.value.iterations)
              maxRes = max(maxRes, r.value.residualInfNorm)
              lastStatus = r.value.status
            }
            is CircuitResult.Err -> lastStatus = MnaStatus.NON_FINITE_RESIDUAL
          }
        }
        CircuitResult.Ok(
          SpiceSimulationResult(
            netlist, lastStatus, circuit.nonGroundNodes.size, els.size, maxIter, maxRes,
            "V_clamp = ${"%.3f".format(vOut.last())} V", "Newton max = $maxIter iter",
            vSweep, vOut, vSweep,
            listOf("V1 1 0 DC sweep", "R1 1 2 ${rOhm.toInt()}", "D1 2 0 DMOD", ".dc V1 -${vSourceV.toInt()} ${vSourceV.toInt()}"),
          ),
        )
      }
      SpiceNetlist.RC_FILTER_AC -> {
        val cF = cUf * 1e-6
        val fc = 1.0 / (2.0 * PI * rOhm * cF)
        val els = listOf(
          MnaElement.VoltageSource("V1", 1, 0, 0.0, acPhasorV = Complex.ONE),
          MnaElement.Resistor("R1", 1, 2, rOhm),
          MnaElement.Capacitor("C1", 2, 0, cF),
        )
        val circuit = MnaCircuit(els)
        val freqs = DoubleArray(48) { i -> fc * 0.05 * Math.pow(400.0, i / 47.0) }
        val sweep = (MnaCircuitSolver.sweepAc(circuit, freqs) as CircuitResult.Ok).value
        val logF = DoubleArray(freqs.size) { log10(freqs[it]) }
        val magDb = DoubleArray(freqs.size) { 20.0 * log10(max(1e-6, sweep[it].nodeVoltage(2).abs())) }
        val phDeg = DoubleArray(freqs.size) { sweep[it].nodeVoltage(2).arg() * (180.0 / PI) }
        val maxRes = sweep.maxOf { it.residualInfNorm }
        CircuitResult.Ok(
          SpiceSimulationResult(
            netlist, MnaStatus.CONVERGED, circuit.nonGroundNodes.size, els.size, 1, maxRes,
            "f_c ≈ ${"%.1f".format(fc)} Hz", "Slope ≈ -20 dB/dec",
            logF, magDb, phDeg,
            listOf("V1 1 0 AC 1", "R1 1 2 ${rOhm.toInt()}", "C1 2 0 ${"%.1f".format(cUf)}u", ".ac dec 16"),
          ),
        )
      }
    }
  }
}
