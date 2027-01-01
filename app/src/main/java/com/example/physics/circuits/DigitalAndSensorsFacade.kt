package com.example.physics.circuits

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Pure Kotlin/JVM facade for C94–C100: Digital logic gates, flip-flops, counters,
 * ADC, DAC (R-2R cross-checked with [MnaCircuitSolver]), IC fundamentals, and sensors/transducers.
 */
object DigitalAndSensorsFacade {

  enum class GateType(val label: String, val expression: String, val isUnary: Boolean = false) {
    NOT("NOT", "Y = A'", true),
    AND("AND", "Y = A · B"),
    OR("OR", "Y = A + B"),
    NAND("NAND", "Y = (A · B)'"),
    NOR("NOR", "Y = (A + B)'"),
    XOR("XOR", "Y = A ⊕ B"),
    XNOR("XNOR", "Y = (A ⊕ B)'"),
  }

  enum class FlipFlopType(val label: String, val charEq: String) {
    SR("SR", "Q⁺ = S + R'Q  (S=R=1 invalid)"),
    JK("JK", "Q⁺ = JQ' + K'Q"),
    D("D", "Q⁺ = D"),
    T("T", "Q⁺ = T ⊕ Q"),
  }

  enum class DacTopology(val label: String) { BINARY_WEIGHTED("Binary-Weighted"), R2R_LADDER("R–2R Ladder") }
  enum class IcCategory(val label: String) { ANALOG("Analog"), DIGITAL("Digital"), MIXED("Mixed-Signal") }

  enum class SensorType(
    val label: String,
    val unit: String,
    val minIn: Double,
    val maxIn: Double,
    val sensitivityLabel: String,
    val principle: String,
  ) {
    RESISTIVE_NTC("Resistive (NTC)", "°C", 0.0, 100.0, "−3.5 %/°C", "Semiconductor resistance falls exponentially with T"),
    CAPACITIVE("Capacitive", "mm", 0.5, 5.0, "εA/d²", "Parallel-plate gap changes capacitance inversely"),
    INDUCTIVE_LVDT("Inductive (LVDT)", "mm", -10.0, 10.0, "150 mV/mm", "Differential core coupling shifts secondary voltage"),
    OPTICAL("Optical (LDR/PD)", "mW/cm²", 0.0, 100.0, "0.5 A/W", "Incident photons excite carriers or photocurrent"),
    THERMAL_K("Thermocouple K", "°C", 0.0, 400.0, "41 μV/°C", "Seebeck voltage between dissimilar metal junctions"),
    PIEZOELECTRIC("Piezoelectric", "N", 0.0, 50.0, "2.3 pC/N", "Mechanical stress produces transient surface charge"),
  }

  data class TruthRow(val a: Int, val b: Int, val out: Int)

  data class LogicGateResult(
    val gate: GateType,
    val inA: Boolean,
    val inB: Boolean,
    val out: Boolean,
    val propDelayNs: Double,
    val truthTable: List<TruthRow>,
    val timeNs: DoubleArray,
    val waveOut: DoubleArray,
  )

  data class FlipFlopResult(
    val type: FlipFlopType,
    val qPrev: Int,
    val qNext: Int,
    val invalidCondition: Boolean,
    val statusNote: String,
    val setupTimeNs: Double,
    val holdTimeNs: Double,
    val clockEdges: IntArray,
    val seqIn1: IntArray,
    val seqIn2: IntArray,
    val seqQ: IntArray,
  )

  data class CounterResult(
    val isSynchronous: Boolean,
    val isCountUp: Boolean,
    val moduloN: Int,
    val enabled: Boolean,
    val resetActive: Boolean,
    val totalSkewNs: Double,
    val states: IntArray,
    val bitTraces: Array<IntArray>, // 4 bits (Q0..Q3)
  )

  data class AdcResult(
    val bits: Int,
    val vRefV: Double,
    val signalFreqHz: Double,
    val sampleFreqHz: Double,
    val lsbV: Double,
    val sqnrDb: Double,
    val isAliased: Boolean,
    val aliasFreqHz: Double,
    val probeVinV: Double,
    val quantizedCode: Int,
    val quantizedV: Double,
    val quantErrorV: Double,
    val sarTrialsV: DoubleArray,
    val timesMs: DoubleArray,
    val analogWaveV: DoubleArray,
    val sampledTimesMs: DoubleArray,
    val sampledV: DoubleArray,
  )

