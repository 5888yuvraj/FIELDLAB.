package com.example.physics.circuits

import com.example.physics.foundations.PhysicalConstants
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Pure Kotlin/JVM physics facade for CI-19 Current Electricity Foundations (`C1–C12`).
 *
 * Reuses [CircuitAnalysisEngine.driftSummary], [CircuitAnalysisEngine.wireResistanceOhm],
 * and [PhysicalConstants.ELEMENTARY_CHARGE_E].
 */
object CurrentFundamentalsFacade {

  enum class MaterialPreset(
    val label: String,
    val category: String,
    val resistivityOhmM: Double,
    val carrierDensityM3: Double,
    val bandGapEvLabel: String,
  ) {
    COPPER("Copper", "Conductor", 1.68e-8, 8.49e28, "Overlapping bands"),
    ALUMINUM("Aluminum", "Conductor", 2.82e-8, 1.81e29, "Overlapping bands"),
    NICHROME("Nichrome", "Alloy conductor", 1.10e-6, 9.0e28, "Overlapping bands"),
    SILICON_DOPED("Silicon (doped)", "Semiconductor", 1.0e-3, 1.0e23, "~1.1 eV (Si)"),
    SILICON_INTRINSIC("Silicon (intrinsic)", "Semiconductor", 2.3e3, 1.0e16, "~1.12 eV (Si)"),
    GLASS("Soda-lime glass", "Insulator", 1.0e12, 1.0e10, "> 5 eV"),
    PTFE("PTFE (Teflon)", "Insulator", 1.0e16, 1.0e6, "> 7 eV"),
  }

  enum class CurrentProfile(val label: String) {
    CONSTANT("Constant DC"),
    LINEAR_RAMP("Linear ramp"),
    SINUSOIDAL("Half-sine pulse"),
    EXP_DECAY("Exponential decay"),
  }

  enum class ViDevice(val label: String) {
    OHMIC("Ohmic resistor"),
    FILAMENT("Tungsten filament"),
    DIODE("Shockley diode"),
  }

  // C1 — Electric current I = ΔQ / Δt
  data class CurrentChargeResult(
    val currentA: Double,
    val chargeC: Double,
    val timeS: Double,
    val electronsPerSecond: Double,
    val totalElectrons: Double,
  )

  fun evaluateCurrent(chargeC: Double, timeS: Double): CurrentChargeResult {
    val q = chargeC.coerceIn(-200.0, 200.0)
    val t = timeS.coerceIn(0.1, 60.0)
    val i = q / t
    val e = PhysicalConstants.ELEMENTARY_CHARGE_E
    return CurrentChargeResult(
      currentA = i,
      chargeC = q,
      timeS = t,
      electronsPerSecond = abs(i) / e,
      totalElectrons = abs(q) / e,
    )
  }

  // C2 — Conventional current and electron flow
  data class ConventionalElectronResult(
    val signedCurrentA: Double,
    val conventionalDirection: String,
    val electronFlowDirection: String,
    val electronRatePerS: Double,
    val driftSpeedMmPerS: Double,
  )

  fun evaluateConventionalVsElectron(currentA: Double, areaMm2: Double): ConventionalElectronResult {
    val i = currentA.coerceIn(-20.0, 20.0)
    val a = areaMm2.coerceIn(0.2, 20.0) * 1e-6
    val drift = (CircuitAnalysisEngine.driftSummary(
      currentA = abs(i),
      areaM2 = a,
      carrierDensityM3 = MaterialPreset.COPPER.carrierDensityM3,
      carrierChargeC = PhysicalConstants.ELEMENTARY_CHARGE_E,
    ) as CircuitResult.Ok).value
    val convDir = when {
      i > 0.0 -> "Right (+x)"
      i < 0.0 -> "Left (−x)"
      else -> "Zero (no net flow)"
    }
    val elecDir = when {
      i > 0.0 -> "Left (−x)"
      i < 0.0 -> "Right (+x)"
      else -> "Zero (random thermal motion only)"
    }
    return ConventionalElectronResult(
      signedCurrentA = i,
      conventionalDirection = convDir,
      electronFlowDirection = elecDir,
      electronRatePerS = abs(i) / PhysicalConstants.ELEMENTARY_CHARGE_E,
      driftSpeedMmPerS = drift.driftVelocityMPerS * 1e3,
    )
  }

  // C3, C4, C5 — Current density, drift velocity, mobility
  data class DriftAndMobilityResult(
    val summary: DriftSummary,
    val areaM2: Double,
    val conductivitySPerM: Double,
    val resistivityOhmM: Double,
    val material: MaterialPreset,
  )

