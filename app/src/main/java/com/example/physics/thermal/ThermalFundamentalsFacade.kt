package com.example.physics.thermal

import com.example.physics.foundations.UnitsConverter
import com.example.physics.thermodynamics.CalorimetryBody
import com.example.physics.thermodynamics.ThermoResult
import com.example.physics.thermodynamics.ThermodynamicsEngine
import kotlin.math.abs
import kotlin.math.max

/**
 * Pure-Kotlin facade covering Branch T Group T-A (**T1–T15**: Temperature, thermal expansion,
 * anomalous water expansion, calorimetry, latent heat, phase transitions, and thermal stress).
 * Delegates all core calculations directly to [ThermodynamicsEngine] and [UnitsConverter].
 */
object ThermalFundamentalsFacade {

  fun evalTemperatureAndScales(
    conceptId: String,
    tempAK: Double,
    tempBK: Double,
    tolK: Double,
    tempCK: Double = tempBK,
  ): ThermalEvalOutput {
    val cA = (ThermodynamicsEngine.convertTemperature(tempAK, UnitsConverter.KELVIN, UnitsConverter.CELSIUS) as? ThermoResult.Ok)?.value
      ?: return ThermalFmt.errorOutput("Invalid temperature A")
    val fA = (ThermodynamicsEngine.convertTemperature(tempAK, UnitsConverter.KELVIN, UnitsConverter.FAHRENHEIT) as? ThermoResult.Ok)?.value ?: 0.0
    val rA = (ThermodynamicsEngine.convertTemperature(tempAK, UnitsConverter.KELVIN, UnitsConverter.RANKINE) as? ThermoResult.Ok)?.value ?: 0.0
    val eqRes = ThermodynamicsEngine.inThermalEquilibrium(tempAK, tempBK, tolK)
    val inEq = (eqRes as? ThermoResult.Ok)?.value ?: false

    if (conceptId == "T1") {
      val kb = com.example.physics.foundations.PhysicalConstants.BOLTZMANN_CONSTANT_KB
      val ev = com.example.physics.foundations.PhysicalConstants.ELECTRON_VOLT_IN_JOULES
      val kbtMeV = kb * tempAK / ev * 1e3
      val betaPerEV = if (tempAK > 0.0) ev / (kb * tempAK) else 0.0
      val xs = FloatArray(56) { i -> (50.0 + 550.0 * i / 55.0).toFloat() }
      val ys = FloatArray(56) { i -> (kb * xs[i] / ev * 1e3).toFloat() }
      return ThermalEvalOutput(
        primaryMetrics = listOf(
          ThermalMetric("Absolute T", ThermalFmt.fixed(tempAK, 2), "K", highlight = true),
          ThermalMetric("k_B T", ThermalFmt.fixed(kbtMeV, 2), "meV"),
          ThermalMetric("β = 1/(k_B T)", ThermalFmt.fixed(betaPerEV, 2), "eV⁻¹"),
        ),
        detailMetrics = listOf(
          ThermalMetric("Celsius equiv", ThermalFmt.fixed(cA, 2), "°C"),
          ThermalMetric("Water triple pt", "273.16", "K"),
          ThermalMetric("Room ref (300 K)", "25.85", "meV"),
          ThermalMetric("Thermal energy", ThermalFmt.sci(kb * tempAK, 3), "J"),
        ),
        visual = ThermalVisualPayload.LineChart(
          xLabel = "Absolute temperature T (K)",
          yLabel = "Thermal energy scale k_B T (meV)",
          series = listOf(ThermalSeries("k_B T = (1.381×10⁻²³ J/K)·T", xs, ys, ThermalSeriesTone.PRIMARY, fillToBottom = true)),
          verticalMarkers = listOf(
            ThermalVerticalMarker(273.16f, "Triple pt", ThermalSeriesTone.SECONDARY),
            ThermalVerticalMarker(tempAK.toFloat(), "T_A", ThermalSeriesTone.WARNING),
          ),
          caption = "Temperature measures mean thermal energy scale k_B T anchored strictly at absolute zero (0 K).",
        ),
        equationReadout = "E_th = k_B T = ${ThermalFmt.fixed(kbtMeV, 2)} meV  |  β = ${ThermalFmt.fixed(betaPerEV, 2)} eV⁻¹",
      )
    }

    if (conceptId == "T3") {
      val acEq = (ThermodynamicsEngine.inThermalEquilibrium(tempAK, tempCK, tolK) as? ThermoResult.Ok)?.value ?: false
      val bcEq = (ThermodynamicsEngine.inThermalEquilibrium(tempBK, tempCK, tolK) as? ThermoResult.Ok)?.value ?: false
      val abEq = inEq
      val transitiveHold = !(acEq && bcEq) || abEq
      return ThermalEvalOutput(
        primaryMetrics = listOf(
          ThermalMetric("A~C ∧ B~C", if (acEq && bcEq) "Both Eq" else "Not Both", highlight = true),
          ThermalMetric("A ~ B", if (abEq) "Yes" else "No"),
          ThermalMetric("Transitive", if (transitiveHold) "Holds" else "Tol gap"),
        ),
        detailMetrics = listOf(
          ThermalMetric("|T_A − T_C|", ThermalFmt.fixed(abs(tempAK - tempCK), 2), "K"),
          ThermalMetric("|T_B − T_C|", ThermalFmt.fixed(abs(tempBK - tempCK), 2), "K"),
          ThermalMetric("|T_A − T_B|", ThermalFmt.fixed(abs(tempAK - tempBK), 2), "K"),
          ThermalMetric("Tolerance", ThermalFmt.fixed(tolK, 2), "K"),
        ),
        visual = ThermalVisualPayload.BarChart(
          yLabel = "Temperature (K)",
          bars = listOf(
            ThermalBarItem("Body A", tempAK.toFloat(), "${ThermalFmt.fixed(tempAK, 1)} K", ThermalSeriesTone.WARNING),
            ThermalBarItem("Ref C", tempCK.toFloat(), "${ThermalFmt.fixed(tempCK, 1)} K", ThermalSeriesTone.SUCCESS),
            ThermalBarItem("Body B", tempBK.toFloat(), "${ThermalFmt.fixed(tempBK, 1)} K", ThermalSeriesTone.SECONDARY),
          ),
          includeZeroBaseline = false,
          caption = "Zeroth law transitivity with thermometer body C: when A~C and B~C (within tol), A and B share temperature.",
        ),
        equationReadout = "A ~ C (${if (acEq) "✓" else "✗"}) ∧ B ~ C (${if (bcEq) "✓" else "✗"}) ⇒ A ~ B (${if (abEq) "✓" else "✗"})",
        note = if (acEq && bcEq && !abEq) {
          "Note: finite tolerance permits |T_A−T_C|≤tol and |T_B−T_C|≤tol while |T_A−T_B| up to 2·tol."
        } else null,
      )
    }

    val visual: ThermalVisualPayload = if (conceptId == "T2") {
      // Transient equilibration of two bodies toward common final equilibrium T_eq
      val tEq = 0.5 * (tempAK + tempBK)
      val xs = FloatArray(51) { i -> (i / 10.0).toFloat() } // dimensionless t/tau
      val ysA = FloatArray(51) { i -> (tEq + (tempAK - tEq) * kotlin.math.exp(-xs[i].toDouble())).toFloat() }
      val ysB = FloatArray(51) { i -> (tEq + (tempBK - tEq) * kotlin.math.exp(-xs[i].toDouble())).toFloat() }
      ThermalVisualPayload.LineChart(
        xLabel = "Normalized time t / τ",
        yLabel = "Temperature T (K)",
        series = listOf(
          ThermalSeries("Body A (T_A)", xs, ysA, ThermalSeriesTone.WARNING),
          ThermalSeries("Body B (T_B)", xs, ysB, ThermalSeriesTone.SECONDARY),
        ),
        horizontalMarkers = listOf(ThermalHorizontalMarker(tEq.toFloat(), "T_eq = ${ThermalFmt.fixed(tEq, 1)} K", ThermalSeriesTone.SUCCESS)),
        caption = "Two bodies in thermal contact relax asymptotically until |T_A − T_B| ≤ tolerance.",
      )
    } else {
      ThermalVisualPayload.BarChart(
        yLabel = "Scale Reading",
        bars = listOf(
          ThermalBarItem("Kelvin (K)", tempAK.toFloat(), "${ThermalFmt.fixed(tempAK, 2)} K", ThermalSeriesTone.PRIMARY),
          ThermalBarItem("Celsius (°C)", cA.toFloat(), "${ThermalFmt.fixed(cA, 2)} °C", ThermalSeriesTone.SECONDARY),
          ThermalBarItem("Fahrenheit (°F)", fA.toFloat(), "${ThermalFmt.fixed(fA, 1)} °F", ThermalSeriesTone.WARNING),
          ThermalBarItem("Rankine (°R)", rA.toFloat(), "${ThermalFmt.fixed(rA, 1)} °R", ThermalSeriesTone.SUCCESS),
        ),
        caption = "Affine temperature conversions anchored at absolute zero (0 K = −273.15 °C).",
      )
    }

    val primary = if (conceptId == "T2") {
      listOf(
        ThermalMetric("Equilibrium", if (inEq) "Yes" else "No", highlight = true),
        ThermalMetric("|T_A − T_B|", ThermalFmt.fixed(abs(tempAK - tempBK), 2), "K"),
        ThermalMetric("Common T_eq", ThermalFmt.fixed(0.5 * (tempAK + tempBK), 1), "K"),
      )
    } else {
      listOf(
        ThermalMetric("Kelvin", ThermalFmt.fixed(tempAK, 2), "K", highlight = true),
        ThermalMetric("Celsius", ThermalFmt.fixed(cA, 2), "°C"),
        ThermalMetric("Fahrenheit", ThermalFmt.fixed(fA, 1), "°F"),
      )
    }

    return ThermalEvalOutput(
      primaryMetrics = primary,
      detailMetrics = listOf(
        ThermalMetric("Rankine", ThermalFmt.fixed(rA, 2), "°R"),
        ThermalMetric("Body A", ThermalFmt.fixed(tempAK, 2), "K"),
        ThermalMetric("Body B", ThermalFmt.fixed(tempBK, 2), "K"),
        ThermalMetric("Equilibrium tol", ThermalFmt.fixed(tolK, 2), "K"),
      ),
      visual = visual,
      equationReadout = "T(K) = T(°C) + 273.15  |  T(°F) = (9/5)T(°C) + 32",
    )
  }

