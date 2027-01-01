package com.example.physics.circuits

import com.example.physics.foundations.PhysicalConstants
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

/**
 * Pure Kotlin/JVM facade for C86–C93: BJT, biasing, amplifiers, JFET/FET, MOSFET,
 * operational amplifiers (reusing [MnaCircuitSolver] with finite-gain [MnaElement.Vcvs]),
 * comparators/Schmitt triggers, and electronic oscillators.
 */
object AnalogElectronicsFacade {

  enum class BjtPolarity(val label: String) { NPN("NPN"), PNP("PNP") }
  enum class BjtBiasType(val label: String) { FIXED("Fixed Bias"), FEEDBACK("Collector FB"), DIVIDER("Voltage Divider") }
  enum class AmpTopology(val label: String) { CE("Common-Emitter"), CB("Common-Base"), CC("Common-Collector") }
  enum class FetType(val label: String) { JFET_N("N-JFET"), ENH_MOS_N("Enh. NMOS") }
  enum class MosfetMode(val label: String) { NMOS_ENH("NMOS Enh."), PMOS_ENH("PMOS Enh."), NMOS_DEPL("NMOS Depl.") }
  enum class OpAmpTopology(val label: String) {
    INVERTING("Inverting"),
    NON_INVERTING("Non-Inv."),
    FOLLOWER("Follower"),
    SUMMING("Summing"),
    DIFFERENCE("Difference"),
  }
  enum class OscillatorType(val label: String, val requiredGain: Double) {
    RC_PHASE_SHIFT("RC Phase-Shift", 29.0),
    WIEN_BRIDGE("Wien-Bridge", 3.0),
    LC_COLPITTS("LC Colpitts", 1.0),
  }

  data class BjtResult(
    val polarity: BjtPolarity,
    val region: String,
    val beta: Double,
    val alpha: Double,
    val ibUa: Double,
    val icMa: Double,
    val ieMa: Double,
    val vceV: Double,
    val powerMw: Double,
    val vceAxisV: DoubleArray,
    val icCurve1Ma: DoubleArray,
    val icCurve2Ma: DoubleArray,
    val icCurve3Ma: DoubleArray,
  )

  data class BiasResult(
    val biasType: BjtBiasType,
    val ibqUa: Double,
    val icqMa: Double,
    val vceqV: Double,
    val icSatMa: Double,
    val region: String,
    val icAtDoubleBetaMa: Double,
    val betaSensitivityPct: Double,
    val vceLoadLineV: DoubleArray,
    val icLoadLineMa: DoubleArray,
  )

  data class AmpResult(
    val topology: AmpTopology,
    val voltageGain: Double,
    val currentGain: Double,
    val powerGain: Double,
    val gainDb: Double,
    val rInOhm: Double,
    val rOutOhm: Double,
    val phaseInverting: Boolean,
    val gmMs: Double,
    val rPiOhm: Double,
    val vOutMv: Double,
    val smallSignalValid: Boolean,
    val freqsHz: DoubleArray,
    val magDb: DoubleArray,
  )

  data class FetResult(
    val fetType: FetType,
    val region: String,
    val idMa: Double,
    val gmMs: Double,
    val vgsV: Double,
    val vdsV: Double,
    val vdsAxisV: DoubleArray,
    val idCurveMa: DoubleArray,
    val vgsSweepV: DoubleArray,
    val idTransferMa: DoubleArray,
  )

  data class MosfetResult(
    val mode: MosfetMode,
    val region: String,
    val idMa: Double,
    val gmMs: Double,
    val rdsOnOhm: Double,
    val conductionLossMw: Double,
    val gateSwitchEnergyNj: Double,
    val vdsAxisV: DoubleArray,
    val idCurveMa: DoubleArray,
    val idHalfVgsMa: DoubleArray,
  )