  fun evaluateDrift(
    currentA: Double,
    areaMm2: Double,
    material: MaterialPreset,
  ): DriftAndMobilityResult {
    val i = currentA.coerceIn(0.05, 50.0)
    val a = areaMm2.coerceIn(0.2, 25.0) * 1e-6
    val sigma = 1.0 / material.resistivityOhmM
    val summary = (CircuitAnalysisEngine.driftSummary(
      currentA = i,
      areaM2 = a,
      carrierDensityM3 = material.carrierDensityM3,
      carrierChargeC = PhysicalConstants.ELEMENTARY_CHARGE_E,
      conductivitySPerM = sigma,
    ) as CircuitResult.Ok).value
    return DriftAndMobilityResult(
      summary = summary,
      areaM2 = a,
      conductivitySPerM = sigma,
      resistivityOhmM = material.resistivityOhmM,
      material = material,
    )
  }

  // C6 — Current and charge relationship Q(t) = ∫ I(t) dt
  data class ChargeIntegralResult(
    val profile: CurrentProfile,
    val peakCurrentA: Double,
    val durationS: Double,
    val totalChargeC: Double,
    val averageCurrentA: Double,
    val timesS: DoubleArray,
    val currentsA: DoubleArray,
    val cumulativeChargeC: DoubleArray,
  )

  fun evaluateChargeIntegral(
    profile: CurrentProfile,
    peakCurrentA: Double,
    durationS: Double,
  ): ChargeIntegralResult {
    val iPeak = peakCurrentA.coerceIn(0.1, 20.0)
    val tEnd = durationS.coerceIn(0.5, 20.0)
    val samples = 61
    val times = DoubleArray(samples) { idx -> tEnd * idx / (samples - 1) }
    val iFn: (Double) -> Double = when (profile) {
      CurrentProfile.CONSTANT -> { _ -> iPeak }
      CurrentProfile.LINEAR_RAMP -> { t -> iPeak * (t / tEnd) }
      CurrentProfile.SINUSOIDAL -> { t -> iPeak * sin(PI * t / tEnd) }
      CurrentProfile.EXP_DECAY -> { t -> iPeak * exp(-3.0 * t / tEnd) }
    }
    val currents = DoubleArray(samples) { idx -> iFn(times[idx]) }
    val cumQ = DoubleArray(samples)
    // Trapezoidal accumulation (exact on linear/constant; high precision for smooth curves)
    for (idx in 1 until samples) {
      val dt = times[idx] - times[idx - 1]
      cumQ[idx] = cumQ[idx - 1] + 0.5 * (currents[idx - 1] + currents[idx]) * dt
    }
    val qTot = cumQ.last()
    return ChargeIntegralResult(
      profile = profile,
      peakCurrentA = iPeak,
      durationS = tEnd,
      totalChargeC = qTot,
      averageCurrentA = qTot / tEnd,
      timesS = times,
      currentsA = currents,
      cumulativeChargeC = cumQ,
    )
  }

  // C7, C8, C9 — Material classes, conductivity σ, resistivity ρ
  data class MaterialPropertyResult(
    val material: MaterialPreset,
    val resistivityOhmM: Double,
    val conductivitySPerM: Double,
    val reciprocalResidual: Double,
    val log10Conductivity: Double,
  )

  fun evaluateMaterialProperty(material: MaterialPreset): MaterialPropertyResult {
    val rho = material.resistivityOhmM
    val sigma = 1.0 / rho
    return MaterialPropertyResult(
      material = material,
      resistivityOhmM = rho,
      conductivitySPerM = sigma,
      reciprocalResidual = abs(rho * sigma - 1.0),
      log10Conductivity = log10(sigma),
    )
  }

  // C10 — Wire resistance R = ρ L / A
  data class ResistanceResult(
    val material: MaterialPreset,
    val lengthM: Double,
    val areaM2: Double,
    val resistanceOhm: Double,
    val conductanceS: Double,
    val doubleLengthResistanceOhm: Double,
    val doubleAreaResistanceOhm: Double,
  )

  fun evaluateResistance(
    material: MaterialPreset,
    lengthM: Double,
    areaMm2: Double,
  ): ResistanceResult {
    val l = lengthM.coerceIn(0.2, 100.0)
    val a = areaMm2.coerceIn(0.1, 20.0) * 1e-6
    val r = (CircuitAnalysisEngine.wireResistanceOhm(material.resistivityOhmM, l, a) as CircuitResult.Ok).value
    val r2L = (CircuitAnalysisEngine.wireResistanceOhm(material.resistivityOhmM, l * 2.0, a) as CircuitResult.Ok).value
    val r2A = (CircuitAnalysisEngine.wireResistanceOhm(material.resistivityOhmM, l, a * 2.0) as CircuitResult.Ok).value
    return ResistanceResult(
      material = material,
      lengthM = l,
      areaM2 = a,
      resistanceOhm = r,
      conductanceS = if (r > 0.0) 1.0 / r else Double.POSITIVE_INFINITY,
      doubleLengthResistanceOhm = r2L,
      doubleAreaResistanceOhm = r2A,
    )
  }

