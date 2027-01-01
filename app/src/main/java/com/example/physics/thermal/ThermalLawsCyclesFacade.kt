package com.example.physics.thermal

import com.example.physics.foundations.PhysicalConstants
import com.example.physics.thermodynamics.IdealGasSpec
import com.example.physics.thermodynamics.ThermoResult
import com.example.physics.thermodynamics.ThermodynamicState
import com.example.physics.thermodynamics.ThermodynamicsEngine
import com.example.physics.thermodynamics.VanDerWaalsParams
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow

/**
 * Pure-Kotlin facade covering Branch T Group T-D (**T51–T80**: Laws, processes, cycles, entropy,
 * thermodynamic potentials, Maxwell relations, and Joule–Thomson effect).
 * Delegates all core calculations directly to [ThermodynamicsEngine].
 */
object ThermalLawsCyclesFacade {

  private val R = PhysicalConstants.MOLAR_GAS_CONSTANT_R

  fun evalProcess(
    conceptId: String,
    moles: Double,
    t1K: Double,
    v1L: Double,
    v2L: Double,
    t2K: Double,
    polytropicIndex: Double,
    degreesOfFreedom: Double,
  ): ThermalEvalOutput {
    val gas = IdealGasSpec(degreesOfFreedom)
    val v1 = v1L * 1e-3
    val v2 = v2L * 1e-3
    val p1Pa = moles * R * t1K / v1

    when (conceptId) {
      "T51" -> {
        val isob = (ThermodynamicsEngine.isobaricIdealGasProcess(moles, p1Pa, t1K, t2K, gas) as? ThermoResult.Ok)?.value
          ?: return ThermalFmt.errorOutput("Invalid closed-system inputs")
        val isoExp = (ThermodynamicsEngine.isochoricIdealGasProcess(moles, v1, t1K, t2K, gas) as? ThermoResult.Ok)?.value
          ?: return ThermalFmt.errorOutput("Invalid rigid-system inputs")
        return ThermalEvalOutput(
          primaryMetrics = listOf(
            ThermalMetric("Closed ΔU", ThermalFmt.siEnergy(isob.deltaInternalEnergyJ), highlight = true),
            ThermalMetric("Closed Q (in)", ThermalFmt.siEnergy(isob.heatInJ)),
            ThermalMetric("Closed W (by)", ThermalFmt.siEnergy(isob.workBySystemJ)),
          ),
          detailMetrics = listOf(
            ThermalMetric("Isolated boundary", "ΔM = 0, Q = 0, W = 0, ΔU = 0"),
            ThermalMetric("Closed flexible", "ΔM = 0, Q & W allowed"),
            ThermalMetric("Closed rigid (W=0)", "Q = ΔU = ${ThermalFmt.siEnergy(isoExp.deltaInternalEnergyJ)}"),
            ThermalMetric("Open control vol.", "Mass ΔM, Q, and W allowed"),
          ),
          visual = ThermalVisualPayload.BarChart(
            yLabel = "Energy Transfer (kJ)",
            bars = listOf(
              ThermalBarItem("Iso Q=0,W=0", 0f, "0 J", ThermalSeriesTone.MUTED),
              ThermalBarItem("Rigid Q", (isoExp.heatInJ * 1e-3).toFloat(), ThermalFmt.siEnergy(isoExp.heatInJ), ThermalSeriesTone.SECONDARY),
              ThermalBarItem("Flex Q", (isob.heatInJ * 1e-3).toFloat(), ThermalFmt.siEnergy(isob.heatInJ), ThermalSeriesTone.WARNING),
              ThermalBarItem("Flex W", (isob.workBySystemJ * 1e-3).toFloat(), ThermalFmt.siEnergy(isob.workBySystemJ), ThermalSeriesTone.PRIMARY),
            ),
            caption = "Boundary constraints determine allowed energy transfers: isolated (none), rigid closed (Q only), flexible closed (Q & W).",
          ),
          equationReadout = "Closed: ΔU = Q − W  |  Rigid: ΔU = Q  |  Isolated: ΔU = 0",
        )
      }
      "T52" -> {
        // Two distinct paths connecting the same initial (T1, V1) and final (T2, V2) equilibrium states.
        val midA = (ThermodynamicsEngine.isochoricIdealGasProcess(moles, v1, t1K, t2K, gas) as? ThermoResult.Ok)?.value
          ?: return ThermalFmt.errorOutput("Invalid state variables")
        val pathA2 = (ThermodynamicsEngine.isothermalIdealGasProcess(moles, t2K, v1, v2) as? ThermoResult.Ok)?.value
          ?: return ThermalFmt.errorOutput("Invalid state variables")
        val pathB1 = (ThermodynamicsEngine.isothermalIdealGasProcess(moles, t1K, v1, v2) as? ThermoResult.Ok)?.value
          ?: return ThermalFmt.errorOutput("Invalid state variables")
        val pathB2 = (ThermodynamicsEngine.isochoricIdealGasProcess(moles, v2, t1K, t2K, gas) as? ThermoResult.Ok)?.value
          ?: return ThermalFmt.errorOutput("Invalid state variables")
        val duA = midA.deltaInternalEnergyJ + pathA2.deltaInternalEnergyJ
        val duB = pathB1.deltaInternalEnergyJ + pathB2.deltaInternalEnergyJ
        val wA = midA.workBySystemJ + pathA2.workBySystemJ
        val wB = pathB1.workBySystemJ + pathB2.workBySystemJ
        val dsA = midA.deltaEntropySystemJPerK + pathA2.deltaEntropySystemJPerK
        val dsB = pathB1.deltaEntropySystemJPerK + pathB2.deltaEntropySystemJPerK
        return ThermalEvalOutput(
          primaryMetrics = listOf(
            ThermalMetric("State ΔU (A=B)", ThermalFmt.siEnergy(duA), highlight = true),
            ThermalMetric("Path A work", ThermalFmt.siEnergy(wA)),
            ThermalMetric("Path B work", ThermalFmt.siEnergy(wB)),
          ),
          detailMetrics = listOf(
            ThermalMetric("ΔU(A) − ΔU(B)", ThermalFmt.sci(duA - duB, 2), "J"),
            ThermalMetric("ΔS(A) vs ΔS(B)", "${ThermalFmt.fixed(dsA, 2)} vs ${ThermalFmt.fixed(dsB, 2)}", "J/K"),
            ThermalMetric("Work diff W_A−W_B", ThermalFmt.siEnergy(wA - wB)),
            ThermalMetric("States (T₁→T₂)", "${ThermalFmt.fixed(t1K, 0)} → ${ThermalFmt.fixed(t2K, 0)}", "K"),
          ),
          visual = ThermalVisualPayload.BarChart(
            yLabel = "Energy (kJ): State vs Path",
            bars = listOf(
              ThermalBarItem("ΔU Path A", (duA * 1e-3).toFloat(), ThermalFmt.siEnergy(duA), ThermalSeriesTone.SUCCESS),
              ThermalBarItem("ΔU Path B", (duB * 1e-3).toFloat(), ThermalFmt.siEnergy(duB), ThermalSeriesTone.SUCCESS),
              ThermalBarItem("W Path A", (wA * 1e-3).toFloat(), ThermalFmt.siEnergy(wA), ThermalSeriesTone.WARNING),
              ThermalBarItem("W Path B", (wB * 1e-3).toFloat(), ThermalFmt.siEnergy(wB), ThermalSeriesTone.SECONDARY),
            ),
            caption = "State functions (ΔU, ΔS) match across both paths between (T₁,V₁) and (T₂,V₂), whereas path function W differs.",
          ),
          equationReadout = "ΔU_A = ΔU_B = ${ThermalFmt.siEnergy(duA)}  |  W_A ≠ W_B",
        )
      }
      "T53" -> {
        val cv = moles * 0.5 * degreesOfFreedom * R
        val u1 = cv * t1K
        val u2 = cv * t2K
        val du = u2 - u1
        val xs = FloatArray(41) { i -> (150.0 + 750.0 * i / 40.0).toFloat() }
        val ys = FloatArray(41) { i -> (cv * xs[i] * 1e-3).toFloat() }
        return ThermalEvalOutput(
          primaryMetrics = listOf(
            ThermalMetric("ΔU = C_VΔT", ThermalFmt.siEnergy(du), highlight = true),
            ThermalMetric("U(T₁)", ThermalFmt.siEnergy(u1)),
            ThermalMetric("U(T₂)", ThermalFmt.siEnergy(u2)),
          ),
          detailMetrics = listOf(
            ThermalMetric("Heat capacity C_V", ThermalFmt.fixed(cv, 2), "J/K"),
            ThermalMetric("DOF f", ThermalFmt.fixed(degreesOfFreedom, 0)),
            ThermalMetric("ΔT = T₂ − T₁", ThermalFmt.fixed(t2K - t1K, 1), "K"),
            ThermalMetric("Volume dependence", "Zero (ideal gas)"),
          ),
          visual = ThermalVisualPayload.LineChart(
            xLabel = "Temperature T (K)",
            yLabel = "Internal energy U (kJ)",
            series = listOf(ThermalSeries("U(T) = n(f/2)RT", xs, ys, ThermalSeriesTone.PRIMARY, fillToBottom = true)),
            verticalMarkers = listOf(
              ThermalVerticalMarker(t1K.toFloat(), "T₁", ThermalSeriesTone.SECONDARY),
              ThermalVerticalMarker(t2K.toFloat(), "T₂", ThermalSeriesTone.WARNING),
            ),
            caption = "Ideal-gas internal energy depends strictly on temperature T (U = n C_V T), independent of volume.",
          ),
          equationReadout = "ΔU = n C_V ΔT = ${ThermalFmt.siEnergy(du)}",
        )
      }
      "T54" -> {
        val isoT = (ThermodynamicsEngine.isothermalIdealGasProcess(moles, t1K, v1, v2) as? ThermoResult.Ok)?.value
          ?: return ThermalFmt.errorOutput("Invalid isothermal inputs")
        val adiab = (ThermodynamicsEngine.adiabaticIdealGasProcess(moles, t1K, v1, v2, gas) as? ThermoResult.Ok)?.value
          ?: return ThermalFmt.errorOutput("Invalid adiabatic inputs")
        val poly = (ThermodynamicsEngine.polytropicIdealGasProcess(moles, t1K, v1, v2, polytropicIndex, gas) as? ThermoResult.Ok)?.value
          ?: return ThermalFmt.errorOutput("Invalid polytropic inputs")
        return ThermalEvalOutput(
          primaryMetrics = listOf(
            ThermalMetric("W (isoth.)", ThermalFmt.siEnergy(isoT.workBySystemJ), highlight = true),
            ThermalMetric("W (adiab.)", ThermalFmt.siEnergy(adiab.workBySystemJ)),
            ThermalMetric("Q (poly.)", ThermalFmt.siEnergy(poly.heatInJ)),
          ),
          detailMetrics = listOf(
            ThermalMetric("Isoth. Q / W", "${ThermalFmt.siEnergy(isoT.heatInJ)} / ${ThermalFmt.siEnergy(isoT.workBySystemJ)}"),
            ThermalMetric("Adiab. Q / W", "${ThermalFmt.siEnergy(adiab.heatInJ)} / ${ThermalFmt.siEnergy(adiab.workBySystemJ)}"),
            ThermalMetric("Poly. ΔU", ThermalFmt.siEnergy(poly.deltaInternalEnergyJ)),
            ThermalMetric("Expansion V₁→V₂", "${ThermalFmt.fixed(v1L, 1)} → ${ThermalFmt.fixed(v2L, 1)}", "L"),
          ),
          visual = ThermalVisualPayload.BarChart(
            yLabel = "Boundary Work W (kJ)",
            bars = listOf(
              ThermalBarItem("Isothermal", (isoT.workBySystemJ * 1e-3).toFloat(), ThermalFmt.siEnergy(isoT.workBySystemJ), ThermalSeriesTone.PRIMARY),
              ThermalBarItem("Polytropic", (poly.workBySystemJ * 1e-3).toFloat(), ThermalFmt.siEnergy(poly.workBySystemJ), ThermalSeriesTone.WARNING),
              ThermalBarItem("Adiabatic", (adiab.workBySystemJ * 1e-3).toFloat(), ThermalFmt.siEnergy(adiab.workBySystemJ), ThermalSeriesTone.SECONDARY),
            ),
            caption = "Work W = ∫P dV and heat Q depend on the chosen path from V₁ to V₂ (same initial state T₁, V₁).",
          ),
          equationReadout = "W = ∫ P dV  |  Q_isoth = W_isoth, Q_adiab = 0",
        )
      }
      "T55" -> {
        val isob = (ThermodynamicsEngine.isobaricIdealGasProcess(moles, p1Pa, t1K, t2K, gas) as? ThermoResult.Ok)?.value
          ?: return ThermalFmt.errorOutput("Invalid first-law inputs")
        return ThermalEvalOutput(
          primaryMetrics = listOf(
            ThermalMetric("ΔU = Q − W", ThermalFmt.siEnergy(isob.deltaInternalEnergyJ), highlight = true),
            ThermalMetric("Heat Q (in)", ThermalFmt.siEnergy(isob.heatInJ)),
            ThermalMetric("Work W (by)", ThermalFmt.siEnergy(isob.workBySystemJ)),
          ),
          detailMetrics = listOf(
            ThermalMetric("Q − W check", ThermalFmt.siEnergy(isob.heatInJ - isob.workBySystemJ)),
            ThermalMetric("1st-law residual", ThermalFmt.sci(isob.firstLawResidualJ, 2), "J"),
            ThermalMetric("ΔH (isobaric)", ThermalFmt.siEnergy(isob.deltaEnthalpyJ)),
            ThermalMetric("T₁ → T₂", "${ThermalFmt.fixed(t1K, 1)} → ${ThermalFmt.fixed(t2K, 1)}", "K"),
          ),
          visual = ThermalVisualPayload.BarChart(
            yLabel = "Energy Balance (kJ)",
            bars = listOf(
              ThermalBarItem("Heat Q (in)", (isob.heatInJ * 1e-3).toFloat(), ThermalFmt.siEnergy(isob.heatInJ), ThermalSeriesTone.WARNING),
              ThermalBarItem("Work W (by)", (isob.workBySystemJ * 1e-3).toFloat(), ThermalFmt.siEnergy(isob.workBySystemJ), ThermalSeriesTone.SECONDARY),
              ThermalBarItem("ΔU = Q − W", (isob.deltaInternalEnergyJ * 1e-3).toFloat(), ThermalFmt.siEnergy(isob.deltaInternalEnergyJ), ThermalSeriesTone.PRIMARY),
            ),
            caption = "First Law energy accounting on an isobaric path where Q, W, and ΔU are all nonzero simultaneously.",
          ),
          equationReadout = "ΔU = Q − W = ${ThermalFmt.siEnergy(isob.heatInJ)} − ${ThermalFmt.siEnergy(isob.workBySystemJ)} = ${ThermalFmt.siEnergy(isob.deltaInternalEnergyJ)}",
        )
      }
    }

    val res = when (conceptId) {
      "T57" -> ThermodynamicsEngine.adiabaticIdealGasProcess(moles, t1K, v1, v2, gas)
      "T58" -> ThermodynamicsEngine.isobaricIdealGasProcess(moles, p1Pa, t1K, t2K, gas)
      "T59" -> ThermodynamicsEngine.isochoricIdealGasProcess(moles, v1, t1K, t2K, gas)
      "T60" -> ThermodynamicsEngine.polytropicIdealGasProcess(moles, t1K, v1, v2, polytropicIndex, gas)
      "T73" -> ThermodynamicsEngine.irreversibleFreeExpansion(moles, t1K, v1, v2)
      else -> ThermodynamicsEngine.isothermalIdealGasProcess(moles, t1K, v1, v2)
    }
    val proc = (res as? ThermoResult.Ok)?.value ?: return ThermalFmt.errorOutput(
      if (conceptId == "T73") "Invalid free expansion: require V₂ > V₁ (got V₁=${ThermalFmt.fixed(v1L, 1)} L, V₂=${ThermalFmt.fixed(v2L, 1)} L)."
      else (res as ThermoResult.Err).failure.toString(),
    )

    val curveIndex = when (conceptId) {
      "T57" -> gas.gamma
      "T58" -> 0.0
      "T60" -> polytropicIndex
      else -> 1.0
    }
    val visual: ThermalVisualPayload = if (conceptId == "T59") {
      val xs = floatArrayOf(v1L.toFloat(), v1L.toFloat())
      val ys = floatArrayOf((proc.initialState.pressurePa * 1e-3).toFloat(), (proc.finalState.pressurePa * 1e-3).toFloat())
      ThermalVisualPayload.LineChart(
        xLabel = "Volume V (L)",
        yLabel = "Pressure P (kPa)",
        series = listOf(ThermalSeries("Isochoric V=${ThermalFmt.fixed(v1L, 1)} L", xs, ys, ThermalSeriesTone.PRIMARY, strokeWidthDp = 3f)),
        xMinOverride = (v1L * 0.5).toFloat(),
        xMaxOverride = (v1L * 1.5).toFloat(),
        caption = "Isochoric vertical line on P–V plane: W = 0 so ΔU = Q.",
      )
    } else if (conceptId == "T73") {
      val sUniv = proc.deltaEntropyUniverseJPerK
      ThermalVisualPayload.BarChart(
        yLabel = "Entropy ΔS (J/K)",
        bars = listOf(
          ThermalBarItem("ΔS_sys", proc.deltaEntropySystemJPerK.toFloat(), ThermalFmt.fixed(proc.deltaEntropySystemJPerK, 2), ThermalSeriesTone.PRIMARY),
          ThermalBarItem("ΔS_surr", proc.deltaEntropySurroundingsJPerK.toFloat(), ThermalFmt.fixed(proc.deltaEntropySurroundingsJPerK, 2), ThermalSeriesTone.MUTED),
          ThermalBarItem("ΔS_univ", sUniv.toFloat(), ThermalFmt.fixed(sUniv, 2), ThermalSeriesTone.WARNING),
        ),
        caption = "Irreversible adiabatic free expansion: Q = W = ΔU = 0 while ΔS_univ = n R ln(V₂/V₁) > 0.",
      )
    } else {
      val curveEndV = if (conceptId == "T58") proc.finalState.volumeM3 else v2
      val pvRes = ThermodynamicsEngine.samplePolytropicPvCurve(
        label = proc.name,
        nMoles = moles,
        t1K = t1K,
        v1M3 = v1,
        v2M3 = curveEndV,
        polytropicIndex = curveIndex,
        samples = 56,
      )
      val pv = (pvRes as? ThermoResult.Ok)?.value ?: return ThermalFmt.errorOutput((pvRes as ThermoResult.Err).failure.toString())
      val xs = FloatArray(pv.volumesM3.size) { i -> (pv.volumesM3[i] * 1e3).toFloat() }
      val ys = FloatArray(pv.pressuresPa.size) { i -> (pv.pressuresPa[i] * 1e-3).toFloat() }
      val overlay = if (conceptId in setOf("T56", "T57", "T60", "T61")) {
        val altIndex = if (conceptId == "T57") 1.0 else gas.gamma
        val altLabel = if (conceptId == "T57") "Isotherm (γ=1)" else "Adiabat (γ=${ThermalFmt.fixed(gas.gamma, 2)})"
        val altRes = ThermodynamicsEngine.samplePolytropicPvCurve(altLabel, moles, t1K, v1, curveEndV, altIndex, 56)
        (altRes as? ThermoResult.Ok)?.value?.let { a ->
          ThermalSeries(
            label = altLabel,
            xs = FloatArray(a.volumesM3.size) { i -> (a.volumesM3[i] * 1e3).toFloat() },
            ys = FloatArray(a.pressuresPa.size) { i -> (a.pressuresPa[i] * 1e-3).toFloat() },
            tone = ThermalSeriesTone.SECONDARY,
            dashed = true,
          )
        }
      } else null
      ThermalVisualPayload.LineChart(
        xLabel = "Volume V (L)",
        yLabel = "Pressure P (kPa)",
        series = listOfNotNull(
          ThermalSeries(proc.name, xs, ys, ThermalSeriesTone.PRIMARY, fillToBottom = true),
          overlay,
        ),
        caption = "Shaded area under P(V) equals quasi-static work W = ∫P dV (ΔU = Q − W).",
      )
    }

    val eqReadout = when (conceptId) {
      "T60" -> "P V^n = const  (n = ${ThermalFmt.fixed(polytropicIndex, 2)}, γ = ${ThermalFmt.fixed(gas.gamma, 3)})"
      "T57" -> "P V^γ = const  (γ = ${ThermalFmt.fixed(gas.gamma, 3)}, Q = 0)"
      "T58" -> "W = P ΔV,  Q = ΔH = C_P ΔT"
      "T59" -> "W = 0,  Q = ΔU = C_V ΔT"
      "T73" -> "Q = W = ΔU = 0,  ΔS_univ = n R ln(V₂/V₁)"
      else -> "ΔU = Q − W  |  γ = ${ThermalFmt.fixed(gas.gamma, 3)}"
    }

    return ThermalEvalOutput(
      primaryMetrics = listOf(
        ThermalMetric("ΔU = Q − W", ThermalFmt.siEnergy(proc.deltaInternalEnergyJ), highlight = true),
        ThermalMetric("Heat Q (in)", ThermalFmt.siEnergy(proc.heatInJ)),
        ThermalMetric("Work W (by)", ThermalFmt.siEnergy(proc.workBySystemJ)),
      ),
      detailMetrics = listOf(
        ThermalMetric("ΔH", ThermalFmt.siEnergy(proc.deltaEnthalpyJ)),
        ThermalMetric("ΔS_system", ThermalFmt.fixed(proc.deltaEntropySystemJPerK, 3), "J/K"),
        ThermalMetric("ΔS_universe", ThermalFmt.fixed(proc.deltaEntropyUniverseJPerK, 3), "J/K"),
        ThermalMetric("1st-law residual", ThermalFmt.sci(proc.firstLawResidualJ, 2), "J"),
        ThermalMetric("P₁ → P₂", "${ThermalFmt.siPressure(proc.initialState.pressurePa)} → ${ThermalFmt.siPressure(proc.finalState.pressurePa)}"),
        ThermalMetric("T₁ → T₂", "${ThermalFmt.fixed(proc.initialState.temperatureK, 1)} → ${ThermalFmt.fixed(proc.finalState.temperatureK, 1)}", "K"),
      ),
      visual = visual,
      equationReadout = eqReadout,
    )
  }

