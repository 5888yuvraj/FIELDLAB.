package com.example.physics.thermal

import com.example.physics.foundations.PhysicalConstants
import com.example.physics.thermodynamics.HeatExchangerFlow
import com.example.physics.thermodynamics.ThermalLayer
import com.example.physics.thermodynamics.ThermoResult
import com.example.physics.thermodynamics.ThermodynamicsEngine
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max

/**
 * Pure-Kotlin facade covering Branch T Group T-B (**T16–T30**: Heat transfer).
 * Delegates all core calculations directly to [ThermodynamicsEngine].
 */
object ThermalHeatTransferFacade {

  fun evalConduction(
    conceptId: String,
    kWPerMK: Double,
    areaM2: Double,
    thicknessM: Double,
    tHotK: Double,
    tColdK: Double,
  ): ThermalEvalOutput {
    val res = ThermodynamicsEngine.planarConduction(
      conductivityWPerMK = kWPerMK,
      areaM2 = areaM2,
      thicknessM = thicknessM,
      tHotK = tHotK,
      tColdK = tColdK,
    )
    val c = (res as? ThermoResult.Ok)?.value ?: return ThermalFmt.errorOutput((res as ThermoResult.Err).failure.toString())
    val xs = FloatArray(41) { i -> (i / 40.0 * thicknessM * 100.0).toFloat() }
    val ys = FloatArray(41) { i -> (tHotK + (tColdK - tHotK) * (i / 40.0)).toFloat() }
    val flux = c.heatFluxWPerM2 ?: (c.heatRateW / areaM2)
    val grad = (tColdK - tHotK) / thicknessM
    return when (conceptId) {
      "T16" -> {
        val lMin = 0.02
        val lMax = max(0.50, thicknessM * 1.5)
        val lXs = FloatArray(41) { i -> ((lMin + (lMax - lMin) * i / 40.0) * 100.0).toFloat() }
        val qYs = FloatArray(41) { i -> (kWPerMK * areaM2 * (tHotK - tColdK) / (lXs[i] * 0.01)).toFloat() }
        ThermalEvalOutput(
          primaryMetrics = listOf(
            ThermalMetric("Heat rate Q̇", ThermalFmt.siPower(c.heatRateW), highlight = true),
            ThermalMetric("Resistance R_th", ThermalFmt.fixed(c.totalResistanceKPerW, 4), "K/W"),
            ThermalMetric("ΔT", ThermalFmt.fixed(tHotK - tColdK, 1), "K"),
          ),
          detailMetrics = listOf(
            ThermalMetric("Conductivity k", ThermalFmt.fixed(kWPerMK, 2), "W/(m·K)"),
            ThermalMetric("Heat flux q''", ThermalFmt.fixed(flux, 1), "W/m²"),
            ThermalMetric("Area A", ThermalFmt.fixed(areaM2, 2), "m²"),
            ThermalMetric("Thickness L", ThermalFmt.fixed(thicknessM * 100.0, 2), "cm"),
          ),
          visual = ThermalVisualPayload.LineChart(
            xLabel = "Slab thickness L (cm)",
            yLabel = "Heat rate Q̇ (W)",
            series = listOf(ThermalSeries("Q̇(L) = kAΔT / L", lXs, qYs, ThermalSeriesTone.PRIMARY, fillToBottom = true)),
            verticalMarkers = listOf(ThermalVerticalMarker((thicknessM * 100.0).toFloat(), "L", ThermalSeriesTone.WARNING)),
            caption = "Steady conductive heat transfer rate falls inversely with slab thickness L.",
          ),
          equationReadout = "Q̇ = k A ΔT / L = ${ThermalFmt.siPower(c.heatRateW)}",
        )
      }
      "T17" -> {
        val dT = tHotK - tColdK
        fun qFor(kVal: Double) = kVal * areaM2 * dT / thicknessM
        ThermalEvalOutput(
          primaryMetrics = listOf(
            ThermalMetric("Conductivity k", ThermalFmt.fixed(kWPerMK, 2), "W/m·K", highlight = true),
            ThermalMetric("Heat rate Q̇", ThermalFmt.siPower(c.heatRateW)),
            ThermalMetric("Resistivity 1/k", ThermalFmt.fixed(1.0 / kWPerMK, 3), "m·K/W"),
          ),
          detailMetrics = listOf(
            ThermalMetric("Heat flux q''", ThermalFmt.fixed(flux, 1), "W/m²"),
            ThermalMetric("R_th = L/(kA)", ThermalFmt.fixed(c.totalResistanceKPerW, 4), "K/W"),
            ThermalMetric("ΔT", ThermalFmt.fixed(dT, 1), "K"),
            ThermalMetric("Thickness L", ThermalFmt.fixed(thicknessM * 100.0, 2), "cm"),
          ),
          visual = ThermalVisualPayload.BarChart(
            yLabel = "Heat Rate Q̇ (W) — Same Geometry",
            bars = listOf(
              ThermalBarItem("Foam (0.04)", qFor(0.04).toFloat(), ThermalFmt.siPower(qFor(0.04)), ThermalSeriesTone.MUTED),
              ThermalBarItem("Glass (1.0)", qFor(1.0).toFloat(), ThermalFmt.siPower(qFor(1.0)), ThermalSeriesTone.SECONDARY),
              ThermalBarItem("Selected", c.heatRateW.toFloat(), ThermalFmt.siPower(c.heatRateW), ThermalSeriesTone.PRIMARY),
              ThermalBarItem("Steel (45)", qFor(45.0).toFloat(), ThermalFmt.siPower(qFor(45.0)), ThermalSeriesTone.WARNING),
            ),
            caption = "Material property k spans orders of magnitude from insulators to metals for identical slab geometry.",
          ),
          equationReadout = "k = Q̇ L / (A ΔT) = ${ThermalFmt.fixed(kWPerMK, 2)} W/(m·K)",
        )
      }
      else -> {
        ThermalEvalOutput(
          primaryMetrics = listOf(
            ThermalMetric("Heat flux q''", ThermalFmt.fixed(flux, 1), "W/m²", highlight = true),
            ThermalMetric("Gradient dT/dx", ThermalFmt.fixed(grad, 1), "K/m"),
            ThermalMetric("Heat rate Q̇", ThermalFmt.siPower(c.heatRateW)),
          ),
          detailMetrics = listOf(
            ThermalMetric("Thermal conductivity k", ThermalFmt.fixed(kWPerMK, 2), "W/(m·K)"),
            ThermalMetric("Resistance R_th", ThermalFmt.fixed(c.totalResistanceKPerW, 4), "K/W"),
            ThermalMetric("ΔT = T_hot − T_cold", ThermalFmt.fixed(tHotK - tColdK, 1), "K"),
            ThermalMetric("Thickness L", ThermalFmt.fixed(thicknessM * 100.0, 2), "cm"),
          ),
          visual = ThermalVisualPayload.LineChart(
            xLabel = "Position x (cm)",
            yLabel = "Temperature T (K)",
            series = listOf(ThermalSeries("Steady T(x)", xs, ys, ThermalSeriesTone.PRIMARY, fillToBottom = true)),
            horizontalMarkers = listOf(
              ThermalHorizontalMarker(tHotK.toFloat(), "T_hot", ThermalSeriesTone.WARNING),
              ThermalHorizontalMarker(tColdK.toFloat(), "T_cold", ThermalSeriesTone.SECONDARY),
            ),
            caption = "Fourier's local law: flux q'' = −k dT/dx points down the linear temperature gradient.",
          ),
          equationReadout = "q'' = −k dT/dx = ${ThermalFmt.fixed(flux, 1)} W/m²",
        )
      }
    }
  }

