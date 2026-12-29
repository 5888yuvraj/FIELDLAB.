package com.example.physics.circuits

import com.example.physics.foundations.ComplexMatrix
import com.example.physics.math.Complex
import com.example.physics.math.HarmonicConvention
import com.example.physics.math.Phasor

/**
 * Explicit electrical sign and phasor conventions enforced across `com.example.physics.circuits`:
 *
 * - **Passive Sign Convention (PSC):** Current `I > 0` enters the positive voltage terminal of
 *   every passive element (`P = V * I > 0` means power **absorbed**; `P < 0` means power **delivered**).
 * - **Phasor Convention:** [HarmonicConvention.ENGINEERING_E_PLUS_J_OMEGA_T] (`x(t) = Re{ X e^{+jωt} }`).
 *   - Inductive reactance/impedance: `Z_L = +j ω L`.
 *   - Capacitive reactance/impedance: `Z_C = 1 / (j ω C) = -j / (ω C)`.
 * - **Peak vs RMS:** Explicitly typed fields (`*Peak`, `*Rms`). Complex power uses RMS phasors:
 *   `S = V_rms * conj(I_rms) = P + j Q` (`Q > 0` inductive/lagging, `Q < 0` capacitive/leading).
 * - **Units:** Coherent SI (`V`, `A`, `Ω`, `S`, `F`, `H`, `C`, `W`, `VA`, `var`, `J`, `s`, `Hz`, `rad/s`, `K`).
 */
object CircuitConventions {
  val PHASOR_CONVENTION: HarmonicConvention = HarmonicConvention.ENGINEERING_E_PLUS_J_OMEGA_T
  const val SIGN_CONVENTION: String = "Passive sign convention (P = V*I > 0 absorbed)"
  const val COMPLEX_POWER_FORMULA: String = "S = V_rms * conj(I_rms) = P + j*Q (Q > 0 inductive)"
}

/** Explicit failure taxonomy for [CircuitAnalysisEngine] and [MnaCircuitSolver]. */
sealed interface CircuitFailure {
  data class InvalidInput(val detail: String) : CircuitFailure
  data class NonFiniteInput(val detail: String) : CircuitFailure
  data class NonFiniteOutput(val detail: String) : CircuitFailure
  data class SingularNetwork(val detail: String) : CircuitFailure
  data class InvalidTopology(val detail: String) : CircuitFailure
  data class ConvergenceFailure(val detail: String) : CircuitFailure
}

/** Checked result wrapper returned by all circuit engine entry points. */
sealed interface CircuitResult<out T> {
  data class Ok<T>(val value: T) : CircuitResult<T>
  data class Err(val failure: CircuitFailure) : CircuitResult<Nothing>
}

/** Current density, drift velocity, and carrier-mobility summary (C3–C5). */
data class DriftSummary(
  val currentA: Double,
  val currentDensityAPerM2: Double,
  val driftVelocityMPerS: Double,
  val mobilityM2PerVS: Double?,
  val electricFieldVPerM: Double?,
)

/** Real battery/cell model with EMF and internal resistance (C16–C18). */
data class BatteryCell(
  val emfV: Double,
  val internalResistanceOhm: Double,
) {
  init {
    require(emfV.isFinite()) { "emfV must be finite" }
    require(internalResistanceOhm.isFinite() && internalResistanceOhm >= 0.0) {
      "internalResistanceOhm must be finite and >= 0"
    }
  }
}

/** Three-terminal star (Y) or delta (Δ) resistance triplet (`R_1, R_2, R_3` or `R_ab, R_bc, R_ca`). */
data class ThreeTerminalImpedances(
  val r1: Double,
  val r2: Double,
  val r3: Double,
)

/** Thévenin equivalent circuit (`V_th`, `R_th`, or complex `Z_th`). */
data class TheveninEquivalent(
  val voltageV: Double,
  val resistanceOhm: Double,
  val maxPowerLoadW: Double,
)

/** Norton equivalent circuit (`I_n`, `R_n`). */
data class NortonEquivalent(
  val currentA: Double,
  val resistanceOhm: Double,
)

/** Wheatstone bridge balance and detector/bridge current summary (C29). */
data class WheatstoneBridgeResult(
  val isBalanced: Boolean,
  val bridgeVoltageV: Double,
  val detectorCurrentA: Double,
  val equivalentSourceResistanceOhm: Double,
)

/** Ammeter shunt / voltmeter multiplier sizing (C33). */
data class MeterExtensionResult(
  val resistorOhm: Double,
  val meterFullScaleCurrentA: Double,
  val fullScaleRange: Double,
)

/** Electrical power and energy consumption summary (C34–C36). */
data class PowerEnergyResult(
  val powerW: Double,
  val energyJ: Double,
  val energyKwh: Double,
)

/** Damping regime of a second-order RLC circuit (C48–C52). */
enum class RlcDampingRegime {
  UNDAMPED,
  UNDERDAMPED,
  CRITICALLY_DAMPED,
  OVERDAMPED,
}