  fun evalExpansion(
    conceptId: String,
    initialMeasure: Double,
    alphaPerK: Double,
    deltaTK: Double,
  ): ThermalEvalOutput {
    val alpha = alphaPerK * 1e-6 // input in µm/(m·K)
    if (conceptId == "T5") {
      val e1 = (ThermodynamicsEngine.linearExpansion(1.0, alpha, deltaTK) as? ThermoResult.Ok)?.value
        ?: return ThermalFmt.errorOutput("Invalid expansion parameters")
      val e2 = (ThermodynamicsEngine.areaExpansion(1.0, alpha, deltaTK) as? ThermoResult.Ok)?.value
        ?: return ThermalFmt.errorOutput("Invalid expansion parameters")
      val e3 = (ThermodynamicsEngine.volumeExpansion(1.0, 3.0 * alpha, deltaTK) as? ThermoResult.Ok)?.value
        ?: return ThermalFmt.errorOutput("Invalid expansion parameters")
      val dTSpan = max(50.0, abs(deltaTK) * 1.4)
      val xs = FloatArray(41) { i -> (-dTSpan + 2.0 * dTSpan * i / 40.0).toFloat() }
      val y1 = FloatArray(41) { i -> (alpha * xs[i] * 1e6).toFloat() }
      val y2 = FloatArray(41) { i -> (2.0 * alpha * xs[i] * 1e6).toFloat() }
      val y3 = FloatArray(41) { i -> (3.0 * alpha * xs[i] * 1e6).toFloat() }
      return ThermalEvalOutput(
        primaryMetrics = listOf(
          ThermalMetric("ΔL/L₀ (1D)", ThermalFmt.fixed(e1.fractionalChange * 1e6, 0), "ppm", highlight = true),
          ThermalMetric("ΔA/A₀ (2D)", ThermalFmt.fixed(e2.fractionalChange * 1e6, 0), "ppm"),
          ThermalMetric("ΔV/V₀ (3D)", ThermalFmt.fixed(e3.fractionalChange * 1e6, 0), "ppm"),
        ),
        detailMetrics = listOf(
          ThermalMetric("Linear α", ThermalFmt.fixed(alphaPerK, 1), "×10⁻⁶ K⁻¹"),
          ThermalMetric("Area 2α", ThermalFmt.fixed(2.0 * alphaPerK, 1), "×10⁻⁶ K⁻¹"),
          ThermalMetric("Volume β ≈ 3α", ThermalFmt.fixed(3.0 * alphaPerK, 1), "×10⁻⁶ K⁻¹"),
          ThermalMetric("ΔT", ThermalFmt.fixed(deltaTK, 1), "K"),
        ),
        visual = ThermalVisualPayload.LineChart(
          xLabel = "Temperature change ΔT (K)",
          yLabel = "Fractional strain (ppm)",
          series = listOf(
            ThermalSeries("1D (α·ΔT)", xs, y1, ThermalSeriesTone.SECONDARY),
            ThermalSeries("2D (2α·ΔT)", xs, y2, ThermalSeriesTone.SUCCESS, dashed = true),
            ThermalSeries("3D (3α·ΔT)", xs, y3, ThermalSeriesTone.PRIMARY),
          ),
          horizontalMarkers = listOf(ThermalHorizontalMarker(0f, "0", ThermalSeriesTone.MUTED)),
          verticalMarkers = listOf(ThermalVerticalMarker(deltaTK.toFloat(), "ΔT", ThermalSeriesTone.WARNING)),
          caption = "Isotropic thermal expansion scales across dimensions in the ratio 1 : 2 : 3 (α : 2α : 3α).",
        ),
        equationReadout = "ΔL/L₀ : ΔA/A₀ : ΔV/V₀ = αΔT : 2αΔT : 3αΔT = 1 : 2 : 3",
      )
    }
    val res = when (conceptId) {
      "T7" -> ThermodynamicsEngine.areaExpansion(initialMeasure, alpha, deltaTK)
      "T8" -> ThermodynamicsEngine.volumeExpansion(initialMeasure, 3.0 * alpha, deltaTK)
      else -> ThermodynamicsEngine.linearExpansion(initialMeasure, alpha, deltaTK)
    }
    val ex = (res as? ThermoResult.Ok)?.value ?: return ThermalFmt.errorOutput((res as ThermoResult.Err).failure.toString())
    val mult = when (conceptId) {
      "T7" -> 2.0
      "T8" -> 3.0
      else -> 1.0
    }
    val unit = when (conceptId) {
      "T7" -> "m²"
      "T8" -> "m³"
      else -> "m"
    }
    val dTSpan = max(50.0, abs(deltaTK) * 1.4)
    val xs = FloatArray(41) { i -> (-dTSpan + 2.0 * dTSpan * i / 40.0).toFloat() }
    val ys = FloatArray(41) { i -> (initialMeasure * mult * alpha * xs[i] * 1e3).toFloat() } // ×10⁻³ units

    return ThermalEvalOutput(
      primaryMetrics = listOf(
        ThermalMetric("ΔMeasure", ThermalFmt.fixed(ex.deltaMeasure * 1e3, 3), "×10⁻³ $unit", highlight = true),
        ThermalMetric("Final", ThermalFmt.fixed(ex.finalMeasure, 5), unit),
        ThermalMetric("Strain Δ/₀", ThermalFmt.fixed(ex.fractionalChange * 1e6, 1), "ppm"),
      ),
      detailMetrics = listOf(
        ThermalMetric("Linear α", ThermalFmt.fixed(alphaPerK, 1), "×10⁻⁶ K⁻¹"),
        ThermalMetric("Effective coeff", ThermalFmt.fixed(mult * alphaPerK, 1), "×10⁻⁶ K⁻¹"),
        ThermalMetric("ΔT", ThermalFmt.fixed(deltaTK, 1), "K"),
        ThermalMetric("Initial measure", ThermalFmt.fixed(initialMeasure, 3), unit),
      ),
      visual = ThermalVisualPayload.LineChart(
        xLabel = "Temperature change ΔT (K)",
        yLabel = "Expansion (×10⁻³ $unit)",
        series = listOf(ThermalSeries("Isotropic ${mult.toInt()}α·ΔT", xs, ys, ThermalSeriesTone.PRIMARY)),
        horizontalMarkers = listOf(ThermalHorizontalMarker(0f, "0", ThermalSeriesTone.MUTED)),
        verticalMarkers = listOf(ThermalVerticalMarker(deltaTK.toFloat(), "ΔT", ThermalSeriesTone.WARNING)),
        caption = "First-order isotropic thermal expansion ΔX / X₀ = ${mult.toInt()} α ΔT.",
      ),
      equationReadout = when (conceptId) {
        "T7" -> "ΔA = 2 α A₀ ΔT = ${ThermalFmt.sci(ex.deltaMeasure, 2)} m²"
        "T8" -> "ΔV = 3 α V₀ ΔT = ${ThermalFmt.sci(ex.deltaMeasure, 2)} m³"
        else -> "ΔL = α L₀ ΔT = ${ThermalFmt.sci(ex.deltaMeasure, 2)} m"
      },
    )
  }

