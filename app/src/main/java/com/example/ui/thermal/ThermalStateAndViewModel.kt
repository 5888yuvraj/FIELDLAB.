package com.example.ui.thermal

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import com.example.physics.thermal.ThermalEvalOutput
import com.example.physics.thermal.ThermalFundamentalsFacade
import com.example.physics.thermal.ThermalHeatTransferFacade
import com.example.physics.thermal.ThermalKineticGasFacade
import com.example.physics.thermal.ThermalLawsCyclesFacade
import com.example.physics.thermal.ThermalStatMechFacade
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** Inspector tab enum for the Thermal Physics Precision Bench. */
enum class ThermalInspectorTab(val label: String) {
  CONTROLS("Controls"),
  MEASUREMENTS("Data"),
  THEORY("Theory"),
}

/**
 * Isolated, typed parameter state across all 5 Branch T groups (`T-A` through `T-E`).
 * Every slider/toggle in the UI updates a real physics parameter consumed by the facades.
 */
@Immutable
data class ThermalWorkspaceState(
  val selectedMode: ThermalMode = ThermalMode.T1_TEMPERATURE,
  val activeGroup: ThermalModeGroup = ThermalModeGroup.FUNDAMENTALS,
  val searchQuery: String = "",
  val inspectorTab: ThermalInspectorTab = ThermalInspectorTab.CONTROLS,
  // Group T-A (T1–T15)
  val taTempAK: Double = 300.0,
  val taTempBK: Double = 360.0,
  val taTempCK: Double = 360.0,
  val taTolK: Double = 1.0,
  val taInitialMeasure: Double = 2.0,
  val taAlphaMicroPerK: Double = 12.0,
  val taDeltaTK: Double = 50.0,
  val taDeltaTSensibleK: Double = 25.0,
  val taWaterTempC: Double = 4.0,
  val taMassAKg: Double = 1.0,
  val taSpecificHeatA: Double = 4186.0,
  val taMassBKg: Double = 0.5,
  val taSpecificHeatB: Double = 900.0,
  val taLatentKJPerKg: Double = 2260.0,
  val taPhaseTransTempK: Double = 373.15,
  val taYoungGPa: Double = 200.0,
  val taAreaCm2: Double = 10.0,
  // Group T-B (T16–T30)
  val tbConductivity: Double = 1.5,
  val tbAreaM2: Double = 2.0,
  val tbThicknessM: Double = 0.10,
  val tbTHotK: Double = 400.0,
  val tbTColdK: Double = 300.0,
  val tbConvectionH: Double = 25.0,
  val tbVelocityMPerS: Double = 5.0,
  val tbCharLengthM: Double = 0.25,
  val tbEmissivity: Double = 0.85,
  val tbRadTempK: Double = 1200.0,
  val tbAmbientK: Double = 300.0,
  val tbCoolingTimeS: Double = 120.0,
  val tbCoolingT0K: Double = 400.0,
  val tbCoolingTAmbK: Double = 300.0,
  val tbCoolingAreaM2: Double = 2.0,
  val tbCoolingH: Double = 25.0,
  val tbCoolingMassKg: Double = 1.0,
  val tbCoolingSpecificHeat: Double = 900.0,
  val tbCoolingSolidK: Double = 200.0,
  val tbCounterFlow: Boolean = true,
  val tbOverallU: Double = 180.0,
  val tbHxAreaM2: Double = 2.0,
  val tbHxTHotInK: Double = 400.0,
  val tbHxTColdInK: Double = 300.0,
  val tbCapHotWPerK: Double = 900.0,
  val tbCapColdWPerK: Double = 600.0,
  val tbInsulInnerRadiusM: Double = 0.02,
  val tbOuterRadiusM: Double = 0.05,
  val tbInsulK: Double = 0.08,
  val tbInsulTInnerK: Double = 400.0,
  val tbInsulTAmbientK: Double = 300.0,
  // Group T-C (T31–T50)
  val tcTempK: Double = 300.0,
  val tcMolarMassG: Double = 28.0, // N2 default
  val tcPressureKPa: Double = 101.3,
  val tcDiameterPm: Double = 364.0,
  val tcDegreesOfFreedom: Double = 5.0,
  val tcMoles: Double = 1.0,
  val tcVolumeL: Double = 22.4,
  val tcMixN1: Double = 0.78,
  val tcMixN2: Double = 0.21,
  val tcMixN3: Double = 0.01,
  val tcVdWa: Double = 0.364, // CO2-like
  val tcVdWbLPerMol: Double = 0.0427,
  // Group T-D (T51–T80)
  val tdMoles: Double = 1.0,
  val tdT1K: Double = 300.0,
  val tdT2K: Double = 450.0,
  val tdV1L: Double = 10.0,
  val tdV2L: Double = 25.0,
  val tdPolyIndex: Double = 1.3,
  val tdDof: Double = 5.0,
  val tdTHotK: Double = 600.0,
  val tdTColdK: Double = 300.0,
  val tdHeatInKJ: Double = 10.0,
  val tdCompRatio: Double = 8.0,
  val tdPotentialUKJ: Double = 5.0,
  val tdEntropyJPerK: Double = 12.0,
  val tdPressureKPa: Double = 200.0,
  val tdDebyeTempK: Double = 300.0,
  val tdJtTempK: Double = 300.0,
  val tdJtVdWa: Double = 0.364,
  val tdJtVdWbLPerMol: Double = 0.0427,
  val tdJtMolarVolL: Double = 10.0,
  // Group T-E (T81–T105)
  val teSpinN: Int = 20,
  val teSpinUpK: Int = 10,
  val teOscillatorsN: Int = 20,
  val teQuantaQ: Int = 18,
  val teTempK: Double = 300.0,
  val teGapMeV: Double = 25.0,
  val teParticleCount: Int = 100,
  val teMuOverKBT: Double = -0.5,
  val teMuMeV: Double = 25.0,
  val teCriticalTempK: Double = 350.0,
  val teLatticeSize: Int = 10,
  val teCouplingOverKB: Double = 120.0,
  val teFieldOverKB: Double = 0.0,
  val teFrictionLog10: Double = -8.0,
  val teBrownianTimeS: Double = 2.0,
  val teProbP: Double = 0.30,
  val teBitsErased: Double = 1.0,
  val teNonEqTHotK: Double = 500.0,
  val teNonEqConductanceWPerK: Double = 2.0,
  val teOttoTHotK: Double = 600.0,
  val teOttoFreqRatio: Double = 1.5,
  val teSeed: Long = 42L,
)