  fun evalCyclesAndMachines(
    conceptId: String,
    tHotK: Double,
    tColdK: Double,
    heatInKJ: Double,
    compressionRatio: Double,
  ): ThermalEvalOutput {
    val qInJ = heatInKJ * 1e3
    val carnotRes = ThermodynamicsEngine.carnotCycle(tHotK, tColdK, qInJ)
    val carnot = (carnotRes as? ThermoResult.Ok)?.value ?: return ThermalFmt.errorOutput((carnotRes as ThermoResult.Err).failure.toString())
    val ottoRes = ThermodynamicsEngine.ottoCycle(compressionRatio, tColdK, tHotK, nMoles = 1.0)
    val otto = (ottoRes as? ThermoResult.Ok)?.value
    val ottoErr = (ottoRes as? ThermoResult.Err)?.failure?.toString()
    val braytonRes = ThermodynamicsEngine.braytonCycle(compressionRatio, tColdK, tHotK, nMoles = 1.0)
    val brayton = (braytonRes as? ThermoResult.Ok)?.value
    val braytonErr = (braytonRes as? ThermoResult.Err)?.failure?.toString()

    if (conceptId == "T66") {
      val copR = carnot.copRefrigerator ?: 0.0
      val qColdJ = qInJ // slider represents cooling load Q_C removed from cold reservoir
      val wMin = qColdJ / max(copR, 1e-6)
      val qHotRejected = qColdJ + wMin
      return ThermalEvalOutput(
        primaryMetrics = listOf(
          ThermalMetric("COP_ref", ThermalFmt.fixed(copR, 2), highlight = true),
          ThermalMetric("Min work W", ThermalFmt.siEnergy(wMin)),
          ThermalMetric("Heat out Q_H", ThermalFmt.siEnergy(qHotRejected)),
        ),
        detailMetrics = listOf(
          ThermalMetric("Cold load Q_C", ThermalFmt.siEnergy(qColdJ)),
          ThermalMetric("Check Q_C / W", ThermalFmt.fixed(qColdJ / max(wMin, 1e-9), 2)),
          ThermalMetric("Energy balance", "Q_H = Q_C + W"),
          ThermalMetric("T_H / T_C", ThermalFmt.fixed(tHotK / tColdK, 2)),
        ),
        visual = ThermalVisualPayload.BarChart(
          yLabel = "Refrigerator Energy Flow (kJ)",
          bars = listOf(
            ThermalBarItem("Q_C (in)", (qColdJ * 1e-3).toFloat(), ThermalFmt.siEnergy(qColdJ), ThermalSeriesTone.SECONDARY),
            ThermalBarItem("W_min (in)", (wMin * 1e-3).toFloat(), ThermalFmt.siEnergy(wMin), ThermalSeriesTone.WARNING),
            ThermalBarItem("Q_H (out)", (qHotRejected * 1e-3).toFloat(), ThermalFmt.siEnergy(qHotRejected), ThermalSeriesTone.PRIMARY),
          ),
          caption = "Ideal reversed Carnot refrigerator: COP_ref = Q_C / W = T_C / (T_H − T_C), rejecting Q_H = Q_C + W.",
        ),
        equationReadout = "COP_ref = Q_C / W = T_C / (T_H − T_C) = ${ThermalFmt.fixed(copR, 2)}",
      )
    }

    if (conceptId == "T67") {
      val copHp = carnot.copHeatPump ?: 0.0
      val qHotDelivered = qInJ // slider represents delivered heating load Q_H to warm space
      val wMin = qHotDelivered / max(copHp, 1e-6)
      val qColdAbs = qHotDelivered - wMin
      return ThermalEvalOutput(
        primaryMetrics = listOf(
          ThermalMetric("COP_HP", ThermalFmt.fixed(copHp, 2), highlight = true),
          ThermalMetric("Min work W", ThermalFmt.siEnergy(wMin)),
          ThermalMetric("Cold draw Q_C", ThermalFmt.siEnergy(qColdAbs)),
        ),
        detailMetrics = listOf(
          ThermalMetric("Heat deliv. Q_H", ThermalFmt.siEnergy(qHotDelivered)),
          ThermalMetric("Check Q_H / W", ThermalFmt.fixed(qHotDelivered / max(wMin, 1e-9), 2)),
          ThermalMetric("Relation", "COP_HP = COP_ref + 1"),
          ThermalMetric("T_H / T_C", ThermalFmt.fixed(tHotK / tColdK, 2)),
        ),
        visual = ThermalVisualPayload.BarChart(
          yLabel = "Heat Pump Energy Flow (kJ)",
          bars = listOf(
            ThermalBarItem("Q_C (in)", (qColdAbs * 1e-3).toFloat(), ThermalFmt.siEnergy(qColdAbs), ThermalSeriesTone.SECONDARY),
            ThermalBarItem("W_min (in)", (wMin * 1e-3).toFloat(), ThermalFmt.siEnergy(wMin), ThermalSeriesTone.WARNING),
            ThermalBarItem("Q_H (out)", (qHotDelivered * 1e-3).toFloat(), ThermalFmt.siEnergy(qHotDelivered), ThermalSeriesTone.SUCCESS),
          ),
          caption = "Ideal reversible heat pump: COP_HP = Q_H / W = T_H / (T_H − T_C), delivering Q_H = Q_C + W.",
        ),
        equationReadout = "COP_HP = Q_H / W = T_H / (T_H − T_C) = ${ThermalFmt.fixed(copHp, 2)}",
      )
    }

    if (conceptId == "T68") {
      val copR = carnot.copRefrigerator ?: 0.0
      val copHp = carnot.copHeatPump ?: 0.0
      val dtMin = kotlin.math.min(15.0, tHotK - tColdK)
      val xStart = tColdK + dtMin
      val xEnd = max(tHotK * 1.3, tColdK + 250.0)
      val xs = FloatArray(40)
      val ysR = FloatArray(40)
      val ysHp = FloatArray(40)
      for (i in 0..39) {
        val th = xStart + (xEnd - xStart) * i / 39.0
        val dT = th - tColdK
        xs[i] = th.toFloat()
        ysR[i] = (tColdK / dT).toFloat()
        ysHp[i] = (th / dT).toFloat()
      }
      return ThermalEvalOutput(
        primaryMetrics = listOf(
          ThermalMetric("COP_HP − COP_ref", ThermalFmt.fixed(copHp - copR, 2), highlight = true),
          ThermalMetric("COP_HP", ThermalFmt.fixed(copHp, 2)),
          ThermalMetric("COP_ref", ThermalFmt.fixed(copR, 2)),
        ),
        detailMetrics = listOf(
          ThermalMetric("W for Q_C=${ThermalFmt.fixed(heatInKJ, 1)} kJ", ThermalFmt.siEnergy(qInJ / max(copR, 1e-6))),
          ThermalMetric("W for Q_H=${ThermalFmt.fixed(heatInKJ, 1)} kJ", ThermalFmt.siEnergy(qInJ / max(copHp, 1e-6))),
          ThermalMetric("Carnot η (rev)", "${ThermalFmt.fixed(carnot.thermalEfficiency * 100.0, 1)}%"),
          ThermalMetric("T_hot / T_cold", ThermalFmt.fixed(tHotK / tColdK, 2)),
        ),
        visual = ThermalVisualPayload.LineChart(
          xLabel = "Hot reservoir T_H (K)",
          yLabel = "Coefficient of Performance",
          series = listOf(
            ThermalSeries("COP_HP = T_H/(T_H−T_C)", xs, ysHp, ThermalSeriesTone.PRIMARY),
            ThermalSeries("COP_ref = T_C/(T_H−T_C)", xs, ysR, ThermalSeriesTone.SECONDARY, dashed = true),
          ),
          verticalMarkers = listOf(ThermalVerticalMarker(tHotK.toFloat(), "T_H", ThermalSeriesTone.WARNING)),
          caption = "Ideal reversible COP diverges at small ΔT and obeys COP_HP = COP_ref + 1.",
        ),
        equationReadout = "COP_HP = COP_ref + 1  (${ThermalFmt.fixed(copHp, 2)} = ${ThermalFmt.fixed(copR, 2)} + 1)",
      )
    }

    if (conceptId == "T62") {
      // Cyclic process closure consistently using Carnot cycle (∮ dU = 0, ∮ δQ = ∮ δW = W_net)
      return ThermalEvalOutput(
        primaryMetrics = listOf(
          ThermalMetric("Cycle ΔU = 0", "0 J", highlight = true),
          ThermalMetric("∮ δW = W_net", ThermalFmt.siEnergy(carnot.netWorkBySystemJ)),
          ThermalMetric("Cycle Q_H − Q_C", ThermalFmt.siEnergy(carnot.heatInJ - carnot.heatRejectedJ)),
        ),
        detailMetrics = listOf(
          ThermalMetric("Heat in Q_H", ThermalFmt.siEnergy(carnot.heatInJ)),
          ThermalMetric("Rejected Q_C", ThermalFmt.siEnergy(carnot.heatRejectedJ)),
          ThermalMetric("Carnot η", "${ThermalFmt.fixed(carnot.thermalEfficiency * 100.0, 1)}%"),
          ThermalMetric("Entropy gen ΔS_gen", ThermalFmt.fixed(carnot.entropyGeneratedJPerK, 4), "J/K"),
        ),
        visual = ThermalVisualPayload.BarChart(
          yLabel = "Closed-Cycle Energy Balance (kJ)",
          bars = listOf(
            ThermalBarItem("Q_H (in)", (carnot.heatInJ * 1e-3).toFloat(), ThermalFmt.siEnergy(carnot.heatInJ), ThermalSeriesTone.WARNING),
            ThermalBarItem("Q_C (out)", (carnot.heatRejectedJ * 1e-3).toFloat(), ThermalFmt.siEnergy(carnot.heatRejectedJ), ThermalSeriesTone.SECONDARY),
            ThermalBarItem("W_net", (carnot.netWorkBySystemJ * 1e-3).toFloat(), ThermalFmt.siEnergy(carnot.netWorkBySystemJ), ThermalSeriesTone.SUCCESS),
          ),
          caption = "For any closed thermodynamic cycle, ∮ dU = 0 so net work equals net heat: W_net = Q_H − Q_C.",
        ),
        equationReadout = "∮ dU = 0  ⇒  W_net = Q_H − Q_C = ${ThermalFmt.siEnergy(carnot.netWorkBySystemJ)}",
      )
    }

    if (conceptId == "T63") {
      // Heat engine efficiency comparison with explicit reporting if Otto/Brayton are invalid (T3 <= T2)
      val invalidNotes = buildList {
        if (otto == null && ottoErr != null) add("Otto invalid at r=${ThermalFmt.fixed(compressionRatio, 1)}: T_H ≤ T₂")
        if (brayton == null && braytonErr != null) add("Brayton invalid at r_p=${ThermalFmt.fixed(compressionRatio, 1)}: T_H ≤ T₂")
      }
      return ThermalEvalOutput(
        primaryMetrics = listOf(
          ThermalMetric("Carnot η_C", "${ThermalFmt.fixed(carnot.thermalEfficiency * 100.0, 1)}%", highlight = true),
          ThermalMetric("Otto η", otto?.let { "${ThermalFmt.fixed(it.thermalEfficiency * 100.0, 1)}%" } ?: "Invalid"),
          ThermalMetric("Brayton η", brayton?.let { "${ThermalFmt.fixed(it.thermalEfficiency * 100.0, 1)}%" } ?: "Invalid"),
        ),
        detailMetrics = listOf(
          ThermalMetric("Carnot W_net (Q_H)", ThermalFmt.siEnergy(carnot.netWorkBySystemJ)),
          ThermalMetric("Otto W_net (1 mol)", otto?.let { ThermalFmt.siEnergy(it.netWorkBySystemJ) } ?: "T₃ ≤ T₂"),
          ThermalMetric("Brayton W_net (1 mol)", brayton?.let { ThermalFmt.siEnergy(it.netWorkBySystemJ) } ?: "T₃ ≤ T₂"),
          ThermalMetric("Ratio r / r_p", ThermalFmt.fixed(compressionRatio, 1)),
        ),
        visual = ThermalVisualPayload.BarChart(
          yLabel = "Thermal Efficiency (%)",
          bars = listOfNotNull(
            ThermalBarItem("Carnot", (carnot.thermalEfficiency * 100.0).toFloat(), "${ThermalFmt.fixed(carnot.thermalEfficiency * 100.0, 1)}%", ThermalSeriesTone.SUCCESS),
            otto?.let { ThermalBarItem("Otto", (it.thermalEfficiency * 100.0).toFloat(), "${ThermalFmt.fixed(it.thermalEfficiency * 100.0, 1)}%", ThermalSeriesTone.PRIMARY) },
            brayton?.let { ThermalBarItem("Brayton", (it.thermalEfficiency * 100.0).toFloat(), "${ThermalFmt.fixed(it.thermalEfficiency * 100.0, 1)}%", ThermalSeriesTone.SECONDARY) },
          ),
          caption = "Air-standard engine efficiencies bounded above by Carnot η_C = 1 − T_C/T_H.",
        ),
        equationReadout = "η = W_net / Q_H ≤ 1 − T_C / T_H = ${ThermalFmt.fixed(carnot.thermalEfficiency * 100.0, 1)}%",
        note = invalidNotes.takeIf { it.isNotEmpty() }?.joinToString("; "),
      )
    }

    if (conceptId == "T65") {
      // Distinct Carnot efficiency curve vs T_H at fixed T_C
      val tMax = max(1400.0, tHotK * 1.25)
      val tMin = tColdK + 10.0
      val xs = FloatArray(55) { i -> (tMin + (tMax - tMin) * i / 54.0).toFloat() }
      val ys = FloatArray(55) { i -> ((1.0 - tColdK / xs[i].toDouble()) * 100.0).toFloat() }
      return ThermalEvalOutput(
        primaryMetrics = listOf(
          ThermalMetric("Carnot η_C", "${ThermalFmt.fixed(carnot.thermalEfficiency * 100.0, 1)}%", highlight = true),
          ThermalMetric("Ratio T_C / T_H", ThermalFmt.fixed(tColdK / tHotK, 3)),
          ThermalMetric("Rejected Q_C", ThermalFmt.siEnergy(carnot.heatRejectedJ)),
        ),
        detailMetrics = listOf(
          ThermalMetric("Work W_net", ThermalFmt.siEnergy(carnot.netWorkBySystemJ)),
          ThermalMetric("Heat in Q_H", ThermalFmt.siEnergy(carnot.heatInJ)),
          ThermalMetric("Reservoir ΔT", ThermalFmt.fixed(tHotK - tColdK, 0), "K"),
          ThermalMetric("Entropy gen ΔS_gen", "0.0000", "J/K"),
        ),
        visual = ThermalVisualPayload.LineChart(
          xLabel = "Hot reservoir T_H (K)",
          yLabel = "Carnot efficiency η_C (%)",
          series = listOf(ThermalSeries("η_C = 1 − T_C/T_H", xs, ys, ThermalSeriesTone.SUCCESS, fillToBottom = true)),
          verticalMarkers = listOf(ThermalVerticalMarker(tHotK.toFloat(), "T_H", ThermalSeriesTone.WARNING)),
          yMinOverride = 0f,
          yMaxOverride = 100f,
          caption = "Maximum theoretical efficiency depends strictly on reservoir temperature ratio T_C / T_H.",
        ),
        equationReadout = "η_C = 1 − T_C / T_H = ${ThermalFmt.fixed(carnot.thermalEfficiency * 100.0, 1)}%",
      )
    }

    // T64 Carnot cycle (preserved closed 4-leg P-V loop)
    val n = 1.0
    val gamma = IdealGasSpec.DIATOMIC_RIGID.gamma
    val v1 = 0.01
    val v2 = 0.02
    val v3 = v2 * (tHotK / tColdK).pow(1.0 / (gamma - 1.0))
    val v4 = v1 * (tHotK / tColdK).pow(1.0 / (gamma - 1.0))
    val leg1 = (ThermodynamicsEngine.samplePolytropicPvCurve("1-2", n, tHotK, v1, v2, 1.0, 20) as? ThermoResult.Ok)?.value
    val leg2 = (ThermodynamicsEngine.samplePolytropicPvCurve("2-3", n, tHotK, v2, v3, gamma, 20) as? ThermoResult.Ok)?.value
    val leg3 = (ThermodynamicsEngine.samplePolytropicPvCurve("3-4", n, tColdK, v3, v4, 1.0, 20) as? ThermoResult.Ok)?.value
    val leg4 = (ThermodynamicsEngine.samplePolytropicPvCurve("4-1", n, tColdK, v4, v1, gamma, 20) as? ThermoResult.Ok)?.value
    val allV = mutableListOf<Float>()
    val allP = mutableListOf<Float>()
    listOfNotNull(leg1, leg2, leg3, leg4).forEach { leg ->
      for (i in leg.volumesM3.indices) {
        allV.add((leg.volumesM3[i] * 1e3).toFloat())
        allP.add((leg.pressuresPa[i] * 1e-3).toFloat())
      }
    }
    val loopXs = allV.toFloatArray()
    val loopYs = allP.toFloatArray()
    val loopClosed = if (loopXs.isNotEmpty()) ThermalClosedLoop(loopXs, loopYs, "Carnot Cycle", ThermalSeriesTone.PRIMARY) else null
    return ThermalEvalOutput(
      primaryMetrics = listOf(
        ThermalMetric("Carnot η", "${ThermalFmt.fixed(carnot.thermalEfficiency * 100.0, 1)}%", highlight = true),
        ThermalMetric("Net work W", ThermalFmt.siEnergy(carnot.netWorkBySystemJ)),
        ThermalMetric("Carnot bound", "${ThermalFmt.fixed(carnot.thermalEfficiency * 100.0, 1)}%"),
      ),
      detailMetrics = listOf(
        ThermalMetric("Heat in Q_H", ThermalFmt.siEnergy(carnot.heatInJ)),
        ThermalMetric("Rejected Q_C", ThermalFmt.siEnergy(carnot.heatRejectedJ)),
        ThermalMetric("Otto η (r=${ThermalFmt.fixed(compressionRatio, 1)})", otto?.let { "${ThermalFmt.fixed(it.thermalEfficiency * 100.0, 1)}%" } ?: "Invalid (T₃≤T₂)"),
        ThermalMetric("Brayton η (r_p=${ThermalFmt.fixed(compressionRatio, 1)})", brayton?.let { "${ThermalFmt.fixed(it.thermalEfficiency * 100.0, 1)}%" } ?: "Invalid (T₃≤T₂)"),
        ThermalMetric("Entropy gen ΔS_gen", ThermalFmt.fixed(carnot.entropyGeneratedJPerK, 4), "J/K"),
      ),
      visual = ThermalVisualPayload.LineChart(
        xLabel = "Volume V (L)",
        yLabel = "Pressure P (kPa)",
        series = listOf(ThermalSeries("Carnot loop (isothermal + adiabatic)", loopXs, loopYs, ThermalSeriesTone.PRIMARY)),
        closedLoop = loopClosed,
        caption = "Clockwise closed Carnot P–V loop; enclosed area represents net engine work W_net.",
      ),
      equationReadout = "η_C = 1 − T_C / T_H = ${ThermalFmt.fixed(carnot.thermalEfficiency * 100.0, 1)}%",
    )
  }