  fun evalCompositeWall(
    k1: Double,
    l1M: Double,
    k2: Double,
    l2M: Double,
    k3: Double,
    l3M: Double,
    areaM2: Double,
    tHotK: Double,
    tColdK: Double,
  ): ThermalEvalOutput {
    val layers = listOf(
      ThermalLayer(l1M, k1, areaM2),
      ThermalLayer(l2M, k2, areaM2),
      ThermalLayer(l3M, k3, areaM2),
    )
    val res = ThermodynamicsEngine.seriesCompositeWall(layers, tHotK, tColdK)
    val c = (res as? ThermoResult.Ok)?.value ?: return ThermalFmt.errorOutput((res as ThermoResult.Err).failure.toString())
    val temps = c.interfaceTemperaturesK
    val x0 = 0.0
    val x1 = l1M * 100.0
    val x2 = (l1M + l2M) * 100.0
    val x3 = (l1M + l2M + l3M) * 100.0
    val xs = floatArrayOf(x0.toFloat(), x1.toFloat(), x2.toFloat(), x3.toFloat())
    val ys = FloatArray(4) { i -> temps.getOrElse(i) { tColdK }.toFloat() }
    val r1 = l1M / (k1 * areaM2)
    val r2 = l2M / (k2 * areaM2)
    val r3 = l3M / (k3 * areaM2)
    return ThermalEvalOutput(
      primaryMetrics = listOf(
        ThermalMetric("Heat rate Q̇", ThermalFmt.siPower(c.heatRateW), highlight = true),
        ThermalMetric("Total R_th", ThermalFmt.fixed(c.totalResistanceKPerW, 4), "K/W"),
        ThermalMetric("T_12 / T_23", "${ThermalFmt.fixed(ys[1].toDouble(), 0)} / ${ThermalFmt.fixed(ys[2].toDouble(), 0)}", "K"),
      ),
      detailMetrics = listOf(
        ThermalMetric("Layer 1 R₁", ThermalFmt.fixed(r1, 4), "K/W"),
        ThermalMetric("Layer 2 R₂", ThermalFmt.fixed(r2, 4), "K/W"),
        ThermalMetric("Layer 3 R₃", ThermalFmt.fixed(r3, 4), "K/W"),
        ThermalMetric("Overall U", ThermalFmt.fixed(1.0 / (c.totalResistanceKPerW * areaM2), 2), "W/(m²·K)"),
      ),
      visual = ThermalVisualPayload.LineChart(
        xLabel = "Wall depth x (cm)",
        yLabel = "Temperature T (K)",
        series = listOf(ThermalSeries("Composite T(x)", xs, ys, ThermalSeriesTone.PRIMARY, fillToBottom = true)),
        verticalMarkers = listOf(
          ThermalVerticalMarker(x1.toFloat(), "L₁", ThermalSeriesTone.MUTED),
          ThermalVerticalMarker(x2.toFloat(), "L₁+L₂", ThermalSeriesTone.MUTED),
        ),
        caption = "Piecewise-linear steady profile; steepest drop occurs across the highest thermal resistance layer.",
      ),
      equationReadout = "Q̇ = ΔT / (R₁ + R₂ + R₃) = ${ThermalFmt.siPower(c.heatRateW)}",
    )
  }