  data class OpAmpResult(
    val topology: OpAmpTopology,
    val idealVoutV: Double,
    val mnaVoutV: Double,
    val saturatedVoutV: Double,
    val idealGain: Double,
    val actualGain: Double,
    val isSaturated: Boolean,
    val offsetContribMv: Double,
    val vinSweepV: DoubleArray,
    val voutSweepV: DoubleArray,
  )

  data class ComparatorResult(
    val isInverting: Boolean,
    val useHysteresis: Boolean,
    val vHighThreshV: Double,
    val vLowThreshV: Double,
    val hysteresisWidthV: Double,
    val chatterTransitions: Int,
    val timesMs: DoubleArray,
    val vInNoisyV: DoubleArray,
    val vOutV: DoubleArray,
  )

  data class OscillatorResult(
    val type: OscillatorType,
    val freqHz: Double,
    val loopGainAbs: Double,
    val barkhausenMet: Boolean,
    val statusNote: String,
    val timesMs: DoubleArray,
    val vOutV: DoubleArray,
    val envelopeV: DoubleArray,
  )

  private fun invalid(msg: String) = CircuitResult.Err(CircuitFailure.InvalidInput(msg))

  // C86 — BJT operating regions & output characteristic curves
  fun evaluateBjt(
    polarity: BjtPolarity,
    vccV: Double,
    vceV: Double,
    ibUa: Double,
    beta: Double,
  ): CircuitResult<BjtResult> {
    if (!vccV.isFinite() || !vceV.isFinite() || !ibUa.isFinite() || !beta.isFinite()) {
      return invalid("BJT parameters must be finite")
    }
    if (vccV <= 0.0 || beta <= 1.0 || ibUa < 0.0) return invalid("Require V_cc > 0, β > 1, I_B >= 0")

    val vceSat = 0.2
    val vEarly = 80.0
    val icFn: (Double, Double) -> Double = { ibMicro, vce ->
      if (ibMicro <= 0.1 || vce <= 0.0) 0.0
      else {
        val satFactor = tanh(vce / 0.18)
        val earlyFactor = 1.0 + vce / vEarly
        (beta * ibMicro * 1e-3) * satFactor * earlyFactor
      }
    }
    val vceAbs = abs(vceV).coerceIn(0.0, vccV)
    val icMa = icFn(ibUa, vceAbs)
    val ibMa = ibUa * 1e-3
    val ieMa = icMa + ibMa
    val alpha = beta / (beta + 1.0)
    val region = when {
      ibUa <= 0.5 -> "Cutoff"
      vceAbs < vceSat + 0.15 -> "Saturation"
      else -> "Active"
    }

    val n = 61
    val xs = DoubleArray(n)
    val c1 = DoubleArray(n)
    val c2 = DoubleArray(n)
    val c3 = DoubleArray(n)
    val ibLow = max(10.0, ibUa * 0.5)
    val ibHigh = max(20.0, ibUa * 1.5)
    for (i in 0 until n) {
      val v = vccV * i / (n - 1)
      xs[i] = v
      c1[i] = icFn(ibLow, v)
      c2[i] = icFn(ibUa, v)
      c3[i] = icFn(ibHigh, v)
    }

    return CircuitResult.Ok(
      BjtResult(
        polarity = polarity,
        region = region,
        beta = beta,
        alpha = alpha,
        ibUa = ibUa,
        icMa = icMa,
        ieMa = ieMa,
        vceV = vceAbs,
        powerMw = vceAbs * icMa,
        vceAxisV = xs,
        icCurve1Ma = c1,
        icCurve2Ma = c2,
        icCurve3Ma = c3,
      ),
    )
  }