  fun evalEntropyAndThirdLaw(
    conceptId: String,
    moles: Double,
    t1K: Double,
    t2K: Double,
    v1L: Double,
    v2L: Double,
    degreesOfFreedom: Double,
    debyeTempK: Double = 300.0,
  ): ThermalEvalOutput {
    val gas = IdealGasSpec(degreesOfFreedom)
    if (conceptId == "T74") {
      // Exact continuous Debye solid entropy via ThermodynamicsEngine (adaptive Simpson quadrature)
      val xs = FloatArray(60) { i -> (5.0 + 395.0 * i / 59.0).toFloat() }
      val ys = FloatArray(60) { i ->
        ((ThermodynamicsEngine.debyeSolidEntropyJPerK(moles, xs[i].toDouble(), debyeTempK) as? ThermoResult.Ok)?.value ?: Double.NaN).toFloat()
      }
      val sNowRes = ThermodynamicsEngine.debyeSolidEntropyJPerK(moles, t1K, debyeTempK)
      val sNow = (sNowRes as? ThermoResult.Ok)?.value ?: return ThermalFmt.errorOutput((sNowRes as ThermoResult.Err).failure.toString())
      val xNow = t1K / debyeTempK
      return ThermalEvalOutput(
        primaryMetrics = listOf(
          ThermalMetric("S(T) → 0", ThermalFmt.fixed(sNow, 2), "J/K", highlight = true),
          ThermalMetric("T / Θ_D", ThermalFmt.fixed(xNow, 3)),
          ThermalMetric("At T = 0 K", "0.00", "J/K"),
        ),
        detailMetrics = listOf(
          ThermalMetric("Debye Θ_D", ThermalFmt.fixed(debyeTempK, 0), "K"),
          ThermalMetric("Low-T limit", "S → (4π⁴/5)nR(T/Θ_D)³"),
          ThermalMetric("Moles n", ThermalFmt.fixed(moles, 2), "mol"),
          ThermalMetric("Model", "Exact Debye quadrature"),
        ),
        visual = ThermalVisualPayload.LineChart(
          xLabel = "Temperature T (K)",
          yLabel = "Entropy S(T) (J/K)",
          series = listOf(ThermalSeries("Debye S(T)", xs, ys, ThermalSeriesTone.PRIMARY, fillToBottom = true)),
          verticalMarkers = listOf(ThermalVerticalMarker(t1K.toFloat(), "T", ThermalSeriesTone.WARNING)),
          caption = "Continuous, strictly increasing Debye crystal entropy smoothly approaching 0 as T → 0 K.",
        ),
        equationReadout = "S(T) = 3nR[(4/3)D₃(Θ_D/T) − ln(1 − e^{−Θ_D/T})] → 0",
      )
    }

    val dsRes = ThermodynamicsEngine.idealGasEntropyChangeJPerK(moles, t1K, v1L * 1e-3, t2K, v2L * 1e-3, gas)
    val ds = (dsRes as? ThermoResult.Ok)?.value ?: return ThermalFmt.errorOutput((dsRes as ThermoResult.Err).failure.toString())
    val cv = moles * 0.5 * degreesOfFreedom * R
    val dsT = cv * ln(t2K / t1K)
    val dsV = moles * R * ln(v2L / v1L)

    if (conceptId == "T69") {
      // Compare reversible isothermal (ΔS_univ = 0) vs irreversible free expansion (ΔS_univ > 0 when V2 > V1)
      val rev = (ThermodynamicsEngine.isothermalIdealGasProcess(moles, t1K, v1L * 1e-3, v2L * 1e-3) as? ThermoResult.Ok)?.value
        ?: return ThermalFmt.errorOutput("Invalid process state")
      val irrevRes = if (v2L > v1L) ThermodynamicsEngine.irreversibleFreeExpansion(moles, t1K, v1L * 1e-3, v2L * 1e-3) else null
      val irrev = (irrevRes as? ThermoResult.Ok)?.value
      val sUnivIrrev = irrev?.deltaEntropyUniverseJPerK ?: 0.0
      return ThermalEvalOutput(
        primaryMetrics = listOf(
          ThermalMetric("Rev ΔS_univ", ThermalFmt.fixed(rev.deltaEntropyUniverseJPerK, 2), "J/K", highlight = true),
          ThermalMetric("Irrev ΔS_univ", if (irrev != null) ThermalFmt.fixed(sUnivIrrev, 2) else "N/A (V₂≤V₁)", if (irrev != null) "J/K" else ""),
          ThermalMetric("2nd Law", if (sUnivIrrev >= -1e-9) "Satisfied" else "Violated"),
        ),
        detailMetrics = listOf(
          ThermalMetric("ΔS_sys (T₁→T₂, V₁→V₂)", ThermalFmt.fixed(ds, 2), "J/K"),
          ThermalMetric("Rev ΔS_surr", ThermalFmt.fixed(rev.deltaEntropySurroundingsJPerK, 2), "J/K"),
          ThermalMetric("Irrev ΔS_surr", if (irrev != null) "0.00" else "—", "J/K"),
          ThermalMetric("Criterion", "ΔS_universe = ΔS_sys + ΔS_surr ≥ 0"),
        ),
        visual = ThermalVisualPayload.BarChart(
          yLabel = "Universe Entropy Change ΔS_univ (J/K)",
          bars = listOfNotNull(
            ThermalBarItem("Rev ΔS_sys", rev.deltaEntropySystemJPerK.toFloat(), ThermalFmt.fixed(rev.deltaEntropySystemJPerK, 2), ThermalSeriesTone.SECONDARY),
            ThermalBarItem("Rev ΔS_univ", rev.deltaEntropyUniverseJPerK.toFloat(), ThermalFmt.fixed(rev.deltaEntropyUniverseJPerK, 2), ThermalSeriesTone.SUCCESS),
            irrev?.let { ThermalBarItem("Irrev ΔS_univ", it.deltaEntropyUniverseJPerK.toFloat(), ThermalFmt.fixed(it.deltaEntropyUniverseJPerK, 2), ThermalSeriesTone.WARNING) },
          ),
          caption = "The Second Law constrains total universe entropy ΔS_univ = ΔS_sys + ΔS_surr ≥ 0 (not ΔS_sys alone).",
        ),
        equationReadout = "ΔS_univ = ΔS_sys + ΔS_surr ≥ 0",
        note = if (irrev == null) "Set V₂ > V₁ to compare spontaneous irreversible free expansion." else null,
      )
    }

    if (conceptId == "T70") {
      // Entropy as state function S(T) - S(T1) curve at constant V1
      val tXs = FloatArray(45) { i -> (max(50.0, t1K * 0.4) + max(700.0, t2K * 1.4) * i / 44.0).toFloat() }
      val sYs = FloatArray(45) { i -> (cv * ln(tXs[i].toDouble() / t1K)).toFloat() }
      return ThermalEvalOutput(
        primaryMetrics = listOf(
          ThermalMetric("ΔS = ΔS_T+ΔS_V", ThermalFmt.fixed(ds, 2), "J/K", highlight = true),
          ThermalMetric("ΔS_T (at V₁)", ThermalFmt.fixed(dsT, 2), "J/K"),
          ThermalMetric("ΔS_V (at T₁)", ThermalFmt.fixed(dsV, 2), "J/K"),
        ),
        detailMetrics = listOf(
          ThermalMetric("C_V", ThermalFmt.fixed(cv, 2), "J/K"),
          ThermalMetric("T₁ → T₂", "${ThermalFmt.fixed(t1K, 0)} → ${ThermalFmt.fixed(t2K, 0)}", "K"),
          ThermalMetric("V₁ → V₂", "${ThermalFmt.fixed(v1L, 1)} → ${ThermalFmt.fixed(v2L, 1)}", "L"),
          ThermalMetric("Property", "Extensive state function"),
        ),
        visual = ThermalVisualPayload.LineChart(
          xLabel = "Temperature T (K)",
          yLabel = "S(T, V₁) − S(T₁, V₁) (J/K)",
          series = listOf(ThermalSeries("C_V ln(T / T₁)", tXs, sYs, ThermalSeriesTone.PRIMARY)),
          horizontalMarkers = listOf(ThermalHorizontalMarker(0f, "S(T₁)", ThermalSeriesTone.MUTED)),
          verticalMarkers = listOf(ThermalVerticalMarker(t2K.toFloat(), "T₂", ThermalSeriesTone.WARNING)),
          caption = "Entropy increases logarithmically with temperature at constant volume: dS = δQ_rev / T.",
        ),
        equationReadout = "dS = δQ_rev / T  |  S(T₂,V₁) − S(T₁,V₁) = C_V ln(T₂/T₁)",
      )
    }

    if (conceptId == "T72") {
      val revIso = (ThermodynamicsEngine.isothermalIdealGasProcess(moles, t1K, v1L * 1e-3, v2L * 1e-3) as? ThermoResult.Ok)?.value
        ?: return ThermalFmt.errorOutput("Invalid reversible process inputs")
      return ThermalEvalOutput(
        primaryMetrics = listOf(
          ThermalMetric("ΔS_univ (rev)", ThermalFmt.fixed(revIso.deltaEntropyUniverseJPerK, 3), "J/K", highlight = true),
          ThermalMetric("ΔS_sys", ThermalFmt.fixed(revIso.deltaEntropySystemJPerK, 2), "J/K"),
          ThermalMetric("ΔS_surr", ThermalFmt.fixed(revIso.deltaEntropySurroundingsJPerK, 2), "J/K"),
        ),
        detailMetrics = listOf(
          ThermalMetric("Heat Q_rev", ThermalFmt.siEnergy(revIso.heatInJ)),
          ThermalMetric("Work W_rev", ThermalFmt.siEnergy(revIso.workBySystemJ)),
          ThermalMetric("Net ΔS_sys+ΔS_surr", ThermalFmt.sci(revIso.deltaEntropySystemJPerK + revIso.deltaEntropySurroundingsJPerK, 2), "J/K"),
          ThermalMetric("Reversibility", "Exact balance (ΔS_univ = 0)"),
        ),
        visual = ThermalVisualPayload.BarChart(
          yLabel = "Entropy Exchange (J/K)",
          bars = listOf(
            ThermalBarItem("ΔS_sys", revIso.deltaEntropySystemJPerK.toFloat(), ThermalFmt.fixed(revIso.deltaEntropySystemJPerK, 2), ThermalSeriesTone.PRIMARY),
            ThermalBarItem("ΔS_surr", revIso.deltaEntropySurroundingsJPerK.toFloat(), ThermalFmt.fixed(revIso.deltaEntropySurroundingsJPerK, 2), ThermalSeriesTone.SECONDARY),
            ThermalBarItem("ΔS_univ", revIso.deltaEntropyUniverseJPerK.toFloat(), "0.00", ThermalSeriesTone.SUCCESS),
          ),
          caption = "In a reversible process, surroundings lose exactly the entropy gained by the system (ΔS_univ = 0).",
        ),
        equationReadout = "ΔS_sys = −ΔS_surr  ⇒  ΔS_univ = 0",
      )
    }

    // T71 Entropy changes
    return ThermalEvalOutput(
      primaryMetrics = listOf(
        ThermalMetric("ΔS total", ThermalFmt.fixed(ds, 2), "J/K", highlight = true),
        ThermalMetric("ΔS (temp)", ThermalFmt.fixed(dsT, 2), "J/K"),
        ThermalMetric("ΔS (vol)", ThermalFmt.fixed(dsV, 2), "J/K"),
      ),
      detailMetrics = listOf(
        ThermalMetric("C_V", ThermalFmt.fixed(cv, 2), "J/K"),
        ThermalMetric("Rev ΔS_surr", ThermalFmt.fixed(-ds, 2), "J/K"),
        ThermalMetric("Rev ΔS_univ", "0.00", "J/K"),
        ThermalMetric("Sign of ΔS_sys", if (ds >= 0.0) "Positive (dispersal)" else "Negative (allowed if ΔS_surr ≥ −ΔS_sys)"),
      ),
      visual = ThermalVisualPayload.BarChart(
        yLabel = "Entropy Change (J/K)",
        bars = listOf(
          ThermalBarItem("Thermal", dsT.toFloat(), ThermalFmt.fixed(dsT, 2), ThermalSeriesTone.WARNING),
          ThermalBarItem("Volume", dsV.toFloat(), ThermalFmt.fixed(dsV, 2), ThermalSeriesTone.SECONDARY),
          ThermalBarItem("Net ΔS_sys", ds.toFloat(), ThermalFmt.fixed(ds, 2), ThermalSeriesTone.PRIMARY),
        ),
        caption = "State-function entropy decomposition ΔS_sys = C_V ln(T₂/T₁) + n R ln(V₂/V₁).",
      ),
      equationReadout = "ΔS = C_V ln(T₂/T₁) + n R ln(V₂/V₁) = ${ThermalFmt.fixed(ds, 2)} J/K",
    )
  }