/** Evaluates the current [ThermalWorkspaceState] through the matching pure-Kotlin facade. */
fun ThermalWorkspaceState.evaluate(): ThermalEvalOutput = when (selectedMode.group) {
  ThermalModeGroup.FUNDAMENTALS -> when (selectedMode) {
    ThermalMode.T1_TEMPERATURE,
    ThermalMode.T2_THERMAL_EQUILIBRIUM,
    ThermalMode.T3_ZEROTH_LAW,
    ThermalMode.T4_TEMPERATURE_SCALES,
    -> ThermalFundamentalsFacade.evalTemperatureAndScales(selectedMode.curriculumId, taTempAK, taTempBK, taTolK, taTempCK)
    ThermalMode.T5_THERMAL_EXPANSION,
    ThermalMode.T6_LINEAR_EXPANSION,
    ThermalMode.T7_AREA_EXPANSION,
    ThermalMode.T8_VOLUME_EXPANSION,
    -> ThermalFundamentalsFacade.evalExpansion(selectedMode.curriculumId, taInitialMeasure, taAlphaMicroPerK, taDeltaTK)
    ThermalMode.T9_ANOMALOUS_WATER -> ThermalFundamentalsFacade.evalAnomalousWater(taWaterTempC)
    ThermalMode.T10_SPECIFIC_HEAT,
    ThermalMode.T11_HEAT_CAPACITY,
    ThermalMode.T12_CALORIMETRY,
    -> ThermalFundamentalsFacade.evalHeatCapacityAndCalorimetry(
      selectedMode.curriculumId,
      taMassAKg,
      taSpecificHeatA,
      taTempAK,
      taMassBKg,
      taSpecificHeatB,
      taTempBK,
      taDeltaTSensibleK,
    )
    ThermalMode.T13_LATENT_HEAT -> ThermalFundamentalsFacade.evalLatentAndPhase(selectedMode.curriculumId, taMassAKg, taLatentKJPerKg, taTempAK)
    ThermalMode.T14_PHASE_TRANSITIONS -> ThermalFundamentalsFacade.evalLatentAndPhase(selectedMode.curriculumId, taMassAKg, taLatentKJPerKg, taPhaseTransTempK)
    ThermalMode.T15_THERMAL_STRESS -> ThermalFundamentalsFacade.evalThermalStress(taYoungGPa, taAlphaMicroPerK, taDeltaTK, taAreaCm2)
    else -> ThermalFundamentalsFacade.evalTemperatureAndScales(selectedMode.curriculumId, taTempAK, taTempBK, taTolK, taTempCK)
  }

  ThermalModeGroup.HEAT_TRANSFER -> when (selectedMode) {
    ThermalMode.T16_HEAT_CONDUCTION,
    ThermalMode.T17_THERMAL_CONDUCTIVITY,
    ThermalMode.T18_FOURIERS_LAW,
    -> ThermalHeatTransferFacade.evalConduction(selectedMode.curriculumId, tbConductivity, tbAreaM2, tbThicknessM, tbTHotK, tbTColdK)
    ThermalMode.T19_COMPOSITE_SYSTEMS -> ThermalHeatTransferFacade.evalCompositeWall(
      k1 = tbConductivity,
      l1M = tbThicknessM,
      k2 = (tbConductivity * 0.12).coerceAtLeast(0.04),
      l2M = tbThicknessM * 0.6,
      k3 = tbConductivity * 0.5,
      l3M = tbThicknessM * 0.8,
      areaM2 = tbAreaM2,
      tHotK = tbTHotK,
      tColdK = tbTColdK,
    )
    ThermalMode.T20_CONVECTION,
    ThermalMode.T21_NATURAL_CONVECTION,
    ThermalMode.T22_FORCED_CONVECTION,
    -> ThermalHeatTransferFacade.evalConvection(selectedMode.curriculumId, tbConvectionH, tbAreaM2, tbTHotK, tbTColdK, tbVelocityMPerS, tbCharLengthM)
    ThermalMode.T23_THERMAL_RADIATION,
    ThermalMode.T24_STEFAN_BOLTZMANN,
    ThermalMode.T25_WIENS_LAW,
    ThermalMode.T26_KIRCHHOFFS_LAW,
    ThermalMode.T27_BLACKBODY,
    -> ThermalHeatTransferFacade.evalRadiation(selectedMode.curriculumId, tbRadTempK, tbAmbientK, tbEmissivity, tbAreaM2)
    ThermalMode.T28_NEWTON_COOLING -> ThermalHeatTransferFacade.evalNewtonCooling(
      tInitialK = tbCoolingT0K,
      tAmbientK = tbCoolingTAmbK,
      hWPerM2K = tbCoolingH,
      areaM2 = tbCoolingAreaM2,
      massKg = tbCoolingMassKg,
      specificHeatJPerKgK = tbCoolingSpecificHeat,
      kSolidWPerMK = tbCoolingSolidK,
      timeS = tbCoolingTimeS,
    )
    ThermalMode.T29_HEAT_EXCHANGERS -> ThermalHeatTransferFacade.evalHeatExchanger(
      overallUWPerM2K = tbOverallU,
      areaM2 = tbHxAreaM2,
      cHotWPerK = tbCapHotWPerK,
      cColdWPerK = tbCapColdWPerK,
      tHotInK = tbHxTHotInK,
      tColdInK = tbHxTColdInK,
      counterFlow = tbCounterFlow,
    )
    ThermalMode.T30_THERMAL_INSULATION -> ThermalHeatTransferFacade.evalInsulation(tbInsulInnerRadiusM, tbOuterRadiusM, tbInsulK, tbConvectionH, tbInsulTInnerK, tbInsulTAmbientK)
    else -> ThermalHeatTransferFacade.evalConduction(selectedMode.curriculumId, tbConductivity, tbAreaM2, tbThicknessM, tbTHotK, tbTColdK)
  }

  ThermalModeGroup.KINETIC_GASES -> when (selectedMode) {
    ThermalMode.T32_IDEAL_GAS_EQ,
    ThermalMode.T43_AVOGADROS_LAW,
    ThermalMode.T44_BOYLES_LAW,
    ThermalMode.T45_CHARLES_LAW,
    ThermalMode.T46_GAY_LUSSACS_LAW,
    -> ThermalKineticGasFacade.evalIdealGasLaws(selectedMode.curriculumId, tcMoles, tcTempK, tcVolumeL)
    ThermalMode.T47_DALTONS_LAW -> ThermalKineticGasFacade.evalDaltonMixture(tcMixN1, tcMixN2, tcMixN3, tcVolumeL, tcTempK)
    ThermalMode.T48_REAL_GASES,
    ThermalMode.T49_VAN_DER_WAALS,
    ThermalMode.T50_COMPRESSIBILITY_FACTOR,
    -> ThermalKineticGasFacade.evalRealGasVdW(selectedMode.curriculumId, tcVdWa, tcVdWbLPerMol, tcTempK, tcVolumeL / tcMoles)
    else -> ThermalKineticGasFacade.evalKineticSpeeds(selectedMode.curriculumId, tcTempK, tcMolarMassG, tcPressureKPa, tcDiameterPm, tcDegreesOfFreedom)
  }

  ThermalModeGroup.LAWS_CYCLES -> when (selectedMode) {
    ThermalMode.T62_CYCLIC_PROCESSES,
    ThermalMode.T63_HEAT_ENGINES,
    ThermalMode.T64_CARNOT_CYCLE,
    ThermalMode.T65_CARNOT_EFFICIENCY,
    ThermalMode.T66_REFRIGERATORS,
    ThermalMode.T67_HEAT_PUMPS,
    ThermalMode.T68_COP,
    -> ThermalLawsCyclesFacade.evalCyclesAndMachines(selectedMode.curriculumId, tdTHotK, tdTColdK, tdHeatInKJ, tdCompRatio)
    ThermalMode.T69_SECOND_LAW,
    ThermalMode.T70_ENTROPY,
    ThermalMode.T71_ENTROPY_CHANGES,
    ThermalMode.T72_REVERSIBLE,
    ThermalMode.T74_THIRD_LAW,
    -> ThermalLawsCyclesFacade.evalEntropyAndThirdLaw(selectedMode.curriculumId, tdMoles, tdT1K, tdT2K, tdV1L, tdV2L, tdDof, tdDebyeTempK)
    ThermalMode.T75_POTENTIALS,
    ThermalMode.T76_ENTHALPY,
    ThermalMode.T77_HELMHOLTZ,
    ThermalMode.T78_GIBBS,
    -> ThermalLawsCyclesFacade.evalPotentials(selectedMode.curriculumId, tdPotentialUKJ, tdEntropyJPerK, tdT1K, tdPressureKPa, tdV1L)
    ThermalMode.T79_MAXWELL_RELATIONS -> ThermalLawsCyclesFacade.evalMaxwellRelations(tdMoles, tdT1K, tdV1L, tdDof)
    ThermalMode.T80_JOULE_THOMSON -> ThermalLawsCyclesFacade.evalJouleThomson(tdJtVdWa, tdJtVdWbLPerMol, tdJtTempK, tdJtMolarVolL)
    else -> ThermalLawsCyclesFacade.evalProcess(selectedMode.curriculumId, tdMoles, tdT1K, tdV1L, tdV2L, tdT2K, tdPolyIndex, tdDof)
  }

  ThermalModeGroup.STAT_MECH -> when (selectedMode) {
    ThermalMode.T81_MICROSTATES -> ThermalStatMechFacade.evalMicrocanonical(selectedMode.curriculumId, teSpinN, teSpinUpK)
    ThermalMode.T82_STAT_ENTROPY,
    ThermalMode.T86_MICROCANONICAL,
    -> ThermalStatMechFacade.evalMicrocanonical(selectedMode.curriculumId, teOscillatorsN, teQuantaQ)
    ThermalMode.T83_BOLTZMANN_DIST,
    ThermalMode.T84_PARTITION_FN,
    ThermalMode.T85_CANONICAL,
    ThermalMode.T92_FLUCTUATIONS,
    -> ThermalStatMechFacade.evalCanonical(selectedMode.curriculumId, teTempK, teGapMeV, teParticleCount)
    ThermalMode.T87_GRAND_CANONICAL,
    ThermalMode.T88_FERMI_DIRAC,
    ThermalMode.T89_BOSE_EINSTEIN,
    ThermalMode.T90_CLASSICAL_MB,
    ThermalMode.T91_CHEMICAL_POTENTIAL,
    ThermalMode.T105_QUANTUM_STAT_MECH,
    -> ThermalStatMechFacade.evalGrandAndQuantum(selectedMode.curriculumId, teTempK, teMuOverKBT, teMuMeV)
    ThermalMode.T93_PHASE_DIAGRAMS,
    ThermalMode.T94_CRITICAL_PHENOMENA,
    ThermalMode.T95_CRITICAL_EXPONENTS,
    -> ThermalStatMechFacade.evalPhaseAndCritical(selectedMode.curriculumId, teTempK, teCriticalTempK)
    ThermalMode.T96_ISING_MODEL,
    ThermalMode.T97_LATTICE_GAS,
    -> ThermalStatMechFacade.evalIsingAndLatticeGas(selectedMode.curriculumId, teLatticeSize, teCouplingOverKB, teTempK, teFieldOverKB, teSeed)
    ThermalMode.T98_BROWNIAN,
    ThermalMode.T99_LANGEVIN,
    ThermalMode.T100_FDT,
    -> ThermalStatMechFacade.evalBrownianLangevinFdt(selectedMode.curriculumId, teTempK, teFrictionLog10, teBrownianTimeS, teSeed)
    ThermalMode.T101_NONEQUILIBRIUM -> ThermalStatMechFacade.evalAdvancedModern(
      selectedMode.curriculumId,
      teTempK,
      teProbP,
      teBitsErased,
      teNonEqTHotK,
      teNonEqConductanceWPerK,
      teOttoFreqRatio,
    )
    ThermalMode.T102_MICRO_ENGINES -> ThermalStatMechFacade.evalAdvancedModern(
      selectedMode.curriculumId,
      teTempK,
      teProbP,
      teBitsErased,
      teOttoTHotK,
      teNonEqConductanceWPerK,
      teOttoFreqRatio,
    )
    else -> ThermalStatMechFacade.evalAdvancedModern(
      selectedMode.curriculumId,
      teTempK,
      teProbP,
      teBitsErased,
      teNonEqTHotK,
      teNonEqConductanceWPerK,
      teOttoFreqRatio,
    )
  }
}

