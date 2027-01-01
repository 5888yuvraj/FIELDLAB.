package com.example.physics.thermal

import com.example.physics.foundations.PhysicalConstants
import com.example.physics.thermodynamics.GasComponent
import com.example.physics.thermodynamics.IdealGasSpec
import com.example.physics.thermodynamics.ThermoResult
import com.example.physics.thermodynamics.ThermodynamicState
import com.example.physics.thermodynamics.ThermodynamicsEngine
import com.example.physics.thermodynamics.VanDerWaalsParams
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Pure-Kotlin facade covering Branch T Group T-C (**T31–T50**: Kinetic theory and ideal/real gases).
 * Delegates all core calculations directly to [ThermodynamicsEngine].
 */
object ThermalKineticGasFacade {

  private val R = PhysicalConstants.MOLAR_GAS_CONSTANT_R
  private val KB = PhysicalConstants.BOLTZMANN_CONSTANT_KB
  private val NA = PhysicalConstants.AVOGADRO_CONSTANT_NA

  fun evalKineticSpeeds(
    conceptId: String,
    temperatureK: Double,
    molarMassGPerMol: Double,
    pressureKPa: Double,
    collisionDiameterPm: Double,
    degreesOfFreedom: Double,
  ): ThermalEvalOutput {
    val molarMassKg = molarMassGPerMol * 1e-3
    val mMolecule = molarMassKg / NA
    val pPa = pressureKPa * 1e3
    val dM = collisionDiameterPm * 1e-12
    val sigmaM2 = PI * dM * dM

    val res = ThermodynamicsEngine.kineticTheorySummary(
      molecularMassKg = mMolecule,
      temperatureK = temperatureK,
      pressurePa = pPa,
      collisionCrossSectionM2 = sigmaM2,
    )
    val kt = (res as? ThermoResult.Ok)?.value ?: return ThermalFmt.errorOutput((res as ThermoResult.Err).failure.toString())

    val vMax = kt.rmsSpeedMPerS * 2.5
    val count = 80
    val xs = FloatArray(count)
    val ys = FloatArray(count)
    val factor = 4.0 * PI * (mMolecule / (2.0 * PI * KB * temperatureK)).pow(1.5)
    for (i in 0 until count) {
      val v = vMax * i / (count - 1.0)
      xs[i] = v.toFloat()
      val fv = factor * v * v * exp(-mMolecule * v * v / (2.0 * KB * temperatureK))
      ys[i] = (fv * 1e3).toFloat() // probability density per (km/s)
    }
    val uPerMol = 0.5 * degreesOfFreedom * R * temperatureK
    val cvPerMol = 0.5 * degreesOfFreedom * R

    if (conceptId == "T31") {
      val tXs = FloatArray(51) { i -> (100.0 + 1400.0 * i / 50.0).toFloat() }
      val vRmsYs = FloatArray(51) { i -> sqrt(3.0 * R * tXs[i] / molarMassKg).toFloat() }
      val vMeanYs = FloatArray(51) { i -> sqrt(8.0 * R * tXs[i] / (PI * molarMassKg)).toFloat() }
      val vPYs = FloatArray(51) { i -> sqrt(2.0 * R * tXs[i] / molarMassKg).toFloat() }
      return ThermalEvalOutput(
        primaryMetrics = listOf(
          ThermalMetric("v_rms", ThermalFmt.fixed(kt.rmsSpeedMPerS, 1), "m/s", highlight = true),
          ThermalMetric("⟨K⟩ / mol.", ThermalFmt.sci(kt.meanMolecularKineticEnergyJ, 2), "J"),
          ThermalMetric("λ / d ratio", ThermalFmt.fixed((kt.meanFreePathM ?: 0.0) / dM, 0)),
        ),
        detailMetrics = listOf(
          ThermalMetric("Number density n", ThermalFmt.sci(kt.numberDensityM3, 2), "m⁻³"),
          ThermalMetric("Speed ratio v_p:⟨v⟩:v_rms", "1 : 1.128 : 1.225"),
          ThermalMetric("Molar mass M", ThermalFmt.fixed(molarMassGPerMol, 1), "g/mol"),
          ThermalMetric("Mean free path λ", ThermalFmt.sci(kt.meanFreePathM ?: 0.0, 2), "m"),
        ),
        visual = ThermalVisualPayload.LineChart(
          xLabel = "Temperature T (K)",
          yLabel = "Characteristic speed (m/s)",
          series = listOf(
            ThermalSeries("v_rms = √(3RT/M)", tXs, vRmsYs, ThermalSeriesTone.WARNING),
            ThermalSeries("⟨v⟩ = √(8RT/πM)", tXs, vMeanYs, ThermalSeriesTone.SECONDARY),
            ThermalSeries("v_p = √(2RT/M)", tXs, vPYs, ThermalSeriesTone.SUCCESS, dashed = true),
          ),
          verticalMarkers = listOf(ThermalVerticalMarker(temperatureK.toFloat(), "T", ThermalSeriesTone.PRIMARY)),
          caption = "Kinetic theory links macroscopic temperature to molecular speeds scaling as √(T/M).",
        ),
        equationReadout = "v_rms = √(3 k_B T / m) = ${ThermalFmt.fixed(kt.rmsSpeedMPerS, 1)} m/s",
      )
    }

    if (conceptId == "T33") {
      val vMin = 100.0
      val vMaxPlot = max(1200.0, kt.rmsSpeedMPerS * 1.6)
      val vXs = FloatArray(51) { i -> (vMin + (vMaxPlot - vMin) * i / 50.0).toFloat() }
      val pYs = FloatArray(51) { i -> ((1.0 / 3.0) * kt.numberDensityM3 * mMolecule * vXs[i] * vXs[i] * 1e-3).toFloat() }
      return ThermalEvalOutput(
        primaryMetrics = listOf(
          ThermalMetric("Pressure P", ThermalFmt.siPressure(pPa), highlight = true),
          ThermalMetric("⟨v²⟩", ThermalFmt.sci(kt.rmsSpeedMPerS * kt.rmsSpeedMPerS, 2), "m²/s²"),
          ThermalMetric("Density ρ_m", ThermalFmt.fixed(kt.numberDensityM3 * mMolecule, 3), "kg/m³"),
        ),
        detailMetrics = listOf(
          ThermalMetric("Number density n", ThermalFmt.sci(kt.numberDensityM3, 2), "m⁻³"),
          ThermalMetric("Molecular mass m", ThermalFmt.sci(mMolecule, 2), "kg"),
          ThermalMetric("Check (1/3)nm⟨v²⟩", ThermalFmt.siPressure((1.0 / 3.0) * kt.numberDensityM3 * mMolecule * kt.rmsSpeedMPerS * kt.rmsSpeedMPerS)),
          ThermalMetric("Molar mass M", ThermalFmt.fixed(molarMassGPerMol, 1), "g/mol"),
        ),
        visual = ThermalVisualPayload.LineChart(
          xLabel = "RMS speed v_rms (m/s)",
          yLabel = "Kinetic pressure P (kPa)",
          series = listOf(ThermalSeries("P = (1/3) n m v_rms²", vXs, pYs, ThermalSeriesTone.PRIMARY, fillToBottom = true)),
          verticalMarkers = listOf(ThermalVerticalMarker(kt.rmsSpeedMPerS.toFloat(), "v_rms", ThermalSeriesTone.WARNING)),
          caption = "Elastic wall collisions transfer momentum proportional to molecular number density and mean squared speed.",
        ),
        equationReadout = "P = (1/3) n m ⟨v²⟩ = ${ThermalFmt.siPressure(pPa)}",
      )
    }

    if (conceptId == "T36") {
      val fTrans = 3.0
      val fRot = (degreesOfFreedom - 3.0).coerceIn(0.0, 2.0)
      val fVib = (degreesOfFreedom - 5.0).coerceAtLeast(0.0)
      val halfRT = 0.5 * R * temperatureK
      return ThermalEvalOutput(
        primaryMetrics = listOf(
          ThermalMetric("Per DOF ½RT", ThermalFmt.siEnergy(halfRT), highlight = true),
          ThermalMetric("Total U_m", ThermalFmt.siEnergy(uPerMol)),
          ThermalMetric("Active f", ThermalFmt.fixed(degreesOfFreedom, 0)),
        ),
        detailMetrics = listOf(
          ThermalMetric("Translational (3)", ThermalFmt.siEnergy(fTrans * halfRT)),
          ThermalMetric("Rotational (${ThermalFmt.fixed(fRot, 0)})", ThermalFmt.siEnergy(fRot * halfRT)),
          ThermalMetric("Vibrational (${ThermalFmt.fixed(fVib, 0)})", ThermalFmt.siEnergy(fVib * halfRT)),
          ThermalMetric("C_V,m = (f/2)R", ThermalFmt.fixed(cvPerMol, 2), "J/mol·K"),
        ),
        visual = ThermalVisualPayload.BarChart(
          yLabel = "Molar Energy Share (kJ/mol)",
          bars = listOf(
            ThermalBarItem("Trans (3)", (fTrans * halfRT * 1e-3).toFloat(), ThermalFmt.siEnergy(fTrans * halfRT), ThermalSeriesTone.PRIMARY),
            ThermalBarItem("Rot (${ThermalFmt.fixed(fRot, 0)})", (fRot * halfRT * 1e-3).toFloat(), ThermalFmt.siEnergy(fRot * halfRT), ThermalSeriesTone.SECONDARY),
            ThermalBarItem("Vib (${ThermalFmt.fixed(fVib, 0)})", (fVib * halfRT * 1e-3).toFloat(), ThermalFmt.siEnergy(fVib * halfRT), ThermalSeriesTone.WARNING),
          ),
          caption = "Equipartition assigns (1/2) R T per mole to each active quadratic degree of freedom.",
        ),
        equationReadout = "U_m = f · (½ R T) = ${ThermalFmt.siEnergy(uPerMol)}",
      )
    }

    val fvAtVp = factor * kt.mostProbableSpeedMPerS * kt.mostProbableSpeedMPerS *
      exp(-mMolecule * kt.mostProbableSpeedMPerS * kt.mostProbableSpeedMPerS / (2.0 * KB * temperatureK)) * 1e3
    val primary = when (conceptId) {
      "T34" -> listOf(
        ThermalMetric("⟨K⟩ / molecule", ThermalFmt.sci(kt.meanMolecularKineticEnergyJ, 2), "J", highlight = true),
        ThermalMetric("U (1 mol)", ThermalFmt.siEnergy(uPerMol)),
        ThermalMetric("v_rms", ThermalFmt.fixed(kt.rmsSpeedMPerS, 1), "m/s"),
      )
      "T35" -> listOf(
        ThermalMetric("DOF f", ThermalFmt.fixed(degreesOfFreedom, 0), highlight = true),
        ThermalMetric("C_V,m", ThermalFmt.fixed(cvPerMol, 2), "J/mol·K"),
        ThermalMetric("γ = C_P/C_V", ThermalFmt.fixed(1.0 + 2.0 / degreesOfFreedom, 3)),
      )
      "T38" -> listOf(
        ThermalMetric("v_rms", ThermalFmt.fixed(kt.rmsSpeedMPerS, 1), "m/s", highlight = true),
        ThermalMetric("v_rms² = ⟨v²⟩", ThermalFmt.sci(kt.rmsSpeedMPerS * kt.rmsSpeedMPerS, 2), "m²/s²"),
        ThermalMetric("v_rms / v_p", ThermalFmt.fixed(kt.rmsSpeedMPerS / kt.mostProbableSpeedMPerS, 3)),
      )
      "T39" -> listOf(
        ThermalMetric("⟨v⟩", ThermalFmt.fixed(kt.meanSpeedMPerS, 1), "m/s", highlight = true),
        ThermalMetric("⟨v⟩ / v_p", ThermalFmt.fixed(kt.meanSpeedMPerS / kt.mostProbableSpeedMPerS, 3)),
        ThermalMetric("Mean flux ¼n⟨v⟩", ThermalFmt.sci(0.25 * kt.numberDensityM3 * kt.meanSpeedMPerS, 2), "m⁻²s⁻¹"),
      )
      "T40" -> listOf(
        ThermalMetric("v_p", ThermalFmt.fixed(kt.mostProbableSpeedMPerS, 1), "m/s", highlight = true),
        ThermalMetric("Peak f(v_p)", ThermalFmt.fixed(fvAtVp, 3), "×10⁻³ s/m"),
        ThermalMetric("⟨v⟩ / v_p", ThermalFmt.fixed(kt.meanSpeedMPerS / kt.mostProbableSpeedMPerS, 3)),
      )
      "T41" -> listOf(
        ThermalMetric("Mean free λ", ThermalFmt.sci(kt.meanFreePathM ?: 0.0, 2), "m", highlight = true),
        ThermalMetric("Collision f", ThermalFmt.sci(kt.collisionFrequencyHz ?: 0.0, 2), "Hz"),
        ThermalMetric("Number n", ThermalFmt.sci(kt.numberDensityM3, 2), "m⁻³"),
      )
      "T42" -> listOf(
        ThermalMetric("Collision f", ThermalFmt.sci(kt.collisionFrequencyHz ?: 0.0, 2), "Hz", highlight = true),
        ThermalMetric("Mean free λ", ThermalFmt.sci(kt.meanFreePathM ?: 0.0, 2), "m"),
        ThermalMetric("⟨v⟩", ThermalFmt.fixed(kt.meanSpeedMPerS, 1), "m/s"),
      )
      else -> listOf(
        ThermalMetric("v_rms", ThermalFmt.fixed(kt.rmsSpeedMPerS, 1), "m/s", highlight = true),
        ThermalMetric("⟨v⟩", ThermalFmt.fixed(kt.meanSpeedMPerS, 1), "m/s"),
        ThermalMetric("v_p", ThermalFmt.fixed(kt.mostProbableSpeedMPerS, 1), "m/s"),
      )
    }
    val markers = when (conceptId) {
      "T38" -> listOf(ThermalVerticalMarker(kt.rmsSpeedMPerS.toFloat(), "v_rms = √(3RT/M)", ThermalSeriesTone.WARNING))
      "T39" -> listOf(ThermalVerticalMarker(kt.meanSpeedMPerS.toFloat(), "⟨v⟩ = √(8RT/πM)", ThermalSeriesTone.SECONDARY))
      "T40" -> listOf(ThermalVerticalMarker(kt.mostProbableSpeedMPerS.toFloat(), "v_p = √(2RT/M)", ThermalSeriesTone.SUCCESS))
      else -> listOf(
        ThermalVerticalMarker(kt.mostProbableSpeedMPerS.toFloat(), "v_p", ThermalSeriesTone.SUCCESS),
        ThermalVerticalMarker(kt.meanSpeedMPerS.toFloat(), "⟨v⟩", ThermalSeriesTone.SECONDARY),
        ThermalVerticalMarker(kt.rmsSpeedMPerS.toFloat(), "v_rms", ThermalSeriesTone.WARNING),
      )
    }
    val eq = when (conceptId) {
      "T34" -> "⟨K_trans⟩ = (3/2) k_B T = ${ThermalFmt.sci(kt.meanMolecularKineticEnergyJ, 2)} J"
      "T35" -> "C_V,m = (f/2) R,  γ = 1 + 2/f = ${ThermalFmt.fixed(1.0 + 2.0 / degreesOfFreedom, 3)}"
      "T38" -> "v_rms = √(3 R T / M) = ${ThermalFmt.fixed(kt.rmsSpeedMPerS, 1)} m/s"
      "T39" -> "⟨v⟩ = √(8 R T / π M) = ${ThermalFmt.fixed(kt.meanSpeedMPerS, 1)} m/s"
      "T40" -> "v_p = √(2 R T / M) = ${ThermalFmt.fixed(kt.mostProbableSpeedMPerS, 1)} m/s"
      "T41" -> "λ = 1 / (√2 n σ) = ${ThermalFmt.sci(kt.meanFreePathM ?: 0.0, 2)} m"
      "T42" -> "z = √2 n σ ⟨v⟩ = ${ThermalFmt.sci(kt.collisionFrequencyHz ?: 0.0, 2)} Hz"
      else -> "v_p : ⟨v⟩ : v_rms = √2 : √(8/π) : √3"
    }
    return ThermalEvalOutput(
      primaryMetrics = primary,
      detailMetrics = listOf(
        ThermalMetric("Number density n", ThermalFmt.sci(kt.numberDensityM3, 2), "m⁻³"),
        ThermalMetric("Molar mass M", ThermalFmt.fixed(molarMassGPerMol, 1), "g/mol"),
        ThermalMetric("Mean free path λ", ThermalFmt.sci(kt.meanFreePathM ?: 0.0, 2), "m"),
        ThermalMetric("Collision rate z", ThermalFmt.sci(kt.collisionFrequencyHz ?: 0.0, 2), "Hz"),
        ThermalMetric("Mean trans KE", ThermalFmt.sci(kt.meanMolecularKineticEnergyJ, 2), "J"),
        ThermalMetric("Collision diameter d", ThermalFmt.fixed(collisionDiameterPm, 0), "pm"),
      ),
      visual = ThermalVisualPayload.LineChart(
        xLabel = "Molecular speed v (m/s)",
        yLabel = "f(v) (×10⁻³ s/m)",
        series = listOf(ThermalSeries("Maxwell–Boltzmann f(v)", xs, ys, ThermalSeriesTone.PRIMARY, fillToBottom = true)),
        verticalMarkers = markers,
        caption = when (conceptId) {
          "T38" -> "RMS speed v_rms characterizes mean translational kinetic energy (⟨K⟩ = ½ m v_rms²)."
          "T39" -> "Mean speed ⟨v⟩ governs effusion and collision rate across a surface (¼ n ⟨v⟩)."
          "T40" -> "Most probable speed v_p locates the peak df(v)/dv = 0 of the 3D Maxwell–Boltzmann PDF."
          else -> "Maxwell–Boltzmann speed PDF showing v_p < ⟨v⟩ < v_rms scaling with √(T/M)."
        },
      ),
      equationReadout = eq,
    )
  }