  fun evalAnomalousWater(tempC: Double): ThermalEvalOutput {
    val rhoRes = ThermodynamicsEngine.waterDensityAt1AtmKgPerM3(tempC)
    val rho = (rhoRes as? ThermoResult.Ok)?.value ?: return ThermalFmt.errorOutput((rhoRes as ThermoResult.Err).failure.toString())
    val xs = FloatArray(61) { i -> (i * 0.5).toFloat() } // 0..30 °C
    val ys = FloatArray(61) { i ->
      ((ThermodynamicsEngine.waterDensityAt1AtmKgPerM3(xs[i].toDouble()) as? ThermoResult.Ok)?.value ?: 999.0).toFloat()
    }
    return ThermalEvalOutput(
      primaryMetrics = listOf(
        ThermalMetric("Density ρ", ThermalFmt.fixed(rho, 4), "kg/m³", highlight = true),
        ThermalMetric("Peak T_max", "3.98", "°C"),
        ThermalMetric("Max ρ", "999.975", "kg/m³"),
      ),
      detailMetrics = listOf(
        ThermalMetric("Temperature", ThermalFmt.fixed(tempC, 2), "°C"),
        ThermalMetric("Specific volume", ThermalFmt.fixed(1e3 / rho, 5), "L/kg"),
        ThermalMetric("Expansion sign", if (tempC < 3.98) "Negative (contracts)" else "Positive (expands)"),
        ThermalMetric("Model", "Tanaka/CIPM 1 atm"),
      ),
      visual = ThermalVisualPayload.LineChart(
        xLabel = "Temperature (°C)",
        yLabel = "Water Density ρ (kg/m³)",
        series = listOf(ThermalSeries("ρ(T) at 1 atm", xs, ys, ThermalSeriesTone.PRIMARY)),
        verticalMarkers = listOf(
          ThermalVerticalMarker(3.98f, "3.98°C", ThermalSeriesTone.SUCCESS),
          ThermalVerticalMarker(tempC.toFloat().coerceIn(0f, 30f), "T", ThermalSeriesTone.WARNING),
        ),
        caption = "Liquid water contracts on warming between 0 °C and 3.98 °C, reaching maximum density near 4 °C.",
      ),
      equationReadout = "ρ(T) = a₅ [1 − (T+a₁)²(T+a₂) / (a₃(T+a₄))]  (CIPM)",
    )
  }