  data class DacResult(
    val topology: DacTopology,
    val bits: Int,
    val vRefV: Double,
    val code: Int,
    val lsbV: Double,
    val idealVoutV: Double,
    val mnaVoutV: Double,
    val mnaErrorV: Double,
    val settlingTimeNs: Double,
    val codes: DoubleArray,
    val staircaseV: DoubleArray,
  )

  data class IcResult(
    val category: IcCategory,
    val scaleLabel: String,
    val transistorCountLog10: Double,
    val supplyVoltageV: Double,
    val dynamicPowerMw: Double,
    val staticPowerMw: Double,
    val totalPowerW: Double,
    val thermalResistanceCPerW: Double,
    val ambientC: Double,
    val junctionC: Double,
    val thermalMarginC: Double,
    val isOverTemp: Boolean,
    val blockLabels: List<String>,
    val processSteps: List<String>,
  )

  data class SensorResult(
    val sensor: SensorType,
    val inputValue: Double,
    val outputValue: Double,
    val outputUnit: String,
    val linearityErrorPct: Double,
    val hysteresisPct: Double,
    val uncertaintyValue: Double,
    val timeConstantMs: Double,
    val inputs: DoubleArray,
    val idealCurve: DoubleArray,
    val forwardCurve: DoubleArray,
    val reverseCurve: DoubleArray,
    val stepTimesMs: DoubleArray,
    val stepResponse: DoubleArray,
  )

  private fun evalGate(gate: GateType, a: Boolean, b: Boolean): Boolean = when (gate) {
    GateType.NOT -> !a
    GateType.AND -> a && b
    GateType.OR -> a || b
    GateType.NAND -> !(a && b)
    GateType.NOR -> !(a || b)
    GateType.XOR -> a != b
    GateType.XNOR -> a == b
  }

  // C94 — Logic gates + truth table + propagation delay trace
  fun evaluateLogicGate(gate: GateType, inA: Boolean, inB: Boolean, propDelayNs: Double = 8.0): LogicGateResult {
    val rows = if (gate.isUnary) {
      listOf(TruthRow(0, 0, if (evalGate(gate, false, false)) 1 else 0), TruthRow(1, 0, if (evalGate(gate, true, false)) 1 else 0))
    } else {
      listOf(0 to 0, 0 to 1, 1 to 0, 1 to 1).map { (a, b) ->
        TruthRow(a, b, if (evalGate(gate, a == 1, b == 1)) 1 else 0)
      }
    }
    val out = evalGate(gate, inA, inB)
    val n = 81
    val tNs = DoubleArray(n)
    val wave = DoubleArray(n)
    val delay = propDelayNs.coerceIn(1.0, 25.0)
    for (i in 0 until n) {
      val t = 100.0 * i / (n - 1)
      tNs[i] = t
      val aHigh = t in 20.0..60.0
      val aDelayed = (t - delay) in 20.0..60.0
      wave[i] = if (evalGate(gate, aDelayed, inB)) 1.0 else 0.0
      val _keep = aHigh
    }
    return LogicGateResult(gate, inA, inB, out, delay, rows, tNs, wave)
  }

  // C95 — Flip-flop characteristic evaluation & multi-edge timing sequence
  fun evaluateFlipFlop(type: FlipFlopType, in1: Boolean, in2: Boolean, qPrev: Boolean): FlipFlopResult {
    fun step(q: Int, x: Int, y: Int): Pair<Int, Boolean> = when (type) {
      FlipFlopType.SR -> when {
        x == 1 && y == 1 -> 0 to true
        x == 1 -> 1 to false
        y == 1 -> 0 to false
        else -> q to false
      }
      FlipFlopType.JK -> when {
        x == 1 && y == 1 -> (1 - q) to false
        x == 1 -> 1 to false
        y == 1 -> 0 to false
        else -> q to false
      }
      FlipFlopType.D -> x to false
      FlipFlopType.T -> (if (x == 1) 1 - q else q) to false
    }

    val (qN, inv) = step(if (qPrev) 1 else 0, if (in1) 1 else 0, if (in2) 1 else 0)
    val note = when {
      inv -> "FORBIDDEN/INVALID state (S=1, R=1) causes race on release."
      qN != (if (qPrev) 1 else 0) -> "Output changes on rising clock edge."
      else -> "Output holds state."
    }

    val edges = 8
    val s1 = intArrayOf(if (in1) 1 else 0, 0, 1, 1, 0, 1, 0, 1)
    val s2 = intArrayOf(if (in2) 1 else 0, 1, 0, 1, 0, 0, 1, 1)
    val qSeq = IntArray(edges)
    var q = if (qPrev) 1 else 0
    for (i in 0 until edges) {
      q = step(q, s1[i], s2[i]).first
      qSeq[i] = q
    }

    return FlipFlopResult(
      type = type,
      qPrev = if (qPrev) 1 else 0,
      qNext = qN,
      invalidCondition = inv,
      statusNote = note,
      setupTimeNs = 4.0,
      holdTimeNs = 1.5,
      clockEdges = IntArray(edges) { it },
      seqIn1 = s1,
      seqIn2 = s2,
      seqQ = qSeq,
    )
  }