  fun evalPotentials(
    conceptId: String,
    uKJ: Double,
    entropyJPerK: Double,
    temperatureK: Double,
    pressureKPa: Double,
    volumeL: Double,
  ): ThermalEvalOutput {
    val res = ThermodynamicsEngine.thermodynamicPotentials(
      internalEnergyJ = uKJ * 1e3,
      entropyJPerK = entropyJPerK,
      temperatureK = temperatureK,
      pressurePa = pressureKPa * 1e3,
      volumeM3 = volumeL * 1e-3,
    )
    val pot = (res as? ThermoResult.Ok)?.value ?: return ThermalFmt.errorOutput((res as ThermoResult.Err).failure.toString())
    val pvJ = pot.pressurePa * pot.volumeM3
    val tsJ = pot.temperatureK * pot.entropyJPerK

    return when (conceptId) {
      "T76" -> ThermalEvalOutput(
        primaryMetrics = listOf(
          ThermalMetric("Enthalpy H", ThermalFmt.siEnergy(pot.enthalpyJ), highlight = true),
          ThermalMetric("Internal U", ThermalFmt.siEnergy(pot.internalEnergyJ)),
          ThermalMetric("Flow work PV", ThermalFmt.siEnergy(pvJ)),
        ),
        detailMetrics = listOf(
          ThermalMetric("Helmholtz F", ThermalFmt.siEnergy(pot.helmholtzFreeEnergyJ)),
          ThermalMetric("Gibbs G", ThermalFmt.siEnergy(pot.gibbsFreeEnergyJ)),
          ThermalMetric("Pressure P", ThermalFmt.siPressure(pot.pressurePa)),
          ThermalMetric("Volume V", ThermalFmt.fixed(volumeL, 2), "L"),
        ),
        visual = ThermalVisualPayload.BarChart(
          yLabel = "Enthalpy Decomposition (kJ)",
          bars = listOf(
            ThermalBarItem("U", (pot.internalEnergyJ * 1e-3).toFloat(), ThermalFmt.siEnergy(pot.internalEnergyJ), ThermalSeriesTone.SECONDARY),
            ThermalBarItem("PV", (pvJ * 1e-3).toFloat(), ThermalFmt.siEnergy(pvJ), ThermalSeriesTone.WARNING),
            ThermalBarItem("H = U+PV", (pot.enthalpyJ * 1e-3).toFloat(), ThermalFmt.siEnergy(pot.enthalpyJ), ThermalSeriesTone.PRIMARY),
          ),
          caption = "Enthalpy H adds flow work PV to internal energy U (natural variables S, P).",
        ),
        equationReadout = "H = U + P V = ${ThermalFmt.siEnergy(pot.enthalpyJ)}",
      )
      "T77" -> ThermalEvalOutput(
        primaryMetrics = listOf(
          ThermalMetric("Helmholtz F", ThermalFmt.siEnergy(pot.helmholtzFreeEnergyJ), highlight = true),
          ThermalMetric("Internal U", ThermalFmt.siEnergy(pot.internalEnergyJ)),
          ThermalMetric("Thermal −TS", ThermalFmt.siEnergy(-tsJ)),
        ),
        detailMetrics = listOf(
          ThermalMetric("Enthalpy H", ThermalFmt.siEnergy(pot.enthalpyJ)),
          ThermalMetric("Gibbs G", ThermalFmt.siEnergy(pot.gibbsFreeEnergyJ)),
          ThermalMetric("Temperature T", ThermalFmt.fixed(temperatureK, 1), "K"),
          ThermalMetric("Entropy S", ThermalFmt.fixed(entropyJPerK, 2), "J/K"),
        ),
        visual = ThermalVisualPayload.BarChart(
          yLabel = "Helmholtz Decomposition (kJ)",
          bars = listOf(
            ThermalBarItem("U", (pot.internalEnergyJ * 1e-3).toFloat(), ThermalFmt.siEnergy(pot.internalEnergyJ), ThermalSeriesTone.PRIMARY),
            ThermalBarItem("−TS", (-tsJ * 1e-3).toFloat(), ThermalFmt.siEnergy(-tsJ), ThermalSeriesTone.WARNING),
            ThermalBarItem("F = U−TS", (pot.helmholtzFreeEnergyJ * 1e-3).toFloat(), ThermalFmt.siEnergy(pot.helmholtzFreeEnergyJ), ThermalSeriesTone.SECONDARY),
          ),
          caption = "Helmholtz free energy F = U − TS gives maximum isothermal work at fixed (T, V).",
        ),
        equationReadout = "F = U − T S = ${ThermalFmt.siEnergy(pot.helmholtzFreeEnergyJ)}",
      )
      "T78" -> ThermalEvalOutput(
        primaryMetrics = listOf(
          ThermalMetric("Gibbs G", ThermalFmt.siEnergy(pot.gibbsFreeEnergyJ), highlight = true),
          ThermalMetric("Enthalpy H", ThermalFmt.siEnergy(pot.enthalpyJ)),
          ThermalMetric("Thermal −TS", ThermalFmt.siEnergy(-tsJ)),
        ),
        detailMetrics = listOf(
          ThermalMetric("Internal U", ThermalFmt.siEnergy(pot.internalEnergyJ)),
          ThermalMetric("Helmholtz F", ThermalFmt.siEnergy(pot.helmholtzFreeEnergyJ)),
          ThermalMetric("PV term", ThermalFmt.siEnergy(pvJ)),
          ThermalMetric("Spontaneous crit.", "ΔG < 0 at const T, P"),
        ),
        visual = ThermalVisualPayload.BarChart(
          yLabel = "Gibbs Decomposition (kJ)",
          bars = listOf(
            ThermalBarItem("H = U+PV", (pot.enthalpyJ * 1e-3).toFloat(), ThermalFmt.siEnergy(pot.enthalpyJ), ThermalSeriesTone.WARNING),
            ThermalBarItem("−TS", (-tsJ * 1e-3).toFloat(), ThermalFmt.siEnergy(-tsJ), ThermalSeriesTone.SECONDARY),
            ThermalBarItem("G = H−TS", (pot.gibbsFreeEnergyJ * 1e-3).toFloat(), ThermalFmt.siEnergy(pot.gibbsFreeEnergyJ), ThermalSeriesTone.SUCCESS),
          ),
          caption = "Gibbs free energy G = H − TS governs spontaneity and max non-expansion work at fixed (T, P).",
        ),
        equationReadout = "G = H − T S = ${ThermalFmt.siEnergy(pot.gibbsFreeEnergyJ)}",
      )
      else -> ThermalEvalOutput(
        primaryMetrics = listOf(
          ThermalMetric("Internal U", ThermalFmt.siEnergy(pot.internalEnergyJ), highlight = true),
          ThermalMetric("H = U+PV", ThermalFmt.siEnergy(pot.enthalpyJ)),
          ThermalMetric("G = H−TS", ThermalFmt.siEnergy(pot.gibbsFreeEnergyJ)),
        ),
        detailMetrics = listOf(
          ThermalMetric("Internal U", ThermalFmt.siEnergy(pot.internalEnergyJ)),
          ThermalMetric("Helmholtz F = U−TS", ThermalFmt.siEnergy(pot.helmholtzFreeEnergyJ)),
          ThermalMetric("PV term", ThermalFmt.siEnergy(pvJ)),
          ThermalMetric("TS term", ThermalFmt.siEnergy(tsJ)),
        ),
        visual = ThermalVisualPayload.BarChart(
          yLabel = "Potential (kJ)",
          bars = listOf(
            ThermalBarItem("U", (pot.internalEnergyJ * 1e-3).toFloat(), ThermalFmt.siEnergy(pot.internalEnergyJ), ThermalSeriesTone.PRIMARY),
            ThermalBarItem("H", (pot.enthalpyJ * 1e-3).toFloat(), ThermalFmt.siEnergy(pot.enthalpyJ), ThermalSeriesTone.WARNING),
            ThermalBarItem("F", (pot.helmholtzFreeEnergyJ * 1e-3).toFloat(), ThermalFmt.siEnergy(pot.helmholtzFreeEnergyJ), ThermalSeriesTone.SECONDARY),
            ThermalBarItem("G", (pot.gibbsFreeEnergyJ * 1e-3).toFloat(), ThermalFmt.siEnergy(pot.gibbsFreeEnergyJ), ThermalSeriesTone.SUCCESS),
          ),
          caption = "Legendre-transformed thermodynamic potentials linking U, H, F, and G at (T, P, V, S).",
        ),
        equationReadout = "U, H = U+PV, F = U−TS, G = H−TS",
      )
    }
  }