  fun evalHeatCapacityAndCalorimetry(
    conceptId: String,
    massAKg: Double,
    cAJPerKgK: Double,
    tAK: Double,
    massBKg: Double,
    cBJPerKgK: Double,
    tBK: Double,
    deltaTK: Double = 20.0,
  ): ThermalEvalOutput {
    if (conceptId == "T10") {
      val qPerKg = cAJPerKgK * deltaTK
      val qTotal = (ThermodynamicsEngine.sensibleHeatJ(massAKg, cAJPerKgK, deltaTK) as? ThermoResult.Ok)?.value
        ?: return ThermalFmt.errorOutput("Invalid specific heat inputs")
      val xs = FloatArray(41) { i -> (i * 2.5).toFloat() } // ΔT = 0..100 K
      val ys = FloatArray(41) { i -> (cAJPerKgK * xs[i] * 1e-3).toFloat() } // kJ/kg
      val ysWater = FloatArray(41) { i -> (4186.0 * xs[i] * 1e-3).toFloat() }
      return ThermalEvalOutput(
        primaryMetrics = listOf(
          ThermalMetric("Specific c", ThermalFmt.fixed(cAJPerKgK, 0), "J/kg·K", highlight = true),
          ThermalMetric("q = Q/m", ThermalFmt.fixed(qPerKg * 1e-3, 2), "kJ/kg"),
          ThermalMetric("Q = mcΔT", ThermalFmt.siEnergy(qTotal)),
        ),
        detailMetrics = listOf(
          ThermalMetric("Mass m (scaling)", ThermalFmt.fixed(massAKg, 2), "kg"),
          ThermalMetric("ΔT", ThermalFmt.fixed(deltaTK, 1), "K"),
          ThermalMetric("Water ref c", "4186", "J/kg·K"),
          ThermalMetric("Ratio c / c_water", ThermalFmt.fixed(cAJPerKgK / 4186.0, 3)),
        ),
        visual = ThermalVisualPayload.LineChart(
          xLabel = "Temperature change ΔT (K)",
          yLabel = "Specific heat q = Q/m (kJ/kg)",
          series = listOf(
            ThermalSeries("Material c=${ThermalFmt.fixed(cAJPerKgK, 0)}", xs, ys, ThermalSeriesTone.PRIMARY, fillToBottom = true),
            ThermalSeries("Liquid water ref", xs, ysWater, ThermalSeriesTone.SECONDARY, dashed = true),
          ),
          verticalMarkers = listOf(ThermalVerticalMarker(deltaTK.toFloat().coerceIn(0f, 100f), "ΔT", ThermalSeriesTone.WARNING)),
          caption = "Intensive material property c = (Q/m)/ΔT is independent of sample mass m.",
        ),
        equationReadout = "c = Q / (m ΔT) = ${ThermalFmt.fixed(cAJPerKgK, 0)} J/(kg·K)",
      )
    }

    if (conceptId == "T11") {
      val capA = massAKg * cAJPerKgK
      val qTotal = (ThermodynamicsEngine.sensibleHeatJ(massAKg, cAJPerKgK, deltaTK) as? ThermoResult.Ok)?.value
        ?: return ThermalFmt.errorOutput("Invalid heat capacity inputs")
      val xs = FloatArray(41) { i -> (0.1 + 4.9 * i / 40.0).toFloat() } // mass 0.1..5.0 kg
      val ys = FloatArray(41) { i -> (xs[i] * cAJPerKgK * 1e-3).toFloat() } // kJ/K
      return ThermalEvalOutput(
        primaryMetrics = listOf(
          ThermalMetric("Capacity C", ThermalFmt.fixed(capA, 1), "J/K", highlight = true),
          ThermalMetric("Q = CΔT", ThermalFmt.siEnergy(qTotal)),
          ThermalMetric("Sample m", ThermalFmt.fixed(massAKg, 2), "kg"),
        ),
        detailMetrics = listOf(
          ThermalMetric("Specific c", ThermalFmt.fixed(cAJPerKgK, 0), "J/kg·K"),
          ThermalMetric("ΔT", ThermalFmt.fixed(deltaTK, 1), "K"),
          ThermalMetric("Property type", "Extensive (C ∝ m)"),
          ThermalMetric("Energy for +1 K", ThermalFmt.siEnergy(capA)),
        ),
        visual = ThermalVisualPayload.LineChart(
          xLabel = "Sample mass m (kg)",
          yLabel = "Heat capacity C = m c (kJ/K)",
          series = listOf(ThermalSeries("C(m) = m·c", xs, ys, ThermalSeriesTone.PRIMARY, fillToBottom = true)),
          verticalMarkers = listOf(ThermalVerticalMarker(massAKg.toFloat(), "m", ThermalSeriesTone.WARNING)),
          caption = "Extensive thermal inertia C = m c scales linearly with sample mass m.",
        ),
        equationReadout = "C = m c = Q / ΔT = ${ThermalFmt.fixed(capA, 1)} J/K",
      )
    }

    // T12 Calorimetry (preserved behavior)
    val capA = massAKg * cAJPerKgK
    val capB = massBKg * cBJPerKgK
    val tfRes = ThermodynamicsEngine.calorimetryEquilibriumTempK(
      listOf(
        CalorimetryBody(massAKg, cAJPerKgK, tAK),
        CalorimetryBody(massBKg, cBJPerKgK, tBK),
      ),
    )
    val tFinal = (tfRes as? ThermoResult.Ok)?.value ?: return ThermalFmt.errorOutput((tfRes as ThermoResult.Err).failure.toString())
    val qExchanged = capA * (tFinal - tAK)
    return ThermalEvalOutput(
      primaryMetrics = listOf(
        ThermalMetric("T_final", ThermalFmt.fixed(tFinal, 2), "K", highlight = true),
        ThermalMetric("C_A = m_A c_A", ThermalFmt.fixed(capA, 1), "J/K"),
        ThermalMetric("Q exchanged", ThermalFmt.siEnergy(abs(qExchanged))),
      ),
      detailMetrics = listOf(
        ThermalMetric("Equilibrium T_f", ThermalFmt.fixed(tFinal, 2), "K"),
        ThermalMetric("C_B = m_B c_B", ThermalFmt.fixed(capB, 1), "J/K"),
        ThermalMetric("Total C_A + C_B", ThermalFmt.fixed(capA + capB, 1), "J/K"),
        ThermalMetric("ΔT_A = T_f − T_A", ThermalFmt.fixed(tFinal - tAK, 2), "K"),
      ),
      visual = ThermalVisualPayload.BarChart(
        yLabel = "Temperature (K)",
        bars = listOf(
          ThermalBarItem("Initial A", tAK.toFloat(), "${ThermalFmt.fixed(tAK, 1)} K", ThermalSeriesTone.SECONDARY),
          ThermalBarItem("Final T_f", tFinal.toFloat(), "${ThermalFmt.fixed(tFinal, 1)} K", ThermalSeriesTone.SUCCESS),
          ThermalBarItem("Initial B", tBK.toFloat(), "${ThermalFmt.fixed(tBK, 1)} K", ThermalSeriesTone.WARNING),
        ),
        includeZeroBaseline = false,
        caption = "Adiabatic mixing conserves enthalpy: m_A c_A (T_f − T_A) + m_B c_B (T_f − T_B) = 0.",
      ),
      equationReadout = "T_f = (C_A T_A + C_B T_B) / (C_A + C_B) = ${ThermalFmt.fixed(tFinal, 2)} K",
    )
  }

