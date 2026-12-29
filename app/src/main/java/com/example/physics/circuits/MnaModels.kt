package com.example.physics.circuits

import com.example.physics.foundations.PhysicalConstants
import com.example.physics.math.Complex
import kotlin.math.exp
import kotlin.math.ln

/** Return status for [MnaCircuitSolver] analyses. */
enum class MnaStatus {
  CONVERGED,
  MAX_ITERATIONS_REACHED,
  SINGULAR_MATRIX,
  INVALID_TOPOLOGY,
  NON_FINITE_RESIDUAL,
}

/** Transient numerical integration method. */
enum class TransientMethod {
  /** First-order, L-stable; eliminates step-discontinuity ringing. */
  BACKWARD_EULER,

  /** Second-order, A-stable; may ring slightly on ideal discontinuous steps. */
  TRAPEZOIDAL,

  /** Takes the first step with Backward Euler to damp discontinuities, then switches to Trapezoidal. */
  TRAPEZOIDAL_BE_STARTUP,
}

/** Evaluation of a two-terminal nonlinear branch device at terminal voltage `V = V+ - V-`. */
data class DeviceEvaluation(
  val currentA: Double,
  val conductanceS: Double,
)

/** Modular interface for two-terminal nonlinear branch devices (`I(V)` and `dI/dV`). */
interface NonlinearBranchDevice {
  /** Evaluates current `I(V)` (flowing `nPlus -> nMinus`) and differential conductance `dI/dV`. */
  fun evaluate(voltageV: Double): DeviceEvaluation

  /** Optional Newton step limiter (e.g. SPICE `pnjlim`) returning the clamped trial voltage. */
  fun limitVoltageStep(oldVoltageV: Double, newVoltageV: Double): Double = newVoltageV
}

/**
 * Numerically stabilized Shockley diode model (`I = I_s (exp(V / (n V_T)) - 1) + G_min V`, C81).
 *
 * Uses SPICE-style logarithmic voltage clamping (`pnjlim`) and a small parallel leakage conductance
 * [gMinS] so reverse-biased and steep forward-biased Newton–Raphson solves converge reliably.
 */
class ShockleyDiodeDevice(
  val saturationCurrentA: Double = 1e-12,
  val idealityFactorN: Double = 1.0,
  val temperatureK: Double = 300.0,
  val gMinS: Double = 1e-12,
) : NonlinearBranchDevice {
  init {
    require(saturationCurrentA.isFinite() && saturationCurrentA > 0.0) { "saturationCurrentA must be > 0" }
    require(idealityFactorN.isFinite() && idealityFactorN > 0.0) { "idealityFactorN must be > 0" }
    require(temperatureK.isFinite() && temperatureK > 0.0) { "temperatureK must be > 0" }
    require(gMinS.isFinite() && gMinS >= 0.0) { "gMinS must be >= 0" }
  }

  /** Thermal voltage `V_T = k_B T / q` in volts (≈ 25.85 mV at 300 K). */
  val thermalVoltageV: Double =
    (PhysicalConstants.BOLTZMANN_CONSTANT_KB * temperatureK) / PhysicalConstants.ELEMENTARY_CHARGE_E

  private val nVt: Double = idealityFactorN * thermalVoltageV
  private val vCrit: Double = nVt * ln(nVt / (kotlin.math.sqrt(2.0) * saturationCurrentA))
  private val vMaxExp: Double = 80.0 * nVt

  override fun evaluate(voltageV: Double): DeviceEvaluation {
    if (voltageV <= vMaxExp) {
      val e = exp(voltageV / nVt)
      val i = saturationCurrentA * (e - 1.0) + gMinS * voltageV
      val g = (saturationCurrentA / nVt) * e + gMinS
      return DeviceEvaluation(i, g)
    }
    // Linearized continuation above 80 * n * V_T to prevent IEEE-754 overflow
    val eMax = exp(vMaxExp / nVt)
    val iMax = saturationCurrentA * (eMax - 1.0) + gMinS * vMaxExp
    val gMax = (saturationCurrentA / nVt) * eMax + gMinS
    return DeviceEvaluation(iMax + gMax * (voltageV - vMaxExp), gMax)
  }

  /** SPICE3 `pnjlim` exponential voltage limiter preventing overshoot during Newton updates. */
  override fun limitVoltageStep(oldVoltageV: Double, newVoltageV: Double): Double {
    if (newVoltageV > vCrit && kotlin.math.abs(newVoltageV - oldVoltageV) > 2.0 * nVt) {
      return if (oldVoltageV > 0.0) {
        val arg = 1.0 + (newVoltageV - oldVoltageV) / nVt
        if (arg > 0.0) oldVoltageV + nVt * ln(arg) else vCrit
      } else {
        nVt * ln(newVoltageV / nVt)
      }
    }
    return newVoltageV
  }
}

