package com.example.ui.circuits

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import com.example.physics.circuits.CurrentFundamentalsFacade
import com.example.physics.circuits.CurrentFundamentalsFacade.CurrentProfile
import com.example.physics.circuits.CurrentFundamentalsFacade.MaterialPreset
import com.example.physics.circuits.CurrentFundamentalsFacade.ViDevice
import com.example.physics.circuits.DcCircuitsAndRcFacade.SuperconductorMaterial
import com.example.physics.circuits.DcCircuitsAndRcFacade.TempMaterial
import com.example.physics.circuits.GeneratorsAndRectifiersFacade.FilterTopology
import com.example.physics.circuits.GeneratorsAndRectifiersFacade.RectifierTopology
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

@Immutable
data class CurrentUiState(
  val chargeC: Double = 12.0,
  val timeS: Double = 4.0,
  val currentA: Double = 3.0,
  val areaMm2: Double = 2.0,
  val material: MaterialPreset = MaterialPreset.COPPER,
  val profile: CurrentProfile = CurrentProfile.SINUSOIDAL,
  val peakCurrentA: Double = 4.0,
  val durationS: Double = 6.0,
  val lengthM: Double = 10.0,
  val voltageV: Double = 12.0,
  val resistanceOhm: Double = 20.0,
  val viDevice: ViDevice = ViDevice.OHMIC,
  val viVoltageV: Double = 0.65,
  // CI-20 state (C13–C42)
  val tempMaterial: TempMaterial = TempMaterial.COPPER,
  val r0Ohm: Double = 100.0,
  val tempC: Double = 65.0,
  val scMaterial: SuperconductorMaterial = SuperconductorMaterial.LEAD,
  val scTempK: Double = 4.2,
  val scFieldT: Double = 0.02,
  val scCurrentRatio: Double = 0.4,
  val emfV: Double = 12.0,
  val emf2V: Double = 6.0,
  val rIntOhm: Double = 1.5,
  val rInt2Ohm: Double = 1.2,
  val rLoadOhm: Double = 12.0,
  val opposeSecondCell: Boolean = false,
  val r1Ohm: Double = 10.0,
  val r2Ohm: Double = 20.0,
  val r3Ohm: Double = 30.0,
  val r4Ohm: Double = 40.0,
  val rBridgeOhm: Double = 15.0,
  val useBridgeTopology: Boolean = true,
  val rKnownOhm: Double = 10.0,
  val nullLengthCm: Double = 42.0,
  val endCorrLeftCm: Double = 0.5,
  val endCorrRightCm: Double = 0.5,
  val potTest2V: Double = 1.5,
  val rCoilOhm: Double = 100.0,
  val galvFsMa: Double = 1.0,
  val galvCurrentMa: Double = 0.65,
  val rAmmeterOhm: Double = 2.0,
  val rVoltmeterOhm: Double = 1000.0,
  val durationHours: Double = 2.5,
  val useAcRms: Boolean = false,
  val vccsGmS: Double = 0.02,
  val rcROhm: Double = 1000.0,
  val rcCUf: Double = 100.0,
  val rcProbeTau: Double = 1.0,
  val useTrapBe: Boolean = true,
  // CI-21 state (C43–C72)
  val rcParallel: Boolean = false,
  val rcParallelCurrentMa: Double = 10.0,
  val rcInitialV: Double = 0.0,
  val rlROhm: Double = 10.0,
  val rlLMh: Double = 200.0,
  val rlL2Mh: Double = 120.0,
  val rlInitialA: Double = 0.0,
  val lcProbeFraction: Double = 0.25,
  val rlcParallel: Boolean = false,
  val rlcROhm: Double = 20.0,
  val rlcStepMode: Boolean = true,
  val pulseIsRl: Boolean = false,
  val pulseWidthTau: Double = 1.5,
  val acVPeakV: Double = 170.0,
  val acIPeakA: Double = 5.0,
  val acVRmsV: Double = 120.0,
  val acIRmsA: Double = 10.0,
  val acFreqHz: Double = 60.0,
  val acPhaseDeg: Double = 30.0,
  val acDcOffsetV: Double = 0.0,
  val rlcSweepSpanMax: Double = 4.0,
  val targetPf: Double = 0.95,
  val xfmrPractical: Boolean = false,
  val xfmrN1: Double = 100.0,
  val xfmrN2: Double = 200.0,
  val xfmrRWindingOhm: Double = 2.0,
  val xfmrXLeakOhm: Double = 3.0,
  val xfmrRCoreOhm: Double = 1500.0,
  val xfmrXMagOhm: Double = 800.0,
  val couplingK: Double = 0.75,
  val coilsAiding: Boolean = true,
  // CI-22 state (C73–C75)
  val genTurns: Int = 100,
  val genBFieldT: Double = 0.4,
  val genAreaCm2: Double = 120.0,
  val genRpm: Double = 1800.0,
  val genPolePairs: Int = 2,
  val genPhaseDeg: Double = 0.0,
  val rectTopology: RectifierTopology = RectifierTopology.BRIDGE,
  val rectVPeakV: Double = 16.0,
  val rectFreqHz: Double = 60.0,
  val rectLoadOhm: Double = 250.0,
  val rectDiodeDropV: Double = 0.7,
  val rectIdealMode: Boolean = false,
  val filterTopology: FilterTopology = FilterTopology.CAPACITOR,
  val filterCapUf: Double = 470.0,
  val filterIndMh: Double = 200.0,
)