  fun evalLatentAndPhase(
    conceptId: String,
    massKg: Double,
    latentKJPerKg: Double,
    tempK: Double,
  ): ThermalEvalOutput {
    val lSI = latentKJPerKg * 1e3
    val qLat = (ThermodynamicsEngine.latentHeatJ(massKg, lSI) as? ThermoResult.Ok)?.value ?: return ThermalFmt.errorOutput("Invalid latent heat inputs")
    val dS = (ThermodynamicsEngine.phaseTransitionEntropyJPerK(massKg, lSI, tempK) as? ThermoResult.Ok)?.value ?: 0.0
    // Build synchronized heating curve: T13 uses H2O melting + adjustable L_vap;
    // T14 synchronizes both transition temperature T_trans and latent heat L directly to the curve
    // without clamping above H2O's 0 °C (273.15 K) ice-melt reference plateau.
    val cIce = 2090.0
    val cWater = 4186.0
    val cSteam = 2010.0
    val lFus = 334_000.0
    val lVap = lSI
    if (conceptId == "T14" && (!tempK.isFinite() || tempK <= 273.15)) {
      val tLabel = if (tempK.isFinite()) "${ThermalFmt.fixed(tempK, 2)} K (${ThermalFmt.fixed(tempK - 273.15, 2)} °C)" else tempK.toString()
      return ThermalFmt.errorOutput(
        "T14 requires transition temperature > 273.15 K (0 °C H₂O melting reference); got $tLabel.",
      )
    }
    val tBoilC = if (conceptId == "T14") tempK - 273.15 else 100.0
    val q1 = massKg * cIce * 20.0
    val q2 = q1 + massKg * lFus
    val q3 = q2 + massKg * cWater * tBoilC
    val q4 = q3 + massKg * lVap
    val q5 = q4 + massKg * cSteam * 20.0
    val xs = floatArrayOf(0f, (q1 / 1e3).toFloat(), (q2 / 1e3).toFloat(), (q3 / 1e3).toFloat(), (q4 / 1e3).toFloat(), (q5 / 1e3).toFloat())
    val ys = floatArrayOf(-20f, 0f, 0f, tBoilC.toFloat(), tBoilC.toFloat(), (tBoilC + 20.0).toFloat())
    val dPdT = (ThermodynamicsEngine.clausiusClapeyronSlope(qLat, tempK, deltaVolumeM3 = max(1e-4, massKg * 1.67)) as? ThermoResult.Ok)?.value ?: 0.0
    if (conceptId == "T13") {
      val qIce = massKg * lFus
      val qWaterVap = massKg * 2_260_000.0
      return ThermalEvalOutput(
        primaryMetrics = listOf(
          ThermalMetric("Latent Q = mL", ThermalFmt.siEnergy(qLat), highlight = true),
          ThermalMetric("Specific L", ThermalFmt.fixed(latentKJPerKg, 0), "kJ/kg"),
          ThermalMetric("ΔS = Q/T", ThermalFmt.fixed(dS, 1), "J/K"),
        ),
        detailMetrics = listOf(
          ThermalMetric("Mass m", ThermalFmt.fixed(massKg, 2), "kg"),
          ThermalMetric("Transition T", ThermalFmt.fixed(tempK, 2), "K"),
          ThermalMetric("H₂O fusion Q", ThermalFmt.siEnergy(qIce)),
          ThermalMetric("H₂O boil Q", ThermalFmt.siEnergy(qWaterVap)),
        ),
        visual = ThermalVisualPayload.BarChart(
          yLabel = "Latent Energy Q = mL (kJ)",
          bars = listOf(
            ThermalBarItem("Ice melt", (qIce * 1e-3).toFloat(), ThermalFmt.siEnergy(qIce), ThermalSeriesTone.SECONDARY),
            ThermalBarItem("Selected L", (qLat * 1e-3).toFloat(), ThermalFmt.siEnergy(qLat), ThermalSeriesTone.PRIMARY),
            ThermalBarItem("Water boil", (qWaterVap * 1e-3).toFloat(), ThermalFmt.siEnergy(qWaterVap), ThermalSeriesTone.WARNING),
          ),
          caption = "Isothermal latent energy absorbed or released at constant temperature (compared to H₂O fusion and vaporization).",
        ),
        equationReadout = "Q = m L = ${ThermalFmt.siEnergy(qLat)}  |  ΔS = mL/T = ${ThermalFmt.fixed(dS, 1)} J/K",
      )
    }

    val hMarkers = buildList {
      add(ThermalHorizontalMarker(0f, "H₂O melt 0°C (ref)", ThermalSeriesTone.SECONDARY))
      add(ThermalHorizontalMarker(tBoilC.toFloat(), "Trans ${ThermalFmt.fixed(tBoilC, 1)}°C", ThermalSeriesTone.WARNING))
      if (abs(tBoilC - 100.0) > 1.0) {
        add(ThermalHorizontalMarker(100f, "H₂O boil 100°C (ref)", ThermalSeriesTone.MUTED))
      }
    }

    return ThermalEvalOutput(
      primaryMetrics = listOf(
        ThermalMetric("Latent Q = mL", ThermalFmt.siEnergy(qLat), highlight = true),
        ThermalMetric("ΔS = Q/T", ThermalFmt.fixed(dS, 1), "J/K"),
        ThermalMetric("dP/dT (CC)", ThermalFmt.fixed(dPdT / 1e3, 2), "kPa/K"),
      ),
      detailMetrics = listOf(
        ThermalMetric("Mass m", ThermalFmt.fixed(massKg, 2), "kg"),
        ThermalMetric("Specific L", ThermalFmt.fixed(latentKJPerKg, 0), "kJ/kg"),
        ThermalMetric("Transition T", ThermalFmt.fixed(tempK, 2), "K"),
        ThermalMetric("Total −20→${ThermalFmt.fixed(tBoilC + 20.0, 1)}°C", ThermalFmt.siEnergy(q5)),
      ),
      visual = ThermalVisualPayload.LineChart(
        xLabel = "Heat added Q (kJ)",
        yLabel = "Temperature (°C)",
        series = listOf(ThermalSeries("Heating curve", xs, ys, ThermalSeriesTone.PRIMARY)),
        horizontalMarkers = hMarkers,
        caption = "Selected plateau is placed directly at T_trans = ${ThermalFmt.fixed(tBoilC, 1)} °C (${ThermalFmt.fixed(tempK, 1)} K) with L = ${ThermalFmt.fixed(latentKJPerKg, 0)} kJ/kg; H₂O reference: melt 0 °C (334 kJ/kg), boil 100 °C (2260 kJ/kg).",
      ),
      equationReadout = "dP/dT = ΔH / (T ΔV) = ${ThermalFmt.fixed(dPdT / 1e3, 2)} kPa/K  |  ΔS = mL/T",
    )
  }