  fun evalIdealGasLaws(
    conceptId: String,
    moles: Double,
    temperatureK: Double,
    volumeLiters: Double,
  ): ThermalEvalOutput {
    val vM3 = volumeLiters * 1e-3
    val pRes = ThermodynamicsEngine.idealGasPressurePa(moles, temperatureK, vM3)
    val pPa = (pRes as? ThermoResult.Ok)?.value ?: return ThermalFmt.errorOutput((pRes as ThermoResult.Err).failure.toString())

    val visual = when (conceptId) {
      "T43" -> { // Avogadro: V vs n at fixed P, T
        val xs = FloatArray(41) { i -> (0.2 + 4.8 * i / 40.0).toFloat() }
        val ys = FloatArray(41) { i -> (xs[i] * R * temperatureK / pPa * 1e3).toFloat() }
        ThermalVisualPayload.LineChart(
          xLabel = "Moles n (mol)",
          yLabel = "Volume V (L)",
          series = listOf(ThermalSeries("V(n) at fixed P,T", xs, ys, ThermalSeriesTone.PRIMARY, fillToBottom = true)),
          verticalMarkers = listOf(ThermalVerticalMarker(moles.toFloat(), "n", ThermalSeriesTone.WARNING)),
          caption = "Avogadro's law: molar volume V/n = RT/P stays constant at fixed T and P.",
        )
      }
      "T45" -> { // Charles: V vs T at fixed P, n
        val xs = FloatArray(41) { i -> (100.0 + 700.0 * i / 40.0).toFloat() }
        val ys = FloatArray(41) { i -> (moles * R * xs[i] / pPa * 1e3).toFloat() }
        ThermalVisualPayload.LineChart(
          xLabel = "Temperature T (K)",
          yLabel = "Volume V (L)",
          series = listOf(ThermalSeries("V(T) at fixed P,n", xs, ys, ThermalSeriesTone.PRIMARY, fillToBottom = true)),
          verticalMarkers = listOf(ThermalVerticalMarker(temperatureK.toFloat(), "T", ThermalSeriesTone.WARNING)),
          caption = "Charles's law: volume scales linearly with absolute temperature T at constant pressure.",
        )
      }
      "T46" -> { // Gay-Lussac: P vs T at fixed V, n
        val xs = FloatArray(41) { i -> (100.0 + 700.0 * i / 40.0).toFloat() }
        val ys = FloatArray(41) { i -> (moles * R * xs[i] / vM3 * 1e-3).toFloat() }
        ThermalVisualPayload.LineChart(
          xLabel = "Temperature T (K)",
          yLabel = "Pressure P (kPa)",
          series = listOf(ThermalSeries("P(T) at fixed V,n", xs, ys, ThermalSeriesTone.PRIMARY, fillToBottom = true)),
          verticalMarkers = listOf(ThermalVerticalMarker(temperatureK.toFloat(), "T", ThermalSeriesTone.WARNING)),
          caption = "Gay-Lussac's law: pressure scales linearly with absolute temperature T at constant volume.",
        )
      }
      "T32" -> { // Ideal gas equation of state: family of isotherms across (V, T)
        val xs = FloatArray(51) { i -> (2.0 + 48.0 * i / 50.0).toFloat() }
        val ysLow = FloatArray(51) { i -> (moles * R * (temperatureK * 0.75) / (xs[i] * 1e-3) * 1e-3).toFloat() }
        val ysCur = FloatArray(51) { i -> (moles * R * temperatureK / (xs[i] * 1e-3) * 1e-3).toFloat() }
        val ysHigh = FloatArray(51) { i -> (moles * R * (temperatureK * 1.25) / (xs[i] * 1e-3) * 1e-3).toFloat() }
        ThermalVisualPayload.LineChart(
          xLabel = "Volume V (L)",
          yLabel = "Pressure P (kPa)",
          series = listOf(
            ThermalSeries("0.75T", xs, ysLow, ThermalSeriesTone.MUTED, dashed = true),
            ThermalSeries("T = ${ThermalFmt.fixed(temperatureK, 0)} K", xs, ysCur, ThermalSeriesTone.PRIMARY, fillToBottom = true),
            ThermalSeries("1.25T", xs, ysHigh, ThermalSeriesTone.SECONDARY, dashed = true),
          ),
          verticalMarkers = listOf(ThermalVerticalMarker(volumeLiters.toFloat(), "V", ThermalSeriesTone.WARNING)),
          caption = "Ideal-gas equation of state P(V, T, n) = n R T / V mapped across a family of isotherms.",
        )
      }
      else -> { // T44 Boyle: P vs V isotherm (preserved)
        val xs = FloatArray(51) { i -> (2.0 + 48.0 * i / 50.0).toFloat() }
        val ys = FloatArray(51) { i -> (moles * R * temperatureK / (xs[i] * 1e-3) * 1e-3).toFloat() }
        val ysHot = FloatArray(51) { i -> (moles * R * (temperatureK * 1.25) / (xs[i] * 1e-3) * 1e-3).toFloat() }
        ThermalVisualPayload.LineChart(
          xLabel = "Volume V (L)",
          yLabel = "Pressure P (kPa)",
          series = listOf(
            ThermalSeries("T = ${ThermalFmt.fixed(temperatureK, 0)} K", xs, ys, ThermalSeriesTone.PRIMARY, fillToBottom = true),
            ThermalSeries("1.25T", xs, ysHot, ThermalSeriesTone.SECONDARY, dashed = true),
          ),
          verticalMarkers = listOf(ThermalVerticalMarker(volumeLiters.toFloat(), "V", ThermalSeriesTone.WARNING)),
          caption = "Boyle's hyperbolic isotherm P V = n R T.",
        )
      }
    }
    val molarVolL = volumeLiters / moles
    return ThermalEvalOutput(
      primaryMetrics = listOf(
        ThermalMetric("Pressure P", ThermalFmt.siPressure(pPa), highlight = true),
        ThermalMetric("Molar vol V_m", ThermalFmt.fixed(molarVolL, 2), "L/mol"),
        if (conceptId == "T32") ThermalMetric("PV / (nRT)", ThermalFmt.fixed(pPa * vM3 / (moles * R * temperatureK), 3))
        else ThermalMetric("P·V", ThermalFmt.siEnergy(pPa * vM3)),
      ),
      detailMetrics = listOf(
        ThermalMetric("Moles n", ThermalFmt.fixed(moles, 2), "mol"),
        ThermalMetric("Temperature T", ThermalFmt.fixed(temperatureK, 1), "K"),
        ThermalMetric("Volume V", ThermalFmt.fixed(volumeLiters, 2), "L"),
        ThermalMetric("Number N", ThermalFmt.sci(moles * NA, 2)),
      ),
      visual = visual,
      equationReadout = when (conceptId) {
        "T43" -> "V / n = R T / P = ${ThermalFmt.fixed(molarVolL, 2)} L/mol"
        "T44" -> "P · V = const = ${ThermalFmt.siEnergy(pPa * vM3)}"
        "T45" -> "V / T = n R / P = ${ThermalFmt.fixed(volumeLiters / temperatureK, 4)} L/K"
        "T46" -> "P / T = n R / V = ${ThermalFmt.fixed(pPa / temperatureK, 1)} Pa/K"
        else -> "P V = n R T  →  P = ${ThermalFmt.siPressure(pPa)}"
      },
    )
  }