  // C87 — Transistor biasing & DC load line
  fun evaluateBjtBias(
    biasType: BjtBiasType,
    vccV: Double,
    rcOhm: Double,
    reOhm: Double,
    rbOhm: Double,
    r2Ohm: Double,
    beta: Double,
  ): CircuitResult<BiasResult> {
    if (!vccV.isFinite() || !rcOhm.isFinite() || !reOhm.isFinite() || !rbOhm.isFinite() || !r2Ohm.isFinite() || !beta.isFinite()) {
      return invalid("Bias inputs must be finite")
    }
    if (vccV <= 1.0 || rcOhm <= 0.0 || reOhm < 0.0 || rbOhm <= 0.0 || r2Ohm <= 0.0 || beta <= 1.0) {
      return invalid("Invalid bias resistor or β values")
    }
    val vbe = 0.7
    val vceSat = 0.2

    fun solveQ(b: Double): Triple<Double, Double, Double> {
      val ib: Double = when (biasType) {
        BjtBiasType.FIXED -> max(0.0, (vccV - vbe) / rbOhm)
        BjtBiasType.FEEDBACK -> max(0.0, (vccV - vbe) / (rbOhm + (b + 1.0) * (rcOhm + reOhm)))
        BjtBiasType.DIVIDER -> {
          val vTh = vccV * r2Ohm / (rbOhm + r2Ohm)
          val rTh = (rbOhm * r2Ohm) / (rbOhm + r2Ohm)
          max(0.0, (vTh - vbe) / (rTh + (b + 1.0) * reOhm))
        }
      }
      val icMaxSat = max(0.0, (vccV - vceSat) / (rcOhm + reOhm))
      val icRaw = b * ib
      val ic = min(icRaw, icMaxSat)
      val vce = (vccV - ic * (rcOhm + reOhm)).coerceAtLeast(vceSat)
      return Triple(ib, ic, vce)
    }

    val (ib, ic, vce) = solveQ(beta)
    val (_, ic2, _) = solveQ(beta * 2.0)
    val icSat = vccV / (rcOhm + reOhm)
    val sensPct = if (ic > 1e-9) 100.0 * abs(ic2 - ic) / ic else 0.0
    val region = when {
      ic <= 1e-6 -> "Cutoff"
      vce <= vceSat + 0.08 -> "Saturation"
      else -> "Active"
    }

    return CircuitResult.Ok(
      BiasResult(
        biasType = biasType,
        ibqUa = ib * 1e6,
        icqMa = ic * 1e3,
        vceqV = vce,
        icSatMa = icSat * 1e3,
        region = region,
        icAtDoubleBetaMa = ic2 * 1e3,
        betaSensitivityPct = sensPct,
        vceLoadLineV = doubleArrayOf(0.0, vccV),
        icLoadLineMa = doubleArrayOf(icSat * 1e3, 0.0),
      ),
    )
  }