  fun evalThermalStress(
    youngGPa: Double,
    alphaPerK: Double,
    deltaTK: Double,
    areaCm2: Double,
  ): ThermalEvalOutput {
    val ePa = youngGPa * 1e9
    val alpha = alphaPerK * 1e-6
    val areaM2 = areaCm2 * 1e-4
    val res = ThermodynamicsEngine.thermalStress(ePa, alpha, deltaTK, areaM2)
    val ts = (res as? ThermoResult.Ok)?.value ?: return ThermalFmt.errorOutput((res as ThermoResult.Err).failure.toString())
    val span = max(60.0, abs(deltaTK) * 1.4)
    val xs = FloatArray(41) { i -> (-span + 2.0 * span * i / 40.0).toFloat() }
    val ys = FloatArray(41) { i -> (-ePa * alpha * xs[i] * 1e-6).toFloat() } // MPa
    return ThermalEvalOutput(
      primaryMetrics = listOf(
        ThermalMetric("Stress σ", ThermalFmt.fixed(ts.stressPa * 1e-6, 1), "MPa", highlight = true),
        ThermalMetric("Force F", ThermalFmt.fixed((ts.forceN ?: 0.0) * 1e-3, 1), "kN"),
        ThermalMetric("Free strain", ThermalFmt.fixed(ts.unconstrainedStrain * 1e6, 0), "ppm"),
      ),
      detailMetrics = listOf(
        ThermalMetric("Young's E", ThermalFmt.fixed(youngGPa, 0), "GPa"),
        ThermalMetric("Thermal α", ThermalFmt.fixed(alphaPerK, 1), "×10⁻⁶ K⁻¹"),
        ThermalMetric("Stress regime", if (ts.stressPa < 0.0) "Compressive" else if (ts.stressPa > 0.0) "Tensile" else "Unstressed"),
        ThermalMetric("Cross-section", ThermalFmt.fixed(areaCm2, 1), "cm²"),
      ),
      visual = ThermalVisualPayload.LineChart(
        xLabel = "Temperature change ΔT (K)",
        yLabel = "Axial stress σ (MPa)",
        series = listOf(ThermalSeries("σ = −E α ΔT", xs, ys, ThermalSeriesTone.WARNING)),
        horizontalMarkers = listOf(ThermalHorizontalMarker(0f, "Neutral", ThermalSeriesTone.MUTED)),
        verticalMarkers = listOf(ThermalVerticalMarker(deltaTK.toFloat(), "ΔT", ThermalSeriesTone.PRIMARY)),
        caption = "Fixed-end heating induces compressive stress (σ < 0); cooling induces tensile stress (σ > 0).",
      ),
      equationReadout = "σ = −E α ΔT = ${ThermalFmt.fixed(ts.stressPa * 1e-6, 1)} MPa",
    )
  }
}
