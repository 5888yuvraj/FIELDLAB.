package com.example.ui.circuits

import com.example.physics.circuits.CurrentFundamentalsFacade
import com.example.physics.circuits.DcCircuitsAndRcFacade

internal fun resetCi20State(mode: CurrentMode, s: CurrentUiState, d: CurrentUiState): CurrentUiState = when (mode) {
  CurrentMode.LINEAR_NONLINEAR_CONDUCTORS -> s.copy(resistanceOhm = d.resistanceOhm, viVoltageV = 6.0)
  CurrentMode.TEMPERATURE_DEPENDENCE -> s.copy(tempMaterial = d.tempMaterial, r0Ohm = d.r0Ohm, tempC = d.tempC)
  CurrentMode.SUPERCONDUCTIVITY -> s.copy(
    scMaterial = d.scMaterial,
    scTempK = d.scTempK,
    scFieldT = d.scFieldT,
    scCurrentRatio = d.scCurrentRatio,
  )
  CurrentMode.EMF,
  CurrentMode.INTERNAL_RESISTANCE,
  CurrentMode.TERMINAL_VOLTAGE -> s.copy(emfV = d.emfV, rIntOhm = d.rIntOhm, rLoadOhm = d.rLoadOhm)
  CurrentMode.CELLS_SERIES -> s.copy(emfV = 6.0, rIntOhm = 0.8, emf2V = 4.5, rInt2Ohm = 0.6, opposeSecondCell = false, rLoadOhm = 10.0)
  CurrentMode.CELLS_PARALLEL -> s.copy(emfV = 6.0, rIntOhm = 1.0, emf2V = 5.4, rInt2Ohm = 1.2, rLoadOhm = 8.0)
  CurrentMode.RESISTORS_SERIES,
  CurrentMode.RESISTORS_PARALLEL -> s.copy(voltageV = 12.0, currentA = 3.0, r1Ohm = 10.0, r2Ohm = 20.0, r3Ohm = 30.0)
  CurrentMode.MIXED_NETWORKS -> s.copy(voltageV = 12.0, r1Ohm = 10.0, r2Ohm = 20.0, r3Ohm = 30.0, r4Ohm = 40.0, rBridgeOhm = 15.0, useBridgeTopology = true)
  CurrentMode.KCL -> s.copy(voltageV = 12.0, r1Ohm = 10.0, r2Ohm = 20.0, r3Ohm = 30.0)
  CurrentMode.KVL,
  CurrentMode.LOOP_NODE_ANALYSIS,
  CurrentMode.MESH_ANALYSIS,
  CurrentMode.NODAL_ANALYSIS -> s.copy(voltageV = 12.0, emf2V = 6.0, r1Ohm = 10.0, r2Ohm = 15.0, r3Ohm = 20.0)
  CurrentMode.WHEATSTONE_BRIDGE -> s.copy(voltageV = 10.0, r1Ohm = 100.0, r2Ohm = 100.0, r3Ohm = 100.0, r4Ohm = 120.0)
  CurrentMode.METER_BRIDGE -> s.copy(rKnownOhm = 10.0, nullLengthCm = 42.0, endCorrLeftCm = 0.5, endCorrRightCm = 0.5)
  CurrentMode.POTENTIOMETER -> s.copy(emfV = 6.0, emf2V = 2.4, potTest2V = 1.5, rLoadOhm = 12.0, rIntOhm = 1.5)
  CurrentMode.GALVANOMETER -> s.copy(rCoilOhm = 100.0, galvFsMa = 1.0, galvCurrentMa = 0.65)
  CurrentMode.AMMETER_VOLTMETER -> s.copy(voltageV = 12.0, r1Ohm = 20.0, rLoadOhm = 100.0, rAmmeterOhm = 2.0, rVoltmeterOhm = 1000.0)
  CurrentMode.ELECTRICAL_POWER,
  CurrentMode.JOULE_HEATING,
  CurrentMode.ENERGY_CONSUMPTION -> s.copy(voltageV = 120.0, resistanceOhm = 24.0, durationHours = 2.5, useAcRms = false)
  CurrentMode.MAX_POWER_TRANSFER -> s.copy(emfV = 12.0, rIntOhm = 20.0, rLoadOhm = 20.0)
  CurrentMode.THEVENIN_THEOREM,
  CurrentMode.NORTON_THEOREM -> s.copy(voltageV = 18.0, r1Ohm = 12.0, r2Ohm = 24.0, r3Ohm = 10.0, rLoadOhm = 18.0)
  CurrentMode.SUPERPOSITION_THEOREM -> s.copy(voltageV = 12.0, currentA = 0.5, r1Ohm = 10.0, r2Ohm = 20.0, vccsGmS = 0.02)
  CurrentMode.CAPACITOR_CHARGING,
  CurrentMode.CAPACITOR_DISCHARGING -> s.copy(voltageV = 10.0, rcROhm = 1000.0, rcCUf = 100.0, rcProbeTau = 1.0, useTrapBe = true)
  else -> s
}