  // C88 — Small-signal hybrid-π transistor amplifier (CE, CB, CC)
  fun evaluateAmplifier(
    topology: AmpTopology,
    icqMa: Double,
    beta: Double,
    rcOhm: Double,
    reOhm: Double,
    rlOhm: Double,
    vInMv: Double,
  ): CircuitResult<AmpResult> {
    if (!icqMa.isFinite() || !beta.isFinite() || !rcOhm.isFinite() || !reOhm.isFinite() || !rlOhm.isFinite() || !vInMv.isFinite()) {
      return invalid("Amplifier parameters must be finite")
    }
    if (icqMa <= 0.0 || beta <= 5.0 || rcOhm <= 0.0 || rlOhm <= 0.0) {
      return invalid("Require I_CQ > 0, β > 5, R_C, R_L > 0")
    }
    val vT = (PhysicalConstants.BOLTZMANN_CONSTANT_KB * 300.0) / PhysicalConstants.ELEMENTARY_CHARGE_E
    val gm = (icqMa * 1e-3) / vT
    val rPi = beta / gm
    val rE = 1.0 / gm
    val rCeff = (rcOhm * rlOhm) / (rcOhm + rlOhm)
    val rEeff = if (reOhm > 0.0) (reOhm * rlOhm) / (reOhm + rlOhm) else rlOhm

    val av: Double
    val rIn: Double
    val rOut: Double
    val inverting: Boolean
    when (topology) {
      AmpTopology.CE -> {
        val denom = 1.0 + gm * reOhm * 0.1 // partially bypassed emitter for realistic gain
        av = -(gm * rCeff) / denom
        rIn = rPi * denom
        rOut = rcOhm
        inverting = true
      }
      AmpTopology.CB -> {
        av = gm * rCeff
        rIn = rE
        rOut = rcOhm
        inverting = false
      }
      AmpTopology.CC -> {
        av = (gm * rEeff) / (1.0 + gm * rEeff)
        rIn = rPi + (beta + 1.0) * rEeff
        rOut = max(1.0, (reOhm * rE) / (reOhm + rE))
        inverting = false
      }
    }
    val ai = av * (rIn / rlOhm)
    val ap = abs(av * ai)
    val gainDb = 20.0 * kotlin.math.log10(max(1e-6, abs(av)))

    val fLow = 30.0
    val fHigh = 250_000.0
    val n = 61
    val freqs = DoubleArray(n)
    val magDb = DoubleArray(n)
    for (i in 0 until n) {
      val logF = 0.7 + 5.3 * i / (n - 1) // 5 Hz .. 1 MHz
      val f = Math.pow(10.0, logF)
      freqs[i] = f
      val hp = f / sqrt(f * f + fLow * fLow)
      val lp = 1.0 / sqrt(1.0 + (f / fHigh) * (f / fHigh))
      magDb[i] = gainDb + 20.0 * kotlin.math.log10(max(1e-6, hp * lp))
    }

    return CircuitResult.Ok(
      AmpResult(
        topology = topology,
        voltageGain = av,
        currentGain = ai,
        powerGain = ap,
        gainDb = gainDb,
        rInOhm = rIn,
        rOutOhm = rOut,
        phaseInverting = inverting,
        gmMs = gm * 1e3,
        rPiOhm = rPi,
        vOutMv = vInMv * av,
        smallSignalValid = abs(vInMv) <= 15.0,
        freqsHz = freqs,
        magDb = magDb,
      ),
    )
  }

  // C89 — FET comparison (N-JFET vs Enhancement NMOS)
  fun evaluateFet(
    fetType: FetType,
    vgsV: Double,
    vdsV: Double,
    idssOrKMa: Double = 8.0,
    vpOrVthV: Double = -4.0,
  ): CircuitResult<FetResult> {
    if (!vgsV.isFinite() || !vdsV.isFinite() || !idssOrKMa.isFinite() || !vpOrVthV.isFinite()) {
      return invalid("FET parameters must be finite")
    }
    val vdsAbs = vdsV.coerceIn(0.0, 15.0)
    fun calcId(vg: Double, vd: Double): Pair<Double, String> {
      return when (fetType) {
        FetType.JFET_N -> {
          val vp = -abs(vpOrVthV).coerceAtLeast(1.0)
          if (vg <= vp) return 0.0 to "Pinch-off / Cutoff"
          val vOv = vg - vp
          val idSat = idssOrKMa * (1.0 - vg / vp).let { it * it }
          if (vd < vOv) {
            val id = idssOrKMa * (2.0 * (1.0 - vg / vp) * (vd / abs(vp)) - (vd * vd) / (vp * vp))
            max(0.0, id) to "Ohmic / Triode"
          } else {
            idSat to "Saturation"
          }
        }
        FetType.ENH_MOS_N -> {
          val vth = abs(vpOrVthV).coerceIn(0.5, 4.0)
          val kMa = max(0.2, idssOrKMa * 0.25)
          if (vg <= vth) return 0.0 to "Cutoff"
          val vOv = vg - vth
          if (vd < vOv) {
            (kMa * (2.0 * vOv * vd - vd * vd)) to "Triode / Linear"
          } else {
            (kMa * vOv * vOv) to "Saturation"
          }
        }
      }
    }

    val (id, reg) = calcId(vgsV, vdsAbs)
    val (idP, _) = calcId(vgsV + 0.05, vdsAbs)
    val gm = (idP - id) / 0.05

    val n = 61
    val vdsAxis = DoubleArray(n)
    val idCurve = DoubleArray(n)
    val vgsSweep = DoubleArray(n)
    val idTrans = DoubleArray(n)
    val vgMin = if (fetType == FetType.JFET_N) -5.0 else 0.0
    val vgMax = if (fetType == FetType.JFET_N) 0.0 else 6.0
    for (i in 0 until n) {
      val vd = 12.0 * i / (n - 1)
      vdsAxis[i] = vd
      idCurve[i] = calcId(vgsV, vd).first
      val vg = vgMin + (vgMax - vgMin) * i / (n - 1)
      vgsSweep[i] = vg
      idTrans[i] = calcId(vg, 10.0).first
    }

    return CircuitResult.Ok(
      FetResult(
        fetType = fetType,
        region = reg,
        idMa = id,
        gmMs = max(0.0, gm),
        vgsV = vgsV,
        vdsV = vdsAbs,
        vdsAxisV = vdsAxis,
        idCurveMa = idCurve,
        vgsSweepV = vgsSweep,
        idTransferMa = idTrans,
      ),
    )
  }