  fun evalDaltonMixture(
    n1: Double,
    n2: Double,
    n3: Double,
    volumeLiters: Double,
    temperatureK: Double,
  ): ThermalEvalOutput {
    val comps = listOf(
      GasComponent(n1, "N₂"),
      GasComponent(n2, "O₂"),
      GasComponent(n3, "Ar"),
    ).filter { it.moles > 0.0 }
    val res = ThermodynamicsEngine.daltonMixture(comps, volumeLiters * 1e-3, temperatureK)
    val mix = (res as? ThermoResult.Ok)?.value ?: return ThermalFmt.errorOutput((res as ThermoResult.Err).failure.toString())
    val tones = listOf(ThermalSeriesTone.PRIMARY, ThermalSeriesTone.SECONDARY, ThermalSeriesTone.SUCCESS)
    val bars = comps.mapIndexed { i, c ->
      ThermalBarItem(
        label = "${c.label} (x=${ThermalFmt.fixed(mix.moleFractions[i], 2)})",
        value = (mix.partialPressuresPa[i] * 1e-3).toFloat(),
        valueText = ThermalFmt.siPressure(mix.partialPressuresPa[i]),
        tone = tones.getOrElse(i) { ThermalSeriesTone.MUTED },
      )
    }
    return ThermalEvalOutput(
      primaryMetrics = listOf(
        ThermalMetric("Total P", ThermalFmt.siPressure(mix.totalPressurePa), highlight = true),
        ThermalMetric("Total n", ThermalFmt.fixed(mix.totalMoles, 2), "mol"),
        ThermalMetric("ΔS_mix", ThermalFmt.fixed(mix.mixingEntropyJPerK, 2), "J/K"),
      ),
      detailMetrics = comps.mapIndexed { i, c ->
        ThermalMetric("p(${c.label})", ThermalFmt.siPressure(mix.partialPressuresPa[i]), "x=${ThermalFmt.fixed(mix.moleFractions[i], 3)}")
      },
      visual = ThermalVisualPayload.BarChart(
        yLabel = "Partial Pressure (kPa)",
        bars = bars,
        caption = "Dalton's law: P_total = Σ p_i with p_i = x_i P_total and positive Gibbs mixing entropy.",
      ),
      equationReadout = "P = Σ n_i R T / V = ${ThermalFmt.siPressure(mix.totalPressurePa)}",
    )
  }