  fun evalMaxwellRelations(
    moles: Double,
    temperatureK: Double,
    volumeL: Double,
    degreesOfFreedom: Double,
  ): ThermalEvalOutput {
    val gas = IdealGasSpec(degreesOfFreedom)
    val vM3 = volumeL * 1e-3
    val pPa = moles * R * temperatureK / vM3
    val res = ThermodynamicsEngine.verifyIdealGasMaxwellRelations(ThermodynamicState(pPa, vM3, temperatureK, moles), gas)
    val m = (res as? ThermoResult.Ok)?.value ?: return ThermalFmt.errorOutput((res as ThermoResult.Err).failure.toString())
    fun rel(a: Double, b: Double): Double = abs(a - b) / max(1e-30, max(abs(a), abs(b)))
    val e1 = rel(m.dTdVAtS, m.negDPdSAtV)
    val e2 = rel(m.dSdVAtT, m.dPdTAtV)
    val e3 = rel(m.dSdPAtT, m.negDVdTAtP)
    val e4 = rel(m.dTdPAtS, m.dVdSAtP)
    fun logErr(e: Double): Float = log10(e.coerceAtLeast(1e-16)).toFloat()
    return ThermalEvalOutput(
      primaryMetrics = listOf(
        ThermalMetric("Max rel err", ThermalFmt.sci(m.maxRelativeResidual, 2), highlight = true),
        ThermalMetric("(∂S/∂V)_T", ThermalFmt.fixed(m.dSdVAtT, 2), "Pa/K"),
        ThermalMetric("(∂P/∂T)_V", ThermalFmt.fixed(m.dPdTAtV, 2), "Pa/K"),
      ),
      detailMetrics = listOf(
        ThermalMetric("1: (∂T/∂V)_S vs −(∂P/∂S)_V", "${ThermalFmt.sci(m.dTdVAtS, 2)} vs ${ThermalFmt.sci(m.negDPdSAtV, 2)}"),
        ThermalMetric("2: (∂S/∂V)_T vs (∂P/∂T)_V", "${ThermalFmt.sci(m.dSdVAtT, 2)} vs ${ThermalFmt.sci(m.dPdTAtV, 2)}"),
        ThermalMetric("3: (∂S/∂P)_T vs −(∂V/∂T)_P", "${ThermalFmt.sci(m.dSdPAtT, 2)} vs ${ThermalFmt.sci(m.negDVdTAtP, 2)}"),
        ThermalMetric("4: (∂T/∂P)_S vs (∂V/∂S)_P", "${ThermalFmt.sci(m.dTdPAtS, 2)} vs ${ThermalFmt.sci(m.dVdSAtP, 2)}"),
      ),
      visual = ThermalVisualPayload.BarChart(
        yLabel = "log₁₀(Relative Error)",
        bars = listOf(
          ThermalBarItem("U-rel", logErr(e1), ThermalFmt.fixed(logErr(e1).toDouble(), 1), ThermalSeriesTone.SUCCESS),
          ThermalBarItem("F-rel", logErr(e2), ThermalFmt.fixed(logErr(e2).toDouble(), 1), ThermalSeriesTone.PRIMARY),
          ThermalBarItem("G-rel", logErr(e3), ThermalFmt.fixed(logErr(e3).toDouble(), 1), ThermalSeriesTone.SECONDARY),
          ThermalBarItem("H-rel", logErr(e4), ThermalFmt.fixed(logErr(e4).toDouble(), 1), ThermalSeriesTone.WARNING),
        ),
        includeZeroBaseline = true,
        caption = "Central finite-difference log₁₀(relative error) for all four Maxwell identities (more negative = tighter match).",
      ),
      equationReadout = "max|LHS − RHS| / |LHS| = ${ThermalFmt.sci(m.maxRelativeResidual, 2)}",
    )
  }