  fun evalConvection(
    conceptId: String,
    hWPerM2K: Double,
    areaM2: Double,
    tSurfaceK: Double,
    tFluidK: Double,
    velocityMPerS: Double,
    charLengthM: Double,
  ): ThermalEvalOutput {
    // Representative dry-air properties at ~300 K for dimensionless correlation demonstrations
    val rhoAir = 1.18
    val muAir = 1.85e-5
    val nuAir = muAir / rhoAir
    val cpAir = 1005.0
    val kAir = 0.026
    val alphaAir = kAir / (rhoAir * cpAir)
    val betaAir = 1.0 / max(200.0, 0.5 * (tSurfaceK + tFluidK))

    val activeH: Double
    val nusselt: Double
    val reVal: Double?
    val raVal: Double?
    val prVal: Double
    val caption: String
    when (conceptId) {
      "T21" -> {
        val nat = ThermodynamicsEngine.naturalConvectionVerticalPlate(
          heightM = charLengthM,
          deltaTK = kotlin.math.abs(tSurfaceK - tFluidK).coerceAtLeast(0.1),
          expansionCoeffPerK = betaAir,
          kinematicViscosityM2PerS = nuAir,
          thermalDiffusivityM2PerS = alphaAir,
          conductivityWPerMK = kAir,
        )
        val cv = (nat as? ThermoResult.Ok)?.value ?: return ThermalFmt.errorOutput((nat as ThermoResult.Err).failure.toString())
        activeH = cv.convectionCoeffWPerM2K
        nusselt = cv.nusselt
        reVal = null
        raVal = cv.rayleigh
        prVal = cv.prandtl
        caption = "Churchill–Chu vertical-plate natural convection (air properties at film mean T)."
      }
      "T22" -> {
        val frc = ThermodynamicsEngine.forcedConvectionPipeDittusBoelter(
          velocityMPerS = velocityMPerS.coerceAtLeast(0.2),
          diameterM = charLengthM,
          densityKgPerM3 = rhoAir,
          dynamicViscosityPaS = muAir,
          specificHeatJPerKgK = cpAir,
          conductivityWPerMK = kAir,
          fluidBeingHeated = tSurfaceK >= tFluidK,
        )
        val cv = (frc as? ThermoResult.Ok)?.value ?: return ThermalFmt.errorOutput((frc as ThermoResult.Err).failure.toString())
        activeH = cv.convectionCoeffWPerM2K
        nusselt = cv.nusselt
        reVal = cv.reynolds
        raVal = null
        prVal = cv.prandtl
        caption = "Dittus–Boelter turbulent pipe correlation (valid for Re ≳ 10⁴; air-like fluid)."
      }
      else -> {
        activeH = hWPerM2K
        nusselt = hWPerM2K * charLengthM / kAir
        reVal = null
        raVal = null
        prVal = nuAir / alphaAir
        caption = "Newton's law of cooling Q̇ = h A (T_s − T_∞) versus ΔT."
      }
    }

    val qRes = ThermodynamicsEngine.convectionHeatRateW(activeH, areaM2, tSurfaceK, tFluidK)
    val qW = (qRes as? ThermoResult.Ok)?.value ?: return ThermalFmt.errorOutput((qRes as ThermoResult.Err).failure.toString())
    val xs = FloatArray(41) { i -> (i * 2.5).toFloat() } // ΔT from 0 to 100 K
    val ys = FloatArray(41) { i -> (activeH * areaM2 * xs[i]).toFloat() }

    val details = buildList {
      add(ThermalMetric("Convection coeff h", ThermalFmt.fixed(activeH, 2), "W/(m²·K)"))
      add(ThermalMetric("Nusselt Nu", ThermalFmt.fixed(nusselt, 2)))
      add(ThermalMetric("Prandtl Pr", ThermalFmt.fixed(prVal, 3)))
      reVal?.let { add(ThermalMetric("Reynolds Re", ThermalFmt.sci(it, 2))) }
      raVal?.let { add(ThermalMetric("Rayleigh Ra", ThermalFmt.sci(it, 2))) }
      add(ThermalMetric("Area A", ThermalFmt.fixed(areaM2, 2), "m²"))
    }
    return ThermalEvalOutput(
      primaryMetrics = listOf(
        ThermalMetric("Heat rate Q̇", ThermalFmt.siPower(qW), highlight = true),
        ThermalMetric("h", ThermalFmt.fixed(activeH, 2), "W/(m²·K)"),
        ThermalMetric("Nu", ThermalFmt.fixed(nusselt, 1)),
      ),
      detailMetrics = details,
      visual = ThermalVisualPayload.LineChart(
        xLabel = "ΔT = |T_s − T_∞| (K)",
        yLabel = "Convective Q̇ (W)",
        series = listOf(ThermalSeries("Q̇(ΔT)", xs, ys, ThermalSeriesTone.PRIMARY, fillToBottom = true)),
        verticalMarkers = listOf(ThermalVerticalMarker(kotlin.math.abs(tSurfaceK - tFluidK).toFloat(), "ΔT", ThermalSeriesTone.WARNING)),
        caption = caption,
      ),
      equationReadout = "Q̇ = h A (T_s − T_∞) = ${ThermalFmt.siPower(qW)}",
      note = if (conceptId == "T22" && reVal != null && reVal < 10_000.0) {
        "Note: Re = ${ThermalFmt.sci(reVal, 2)} < 10⁴; Dittus–Boelter is strictly a turbulent-pipe correlation."
      } else null,
    )
  }