  fun evalRealGasVdW(
    conceptId: String,
    aParam: Double,
    bParamLPerMol: Double,
    temperatureK: Double,
    volumeLPerMol: Double,
  ): ThermalEvalOutput {
    val params = VanDerWaalsParams(aParam, bParamLPerMol * 1e-3)
    val vm = volumeLPerMol * 1e-3
    val critRes = ThermodynamicsEngine.vanDerWaalsCriticalPoint(params)
    val crit = (critRes as? ThermoResult.Ok)?.value
    val pVdW = (ThermodynamicsEngine.vanDerWaalsPressurePa(1.0, temperatureK, vm, params) as? ThermoResult.Ok)?.value
      ?: return ThermalFmt.errorOutput("Require V_m > b (${ThermalFmt.fixed(bParamLPerMol, 4)} L/mol).")
    val pIdeal = (ThermodynamicsEngine.idealGasPressurePa(1.0, temperatureK, vm) as? ThermoResult.Ok)?.value ?: 1.0
    val z = (ThermodynamicsEngine.compressibilityFactor(ThermodynamicState(pVdW, vm, temperatureK, 1.0)) as? ThermoResult.Ok)?.value ?: 1.0

    if (conceptId == "T48") {
      val vStart = max(params.bM3PerMol * 1.5, vm * 0.35)
      val vEnd = max(vm * 3.0, (crit?.criticalMolarVolumeM3PerMol ?: vm) * 4.0)
      val xsList = mutableListOf<Float>()
      val devList = mutableListOf<Float>()
      for (i in 0 until 65) {
        val v = vStart + (vEnd - vStart) * i / 64.0
        val pR = (ThermodynamicsEngine.vanDerWaalsPressurePa(1.0, temperatureK, v, params) as? ThermoResult.Ok)?.value ?: continue
        val pI = (ThermodynamicsEngine.idealGasPressurePa(1.0, temperatureK, v) as? ThermoResult.Ok)?.value ?: continue
        if (pR.isFinite() && pI.isFinite() && pI > 0.0) {
          xsList.add((v * 1e3).toFloat())
          devList.add(((pR - pI) / pI * 100.0).toFloat())
        }
      }
      val devPct = if (pIdeal > 0.0) (pVdW - pIdeal) / pIdeal * 100.0 else 0.0
      return ThermalEvalOutput(
        primaryMetrics = listOf(
          ThermalMetric("Deviation ΔP/P", "${ThermalFmt.fixed(devPct, 1)}%", highlight = true),
          ThermalMetric("Ideal P", ThermalFmt.siPressure(pIdeal)),
          ThermalMetric("Real P (VdW)", ThermalFmt.siPressure(pVdW)),
        ),
        detailMetrics = listOf(
          ThermalMetric("Z = PV/RT", ThermalFmt.fixed(z, 3)),
          ThermalMetric("Dominant effect", if (devPct < -0.5) "Attraction" else if (devPct > 0.5) "Excluded volume" else "Near ideal"),
          ThermalMetric("Critical T_c", crit?.let { ThermalFmt.fixed(it.criticalTempK, 1) } ?: "—", "K"),
          ThermalMetric("Boyle T_B", crit?.let { ThermalFmt.fixed(it.boyleTempK, 1) } ?: "—", "K"),
        ),
        visual = ThermalVisualPayload.LineChart(
          xLabel = "Molar volume V_m (L/mol)",
          yLabel = "Departure (P_real − P_ideal)/P_ideal (%)",
          series = listOf(ThermalSeries("Real-gas departure %", xsList.toFloatArray(), devList.toFloatArray(), ThermalSeriesTone.PRIMARY)),
          horizontalMarkers = listOf(ThermalHorizontalMarker(0f, "Ideal (0%)", ThermalSeriesTone.MUTED)),
          verticalMarkers = listOf(ThermalVerticalMarker(volumeLPerMol.toFloat(), "V_m", ThermalSeriesTone.WARNING)),
          caption = "Negative departure signals intermolecular attraction; positive departure signals finite-volume repulsion.",
        ),
        equationReadout = "(P_real − P_ideal) / P_ideal = ${ThermalFmt.fixed(devPct, 1)}%",
        note = if (crit != null && temperatureK < crit.criticalTempK) {
          "Subcritical T < T_c (${ThermalFmt.fixed(crit.criticalTempK, 1)} K): raw cubic departure shown without Maxwell equal-area construction."
        } else null,
      )
    }

    if (conceptId == "T50") {
      // Compressibility factor Z vs P sweep using only valid finite positive-pressure samples (zero uninitialized entries)
      val xsList = mutableListOf<Float>()
      val ysList = mutableListOf<Float>()
      val vMin = max(params.bM3PerMol * 1.35, vm * 0.15)
      val vMax = vm * 8.0
      val count = 65
      for (i in 0 until count) {
        val vSample = vMax * (vMin / vMax).pow(i / (count - 1.0))
        val pSample = (ThermodynamicsEngine.vanDerWaalsPressurePa(1.0, temperatureK, vSample, params) as? ThermoResult.Ok)?.value ?: continue
        val zSample = pSample * vSample / (R * temperatureK)
        if (pSample.isFinite() && zSample.isFinite() && pSample > 0.0) {
          xsList.add((pSample * 1e-6).toFloat())
          ysList.add(zSample.toFloat())
        }
      }
      val isSubcritical = crit != null && temperatureK < crit.criticalTempK
      return ThermalEvalOutput(
        primaryMetrics = listOf(
          ThermalMetric("Z = PV/RT", ThermalFmt.fixed(z, 3), highlight = true),
          ThermalMetric("P (VdW)", ThermalFmt.siPressure(pVdW)),
          ThermalMetric("Regime", if (z < 0.99) "Attractive" else if (z > 1.01) "Repulsive" else "Near ideal"),
        ),
        detailMetrics = listOf(
          ThermalMetric("Ideal P", ThermalFmt.siPressure(pIdeal)),
          ThermalMetric("Critical T_c", crit?.let { ThermalFmt.fixed(it.criticalTempK, 1) } ?: "—", "K"),
          ThermalMetric("Boyle T_B", crit?.let { ThermalFmt.fixed(it.boyleTempK, 1) } ?: "—", "K"),
          ThermalMetric("Z_c (VdW)", crit?.let { ThermalFmt.fixed(it.criticalCompressibilityZ, 3) } ?: "—"),
        ),
        visual = ThermalVisualPayload.LineChart(
          xLabel = "Pressure P (MPa)",
          yLabel = "Compressibility factor Z",
          series = listOf(ThermalSeries("VdW Z(P) (P > 0)", xsList.toFloatArray(), ysList.toFloatArray(), ThermalSeriesTone.PRIMARY)),
          horizontalMarkers = listOf(ThermalHorizontalMarker(1f, "Ideal Z = 1", ThermalSeriesTone.MUTED)),
          verticalMarkers = listOf(ThermalVerticalMarker((pVdW * 1e-6).toFloat(), "P", ThermalSeriesTone.WARNING)),
          caption = "Dip below Z = 1 shows attraction; rise above Z = 1 shows finite-volume repulsion.",
        ),
        equationReadout = "Z = P V_m / (R T) = ${ThermalFmt.fixed(z, 3)}",
        note = if (isSubcritical) {
          "Subcritical T < T_c (${ThermalFmt.fixed(crit!!.criticalTempK, 1)} K): raw cubic Z(P) is multi-valued inside the VdW loop; negative-P spinodal points are excluded."
        } else null,
      )
    }

    // T48 Real gases / T49 Van der Waals P-V isotherm vs ideal gas
    val vStart = max(params.bM3PerMol * 1.4, vm * 0.35)
    val vEnd = max(vm * 3.0, (crit?.criticalMolarVolumeM3PerMol ?: vm) * 3.5)
    val count = 65
    val xs = FloatArray(count)
    val yVdW = FloatArray(count)
    val yIdeal = FloatArray(count)
    for (i in 0 until count) {
      val v = vStart + (vEnd - vStart) * i / (count - 1.0)
      xs[i] = (v * 1e3).toFloat()
      yVdW[i] = (((ThermodynamicsEngine.vanDerWaalsPressurePa(1.0, temperatureK, v, params) as? ThermoResult.Ok)?.value ?: 0.0) * 1e-6).toFloat()
      yIdeal[i] = (((ThermodynamicsEngine.idealGasPressurePa(1.0, temperatureK, v) as? ThermoResult.Ok)?.value ?: 0.0) * 1e-6).toFloat()
    }
    return ThermalEvalOutput(
      primaryMetrics = listOf(
        ThermalMetric("P (VdW)", ThermalFmt.siPressure(pVdW), highlight = true),
        ThermalMetric("Z = PV/RT", ThermalFmt.fixed(z, 3)),
        ThermalMetric("T_c", crit?.let { ThermalFmt.fixed(it.criticalTempK, 1) } ?: "—", "K"),
      ),
      detailMetrics = listOf(
        ThermalMetric("Ideal P", ThermalFmt.siPressure(pIdeal)),
        ThermalMetric("P_c", crit?.let { ThermalFmt.siPressure(it.criticalPressurePa) } ?: "—"),
        ThermalMetric("V_c", crit?.let { ThermalFmt.fixed(it.criticalMolarVolumeM3PerMol * 1e3, 3) } ?: "—", "L/mol"),
        ThermalMetric("Deviation ΔP", ThermalFmt.siPressure(pVdW - pIdeal)),
        ThermalMetric("Boyle T_B", crit?.let { ThermalFmt.fixed(it.boyleTempK, 1) } ?: "—", "K"),
      ),
      visual = ThermalVisualPayload.LineChart(
        xLabel = "Molar volume V_m (L/mol)",
        yLabel = "Pressure P (MPa)",
        series = listOf(
          ThermalSeries("Van der Waals", xs, yVdW, ThermalSeriesTone.PRIMARY),
          ThermalSeries("Ideal gas", xs, yIdeal, ThermalSeriesTone.SECONDARY, dashed = true),
        ),
        verticalMarkers = buildList {
          add(ThermalVerticalMarker(volumeLPerMol.toFloat(), "V_m", ThermalSeriesTone.WARNING))
          crit?.let { add(ThermalVerticalMarker((it.criticalMolarVolumeM3PerMol * 1e3).toFloat(), "V_c", ThermalSeriesTone.SUCCESS)) }
        },
        caption = "Real-gas isotherm comparing van der Waals correction (a, b) against ideal gas P V = R T.",
      ),
      equationReadout = "(P + a/V_m²)(V_m − b) = R T",
      note = if (crit != null && temperatureK < crit.criticalTempK) {
        "Subcritical T < T_c: raw cubic exhibits the classic van der Waals loop (Maxwell equal-area applies physically)."
      } else null,
    )
  }
}