/** Exact closed-form first-order RC/RL transient state at time `t`. */
data class FirstOrderTransientPoint(
  val timeS: Double,
  val capacitorVoltageOrInductorCurrent: Double,
  val complementaryBranchQuantity: Double,
  val timeConstantS: Double,
  val energyStoredJ: Double,
)

/** Exact closed-form second-order series RLC transient response parameters & state at time `t`. */
data class RlcTransientSummary(
  val regime: RlcDampingRegime,
  val alphaNeperPerS: Double,
  val omega0RadPerS: Double,
  val dampingRatioZeta: Double,
  val qualityFactorQ: Double?,
  val dampedFreqRadPerS: Double?,
  val bandwidthRadPerS: Double,
  val currentAtTA: Double,
  val capacitorVoltageAtTV: Double,
  val resistorVoltageAtTV: Double,
  val inductorVoltageAtTV: Double,
)

/** AC complex power decomposition using RMS phasors (`S = V_rms * conj(I_rms)`). */
data class AcPowerSummary(
  val voltageRmsV: Double,
  val currentRmsA: Double,
  val voltagePeakV: Double,
  val currentPeakA: Double,
  val complexPowerVA: Complex,
  val realPowerW: Double,
  val reactivePowerVar: Double,
  val apparentPowerVA: Double,
  val powerFactor: Double,
  val phaseAngleRad: Double,
  val isLaggingInductive: Boolean,
)

/** Power factor correction capacitor sizing result (C70). */
data class PowerFactorCorrectionResult(
  val originalPowerFactor: Double,
  val targetPowerFactor: Double,
  val requiredReactivePowerVar: Double,
  val capacitanceF: Double,
  val originalCurrentRmsA: Double,
  val correctedCurrentRmsA: Double,
)

/** Series or parallel RLC AC resonance summary (C64–C66). */
data class RlcResonanceSummary(
  val resonantFreqRadPerS: Double,
  val resonantFreqHz: Double,
  val qualityFactorQ: Double,
  val bandwidthRadPerS: Double,
  val bandwidthHz: Double,
  val lowerCutoffHz: Double,
  val upperCutoffHz: Double,
  val impedanceAtResonanceOhm: Double,
)

/** Ideal transformer voltage, current, and reflected impedance summary (C71). */
data class TransformerResult(
  val turnsRatioN2OverN1: Double,
  val secondaryVoltageV: Complex,
  val primaryCurrentA: Complex,
  val secondaryCurrentA: Complex,
  val reflectedPrimaryImpedanceOhm: Complex,
)

/** Coupled inductor pair parameters (`M = k √(L₁ L₂)`, C72). */
data class CoupledInductorsResult(
  val l1H: Double,
  val l2H: Double,
  val couplingK: Double,
  val mutualInductanceH: Double,
  val seriesAidingH: Double,
  val seriesOpposingH: Double,
  val impedanceMatrix: ComplexMatrix,
)

/** Two-port network parameter representation (C102). */
enum class TwoPortType {
  Z,
  Y,
  ABCD,
}

/** Immutable 2×2 complex two-port matrix reusing EF-4 [ComplexMatrix]. */
data class TwoPortNetwork(
  val type: TwoPortType,
  val matrix: ComplexMatrix,
  val frequencyHz: Double,
) {
  init {
    require(matrix.rows == 2 && matrix.cols == 2) { "TwoPortNetwork requires a 2x2 matrix" }
    require(frequencyHz.isFinite() && frequencyHz >= 0.0) { "frequencyHz must be finite and >= 0" }
  }
}

/** Balanced three-phase connection configuration (C114). */
enum class ThreePhaseConnection {
  WYE,
  DELTA,
}

/** Balanced three-phase AC system steady-state summary (C114). */
data class ThreePhaseSummary(
  val connection: ThreePhaseConnection,
  val lineVoltageRmsV: Double,
  val phaseVoltageRmsV: Double,
  val lineCurrentRmsA: Double,
  val phaseCurrentRmsA: Double,
  val totalRealPowerW: Double,
  val totalReactivePowerVar: Double,
  val totalApparentPowerVA: Double,
  val powerFactor: Double,
  val phaseVoltageA: Phasor,
  val phaseVoltageB: Phasor,
  val phaseVoltageC: Phasor,
)

/** Single frequency-response point for passive filters and AC analysis (C105–C107). */
data class FrequencyResponsePoint(
  val frequencyHz: Double,
  val omegaRadPerS: Double,
  val transferFunction: Complex,
  val magnitude: Double,
  val magnitudeDb: Double,
  val phaseRad: Double,
)

/** Ideal rectifier + optional RC smoothing summary (C74–C75). */
data class RectifierSummary(
  val isFullWave: Boolean,
  val peakVoltageV: Double,
  val dcAverageVoltageV: Double,
  val rmsVoltageV: Double,
  val formFactor: Double,
  val rippleFactor: Double,
  val peakToPeakRippleWithCapV: Double?,
)