  fun evalRadiation(
    conceptId: String,
    temperatureK: Double,
    ambientTempK: Double,
    emissivity: Double,
    areaM2: Double,
  ): ThermalEvalOutput {
    val bbRes = ThermodynamicsEngine.blackbodySummary(temperatureK)
    val bb = (bbRes as? ThermoResult.Ok)?.value ?: return ThermalFmt.errorOutput((bbRes as ThermoResult.Err).failure.toString())
    val netRes = ThermodynamicsEngine.radiationNetPowerW(emissivity, areaM2, temperatureK, ambientTempK)
    val pNet = (netRes as? ThermoResult.Ok)?.value ?: return ThermalFmt.errorOutput((netRes as ThermoResult.Err).failure.toString())

    if (conceptId == "T23") {
      val pEmit = emissivity * areaM2 * PhysicalConstants.STEFAN_BOLTZMANN_SIGMA * temperatureK * temperatureK * temperatureK * temperatureK
      val pAbs = emissivity * areaM2 * PhysicalConstants.STEFAN_BOLTZMANN_SIGMA * ambientTempK * ambientTempK * ambientTempK * ambientTempK
      return ThermalEvalOutput(
        primaryMetrics = listOf(
          ThermalMetric("Net P_net", ThermalFmt.siPower(pNet), highlight = true),
          ThermalMetric("Emitted P_emit", ThermalFmt.siPower(pEmit)),
          ThermalMetric("Absorbed P_abs", ThermalFmt.siPower(pAbs)),
        ),
        detailMetrics = listOf(
          ThermalMetric("Emissivity ε", ThermalFmt.fixed(emissivity, 2)),
          ThermalMetric("Surface T", ThermalFmt.fixed(temperatureK, 0), "K"),
          ThermalMetric("Environment T_env", ThermalFmt.fixed(ambientTempK, 0), "K"),
          ThermalMetric("Area A", ThermalFmt.fixed(areaM2, 2), "m²"),
        ),
        visual = ThermalVisualPayload.BarChart(
          yLabel = "Radiative Power Exchange (W)",
          bars = listOf(
            ThermalBarItem("Emitted", pEmit.toFloat(), ThermalFmt.siPower(pEmit), ThermalSeriesTone.WARNING),
            ThermalBarItem("Absorbed", pAbs.toFloat(), ThermalFmt.siPower(pAbs), ThermalSeriesTone.SECONDARY),
            ThermalBarItem("Net Exchange", pNet.toFloat(), ThermalFmt.siPower(pNet), ThermalSeriesTone.PRIMARY),
          ),
          caption = "Net radiative exchange between gray surface (ε, T) and surrounding enclosure (T_env): P_net = P_emit − P_abs.",
        ),
        equationReadout = "P_net = ε σ A (T⁴ − T_env⁴) = ${ThermalFmt.siPower(pNet)}",
      )
    }

    if (conceptId == "T26") {
      val alpha = emissivity // LTE Kirchhoff identity
      val rho = 1.0 - alpha
      val eqPowerRatio = if (temperatureK > 0.0 && ambientTempK > 0.0) {
        (emissivity * temperatureK * temperatureK * temperatureK * temperatureK) /
          (alpha * ambientTempK * ambientTempK * ambientTempK * ambientTempK)
      } else 0.0
      return ThermalEvalOutput(
        primaryMetrics = listOf(
          ThermalMetric("Emissivity ε", ThermalFmt.fixed(emissivity, 2), highlight = true),
          ThermalMetric("Absorptivity α", ThermalFmt.fixed(alpha, 2)),
          ThermalMetric("Reflectance ρ", ThermalFmt.fixed(rho, 2)),
        ),
        detailMetrics = listOf(
          ThermalMetric("Identity α − ε", ThermalFmt.fixed(alpha - emissivity, 4)),
          ThermalMetric("Opaque sum α + ρ", ThermalFmt.fixed(alpha + rho, 2)),
          ThermalMetric("P_emit / P_abs", ThermalFmt.fixed(eqPowerRatio, 2)),
          ThermalMetric("Equilibrium check", if (kotlin.math.abs(temperatureK - ambientTempK) < 1.0) "Balanced (T = T_env)" else "Net flux present"),
        ),
        visual = ThermalVisualPayload.BarChart(
          yLabel = "Dimensionless Optical Fraction (0–1)",
          bars = listOf(
            ThermalBarItem("Emissivity ε", emissivity.toFloat(), ThermalFmt.fixed(emissivity, 2), ThermalSeriesTone.PRIMARY),
            ThermalBarItem("Absorptivity α", alpha.toFloat(), ThermalFmt.fixed(alpha, 2), ThermalSeriesTone.SUCCESS),
            ThermalBarItem("Reflectance ρ", rho.toFloat(), ThermalFmt.fixed(rho, 2), ThermalSeriesTone.SECONDARY),
          ),
          caption = "Kirchhoff's law in local thermodynamic equilibrium: α(λ,T) = ε(λ,T), with α + ρ = 1 for an opaque gray body.",
        ),
        equationReadout = "α(λ, T) = ε(λ, T) = ${ThermalFmt.fixed(emissivity, 2)}  |  α + ρ = 1",
      )
    }

    if (conceptId == "T24") {
      val tMax = max(1200.0, temperatureK * 1.4)
      val xs = FloatArray(60) { i -> (200.0 + (tMax - 200.0) * i / 59.0).toFloat() }
      val ys = FloatArray(60) { i ->
        val t = xs[i].toDouble()
        (emissivity * areaM2 * PhysicalConstants.STEFAN_BOLTZMANN_SIGMA * (t * t * t * t)).toFloat()
      }
      val ysRef = FloatArray(60) { i ->
        val t = xs[i].toDouble()
        (areaM2 * PhysicalConstants.STEFAN_BOLTZMANN_SIGMA * (t * t * t * t)).toFloat()
      }
      return ThermalEvalOutput(
        primaryMetrics = listOf(
          ThermalMetric("Net power P", ThermalFmt.siPower(pNet), highlight = true),
          ThermalMetric("Exitance M_bb", ThermalFmt.siPower(bb.emissivePowerWPerM2), "/m²"),
          ThermalMetric("Peak λ_max", ThermalFmt.fixed(bb.peakWavelengthM * 1e6, 2), "µm"),
        ),
        detailMetrics = listOf(
          ThermalMetric("Emissivity ε", ThermalFmt.fixed(emissivity, 2)),
          ThermalMetric("Absorptivity α (Kirchhoff)", ThermalFmt.fixed(emissivity, 2)),
          ThermalMetric("Reflectance ρ (opaque)", ThermalFmt.fixed(1.0 - emissivity, 2)),
          ThermalMetric("Radiation energy density", ThermalFmt.sci(bb.radiationEnergyDensityJPerM3, 2), "J/m³"),
          ThermalMetric("Radiation pressure", ThermalFmt.sci(bb.radiationPressurePa, 2), "Pa"),
        ),
        visual = ThermalVisualPayload.LineChart(
          xLabel = "Temperature T (K)",
          yLabel = "Emitted Power P (W)",
          series = listOf(
            ThermalSeries("Graybody ε=${ThermalFmt.fixed(emissivity, 2)}", xs, ys, ThermalSeriesTone.PRIMARY, fillToBottom = true),
            ThermalSeries("Blackbody (ε=1)", xs, ysRef, ThermalSeriesTone.SECONDARY, dashed = true),
          ),
          verticalMarkers = listOf(ThermalVerticalMarker(temperatureK.toFloat(), "T", ThermalSeriesTone.WARNING)),
          caption = "T⁴ Stefan–Boltzmann scaling comparing graybody emission against blackbody reference.",
        ),
        equationReadout = "P = ε σ A (T⁴ − T_env⁴) = ${ThermalFmt.siPower(pNet)}",
      )
    }

    if (conceptId == "T25") {
      val lambdaPeakUm = bb.peakWavelengthM * 1e6
      val xs = FloatArray(65) { i -> (300.0 + 6200.0 * i / 64.0).toFloat() }
      val ys = FloatArray(65) { i -> (PhysicalConstants.WIEN_DISPLACEMENT_B / xs[i].toDouble() * 1e6).toFloat() }
      return ThermalEvalOutput(
        primaryMetrics = listOf(
          ThermalMetric("Peak λ_max", ThermalFmt.fixed(lambdaPeakUm, 2), "µm", highlight = true),
          ThermalMetric("Peak ν_peak", ThermalFmt.sci(bb.peakFrequencyHz, 2), "Hz"),
          ThermalMetric("Product λ·T", ThermalFmt.fixed(lambdaPeakUm * temperatureK, 1), "µm·K"),
        ),
        detailMetrics = listOf(
          ThermalMetric("Wien constant b", ThermalFmt.sci(PhysicalConstants.WIEN_DISPLACEMENT_B, 4), "m·K"),
          ThermalMetric("Visible band", "${ThermalFmt.fixed(((ThermodynamicsEngine.blackbodyBandFraction(380e-9, 750e-9, temperatureK) as? ThermoResult.Ok)?.value ?: 0.0) * 100.0, 1)}%"),
          ThermalMetric("Temperature T", ThermalFmt.fixed(temperatureK, 0), "K"),
          ThermalMetric("Band region", if (lambdaPeakUm < 0.38) "Ultraviolet" else if (lambdaPeakUm <= 0.75) "Visible" else "Infrared"),
        ),
        visual = ThermalVisualPayload.LineChart(
          xLabel = "Temperature T (K)",
          yLabel = "Peak wavelength λ_max (µm)",
          series = listOf(ThermalSeries("Wien λ_max = b / T", xs, ys, ThermalSeriesTone.PRIMARY, fillToBottom = true)),
          horizontalMarkers = listOf(
            ThermalHorizontalMarker(0.38f, "UV/Vis 0.38 µm", ThermalSeriesTone.SECONDARY),
            ThermalHorizontalMarker(0.75f, "Vis/IR 0.75 µm", ThermalSeriesTone.SUCCESS),
          ),
          verticalMarkers = listOf(ThermalVerticalMarker(temperatureK.toFloat(), "T", ThermalSeriesTone.WARNING)),
          caption = "Wien's displacement hyperbola: peak emission wavelength scales inversely with absolute temperature T.",
        ),
        equationReadout = "λ_max · T = 2.898×10⁻³ m·K → λ_max = ${ThermalFmt.fixed(lambdaPeakUm, 2)} µm",
      )
    }

    // T25 Wien's displacement law & T27 Blackbody Planck spectrum
    val lambdaPeakUm = bb.peakWavelengthM * 1e6
    val maxLambdaUm = (lambdaPeakUm * 5.0).coerceIn(2.0, 40.0)
    val minLambdaUm = (maxLambdaUm * 0.04).coerceAtLeast(0.1)
    val count = 80
    val xs = FloatArray(count)
    val ys = FloatArray(count)
    val ysCool = FloatArray(count)
    val tRef = max(250.0, temperatureK * 0.8)
    for (i in 0 until count) {
      val lamUm = minLambdaUm + (maxLambdaUm - minLambdaUm) * i / (count - 1.0)
      xs[i] = lamUm.toFloat()
      val m1 = (ThermodynamicsEngine.planckSpectralExitanceWavelength(lamUm * 1e-6, temperatureK) as? ThermoResult.Ok)?.value ?: 0.0
      val m2 = (ThermodynamicsEngine.planckSpectralExitanceWavelength(lamUm * 1e-6, tRef) as? ThermoResult.Ok)?.value ?: 0.0
      ys[i] = (m1 * 1e-6 * 1e-6).toFloat() // MW/(m²·µm)
      ysCool[i] = (m2 * 1e-6 * 1e-6).toFloat()
    }
    val visFrac = (ThermodynamicsEngine.blackbodyBandFraction(380e-9, 750e-9, temperatureK) as? ThermoResult.Ok)?.value ?: 0.0
    return ThermalEvalOutput(
      primaryMetrics = listOf(
        ThermalMetric("Peak λ_max", ThermalFmt.fixed(lambdaPeakUm, 2), "µm", highlight = true),
        ThermalMetric("Exitance M", ThermalFmt.siPower(bb.emissivePowerWPerM2), "/m²"),
        ThermalMetric("Visible band", "${ThermalFmt.fixed(visFrac * 100.0, 1)}%"),
      ),
      detailMetrics = listOf(
        ThermalMetric("Wien constant b", ThermalFmt.sci(PhysicalConstants.WIEN_DISPLACEMENT_B, 4), "m·K"),
        ThermalMetric("Peak frequency ν_peak", ThermalFmt.sci(bb.peakFrequencyHz, 2), "Hz"),
        ThermalMetric("Energy density u", ThermalFmt.sci(bb.radiationEnergyDensityJPerM3, 2), "J/m³"),
        ThermalMetric("Net graybody power", ThermalFmt.siPower(pNet)),
      ),
      visual = ThermalVisualPayload.LineChart(
        xLabel = "Wavelength λ (µm)",
        yLabel = "Spectral exitance (MW/m²·µm)",
        series = listOf(
          ThermalSeries("T = ${ThermalFmt.fixed(temperatureK, 0)} K", xs, ys, ThermalSeriesTone.PRIMARY, fillToBottom = true),
          ThermalSeries("0.8T = ${ThermalFmt.fixed(tRef, 0)} K", xs, ysCool, ThermalSeriesTone.SECONDARY, dashed = true),
        ),
        verticalMarkers = listOf(ThermalVerticalMarker(lambdaPeakUm.toFloat(), "λ_max", ThermalSeriesTone.WARNING)),
        caption = "Planck blackbody distribution shifts toward shorter wavelengths as T increases (Wien's law).",
      ),
      equationReadout = if (conceptId == "T25") {
        "λ_max · T = 2.898×10⁻³ m·K → λ_max = ${ThermalFmt.fixed(lambdaPeakUm, 2)} µm"
      } else {
        "M_λ = (2πhc²/λ⁵) / (e^{hc/λk_BT} − 1)"
      },
    )
  }