/** Sealed hierarchy of supported MNA circuit elements. Node `0` is always ground/reference. */
sealed interface MnaElement {
  val id: String

  data class Resistor(
    override val id: String,
    val nPlus: Int,
    val nMinus: Int,
    val resistanceOhm: Double,
  ) : MnaElement {
    init {
      require(nPlus >= 0 && nMinus >= 0) { "Node indices must be >= 0" }
      require(resistanceOhm.isFinite() && resistanceOhm > 0.0) { "Resistance must be finite and > 0" }
    }
  }

  data class Capacitor(
    override val id: String,
    val nPlus: Int,
    val nMinus: Int,
    val capacitanceF: Double,
    val initialVoltageV: Double = 0.0,
  ) : MnaElement {
    init {
      require(nPlus >= 0 && nMinus >= 0) { "Node indices must be >= 0" }
      require(capacitanceF.isFinite() && capacitanceF > 0.0) { "Capacitance must be finite and > 0" }
      require(initialVoltageV.isFinite()) { "initialVoltageV must be finite" }
    }
  }

  data class Inductor(
    override val id: String,
    val nPlus: Int,
    val nMinus: Int,
    val inductanceH: Double,
    val initialCurrentA: Double = 0.0,
  ) : MnaElement {
    init {
      require(nPlus >= 0 && nMinus >= 0) { "Node indices must be >= 0" }
      require(inductanceH.isFinite() && inductanceH > 0.0) { "Inductance must be finite and > 0" }
      require(initialCurrentA.isFinite()) { "initialCurrentA must be finite" }
    }
  }

  /** Independent voltage source enforcing `V(nPlus) - V(nMinus) = V_s`. */
  data class VoltageSource(
    override val id: String,
    val nPlus: Int,
    val nMinus: Int,
    val dcVoltageV: Double,
    val acPhasorV: Complex = Complex.ZERO,
    val waveform: (Double) -> Double = { dcVoltageV },
  ) : MnaElement {
    init {
      require(nPlus >= 0 && nMinus >= 0) { "Node indices must be >= 0" }
      require(dcVoltageV.isFinite() && acPhasorV.isFinite) { "Source voltages must be finite" }
    }
  }

  /** Independent current source injecting `I_s` from [nFrom] to [nTo]. */
  data class CurrentSource(
    override val id: String,
    val nFrom: Int,
    val nTo: Int,
    val dcCurrentA: Double,
    val acPhasorA: Complex = Complex.ZERO,
    val waveform: (Double) -> Double = { dcCurrentA },
  ) : MnaElement {
    init {
      require(nFrom >= 0 && nTo >= 0) { "Node indices must be >= 0" }
      require(dcCurrentA.isFinite() && acPhasorA.isFinite) { "Source currents must be finite" }
    }
  }

  /** Voltage-controlled current source: `I_out = g_m (V_{ctrl+} - V_{ctrl-})` from `nOutPlus -> nOutMinus`. */
  data class Vccs(
    override val id: String,
    val nOutPlus: Int,
    val nOutMinus: Int,
    val nCtrlPlus: Int,
    val nCtrlMinus: Int,
    val transconductanceS: Double,
  ) : MnaElement {
    init {
      require(nOutPlus >= 0 && nOutMinus >= 0 && nCtrlPlus >= 0 && nCtrlMinus >= 0)
      require(transconductanceS.isFinite()) { "transconductanceS must be finite" }
    }
  }

  /** Voltage-controlled voltage source: `V(nOutPlus) - V(nOutMinus) = gain * (V(nCtrlPlus) - V(nCtrlMinus))`. */
  data class Vcvs(
    override val id: String,
    val nOutPlus: Int,
    val nOutMinus: Int,
    val nCtrlPlus: Int,
    val nCtrlMinus: Int,
    val gain: Double,
  ) : MnaElement {
    init {
      require(nOutPlus >= 0 && nOutMinus >= 0 && nCtrlPlus >= 0 && nCtrlMinus >= 0)
      require(gain.isFinite()) { "gain must be finite" }
    }
  }

  /** Two-terminal nonlinear device stamping current `I(V)` from `nPlus -> nMinus`. */
  data class NonlinearBranch(
    override val id: String,
    val nPlus: Int,
    val nMinus: Int,
    val device: NonlinearBranchDevice,
  ) : MnaElement {
    init {
      require(nPlus >= 0 && nMinus >= 0) { "Node indices must be >= 0" }
    }
  }
}

/** Immutable circuit description (node `0` is ground/reference). */
class MnaCircuit(elements: List<MnaElement>) {
  val elements: List<MnaElement> = elements.toList()
  val nonGroundNodes: List<Int>