  fun evalJouleThomson(
    aParam: Double,
    bParamLPerMol: Double,
    temperatureK: Double,
    volumeLPerMol: Double,
  ): ThermalEvalOutput {
    val params = VanDerWaalsParams(aParam, bParamLPerMol * 1e-3)
    val cpM = 3.5 * R // representative diatomic molar Cp
    val vm = volumeLPerMol * 1e-3
    val res = ThermodynamicsEngine.jouleThomsonCoefficientVdW(vm, temperatureK, cpM, params)
    val mu = (res as? ThermoResult.Ok)?.value ?: return ThermalFmt.errorOutput((res as ThermoResult.Err).failure.toString())
    val tInvMax = if (params.bM3PerMol > 0.0 && aParam > 0.0) 2.0 * aParam / (R * params.bM3PerMol) else 0.0
    val tInvVm = (ThermodynamicsEngine.jouleThomsonInversionTempVdWK(vm, params) as? ThermoResult.Ok)?.value
    val count = 55
    val tMax = max(1800.0, max(temperatureK * 1.5, (tInvVm ?: tInvMax) * 1.25)).coerceAtMost(4000.0)
    val xs = FloatArray(count)
    val ys = FloatArray(count)
    var skippedSpinodal = false
    for (i in 0 until count) {
      val t = 180.0 + (tMax - 180.0) * i / (count - 1.0)
      xs[i] = t.toFloat()
      val r = ThermodynamicsEngine.jouleThomsonCoefficientVdW(vm, t, cpM, params)
      if (r is ThermoResult.Ok && r.value.isFinite()) {
        ys[i] = (r.value * 1e5).toFloat() // K/bar
      } else {
        ys[i] = Float.NaN
        skippedSpinodal = true
      }
    }
    return ThermalEvalOutput(
      primaryMetrics = listOf(
        ThermalMetric("μ_JT", ThermalFmt.fixed(mu * 1e5, 3), "K/bar", highlight = true),
        ThermalMetric("Effect", if (mu > 0.0) "Cooling" else if (mu < 0.0) "Heating" else "Inversion"),
        ThermalMetric("T_inv(V_m)", tInvVm?.let { ThermalFmt.fixed(it, 0) } ?: "—", if (tInvVm != null) "K" else ""),
      ),
      detailMetrics = listOf(
        ThermalMetric("T_inv,max (P→0)", if (tInvMax > 0.0) ThermalFmt.fixed(tInvMax, 0) else "—", if (tInvMax > 0.0) "K" else ""),
        ThermalMetric("μ_JT (SI)", ThermalFmt.sci(mu, 2), "K/Pa"),
        ThermalMetric("VdW a / b", "${ThermalFmt.fixed(aParam, 3)} / ${ThermalFmt.fixed(bParamLPerMol, 4)}"),
        ThermalMetric("Molar vol V_m", ThermalFmt.fixed(volumeLPerMol, 2), "L/mol"),
      ),
      visual = ThermalVisualPayload.LineChart(
        xLabel = "Temperature T (K)",
        yLabel = "μ_JT (K/bar)",
        series = listOf(ThermalSeries("μ_JT(T) at V_m", xs, ys, ThermalSeriesTone.PRIMARY)),
        horizontalMarkers = listOf(ThermalHorizontalMarker(0f, "μ_JT = 0", ThermalSeriesTone.MUTED)),
        verticalMarkers = buildList {
          add(ThermalVerticalMarker(temperatureK.toFloat(), "T", ThermalSeriesTone.WARNING))
          tInvVm?.let { add(ThermalVerticalMarker(it.toFloat(), "T_inv(V_m)", ThermalSeriesTone.SUCCESS)) }
        },
        caption = "Throttling cools when μ_JT > 0 (T < T_inv(V_m)) and warms when μ_JT < 0 (ideal gas has μ_JT ≡ 0).",
      ),
      equationReadout = "T_inv(V_m) = (2a/Rb)((V_m−b)/V_m)² = ${tInvVm?.let { ThermalFmt.fixed(it, 0) } ?: "—"} K",
      note = if (skippedSpinodal) "Near-spinodal points omitted as gaps rather than plotted as zero." else null,
    )
  }
}