  fun evalNewtonCooling(
    tInitialK: Double,
    tAmbientK: Double,
    hWPerM2K: Double,
    areaM2: Double,
    massKg: Double,
    specificHeatJPerKgK: Double,
    kSolidWPerMK: Double,
    timeS: Double,
    densityKgPerM3: Double = 2700.0,
  ): ThermalEvalOutput {
    if (!densityKgPerM3.isFinite() || densityKgPerM3 <= 0.0) {
      return ThermalFmt.errorOutput("Invalid solid density: require finite ρ > 0 kg/m³.")
    }
    val volumeM3 = (massKg / densityKgPerM3).coerceAtLeast(1e-6)
    val res = ThermodynamicsEngine.lumpedCooling(
      initialTempK = tInitialK,
      ambientTempK = tAmbientK,
      timeS = timeS,
      hWPerM2K = hWPerM2K,
      areaM2 = areaM2,
      massKg = massKg,
      specificHeatJPerKgK = specificHeatJPerKgK,
      conductivityWPerMK = kSolidWPerMK,
      volumeM3 = volumeM3,
    )
    val lc = (res as? ThermoResult.Ok)?.value ?: return ThermalFmt.errorOutput((res as ThermoResult.Err).failure.toString())
    val tEnd = max(timeS * 2.0, lc.timeConstantS * 4.0)
    val xs = FloatArray(61) { i -> (tEnd * i / 60.0).toFloat() }
    val ys = FloatArray(61) { i -> (tAmbientK + (tInitialK - tAmbientK) * exp(-xs[i] / lc.timeConstantS)).toFloat() }
    return ThermalEvalOutput(
      primaryMetrics = listOf(
        ThermalMetric("T(t)", ThermalFmt.fixed(lc.temperatureAtTimeK, 1), "K", highlight = true),
        ThermalMetric("Time const τ", ThermalFmt.fixed(lc.timeConstantS, 1), "s"),
        ThermalMetric("Biot Bi", ThermalFmt.fixed(lc.biotNumber, 4)),
      ),
      detailMetrics = listOf(
        ThermalMetric("Lumped valid (Bi<0.1)", if (lc.lumpedModelValid) "Yes" else "No"),
        ThermalMetric("C = m c", ThermalFmt.fixed(massKg * specificHeatJPerKgK, 1), "J/K"),
        ThermalMetric("Surface area A", ThermalFmt.fixed(areaM2, 2), "m²"),
        ThermalMetric("Assumed ρ (Al ref)", ThermalFmt.fixed(densityKgPerM3, 0), "kg/m³"),
        ThermalMetric("Initial ΔT₀", ThermalFmt.fixed(tInitialK - tAmbientK, 1), "K"),
        ThermalMetric("At t = 3τ", ThermalFmt.fixed(tAmbientK + (tInitialK - tAmbientK) * exp(-3.0), 1), "K"),
      ),
      visual = ThermalVisualPayload.LineChart(
        xLabel = "Time t (s)",
        yLabel = "Temperature T (K)",
        series = listOf(ThermalSeries("T(t)", xs, ys, ThermalSeriesTone.PRIMARY, fillToBottom = true)),
        verticalMarkers = listOf(
          ThermalVerticalMarker(timeS.toFloat(), "t", ThermalSeriesTone.WARNING),
          ThermalVerticalMarker(lc.timeConstantS.toFloat(), "τ", ThermalSeriesTone.SUCCESS),
        ),
        horizontalMarkers = listOf(ThermalHorizontalMarker(tAmbientK.toFloat(), "T_∞", ThermalSeriesTone.MUTED)),
        caption = "Exponential lumped-capacitance relaxation toward ambient T_∞ with τ = m c / (h A). Biot number uses L_c = V/A with assumed aluminum density ρ = ${ThermalFmt.fixed(densityKgPerM3, 0)} kg/m³.",
      ),
      equationReadout = "T(t) = T_∞ + (T₀ − T_∞) e^{-t/τ},  τ = ${ThermalFmt.fixed(lc.timeConstantS, 1)} s",
      note = if (!lc.lumpedModelValid) "Warning: Bi ≥ 0.1 — internal temperature gradients are significant (ρ = ${ThermalFmt.fixed(densityKgPerM3, 0)} kg/m³ Al ref)." else null,
    )
  }