  // C90 — MOSFET bounded Shichman-Hodges model + switching loss
  fun evaluateMosfet(
    mode: MosfetMode,
    vgsV: Double,
    vdsV: Double,
    vthV: Double,
    knMaPerV2: Double = 4.0,
    lambdaPerV: Double = 0.02,
    gateCapPf: Double = 250.0,
  ): CircuitResult<MosfetResult> {
    if (!vgsV.isFinite() || !vdsV.isFinite() || !vthV.isFinite() || !knMaPerV2.isFinite()) {
      return invalid("MOSFET parameters must be finite")
    }
    if (knMaPerV2 <= 0.0 || lambdaPerV < 0.0 || gateCapPf <= 0.0) {
      return invalid("Require k_n > 0, λ >= 0, C_g > 0")
    }
    val vd = abs(vdsV).coerceIn(0.0, 12.0)
    val vgEff = when (mode) {
      MosfetMode.NMOS_ENH -> vgsV
      MosfetMode.PMOS_ENH -> abs(vgsV)
      MosfetMode.NMOS_DEPL -> vgsV
    }
    val vthEff = when (mode) {
      MosfetMode.NMOS_DEPL -> -abs(vthV).coerceIn(0.5, 4.0)
      else -> abs(vthV).coerceIn(0.4, 4.5)
    }

    fun calc(vg: Double, vds: Double): Pair<Double, String> {
      val vOv = vg - vthEff
      if (vOv <= 0.0) return 0.0 to "Cutoff"
      val mod = 1.0 + lambdaPerV * vds
      return if (vds < vOv) {
        (knMaPerV2 * (vOv * vds - 0.5 * vds * vds) * mod) to "Triode (Linear)"
      } else {
        (0.5 * knMaPerV2 * vOv * vOv * mod) to "Saturation"
      }
    }

    val (idMa, region) = calc(vgEff, vd)
    val vOv = max(0.0, vgEff - vthEff)
    val gm = if (vOv > 0.0) knMaPerV2 * min(vd, vOv) * (1.0 + lambdaPerV * vd) else 0.0
    val rdsOn = if (vOv > 0.05) 1000.0 / (knMaPerV2 * vOv) else Double.POSITIVE_INFINITY
    val condLossMw = idMa * idMa * 1e-3 * (if (rdsOn.isFinite()) rdsOn else 0.0)
    val eSwitchNj = (gateCapPf * 1e-12) * (vgEff * vgEff) * 1e9

    val n = 61
    val xs = DoubleArray(n)
    val c1 = DoubleArray(n)
    val c2 = DoubleArray(n)
    for (i in 0 until n) {
      val v = 12.0 * i / (n - 1)
      xs[i] = v
      c1[i] = calc(vgEff, v).first
      c2[i] = calc(vthEff + max(0.5, vOv * 0.6), v).first
    }

    return CircuitResult.Ok(
      MosfetResult(
        mode = mode,
        region = region,
        idMa = idMa,
        gmMs = gm,
        rdsOnOhm = rdsOn,
        conductionLossMw = condLossMw,
        gateSwitchEnergyNj = eSwitchNj,
        vdsAxisV = xs,
        idCurveMa = c1,
        idHalfVgsMa = c2,
      ),
    )
  }