internal fun metricsForCi20(mode: CurrentMode, s: CurrentUiState): Pair<List<CurrentMetric>, String> {
  val f: (Double) -> String = { CurrentFundamentalsFacade.formatSci(it) }
  return when (mode) {
    CurrentMode.LINEAR_NONLINEAR_CONDUCTORS -> {
      val r = DcCircuitsAndRcFacade.evaluateLinearVsNonlinear(s.resistanceOhm, s.viVoltageV)
      listOf(
        CurrentMetric("Ohmic R", "%.1f".format(r.ohmicStaticROhm), "Ω"),
        CurrentMetric("Filament R_s", f(r.filamentStaticROhm), "Ω"),
        CurrentMetric("Filament dV/dI", f(r.filamentDynamicROhm), "Ω"),
        CurrentMetric("Diode dV/dI", f(r.diodeDynamicROhm), "Ω"),
      ) to "Static V/I equals dynamic dV/dI only for linear ohmic conductors"
    }
    CurrentMode.TEMPERATURE_DEPENDENCE -> {
      val r = DcCircuitsAndRcFacade.evaluateTempResistance(s.tempMaterial, s.r0Ohm, s.tempC)
      listOf(
        CurrentMetric("R(T)", f(r.currentResistanceOhm), "Ω"),
        CurrentMetric("Change", "%+.1f".format(r.fractionalChangePct), "%"),
        CurrentMetric("Temp", "%.0f".format(r.currentTempC), "°C"),
        CurrentMetric("Valid range", r.validRangeNote, ""),
      ) to if (r.material.isThermistor) "Idealized NTC semiconductor B-parameter curve" else "Linear PTC metallic approximation"
    }
    CurrentMode.SUPERCONDUCTIVITY -> {
      val r = DcCircuitsAndRcFacade.evaluateSuperconductivity(s.scMaterial, s.scTempK, s.scFieldT, s.scCurrentRatio)
      listOf(
        CurrentMetric("State", r.stateLabel, ""),
        CurrentMetric("R_eff", if (r.isSuperconducting) "0" else "%.2f".format(r.effectiveResistanceOhm), "Ω"),
        CurrentMetric("T_c", "%.2f".format(r.material.tcK), "K"),
        CurrentMetric("B_crit(T)", f(if (r.material.isTypeTwo) r.upperCriticalFieldT else r.criticalFieldT), "T"),
      ) to "Phenomenological model only (not microscopic BCS theory)"
    }
    CurrentMode.EMF, CurrentMode.INTERNAL_RESISTANCE, CurrentMode.TERMINAL_VOLTAGE -> {
      val r = DcCircuitsAndRcFacade.evaluateRealSource(s.emfV, s.rIntOhm, s.rLoadOhm)
      listOf(
        CurrentMetric("V_term", "%.2f".format(r.terminalVoltageV), "V"),
        CurrentMetric("Current I", f(r.currentA), "A"),
        CurrentMetric("Drop I·r", "%.2f".format(r.internalDropV), "V"),
        CurrentMetric("Efficiency η", "%.1f".format(r.efficiencyPct), "%"),
      ) to if (r.isShortCircuit) "Short circuit: V_term = 0, all power lost in internal r" else "Power balance residual ${f(r.powerResidualW)} W"
    }
    CurrentMode.CELLS_SERIES -> {
      val r = DcCircuitsAndRcFacade.evaluateCellsInSeries(s.emfV, s.rIntOhm, s.emf2V, s.rInt2Ohm, s.opposeSecondCell, s.rLoadOhm)
      listOf(
        CurrentMetric("ε_eq", "%.2f".format(r.equivalentEmfV), "V"),
        CurrentMetric("r_eq", "%.2f".format(r.equivalentROhm), "Ω"),
        CurrentMetric("Current I", f(r.loadCurrentA), "A"),
        CurrentMetric("V_term", "%.2f".format(r.terminalVoltageV), "V"),
      ) to if (r.opposeSecond) "Opposing polarity: ε_eq = ε₁ − ε₂, r_eq still adds" else "Aiding polarity: ε_eq = ε₁ + ε₂"
    }
    CurrentMode.CELLS_PARALLEL -> {
      val r = DcCircuitsAndRcFacade.evaluateCellsInParallel(s.emfV, s.rIntOhm, s.emf2V, s.rInt2Ohm, s.rLoadOhm)
      if (!r.isValid) {
        listOf(
          CurrentMetric("Status", "Invalid", ""),
          CurrentMetric("Reason", "r₁ = r₂ = 0", ""),
          CurrentMetric("Fix", "Set r > 0", ""),
          CurrentMetric("Solver", "Millman", ""),
        ) to (r.errorMessage ?: "Conflicting ideal parallel cells")
      } else {
        listOf(
          CurrentMetric("ε_eq", "%.2f".format(r.equivalentEmfV), "V"),
          CurrentMetric("r_eq", "%.2f".format(r.equivalentROhm), "Ω"),
          CurrentMetric("I₁ / I₂", "%.2f / %.2f".format(r.cell1CurrentA, r.cell2CurrentA), "A"),
          CurrentMetric("V_term", "%.2f".format(r.terminalVoltageV), "V"),
        ) to "KCL residual ${f(r.kclResidualA)} A (negative branch I means charging)"
      }
    }
    CurrentMode.RESISTORS_SERIES -> {
      val r = DcCircuitsAndRcFacade.evaluateSeriesResistors(s.voltageV, s.r1Ohm, s.r2Ohm, s.r3Ohm)
      listOf(
        CurrentMetric("R_eq", "%.2f".format(r.rEqOhm), "Ω"),
        CurrentMetric("Current I", f(r.currentA), "A"),
        CurrentMetric("V₁ / V₂ / V₃", "%.1f/%.1f/%.1f".format(r.v1V, r.v2V, r.v3V), "V"),
        CurrentMetric("KVL res.", f(r.kvlResidualV), "V"),
      ) to "Identical series current; voltages divide proportionally to R"
    }
    CurrentMode.RESISTORS_PARALLEL -> {
      val r = DcCircuitsAndRcFacade.evaluateParallelResistors(s.currentA, s.r1Ohm, s.r2Ohm, s.r3Ohm)
      listOf(
        CurrentMetric("R_eq", "%.2f".format(r.rEqOhm), "Ω"),
        CurrentMetric("Node V", "%.2f".format(r.nodeVoltageV), "V"),
        CurrentMetric("I₁ / I₂ / I₃", "%.2f/%.2f/%.2f".format(r.i1A, r.i2A, r.i3A), "A"),
        CurrentMetric("KCL res.", f(r.kclResidualA), "A"),
      ) to "Shared branch voltage; R_eq is smaller than the smallest branch"
    }
    CurrentMode.MIXED_NETWORKS -> {
      val r = DcCircuitsAndRcFacade.evaluateMixedNetwork(s.voltageV, s.r1Ohm, s.r2Ohm, s.r3Ohm, s.r4Ohm, s.rBridgeOhm, s.useBridgeTopology)
      listOf(
        CurrentMetric("R_eq", "%.2f".format(r.rEqOhm), "Ω"),
        CurrentMetric("Source I", f(r.sourceCurrentA), "A"),
        CurrentMetric(if (r.isIrreducibleBridge) "Bridge I" else "Power", f(if (r.isIrreducibleBridge) r.bridgeCurrentA else r.totalPowerW), if (r.isIrreducibleBridge) "A" else "W"),
        CurrentMetric("MNA vs Δ→Y", f(r.residualOhm), "Ω"),
      ) to if (r.isIrreducibleBridge) "Non-series/parallel bridge solved via MNA + Δ→Y check" else "Reducible ladder: R₁ + (R₂ ∥ (R₃+R₄))"
    }
    CurrentMode.KCL -> {
      val r = DcCircuitsAndRcFacade.evaluateKclJunction(s.voltageV, s.r1Ohm, s.r2Ohm, s.r3Ohm)
      listOf(
        CurrentMetric("Node V", "%.2f".format(r.nodeVoltageV), "V"),
        CurrentMetric("I_in (R₁)", f(r.iIn1A), "A"),
        CurrentMetric("I_out (R₂+R₃)", f(r.iOut2A + r.iOut3A), "A"),
        CurrentMetric("ΣI residual", f(r.signedSumA), "A"),
      ) to if (r.isSatisfied) "KCL verified within solver tolerance" else "KCL check failed"
    }
    CurrentMode.KVL, CurrentMode.LOOP_NODE_ANALYSIS, CurrentMode.MESH_ANALYSIS, CurrentMode.NODAL_ANALYSIS -> {
      val r = DcCircuitsAndRcFacade.evaluateTwoLoopAnalysis(s.voltageV, s.emf2V, s.r1Ohm, s.r2Ohm, s.r3Ohm)
      listOf(
        CurrentMetric("Node V_A", "%.3f".format(r.nodeVoltageV), "V"),
        CurrentMetric("I₁ / I₂", "%.2f / %.2f".format(r.meshCurrent1A, r.meshCurrent2A), "A"),
        CurrentMetric("Mesh−MNA", f(r.meshVsMnaErrorV), "V"),
        CurrentMetric("KVL res.", f(maxOf(r.kvlLoop1ResidualV, r.kvlLoop2ResidualV)), "V"),
      ) to "LU mesh analysis and MNA nodal analysis agree identically"
    }
    CurrentMode.WHEATSTONE_BRIDGE -> {
      val r = DcCircuitsAndRcFacade.evaluateWheatstone(s.voltageV, s.r1Ohm, s.r2Ohm, s.r3Ohm, s.r4Ohm)
      listOf(
        CurrentMetric("V_bridge", "%.3f".format(r.bridge.bridgeVoltageV), "V"),
        CurrentMetric("I_det", f(r.bridge.detectorCurrentA * 1e3), "mA"),
        CurrentMetric("Bal. R₄*", "%.1f".format(r.balanceR4Ohm), "Ω"),
        CurrentMetric("vs MNA", f(r.crossCheckErrorA), "A"),
      ) to if (r.bridge.isBalanced) "Bridge balanced: R₁R₄ = R₂R₃, detector current = 0" else "Set R₄ = %.1f Ω to balance bridge".format(r.balanceR4Ohm)
    }
    CurrentMode.METER_BRIDGE -> {
      val r = DcCircuitsAndRcFacade.evaluateMeterBridge(s.rKnownOhm, s.nullLengthCm, s.endCorrLeftCm, s.endCorrRightCm)
      listOf(
        CurrentMetric("Unknown R_x", "%.2f".format(r.unknownROhm), "Ω"),
        CurrentMetric("Uncorrected", "%.2f".format(r.uncorrectedROhm), "Ω"),
        CurrentMetric("Sensitivity", "%.2f".format(r.sensitivityFactor), ""),
        CurrentMetric("End-corr Δ", "%+.1f".format(r.endCorrectionDeltaPct), "%"),
      ) to "Best precision near L = 50 cm; assumes uniform wire resistance"
    }
    CurrentMode.POTENTIOMETER -> {
      val r = DcCircuitsAndRcFacade.evaluatePotentiometer(s.emfV, s.emf2V, s.potTest2V, s.rLoadOhm, s.rIntOhm)
      listOf(
        CurrentMetric("Null L₁", "%.1f".format(r.nullL1Cm), "cm"),
        CurrentMetric("Null L₂", "%.1f".format(r.nullL2Cm), "cm"),
        CurrentMetric("E₁ / E₂", "%.2f".format(r.emfRatio), ""),
        CurrentMetric("Cell r", "%.2f".format(r.internalROhm), "Ω"),
      ) to r.statusNote
    }
    CurrentMode.GALVANOMETER -> {
      val r = DcCircuitsAndRcFacade.evaluateGalvanometer(s.rCoilOhm, s.galvFsMa, s.galvCurrentMa)
      listOf(
        CurrentMetric("Deflection", "%+.1f".format(r.deflectionDeg), "°"),
        CurrentMetric("Coil drop", "%.1f".format(r.voltageDropMv), "mV"),
        CurrentMetric("Coil power", f(r.coilPowerMw), "mW"),
        CurrentMetric("Status", if (r.isOverRange) "OVER RANGE" else "Linear", ""),
      ) to "Idealized moving-coil meter; protect against I > I_fs"
    }
    CurrentMode.AMMETER_VOLTMETER -> {
      val r = DcCircuitsAndRcFacade.evaluateMeterLoading(s.voltageV, s.r1Ohm, s.rLoadOhm, s.rAmmeterOhm, s.rVoltmeterOhm)
      listOf(
        CurrentMetric("Ammeter err", "%+.2f".format(r.ammeterErrorPct), "%"),
        CurrentMetric("Voltmeter err", "%+.2f".format(r.voltmeterErrorPct), "%"),
        CurrentMetric("1 A shunt", "%.3f".format(r.shuntOhmFor1A), "Ω"),
        CurrentMetric("10 V mult.", "%.0f".format(r.multiplierOhmFor10V), "Ω"),
      ) to "Finite R_A > 0 and finite R_V < ∞ introduce systematic loading error"
    }
    CurrentMode.ELECTRICAL_POWER, CurrentMode.JOULE_HEATING, CurrentMode.ENERGY_CONSUMPTION -> {
      val r = DcCircuitsAndRcFacade.evaluatePowerJouleEnergy(s.voltageV, s.resistanceOhm, s.durationHours, isSinusoidalAc = s.useAcRms)
      listOf(
        CurrentMetric("Power P", "%.1f".format(r.powerW), "W"),
        CurrentMetric("Heat Q", f(r.energyJ), "J"),
        CurrentMetric("Energy", "%.3f".format(r.energyKwh), "kWh"),
        CurrentMetric("Est. cost", "$%.3f".format(r.illustrativeCostUsd), ""),
      ) to if (r.isSinusoidalAc) "RMS AC equivalent; illustrative $0.15/kWh tariff" else "DC steady load (PSC: source P = −%.1f W)".format(r.powerW)
    }
    CurrentMode.MAX_POWER_TRANSFER -> {
      val r = DcCircuitsAndRcFacade.evaluateMaxPowerTransfer(s.emfV, s.rIntOhm, s.rLoadOhm)
      listOf(
        CurrentMetric("Load P_L", "%.2f".format(r.loadPowerW), "W"),
        CurrentMetric("P_max", "%.2f".format(r.maxPowerW), "W"),
        CurrentMetric("Ratio P/P_max", "%.1f".format((r.loadPowerW / r.maxPowerW) * 100.0), "%"),
        CurrentMetric("Efficiency η", "%.1f".format(r.efficiencyPct), "%"),
      ) to "Peak power occurs at R_L = R_th where efficiency is exactly 50%"
    }
    CurrentMode.THEVENIN_THEOREM, CurrentMode.NORTON_THEOREM -> {
      val r = DcCircuitsAndRcFacade.evaluateTheveninNorton(s.voltageV, s.r1Ohm, s.r2Ohm, s.r3Ohm, s.rLoadOhm)
      listOf(
        CurrentMetric("V_th / I_N", "%.2f V / %.2f A".format(r.thevenin.voltageV, r.norton.currentA), ""),
        CurrentMetric("R_th = R_N", "%.2f".format(r.thevenin.resistanceOhm), "Ω"),
        CurrentMetric("I_load", "%.3f".format(r.loadCurrentOrigA), "A"),
        CurrentMetric("Equiv. err", f(r.equivalenceErrorA), "A"),
      ) to "Derived directly via MNA open-circuit and short-circuit port solves"
    }
    CurrentMode.SUPERPOSITION_THEOREM -> {
      val r = DcCircuitsAndRcFacade.evaluateSuperposition(s.voltageV, s.currentA, s.r1Ohm, s.r2Ohm, s.vccsGmS)
      listOf(
        CurrentMetric("V_total", "%.3f".format(r.vTotalV), "V"),
        CurrentMetric("From V₁", "%.3f".format(r.vFromV1OnlyV), "V"),
        CurrentMetric("From I_src", "%.3f".format(r.vFromIOnlyV), "V"),
        CurrentMetric("Residual", f(r.residualV), "V"),
      ) to "Dependent VCCS stays active in every superposition sub-run"
    }
    CurrentMode.CAPACITOR_CHARGING, CurrentMode.CAPACITOR_DISCHARGING -> {
      val ch = mode == CurrentMode.CAPACITOR_CHARGING
      val r = DcCircuitsAndRcFacade.evaluateRcTransient(ch, s.voltageV, s.rcROhm, s.rcCUf, s.rcProbeTau, s.useTrapBe)
      listOf(
        CurrentMetric("V_C(t)", "%.2f".format(r.probeVoltageV), "V"),
        CurrentMetric("I(t)", "%+.2f".format(r.probeCurrentMa), "mA"),
        CurrentMetric("τ = R·C", "%.1f".format(r.tauS * 1e3), "ms"),
        CurrentMetric("MNA err", f(r.maxMnaErrorV), "V"),
      ) to "U_C=%.2f mJ, Heat=%.2f mJ, Bal err=%s mJ (%s)".format(r.storedEnergyMj, r.resistorHeatMj, f(r.energyBalanceResidualMj), r.methodName)
    }
    else -> emptyList<CurrentMetric>() to ""
  }
}