  // C96 — Digital counter (sync vs ripple async, up/down, mod-N)
  fun evaluateCounter(
    isSynchronous: Boolean,
    isCountUp: Boolean,
    moduloN: Int,
    enabled: Boolean,
    resetActive: Boolean,
    gateDelayNs: Double = 6.0,
  ): CounterResult {
    val mod = moduloN.coerceIn(2, 16)
    val cycles = 12
    val states = IntArray(cycles)
    val bits = Array(4) { IntArray(cycles) }
    var cur = 0
    for (c in 0 until cycles) {
      if (resetActive) {
        cur = 0
      } else if (enabled && c > 0) {
        cur = if (isCountUp) (cur + 1) % mod else (cur - 1 + mod) % mod
      }
      states[c] = cur
      for (b in 0 until 4) {
        bits[b][c] = (cur shr b) and 1
      }
    }
    val skew = if (isSynchronous) gateDelayNs else gateDelayNs * 4.0
    return CounterResult(isSynchronous, isCountUp, mod, enabled, resetActive, skew, states, bits)
  }

  // C97 — ADC sampling, quantization, Nyquist aliasing & SAR bit trials
  fun evaluateAdc(
    bits: Int,
    vRefV: Double,
    signalFreqHz: Double,
    sampleFreqHz: Double,
    probeVinV: Double,
  ): CircuitResult<AdcResult> {
    if (!vRefV.isFinite() || !signalFreqHz.isFinite() || !sampleFreqHz.isFinite() || !probeVinV.isFinite()) {
      return CircuitResult.Err(CircuitFailure.InvalidInput("ADC inputs must be finite"))
    }
    if (vRefV <= 0.0 || signalFreqHz <= 0.0 || sampleFreqHz <= 0.0) {
      return CircuitResult.Err(CircuitFailure.InvalidInput("Require V_ref, f_sig, f_s > 0"))
    }
    val nBits = bits.coerceIn(1, 8)
    val levels = 1 shl nBits
    val lsb = vRefV / levels
    val sqnrDb = 6.02 * nBits + 1.76
    val isAliased = signalFreqHz > 0.5 * sampleFreqHz
    val fNorm = signalFreqHz - sampleFreqHz * floor(signalFreqHz / sampleFreqHz)
    val fAlias = min(fNorm, sampleFreqHz - fNorm)

    val vinClamped = probeVinV.coerceIn(0.0, vRefV)
    val code = ((vinClamped / lsb).toInt()).coerceIn(0, levels - 1)
    val qV = code * lsb
    val qErr = vinClamped - qV

    // Successive Approximation Register (SAR) bit trials
    val trials = DoubleArray(nBits)
    var acc = 0.0
    for (b in 0 until nBits) {
      val weight = vRefV / (1 shl (b + 1))
      val candidate = acc + weight
      trials[b] = candidate
      if (candidate <= vinClamped) acc = candidate
    }

    val durS = 2.0 / min(signalFreqHz, max(1.0, sampleFreqHz * 0.25))
    val plotN = 121
    val timesMs = DoubleArray(plotN)
    val analog = DoubleArray(plotN)
    for (i in 0 until plotN) {
      val t = durS * i / (plotN - 1)
      timesMs[i] = t * 1e3
      analog[i] = 0.5 * vRefV * (1.0 + sin(2.0 * PI * signalFreqHz * t))
    }

    val sCount = max(2, (durS * sampleFreqHz).roundToInt().coerceAtMost(60))
    val sTimes = DoubleArray(sCount)
    val sVals = DoubleArray(sCount)
    for (i in 0 until sCount) {
      val t = i / sampleFreqHz
      if (t <= durS) {
        val va = 0.5 * vRefV * (1.0 + sin(2.0 * PI * signalFreqHz * t))
        val c = ((va / lsb).toInt()).coerceIn(0, levels - 1)
        sTimes[i] = t * 1e3
        sVals[i] = c * lsb
      }
    }

    return CircuitResult.Ok(
      AdcResult(
        bits = nBits,
        vRefV = vRefV,
        signalFreqHz = signalFreqHz,
        sampleFreqHz = sampleFreqHz,
        lsbV = lsb,
        sqnrDb = sqnrDb,
        isAliased = isAliased,
        aliasFreqHz = fAlias,
        probeVinV = vinClamped,
        quantizedCode = code,
        quantizedV = qV,
        quantErrorV = qErr,
        sarTrialsV = trials,
        timesMs = timesMs,
        analogWaveV = analog,
        sampledTimesMs = sTimes,
        sampledV = sVals,
      ),
    )
  }