  fun evalHeatExchanger(
    overallUWPerM2K: Double,
    areaM2: Double,
    cHotWPerK: Double,
    cColdWPerK: Double,
    tHotInK: Double,
    tColdInK: Double,
    counterFlow: Boolean,
  ): ThermalEvalOutput {
    if (!overallUWPerM2K.isFinite() || !areaM2.isFinite() || !cHotWPerK.isFinite() ||
      !cColdWPerK.isFinite() || !tHotInK.isFinite() || !tColdInK.isFinite()
    ) {
      return ThermalFmt.errorOutput("Heat-exchanger inputs must be finite.")
    }
    if (tHotInK <= tColdInK) {
      return ThermalFmt.errorOutput(
        "Invalid inlet ordering: require T_h,in (${ThermalFmt.fixed(tHotInK, 1)} K) > T_c,in (${ThermalFmt.fixed(tColdInK, 1)} K) for positive LMTD and forward heat transfer.",
      )
    }
    val flow = if (counterFlow) HeatExchangerFlow.COUNTER else HeatExchangerFlow.PARALLEL
    val res = ThermodynamicsEngine.heatExchangerAnalysis(overallUWPerM2K, areaM2, cHotWPerK, cColdWPerK, tHotInK, tColdInK, flow)
    val hx = (res as? ThermoResult.Ok)?.value ?: return ThermalFmt.errorOutput((res as ThermoResult.Err).failure.toString())
    if (!hx.logMeanTempDiffK.isFinite() || hx.logMeanTempDiffK <= 0.0) {
      return ThermalFmt.errorOutput("Singular or non-positive LMTD (ΔT_lm = ${hx.logMeanTempDiffK}). Check inlet temperatures and capacity rates.")
    }
    val altFlow = if (counterFlow) HeatExchangerFlow.PARALLEL else HeatExchangerFlow.COUNTER
    val xs = FloatArray(41) { i -> (0.1 + 4.9 * i / 40.0).toFloat() } // NTU sweep
    val ysActive = FloatArray(41)
    val ysAlt = FloatArray(41)
    val cMin = kotlin.math.min(cHotWPerK, cColdWPerK)
    for (i in 0..40) {
      val targetA = (xs[i] * cMin / overallUWPerM2K).coerceAtLeast(1e-4)
      val r1 = ThermodynamicsEngine.heatExchangerAnalysis(overallUWPerM2K, targetA, cHotWPerK, cColdWPerK, tHotInK, tColdInK, flow)
      val r2 = ThermodynamicsEngine.heatExchangerAnalysis(overallUWPerM2K, targetA, cHotWPerK, cColdWPerK, tHotInK, tColdInK, altFlow)
      ysActive[i] = (r1 as? ThermoResult.Ok)?.value?.effectiveness?.toFloat() ?: Float.NaN
      ysAlt[i] = (r2 as? ThermoResult.Ok)?.value?.effectiveness?.toFloat() ?: Float.NaN
    }
    return ThermalEvalOutput(
      primaryMetrics = listOf(
        ThermalMetric("Heat rate Q̇", ThermalFmt.siPower(hx.heatTransferRateW), highlight = true),
        ThermalMetric("Effectiveness ε", "${ThermalFmt.fixed(hx.effectiveness * 100.0, 1)}%"),
        ThermalMetric("NTU", ThermalFmt.fixed(hx.ntu, 2)),
      ),
      detailMetrics = listOf(
        ThermalMetric("LMTD ΔT_lm", ThermalFmt.fixed(hx.logMeanTempDiffK, 2), "K"),
        ThermalMetric("Inlet T_h,in / T_c,in", "${ThermalFmt.fixed(tHotInK, 0)} / ${ThermalFmt.fixed(tColdInK, 0)}", "K"),
        ThermalMetric("Capacity ratio C_r", ThermalFmt.fixed(hx.capacityRatioC, 3)),
        ThermalMetric("Arrangement", if (counterFlow) "Counter-flow" else "Parallel-flow"),
        ThermalMetric("UA", ThermalFmt.siPower(overallUWPerM2K * areaM2), "/K"),
      ),
      visual = ThermalVisualPayload.LineChart(
        xLabel = "NTU = U A / C_min",
        yLabel = "Effectiveness ε",
        series = listOf(
          ThermalSeries(if (counterFlow) "Counter-flow" else "Parallel-flow", xs, ysActive, ThermalSeriesTone.PRIMARY),
          ThermalSeries(if (counterFlow) "Parallel-flow" else "Counter-flow", xs, ysAlt, ThermalSeriesTone.SECONDARY, dashed = true),
        ),
        verticalMarkers = listOf(ThermalVerticalMarker(hx.ntu.toFloat(), "NTU", ThermalSeriesTone.WARNING)),
        yMinOverride = 0f,
        yMaxOverride = 1f,
        caption = "Effectiveness–NTU curve comparing counter-flow and parallel-flow thermal recovery (T_h,in = ${ThermalFmt.fixed(tHotInK, 0)} K, T_c,in = ${ThermalFmt.fixed(tColdInK, 0)} K).",
      ),
      equationReadout = "Q̇ = ε C_min (T_h,in − T_c,in) = U A ΔT_lm",
    )
  }