  init {
    val nodeSet = sortedSetOf<Int>()
    for (el in this.elements) {
      when (el) {
        is MnaElement.Resistor -> { nodeSet.add(el.nPlus); nodeSet.add(el.nMinus) }
        is MnaElement.Capacitor -> { nodeSet.add(el.nPlus); nodeSet.add(el.nMinus) }
        is MnaElement.Inductor -> { nodeSet.add(el.nPlus); nodeSet.add(el.nMinus) }
        is MnaElement.VoltageSource -> { nodeSet.add(el.nPlus); nodeSet.add(el.nMinus) }
        is MnaElement.CurrentSource -> { nodeSet.add(el.nFrom); nodeSet.add(el.nTo) }
        is MnaElement.Vccs -> {
          nodeSet.add(el.nOutPlus); nodeSet.add(el.nOutMinus)
          nodeSet.add(el.nCtrlPlus); nodeSet.add(el.nCtrlMinus)
        }
        is MnaElement.Vcvs -> {
          nodeSet.add(el.nOutPlus); nodeSet.add(el.nOutMinus)
          nodeSet.add(el.nCtrlPlus); nodeSet.add(el.nCtrlMinus)
        }
        is MnaElement.NonlinearBranch -> { nodeSet.add(el.nPlus); nodeSet.add(el.nMinus) }
      }
    }
    nonGroundNodes = nodeSet.filter { it != 0 }
  }

  val hasGroundReference: Boolean
    get() = elements.any { el ->
      when (el) {
        is MnaElement.Resistor -> el.nPlus == 0 || el.nMinus == 0
        is MnaElement.Capacitor -> el.nPlus == 0 || el.nMinus == 0
        is MnaElement.Inductor -> el.nPlus == 0 || el.nMinus == 0
        is MnaElement.VoltageSource -> el.nPlus == 0 || el.nMinus == 0
        is MnaElement.CurrentSource -> el.nFrom == 0 || el.nTo == 0
        is MnaElement.Vccs -> el.nOutPlus == 0 || el.nOutMinus == 0 || el.nCtrlPlus == 0 || el.nCtrlMinus == 0
        is MnaElement.Vcvs -> el.nOutPlus == 0 || el.nOutMinus == 0 || el.nCtrlPlus == 0 || el.nCtrlMinus == 0
        is MnaElement.NonlinearBranch -> el.nPlus == 0 || el.nMinus == 0
      }
    }

  val hasNonlinearElements: Boolean
    get() = elements.any { it is MnaElement.NonlinearBranch }
}

/** Solver tolerances and iteration limits. */
data class MnaOptions(
  val absTol: Double = 1e-10,
  val relTol: Double = 1e-8,
  val maxNewtonIterations: Int = 80,
  val gMinShuntS: Double = 0.0,
)

/** Result of a DC operating-point (linear or nonlinear Newton–Raphson) solve. */
class DcOperatingPointResult(
  val status: MnaStatus,
  private val nodeVoltagesMap: Map<Int, Double>,
  private val branchCurrentsMap: Map<String, Double>,
  val iterations: Int,
  val residualInfNorm: Double,
) {
  fun nodeVoltage(node: Int): Double = if (node == 0) 0.0 else nodeVoltagesMap.getValue(node)
  fun branchCurrent(elementId: String): Double = branchCurrentsMap.getValue(elementId)
  fun copyNodeVoltages(): Map<Int, Double> = nodeVoltagesMap.toMap()
  fun copyBranchCurrents(): Map<String, Double> = branchCurrentsMap.toMap()
}

/** Result of a single-frequency AC small-signal phasor solve (`e^{+jωt}` convention). */
class AcAnalysisResult(
  val status: MnaStatus,
  val frequencyHz: Double,
  private val nodeVoltagesMap: Map<Int, Complex>,
  private val branchCurrentsMap: Map<String, Complex>,
  val residualInfNorm: Double,
) {
  fun nodeVoltage(node: Int): Complex = if (node == 0) Complex.ZERO else nodeVoltagesMap.getValue(node)
  fun branchCurrent(elementId: String): Complex = branchCurrentsMap.getValue(elementId)
  fun copyNodeVoltages(): Map<Int, Complex> = nodeVoltagesMap.toMap()
  fun copyBranchCurrents(): Map<String, Complex> = branchCurrentsMap.toMap()
}

/** Result of a time-domain transient simulation. */
class TransientResult(
  val status: MnaStatus,
  val method: TransientMethod,
  private val timesData: DoubleArray,
  private val nodeTraces: Map<Int, DoubleArray>,
  private val branchTraces: Map<String, DoubleArray>,
  val maxNewtonIterationsPerStep: Int,
  val maxResidualInfNorm: Double,
) {
  val stepCount: Int get() = timesData.size
  fun copyTimes(): DoubleArray = timesData.copyOf()
  fun copyNodeTrace(node: Int): DoubleArray =
    if (node == 0) DoubleArray(timesData.size) else nodeTraces.getValue(node).copyOf()
  fun copyBranchTrace(elementId: String): DoubleArray = branchTraces.getValue(elementId).copyOf()
}