@Immutable
data class CurrentMetric(
  val label: String,
  val value: String,
  val unit: String = "",
)

class CurrentViewModel : ViewModel() {
  private val _uiState = MutableStateFlow(CurrentUiState())
  val uiState: StateFlow<CurrentUiState> = _uiState.asStateFlow()

  fun update(transform: (CurrentUiState) -> CurrentUiState) {
    _uiState.update(transform)
  }

  fun resetMode(mode: CurrentMode) {
    val d = CurrentUiState()
    _uiState.update { s ->
      when (mode) {
        CurrentMode.ELECTRIC_CURRENT -> s.copy(chargeC = d.chargeC, timeS = d.timeS)
        CurrentMode.CONVENTIONAL_VS_ELECTRON -> s.copy(currentA = d.currentA, areaMm2 = d.areaMm2)
        CurrentMode.CURRENT_DENSITY,
        CurrentMode.DRIFT_VELOCITY,
        CurrentMode.CARRIER_MOBILITY -> s.copy(currentA = d.currentA, areaMm2 = d.areaMm2, material = d.material)
        CurrentMode.CURRENT_CHARGE_RELATION -> s.copy(profile = d.profile, peakCurrentA = d.peakCurrentA, durationS = d.durationS)
        CurrentMode.CONDUCTORS_SEMICONDUCTORS_INSULATORS,
        CurrentMode.ELECTRICAL_CONDUCTIVITY,
        CurrentMode.ELECTRICAL_RESISTIVITY -> s.copy(material = d.material)
        CurrentMode.RESISTANCE -> s.copy(material = d.material, lengthM = d.lengthM, areaMm2 = d.areaMm2)
        CurrentMode.OHMS_LAW -> s.copy(voltageV = d.voltageV, resistanceOhm = d.resistanceOhm)
        CurrentMode.VI_CHARACTERISTICS -> s.copy(
          viDevice = d.viDevice,
          resistanceOhm = d.resistanceOhm,
          viVoltageV = if (d.viDevice == ViDevice.DIODE) 0.65 else 5.0,
        )
        else -> resetCi22State(mode, s, d)
      }
    }
  }