  // C91 — Op-Amp topologies solved with finite open-loop gain via MnaCircuitSolver (VCVS)
  fun evaluateOpAmp(
    topology: OpAmpTopology,
    vIn1V: Double,
    vIn2V: Double,
    rInOhm: Double,
    rFeedbackOhm: Double,
    supplyRailV: Double = 12.0,
    openLoopGain: Double = 1e5,
    inputOffsetMv: Double = 0.0,
  ): CircuitResult<OpAmpResult> {
    if (!vIn1V.isFinite() || !vIn2V.isFinite() || !rInOhm.isFinite() || !rFeedbackOhm.isFinite() || !supplyRailV.isFinite()) {
      return invalid("Op-amp parameters must be finite")
    }
    if (rInOhm <= 0.0 || rFeedbackOhm <= 0.0 || supplyRailV <= 1.0 || openLoopGain < 10.0) {
      return invalid("Require R_in, R_f > 0, V_rail > 1 V, A_ol >= 10")
    }

    val vOs = inputOffsetMv * 1e-3
    fun solveLinearVout(v1: Double, v2: Double): Double {
      // Nodes: 1=vIn1, 2=vMinus, 3=vOut, 4=vPlus, 5=vIn2
      val elements = when (topology) {
        OpAmpTopology.INVERTING -> listOf(
          MnaElement.VoltageSource("V1", 1, 0, v1),
          MnaElement.Resistor("Rin", 1, 2, rInOhm),
          MnaElement.Resistor("Rf", 2, 3, rFeedbackOhm),
          MnaElement.VoltageSource("Vos", 4, 0, vOs),
          MnaElement.Vcvs("Aol", 3, 0, 4, 2, openLoopGain),
        )
        OpAmpTopology.NON_INVERTING -> listOf(
          MnaElement.VoltageSource("V1", 4, 0, v1 + vOs),
          MnaElement.Resistor("Rg", 2, 0, rInOhm),
          MnaElement.Resistor("Rf", 2, 3, rFeedbackOhm),
          MnaElement.Vcvs("Aol", 3, 0, 4, 2, openLoopGain),
        )
        OpAmpTopology.FOLLOWER -> listOf(
          MnaElement.VoltageSource("V1", 4, 0, v1 + vOs),
          MnaElement.Resistor("Rf", 2, 3, 1.0),
          MnaElement.Vcvs("Aol", 3, 0, 4, 2, openLoopGain),
        )
        OpAmpTopology.SUMMING -> listOf(
          MnaElement.VoltageSource("V1", 1, 0, v1),
          MnaElement.VoltageSource("V2", 5, 0, v2),
          MnaElement.Resistor("R1", 1, 2, rInOhm),
          MnaElement.Resistor("R2", 5, 2, rInOhm),
          MnaElement.Resistor("Rf", 2, 3, rFeedbackOhm),
          MnaElement.VoltageSource("Vos", 4, 0, vOs),
          MnaElement.Vcvs("Aol", 3, 0, 4, 2, openLoopGain),
        )
        OpAmpTopology.DIFFERENCE -> listOf(
          MnaElement.VoltageSource("V1", 1, 0, v1),
          MnaElement.VoltageSource("V2", 5, 0, v2 + vOs),
          MnaElement.Resistor("R1", 1, 2, rInOhm),
          MnaElement.Resistor("Rf", 2, 3, rFeedbackOhm),
          MnaElement.Resistor("R3", 5, 4, rInOhm),
          MnaElement.Resistor("R4", 4, 0, rFeedbackOhm),
          MnaElement.Vcvs("Aol", 3, 0, 4, 2, openLoopGain),
        )
      }
      val sol = MnaCircuitSolver.solveDcOperatingPoint(MnaCircuit(elements))
      return if (sol is CircuitResult.Ok && sol.value.status == MnaStatus.CONVERGED) sol.value.nodeVoltage(3) else 0.0
    }

    val idealGain = when (topology) {
      OpAmpTopology.INVERTING, OpAmpTopology.SUMMING -> -rFeedbackOhm / rInOhm
      OpAmpTopology.NON_INVERTING -> 1.0 + rFeedbackOhm / rInOhm
      OpAmpTopology.FOLLOWER -> 1.0
      OpAmpTopology.DIFFERENCE -> rFeedbackOhm / rInOhm
    }
    val idealVout = when (topology) {
      OpAmpTopology.INVERTING -> idealGain * vIn1V
      OpAmpTopology.NON_INVERTING -> idealGain * vIn1V
      OpAmpTopology.FOLLOWER -> vIn1V
      OpAmpTopology.SUMMING -> idealGain * (vIn1V + vIn2V)
      OpAmpTopology.DIFFERENCE -> idealGain * (vIn2V - vIn1V)
    }
    val mnaVout = solveLinearVout(vIn1V, vIn2V)
    val clamped = mnaVout.coerceIn(-supplyRailV, supplyRailV)
    val actualGain = if (abs(vIn1V) > 1e-6 && topology != OpAmpTopology.SUMMING && topology != OpAmpTopology.DIFFERENCE) {
      clamped / vIn1V
    } else idealGain

    val n = 61
    val xs = DoubleArray(n)
    val ys = DoubleArray(n)
    for (i in 0 until n) {
      val vx = -5.0 + 10.0 * i / (n - 1)
      xs[i] = vx
      ys[i] = solveLinearVout(vx, vIn2V).coerceIn(-supplyRailV, supplyRailV)
    }
    val vOsGain = 1.0 + rFeedbackOhm / rInOhm
    val offsetContribMv = if (topology == OpAmpTopology.FOLLOWER) inputOffsetMv else inputOffsetMv * vOsGain

    return CircuitResult.Ok(
      OpAmpResult(
        topology = topology,
        idealVoutV = idealVout,
        mnaVoutV = mnaVout,
        saturatedVoutV = clamped,
        idealGain = idealGain,
        actualGain = actualGain,
        isSaturated = abs(mnaVout) > supplyRailV,
        offsetContribMv = offsetContribMv,
        vinSweepV = xs,
        voutSweepV = ys,
      ),
    )
  }