/** ViewModel backing the offline Thermal Physics & Thermodynamics workbench. */
class ThermalWorkspaceViewModel(
  initialMode: ThermalMode = ThermalMode.T1_TEMPERATURE,
) : ViewModel() {
  private val _state = MutableStateFlow(
    ThermalWorkspaceState(
      selectedMode = initialMode,
      activeGroup = initialMode.group,
    ),
  )
  val state: StateFlow<ThermalWorkspaceState> = _state.asStateFlow()

  fun selectMode(mode: ThermalMode) {
    _state.update { it.copy(selectedMode = mode, activeGroup = mode.group) }
  }

  fun selectGroup(group: ThermalModeGroup) {
    _state.update { current ->
      val nextMode = if (current.selectedMode.group == group) {
        current.selectedMode
      } else {
        ThermalMode.modesForGroup(group).first()
      }
      current.copy(activeGroup = group, selectedMode = nextMode)
    }
  }

  fun updateSearch(query: String) {
    _state.update { it.copy(searchQuery = query) }
  }

  fun selectTab(tab: ThermalInspectorTab) {
    _state.update { it.copy(inspectorTab = tab) }
  }

  fun update(transform: (ThermalWorkspaceState) -> ThermalWorkspaceState) {
    _state.update(transform)
  }

  fun resetParameters() {
    _state.update { current ->
      ThermalWorkspaceState(
        selectedMode = current.selectedMode,
        activeGroup = current.activeGroup,
        searchQuery = current.searchQuery,
        inspectorTab = current.inspectorTab,
      )
    }
  }
}