  // C98 — DAC (binary-weighted & R-2R ladder cross-checked via MnaCircuitSolver)
  fun evaluateDac(
    topology: DacTopology,
    bits: Int,
    vRefV: Double,
    code: Int,
    rOhm: Double = 10_000.0,
    capPf: Double = 20.0,
  ): CircuitResult<DacResult> {
    if (!vRefV.isFinite() || vRefV <= 0.0 || rOhm <= 0.0 || capPf <= 0.0) {
      return CircuitResult.Err(CircuitFailure.InvalidInput("Require V_ref, R, C > 0"))
    }
    val nBits = bits.coerceIn(2, 6)
    val levels = 1 shl nBits
    val cClamp = code.coerceIn(0, levels - 1)
    val lsb = vRefV / levels
    val ideal = cClamp * lsb

    // Cross-check exact R-2R ladder output voltage using MnaCircuitSolver!
    val mnaV = if (topology == DacTopology.R2R_LADDER) {
      val elements = ArrayList<MnaElement>()
      // Ladder nodes 1..nBits (node 1 = LSB tap, node nBits = MSB output)
      elements.add(MnaElement.Resistor("Rterm", 1, 0, 2.0 * rOhm))
      for (k in 1..nBits) {
        val bitHigh = ((cClamp shr (k - 1)) and 1) == 1
        val vNode = 100 + k
        elements.add(MnaElement.VoltageSource("Vb$k", vNode, 0, if (bitHigh) vRefV else 0.0))
        elements.add(MnaElement.Resistor("R2_$k", vNode, k, 2.0 * rOhm))
        if (k < nBits) {
          elements.add(MnaElement.Resistor("Rs_$k", k, k + 1, rOhm))
        }
      }
      val sol = MnaCircuitSolver.solveDcOperatingPoint(MnaCircuit(elements))
      if (sol is CircuitResult.Ok && sol.value.status == MnaStatus.CONVERGED) sol.value.nodeVoltage(nBits) else ideal
    } else {
      ideal
    }

    val tauNs = rOhm * capPf * 1e-3 // Ohm * pF * 1e-12 * 1e9 = 1e-3 ns
    val settlingNs = max(0.0, -tauNs * ln(0.5 / levels))

    val codes = DoubleArray(levels) { it.toDouble() }
    val staircase = DoubleArray(levels) { it * lsb }

    return CircuitResult.Ok(
      DacResult(
        topology = topology,
        bits = nBits,
        vRefV = vRefV,
        code = cClamp,
        lsbV = lsb,
        idealVoutV = ideal,
        mnaVoutV = mnaV,
        mnaErrorV = abs(ideal - mnaV),
        settlingTimeNs = settlingNs,
        codes = codes,
        staircaseV = staircase,
      ),
    )
  }