  // C92 — Comparator & Schmitt trigger hysteresis
  fun evaluateComparator(
    isInverting: Boolean,
    useHysteresis: Boolean,
    vRefV: Double,
    hysteresisHalfV: Double,
    noiseAmpV: Double,
    vRailV: Double = 5.0,
  ): CircuitResult<ComparatorResult> {
    if (!vRefV.isFinite() || !hysteresisHalfV.isFinite() || !noiseAmpV.isFinite() || !vRailV.isFinite()) {
      return invalid("Comparator inputs must be finite")
    }
    val hHalf = if (useHysteresis) hysteresisHalfV.coerceIn(0.05, 3.0) else 0.0
    val vTH = vRefV + hHalf
    val vTL = vRefV - hHalf
    val n = 201
    val times = DoubleArray(n)
    val vIn = DoubleArray(n)
    val vOut = DoubleArray(n)
    var highState = true
    var transitions = 0
    for (i in 0 until n) {
      val t = 2.0 * i / (n - 1) // 2 cycles normalized ms
      times[i] = t * 10.0
      val base = 4.0 * sin(2.0 * PI * t)
      // Deterministic high-frequency ripple representing measurement noise
      val noise = noiseAmpV * (0.65 * sin(2.0 * PI * 19.0 * t) + 0.35 * cos(2.0 * PI * 31.0 * t))
      val vin = base + noise
      vIn[i] = vin

      val prev = highState
      if (isInverting) {
        if (vin >= vTH) highState = false
        else if (vin <= vTL) highState = true
      } else {
        if (vin >= vTH) highState = true
        else if (vin <= vTL) highState = false
      }
      if (i > 0 && prev != highState) transitions++
      vOut[i] = if (highState) vRailV else -vRailV
    }

    return CircuitResult.Ok(
      ComparatorResult(
        isInverting = isInverting,
        useHysteresis = useHysteresis,
        vHighThreshV = vTH,
        vLowThreshV = vTL,
        hysteresisWidthV = 2.0 * hHalf,
        chatterTransitions = transitions,
        timesMs = times,
        vInNoisyV = vIn,
        vOutV = vOut,
      ),
    )
  }