  // C11 — Ohm's law V = I R
  data class OhmsLawResult(
    val voltageV: Double,
    val resistanceOhm: Double,
    val currentA: Double,
    val powerW: Double,
    val conductanceS: Double,
  )

  fun evaluateOhmsLaw(voltageV: Double, resistanceOhm: Double): OhmsLawResult {
    val v = voltageV.coerceIn(0.0, 50.0)
    val r = resistanceOhm.coerceIn(1.0, 1000.0)
    val i = v / r
    return OhmsLawResult(
      voltageV = v,
      resistanceOhm = r,
      currentA = i,
      powerW = v * i,
      conductanceS = 1.0 / r,
    )
  }

  // C12 — V-I characteristics (ohmic, tungsten filament, Shockley diode)
  data class ViCurveResult(
    val device: ViDevice,
    val operatingVoltageV: Double,
    val operatingCurrentA: Double,
    val staticResistanceOhm: Double,
    val dynamicResistanceOhm: Double,
    val voltagesV: DoubleArray,
    val currentsA: DoubleArray,
    val isLinear: Boolean,
  )

  fun evaluateViCurve(
    device: ViDevice,
    resistanceOhm: Double,
    operatingVoltageV: Double,
  ): ViCurveResult {
    val r0 = resistanceOhm.coerceIn(5.0, 200.0)
    val samples = 61
    val vMin: Double
    val vMax: Double
    val iFn: (Double) -> Double
    when (device) {
      ViDevice.OHMIC -> {
        vMin = -10.0; vMax = 10.0
        iFn = { v -> v / r0 }
      }
      ViDevice.FILAMENT -> {
        vMin = -12.0; vMax = 12.0
        // Smooth nonlinear self-heating model: R_eff(V) = R0 * sqrt(1 + (|V|/V_ref)^2) -> sub-linear I(V)
        val vRef = 3.0
        iFn = { v ->
          val rEff = r0 * (1.0 + 0.35 * abs(v) / vRef)
          v / rEff
        }
      }
      ViDevice.DIODE -> {
        vMin = -1.0; vMax = 0.85
        // Ideal Shockley equation I = I_s (exp(V / (n V_T)) - 1), safely clamped against overflow
        val iSat = 1e-12
        val nVt = 1.2 * 0.02585
        iFn = { v ->
          val arg = (v / nVt).coerceIn(-40.0, 32.0)
          (iSat * (exp(arg) - 1.0)).coerceIn(-0.01, 2.0)
        }
      }
    }
    val vOp = operatingVoltageV.coerceIn(vMin, vMax)
    val iOp = iFn(vOp)
    val dv = 1e-4 * (vMax - vMin)
    val dIdV = (iFn((vOp + dv).coerceAtMost(vMax)) - iFn((vOp - dv).coerceAtLeast(vMin))) /
      max(1e-9, ((vOp + dv).coerceAtMost(vMax) - (vOp - dv).coerceAtLeast(vMin)))
    val rStatic = if (abs(iOp) > 1e-12) abs(vOp / iOp) else Double.POSITIVE_INFINITY
    val rDyn = if (abs(dIdV) > 1e-12) abs(1.0 / dIdV) else Double.POSITIVE_INFINITY

    val vs = DoubleArray(samples) { idx -> vMin + (vMax - vMin) * idx / (samples - 1) }
    val isArr = DoubleArray(samples) { idx -> iFn(vs[idx]) }

    return ViCurveResult(
      device = device,
      operatingVoltageV = vOp,
      operatingCurrentA = iOp,
      staticResistanceOhm = rStatic,
      dynamicResistanceOhm = rDyn,
      voltagesV = vs,
      currentsA = isArr,
      isLinear = device == ViDevice.OHMIC,
    )
  }

  fun formatSci(value: Double, digits: Int = 3): String {
    if (!value.isFinite()) return "—"
    if (value == 0.0) return "0"
    val a = abs(value)
    return if (a in 0.001..9999.0) {
      "%.${min(digits, 3)}f".format(value)
    } else {
      "%.${max(1, digits - 1)}e".format(value)
    }
  }
}