  fun evalInsulation(
    pipeRadiusM: Double,
    outerRadiusM: Double,
    kInsulWPerMK: Double,
    hOuterWPerM2K: Double,
    tInnerK: Double,
    tAmbientK: Double,
  ): ThermalEvalOutput {
    val rcRes = ThermodynamicsEngine.criticalInsulationRadiusM(kInsulWPerMK, hOuterWPerM2K, isSphere = false)
    val rcM = (rcRes as? ThermoResult.Ok)?.value ?: return ThermalFmt.errorOutput((rcRes as ThermoResult.Err).failure.toString())
    val rMax = max(outerRadiusM * 1.4, rcM * 2.5).coerceAtLeast(pipeRadiusM * 1.5)
    val count = 60
    val xs = FloatArray(count)
    val ys = FloatArray(count)
    val dT = tInnerK - tAmbientK
    for (i in 0 until count) {
      val r = pipeRadiusM * 1.02 + (rMax - pipeRadiusM * 1.02) * i / (count - 1.0)
      xs[i] = (r * 100.0).toFloat() // cm
      val rCond = ln(r / pipeRadiusM) / (2.0 * Math.PI * kInsulWPerMK)
      val rConv = 1.0 / (2.0 * Math.PI * r * hOuterWPerM2K)
      ys[i] = (dT / (rCond + rConv)).toFloat() // W/m
    }
    val qPerM = if (outerRadiusM > pipeRadiusM) {
      dT / (ln(outerRadiusM / pipeRadiusM) / (2.0 * Math.PI * kInsulWPerMK) + 1.0 / (2.0 * Math.PI * outerRadiusM * hOuterWPerM2K))
    } else {
      dT * 2.0 * Math.PI * pipeRadiusM * hOuterWPerM2K
    }
    return ThermalEvalOutput(
      primaryMetrics = listOf(
        ThermalMetric("Critical r_c", ThermalFmt.fixed(rcM * 100.0, 2), "cm", highlight = true),
        ThermalMetric("Loss Q̇/L", ThermalFmt.fixed(qPerM, 1), "W/m"),
        ThermalMetric("State", if (outerRadiusM < rcM) "Below r_c" else "Insulating"),
      ),
      detailMetrics = listOf(
        ThermalMetric("Pipe inner r₁", ThermalFmt.fixed(pipeRadiusM * 100.0, 2), "cm"),
        ThermalMetric("Outer radius r₂", ThermalFmt.fixed(outerRadiusM * 100.0, 2), "cm"),
        ThermalMetric("Insulation k", ThermalFmt.fixed(kInsulWPerMK, 3), "W/(m·K)"),
        ThermalMetric("Outer h", ThermalFmt.fixed(hOuterWPerM2K, 1), "W/(m²·K)"),
      ),
      visual = ThermalVisualPayload.LineChart(
        xLabel = "Outer radius r₂ (cm)",
        yLabel = "Heat loss per length (W/m)",
        series = listOf(ThermalSeries("Q̇/L vs r₂", xs, ys, ThermalSeriesTone.PRIMARY, fillToBottom = true)),
        verticalMarkers = listOf(
          ThermalVerticalMarker((rcM * 100.0).toFloat(), "r_c = k/h", ThermalSeriesTone.WARNING),
          ThermalVerticalMarker((outerRadiusM * 100.0).toFloat(), "r₂", ThermalSeriesTone.SUCCESS),
        ),
        caption = "Heat loss peaks at the critical insulation radius r_c = k/h for a cylinder before declining.",
      ),
      equationReadout = "r_c = k / h = ${ThermalFmt.fixed(rcM * 100.0, 2)} cm",
    )
  }
}