  // C99 — Integrated circuit fundamentals (power, thermal budget & conceptual flow)
  fun evaluateIcFundamentals(
    category: IcCategory,
    transistorLog10: Double,
    supplyV: Double,
    clockMhz: Double,
    ambientC: Double,
    thetaJaCPerW: Double,
  ): IcResult {
    val logT = transistorLog10.coerceIn(1.0, 9.0)
    val scale = when {
      logT < 2.0 -> "SSI (< 10² transistors)"
      logT < 3.0 -> "MSI (10²–10³)"
      logT < 4.5 -> "LSI (10³–3×10⁴)"
      logT < 6.0 -> "VLSI (3×10⁴–10⁶)"
      else -> "ULSI (> 10⁶ transistors)"
    }
    val nTrans = 10.0.pow(min(logT, 7.0))
    val dynMw = (0.0002 * nTrans * supplyV * supplyV * (clockMhz / 100.0)).coerceIn(0.5, 45_000.0)
    val statMw = (0.00003 * nTrans * supplyV).coerceIn(0.1, 8_000.0)
    val pTotW = (dynMw + statMw) * 1e-3
    val tj = ambientC + pTotW * thetaJaCPerW
    val maxTj = 125.0
    val blocks = when (category) {
      IcCategory.ANALOG -> listOf("Bias Ref", "Diff Amp", "Gain Stage", "Buffer Out")
      IcCategory.DIGITAL -> listOf("Clock/PLL", "Logic Array", "SRAM Regs", "I/O Pads")
      IcCategory.MIXED -> listOf("Analog FE", "ADC Core", "DSP Logic", "DAC / Driver")
    }
    val steps = listOf("Wafer Clean", "Oxidation", "Photolithography", "Etch & Dope", "Metallization", "Package & Test")
    return IcResult(
      category = category,
      scaleLabel = scale,
      transistorCountLog10 = logT,
      supplyVoltageV = supplyV,
      dynamicPowerMw = dynMw,
      staticPowerMw = statMw,
      totalPowerW = pTotW,
      thermalResistanceCPerW = thetaJaCPerW,
      ambientC = ambientC,
      junctionC = tj,
      thermalMarginC = maxTj - tj,
      isOverTemp = tj > maxTj,
      blockLabels = blocks,
      processSteps = steps,
    )
  }

  // C100 — Sensors & transducers (linearity, hysteresis, calibration, dynamic step)
  fun evaluateSensor(
    sensor: SensorType,
    inputFraction: Double,
    nonlinearityPct: Double = 2.0,
    hysteresisPct: Double = 1.5,
    timeConstantMs: Double = 40.0,
  ): SensorResult {
    val frac = inputFraction.coerceIn(0.0, 1.0)
    val xVal = sensor.minIn + (sensor.maxIn - sensor.minIn) * frac
    val nl = nonlinearityPct.coerceIn(0.0, 12.0) / 100.0
    val hy = hysteresisPct.coerceIn(0.0, 10.0) / 100.0
    val outUnit = when (sensor) {
      SensorType.RESISTIVE_NTC -> "kΩ"
      SensorType.CAPACITIVE -> "pF"
      SensorType.INDUCTIVE_LVDT -> "V"
      SensorType.OPTICAL -> "mA"
      SensorType.THERMAL_K -> "mV"
      SensorType.PIEZOELECTRIC -> "pC"
    }
    fun idealMap(u: Double): Double = when (sensor) {
      SensorType.RESISTIVE_NTC -> 10.0 * (1.0 - 0.85 * u)
      SensorType.CAPACITIVE -> 2.0 + 18.0 * (1.0 - u)
      SensorType.INDUCTIVE_LVDT -> -1.5 + 3.0 * u
      SensorType.OPTICAL -> 0.5 * u
      SensorType.THERMAL_K -> 16.4 * u
      SensorType.PIEZOELECTRIC -> 115.0 * u
    }
    val span = abs(idealMap(1.0) - idealMap(0.0))
    val n = 41
    val xs = DoubleArray(n)
    val ideal = DoubleArray(n)
    val fwd = DoubleArray(n)
    val rev = DoubleArray(n)
    for (i in 0 until n) {
      val u = i.toDouble() / (n - 1)
      xs[i] = sensor.minIn + (sensor.maxIn - sensor.minIn) * u
      val id = idealMap(u)
      ideal[i] = id
      val bend = nl * span * sin(PI * u)
      val loop = hy * 0.5 * span * sin(PI * u)
      fwd[i] = id + bend - loop
      rev[i] = id + bend + loop
    }

    val tau = timeConstantMs.coerceIn(5.0, 200.0)
    val tN = 51
    val sTimes = DoubleArray(tN)
    val sResp = DoubleArray(tN)
    for (i in 0 until tN) {
      val t = 5.0 * tau * i / (tN - 1)
      sTimes[i] = t
      sResp[i] = 1.0 - exp(-t / tau)
    }

    val outVal = idealMap(frac) + nl * span * sin(PI * frac)
    val unc = span * (nl * 0.5 + hy * 0.5 + 0.005)
    return SensorResult(
      sensor = sensor,
      inputValue = xVal,
      outputValue = outVal,
      outputUnit = outUnit,
      linearityErrorPct = nonlinearityPct,
      hysteresisPct = hysteresisPct,
      uncertaintyValue = unc,
      timeConstantMs = tau,
      inputs = xs,
      idealCurve = ideal,
      forwardCurve = fwd,
      reverseCurve = rev,
      stepTimesMs = sTimes,
      stepResponse = sResp,
    )
  }
}