  fun metricsFor(mode: CurrentMode, s: CurrentUiState): Pair<List<CurrentMetric>, String> {
    val f: (Double) -> String = { CurrentFundamentalsFacade.formatSci(it) }
    return when (mode) {
      CurrentMode.ELECTRIC_CURRENT -> {
        val r = CurrentFundamentalsFacade.evaluateCurrent(s.chargeC, s.timeS)
        listOf(
          CurrentMetric("Current I", f(r.currentA), "A"),
          CurrentMetric("Charge ΔQ", f(r.chargeC), "C"),
          CurrentMetric("Time Δt", "%.1f".format(r.timeS), "s"),
          CurrentMetric("Electrons/s", f(r.electronsPerSecond), "e⁻/s"),
        ) to "One ampere equals one coulomb passing per second"
      }
      CurrentMode.CONVENTIONAL_VS_ELECTRON -> {
        val r = CurrentFundamentalsFacade.evaluateConventionalVsElectron(s.currentA, s.areaMm2)
        listOf(
          CurrentMetric("Conventional", r.conventionalDirection, ""),
          CurrentMetric("Electron flow", r.electronFlowDirection, ""),
          CurrentMetric("Rate |I|/e", f(r.electronRatePerS), "e⁻/s"),
          CurrentMetric("Drift speed", f(r.driftSpeedMmPerS), "mm/s"),
        ) to "Conventional current points opposite electron drift in metals"
      }
      CurrentMode.CURRENT_DENSITY -> {
        val r = CurrentFundamentalsFacade.evaluateDrift(s.currentA, s.areaMm2, s.material)
        listOf(
          CurrentMetric("J = I / A", f(r.summary.currentDensityAPerM2 * 1e-6), "MA/m²"),
          CurrentMetric("Current I", f(r.summary.currentA), "A"),
          CurrentMetric("Area A", "%.2f".format(s.areaMm2), "mm²"),
          CurrentMetric("Field E = J/σ", f(r.summary.electricFieldVPerM ?: 0.0), "V/m"),
        ) to "Halving wire cross-section doubles current density J"
      }
      CurrentMode.DRIFT_VELOCITY -> {
        val r = CurrentFundamentalsFacade.evaluateDrift(s.currentA, s.areaMm2, s.material)
        listOf(
          CurrentMetric("Drift v_d", f(r.summary.driftVelocityMPerS), "m/s"),
          CurrentMetric("Carrier n", f(r.material.carrierDensityM3), "m⁻³"),
          CurrentMetric("J = I / A", f(r.summary.currentDensityAPerM2), "A/m²"),
          CurrentMetric("Material", r.material.label, ""),
        ) to "High free-electron density keeps v_d very small in copper"
      }
      CurrentMode.CARRIER_MOBILITY -> {
        val r = CurrentFundamentalsFacade.evaluateDrift(s.currentA, s.areaMm2, s.material)
        listOf(
          CurrentMetric("Mobility μ", f(r.summary.mobilityM2PerVS ?: 0.0), "m²/V·s"),
          CurrentMetric("Drift v_d", f(r.summary.driftVelocityMPerS), "m/s"),
          CurrentMetric("Field E", f(r.summary.electricFieldVPerM ?: 0.0), "V/m"),
          CurrentMetric("σ", f(r.conductivitySPerM), "S/m"),
        ) to "μ = v_d / E = σ / (n·q) for representative single-carrier transport"
      }
      CurrentMode.CURRENT_CHARGE_RELATION -> {
        val r = CurrentFundamentalsFacade.evaluateChargeIntegral(s.profile, s.peakCurrentA, s.durationS)
        listOf(
          CurrentMetric("Total Q", f(r.totalChargeC), "C"),
          CurrentMetric("Avg I = Q/T", f(r.averageCurrentA), "A"),
          CurrentMetric("Peak I", f(r.peakCurrentA), "A"),
          CurrentMetric("Duration", "%.1f".format(r.durationS), "s"),
        ) to "Cumulative charge equals the area under the I(t) curve"
      }
      CurrentMode.CONDUCTORS_SEMICONDUCTORS_INSULATORS -> {
        val r = CurrentFundamentalsFacade.evaluateMaterialProperty(s.material)
        listOf(
          CurrentMetric("Class", r.material.category, ""),
          CurrentMetric("Conductivity σ", f(r.conductivitySPerM), "S/m"),
          CurrentMetric("Resistivity ρ", f(r.resistivityOhmM), "Ω·m"),
          CurrentMetric("Band gap", r.material.bandGapEvLabel, ""),
        ) to "Illustrative room-temperature values spanning ~24 decades"
      }
      CurrentMode.ELECTRICAL_CONDUCTIVITY -> {
        val r = CurrentFundamentalsFacade.evaluateMaterialProperty(s.material)
        listOf(
          CurrentMetric("σ = 1 / ρ", f(r.conductivitySPerM), "S/m"),
          CurrentMetric("log₁₀(σ)", "%.2f".format(r.log10Conductivity), ""),
          CurrentMetric("ρ", f(r.resistivityOhmM), "Ω·m"),
          CurrentMetric("|ρσ − 1|", f(r.reciprocalResidual), ""),
        ) to "Higher σ means larger current density J for a given electric field E"
      }
      CurrentMode.ELECTRICAL_RESISTIVITY -> {
        val r = CurrentFundamentalsFacade.evaluateMaterialProperty(s.material)
        listOf(
          CurrentMetric("ρ = 1 / σ", f(r.resistivityOhmM), "Ω·m"),
          CurrentMetric("σ", f(r.conductivitySPerM), "S/m"),
          CurrentMetric("Category", r.material.category, ""),
          CurrentMetric("|ρσ − 1|", f(r.reciprocalResidual), ""),
        ) to "Bulk material property independent of wire dimensions"
      }
      CurrentMode.RESISTANCE -> {
        val r = CurrentFundamentalsFacade.evaluateResistance(s.material, s.lengthM, s.areaMm2)
        listOf(
          CurrentMetric("R = ρL/A", f(r.resistanceOhm), "Ω"),
          CurrentMetric("G = 1/R", f(r.conductanceS), "S"),
          CurrentMetric("At 2L", f(r.doubleLengthResistanceOhm), "Ω"),
          CurrentMetric("At 2A", f(r.doubleAreaResistanceOhm), "Ω"),
        ) to "Doubling length doubles R; doubling area halves R"
      }
      CurrentMode.OHMS_LAW -> {
        val r = CurrentFundamentalsFacade.evaluateOhmsLaw(s.voltageV, s.resistanceOhm)
        listOf(
          CurrentMetric("Current I", f(r.currentA), "A"),
          CurrentMetric("Voltage V", "%.1f".format(r.voltageV), "V"),
          CurrentMetric("Resistance R", "%.1f".format(r.resistanceOhm), "Ω"),
          CurrentMetric("Power P = VI", f(r.powerW), "W"),
        ) to "Constant R produces a straight-line V–I relation through the origin"
      }
      CurrentMode.VI_CHARACTERISTICS -> {
        val r = CurrentFundamentalsFacade.evaluateViCurve(s.viDevice, s.resistanceOhm, s.viVoltageV)
        listOf(
          CurrentMetric("I(V)", f(r.operatingCurrentA), "A"),
          CurrentMetric("Static V/I", if (r.staticResistanceOhm.isFinite()) f(r.staticResistanceOhm) else "∞", "Ω"),
          CurrentMetric("Dynamic dV/dI", if (r.dynamicResistanceOhm.isFinite()) f(r.dynamicResistanceOhm) else "∞", "Ω"),
          CurrentMetric("Behavior", if (r.isLinear) "Linear (ohmic)" else "Nonlinear", ""),
        ) to "Static and dynamic resistance match only for linear ohmic devices"
      }
      else -> metricsForCi22(mode, s)
    }
  }
}