  // C93 — Electronic oscillators (Barkhausen check + soft-limited startup simulation)
  fun evaluateOscillator(
    type: OscillatorType,
    rKOhm: Double,
    cNf: Double,
    lMh: Double,
    amplifierGain: Double,
  ): CircuitResult<OscillatorResult> {
    if (!rKOhm.isFinite() || !cNf.isFinite() || !lMh.isFinite() || !amplifierGain.isFinite()) {
      return invalid("Oscillator inputs must be finite")
    }
    if (rKOhm <= 0.0 || cNf <= 0.0 || lMh <= 0.0 || amplifierGain <= 0.0) {
      return invalid("Require R, C, L, and |A| > 0")
    }
    val r = rKOhm * 1e3
    val c = cNf * 1e-9
    val l = lMh * 1e-3
    val f0 = when (type) {
      OscillatorType.RC_PHASE_SHIFT -> 1.0 / (2.0 * PI * sqrt(6.0) * r * c)
      OscillatorType.WIEN_BRIDGE -> 1.0 / (2.0 * PI * r * c)
      OscillatorType.LC_COLPITTS -> 1.0 / (2.0 * PI * sqrt(l * (c * 0.5))) // C_eq = C/2
    }
    val betaFb = 1.0 / type.requiredGain
    val loopGain = amplifierGain * betaFb
    val met = loopGain >= 0.999

    val cycles = 12
    val n = 241
    val tEnd = cycles / f0
    val timesMs = DoubleArray(n)
    val vOut = DoubleArray(n)
    val env = DoubleArray(n)
    val mu = (loopGain - 1.0).coerceIn(-0.6, 1.5)
    var amp = 0.25
    val dt = tEnd / (n - 1)
    for (i in 0 until n) {
      val t = i * dt
      timesMs[i] = t * 1e3
      // Bounded amplitude growth / decay (Stuart-Landau envelope approximation)
      val dAmp = 0.5 * f0 * (mu * amp - 0.12 * amp * amp * amp)
      if (i > 0) amp = (amp + dAmp * dt).coerceIn(0.01, 5.0)
      env[i] = amp
      vOut[i] = amp * sin(2.0 * PI * f0 * t)
    }

    val note = when {
      loopGain < 0.98 -> "Decays: |Aβ| < 1 fails Barkhausen startup threshold."
      loopGain <= 1.05 -> "Marginal: |Aβ| ≈ 1; slow or fragile startup in real circuits."
      else -> "Starts & stabilizes: |Aβ| > 1 grows until nonlinear limiting clamps amplitude."
    }

    return CircuitResult.Ok(
      OscillatorResult(
        type = type,
        freqHz = f0,
        loopGainAbs = loopGain,
        barkhausenMet = met,
        statusNote = note,
        timesMs = timesMs,
        vOutV = vOut,
        envelopeV = env,
      ),
    )
  }
}
