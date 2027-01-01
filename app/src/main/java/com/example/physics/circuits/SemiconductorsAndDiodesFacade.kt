package com.example.physics.circuits

import com.example.physics.condensedmatter.CondensedMatterEngine
import com.example.physics.condensedmatter.CondensedMatterResult
import com.example.physics.condensedmatter.ElectronicMaterialClass
import com.example.physics.foundations.PhysicalConstants
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Pure Kotlin/JVM facade for C76–C84: Semiconductor fundamentals, intrinsic/extrinsic doping,
 * P/N materials, PN junction electrostatics, Shockley diode, Zener shunt regulator, LED, and photodiode.
 *
 * Reuses [CondensedMatterEngine], [PhysicalConstants], and [ShockleyDiodeDevice] directly.
 */
object SemiconductorsAndDiodesFacade {

  enum class MaterialSample(val label: String, val bandGapEv: Double, val meRel: Double, val mhRel: Double, val muE: Double, val muH: Double, val epsR: Double) {
    GERMANIUM("Ge (0.67 eV)", 0.67, 0.55, 0.37, 0.39, 0.19, 16.0),
    SILICON("Si (1.12 eV)", 1.12, 1.08, 0.56, 0.135, 0.048, 11.7),
    GAAS("GaAs (1.42 eV)", 1.42, 0.067, 0.48, 0.85, 0.04, 12.9),
    GAN("GaN (3.4 eV)", 3.4, 0.20, 0.80, 0.10, 0.003, 9.5),
    DIAMOND("Diamond (5.5 eV)", 5.5, 0.57, 0.80, 0.18, 0.12, 5.7),
  }

  enum class LedColor(val label: String, val forwardVoltageV: Double, val wavelengthNm: Double, val hexColor: Long) {
    IR("IR 940 nm", 1.2, 940.0, 0xFF7F1D1D),
    RED("Red 630 nm", 1.9, 630.0, 0xFFEF4444),
    AMBER("Amber 590 nm", 2.1, 590.0, 0xFFF59E0B),
    GREEN("Green 525 nm", 2.9, 525.0, 0xFF22C55E),
    BLUE("Blue 465 nm", 3.1, 465.0, 0xFF3B82F6),
    UV("UV 395 nm", 3.5, 395.0, 0xFFA855F7),
  }

  data class BandGapResult(
    val materialClass: ElectronicMaterialClass,
    val bandGapEv: Double,
    val temperatureK: Double,
    val thermalEnergyEv: Double,
    val fermiProbAtEc: Double,
    val fermiProbAtEv: Double,
    val energyAxisEv: DoubleArray,
    val fermiOccupancy: DoubleArray,
    val compareGapsEv: DoubleArray,
  )

  data class IntrinsicResult(
    val material: MaterialSample,
    val temperatureK: Double,
    val niM3: Double,
    val ncM3: Double,
    val nvM3: Double,
    val efOffsetFromMidEv: Double,
    val conductivitySPerM: Double,
    val resistivityOhmM: Double,
    val tempsK: DoubleArray,
    val log10Ni: DoubleArray,
  )

  data class ExtrinsicResult(
    val material: MaterialSample,
    val temperatureK: Double,
    val niM3: Double,
    val donorNdM3: Double,
    val acceptorNaM3: Double,
    val electronNM3: Double,
    val holePM3: Double,
    val majorityLabel: String,
    val chargeNeutralityErr: Double,
    val massActionErr: Double,
    val conductivitySPerM: Double,
    val fermiShiftFromEiEv: Double,
    val regimeWarning: String,
    val isDegenerateWarning: Boolean,
  )

  data class PnJunctionResult(
    val temperatureK: Double,
    val naM3: Double,
    val ndM3: Double,
    val biasV: Double,
    val builtInV: Double,
    val barrierV: Double,
    val depletionWidthUm: Double,
    val xpUm: Double,
    val xnUm: Double,
    val peakElectricFieldKVPerCm: Double,
    val junctionCapPfPerMm2: Double,
    val positionsUm: DoubleArray,
    val eFieldKVPerCm: DoubleArray,
    val potentialV: DoubleArray,
    val approximationNote: String,
  )

  data class DiodeCurveResult(
    val saturationCurrentA: Double,
    val idealityN: Double,
    val temperatureK: Double,
    val thermalVoltageMv: Double,
    val probeVoltageV: Double,
    val probeCurrentMa: Double,
    val staticROhm: Double,
    val dynamicROhm: Double,
    val idealCurrentMa: Double,
    val voltagesV: DoubleArray,
    val practicalCurrentMa: DoubleArray,
    val idealThresholdCurrentMa: DoubleArray,
  )

  data class ZenerRegulatorResult(
    val vInV: Double,
    val vZenerV: Double,
    val rSeriesOhm: Double,
    val rLoadOhm: Double,
    val rZenerDynamicOhm: Double,
    val pZenerMaxW: Double,
    val iZenerMinMa: Double,
    val vOutV: Double,
    val iSeriesMa: Double,
    val iLoadMa: Double,
    val iZenerMa: Double,
    val pZenerW: Double,
    val pSeriesW: Double,
    val status: String,
    val isRegulating: Boolean,
    val isOverPower: Boolean,
    val vInSweepV: DoubleArray,
    val vOutSweepV: DoubleArray,
  )

  data class LedCircuitResult(
    val led: LedColor,
    val supplyV: Double,
    val targetCurrentMa: Double,
    val seriesResistorOhm: Double,
    val actualCurrentMa: Double,
    val forwardVoltageAtOpV: Double,
    val ledPowerMw: Double,
    val resistorPowerMw: Double,
    val efficiencyPct: Double,
    val photonEnergyEv: Double,
    val bandGapApproxEv: Double,
    val relativeOpticalFlux: Double,
    val isOverCurrent: Boolean,
    val voltagesV: DoubleArray,
    val currentsMa: DoubleArray,
  )

  data class PhotodiodeResult(
    val irradianceMwPerCm2: Double,
    val wavelengthNm: Double,
    val biasV: Double,
    val loadResistanceOhm: Double,
    val responsivityAPerW: Double,
    val photocurrentMa: Double,
    val darkCurrentNa: Double,
    val diodeCurrentMa: Double,
    val vOpenCircuitV: Double,
    val iShortCircuitMa: Double,
    val operatingVoltageV: Double,
    val operatingCurrentMa: Double,
    val modeLabel: String,
    val voltagesV: DoubleArray,
    val darkCurveMa: DoubleArray,
    val illuminatedCurveMa: DoubleArray,
  )

  private fun invalid(msg: String) = CircuitResult.Err(CircuitFailure.InvalidInput(msg))

  // C76 — Energy bands & Fermi-Dirac occupancy
  fun evaluateBandGap(bandGapEv: Double, temperatureK: Double): CircuitResult<BandGapResult> {
    if (!bandGapEv.isFinite() || !temperatureK.isFinite()) return invalid("Inputs must be finite")
    if (bandGapEv < 0.0 || bandGapEv > 10.0 || temperatureK !in 10.0..1500.0) {
      return invalid("Require E_g in [0, 10] eV and T in [10, 1500] K")
    }
    val clsRes = CondensedMatterEngine.classifyMaterialByBandGapEv(bandGapEv)
    val matClass = when (clsRes) {
      is CondensedMatterResult.Ok -> clsRes.value
      is CondensedMatterResult.Err -> return invalid("Band gap classification failed")
    }
    val eQ = PhysicalConstants.ELEMENTARY_CHARGE_E
    val kBTJ = PhysicalConstants.BOLTZMANN_CONSTANT_KB * temperatureK
    val kBTEv = kBTJ / eQ
    val ecJ = (0.5 * bandGapEv) * eQ
    val evJ = (-0.5 * bandGapEv) * eQ
    val fEc = CondensedMatterEngine.fermiDiracOccupation(ecJ, 0.0, temperatureK)
    val fEv = CondensedMatterEngine.fermiDiracOccupation(evJ, 0.0, temperatureK)

    val n = 81
    val span = max(1.0, bandGapEv * 0.8 + 4.0 * kBTEv)
    val energies = DoubleArray(n)
    val occ = DoubleArray(n)
    for (i in 0 until n) {
      val eEv = -span + 2.0 * span * i / (n - 1)
      energies[i] = eEv
      occ[i] = CondensedMatterEngine.fermiDiracOccupation(eEv * eQ, 0.0, temperatureK)
    }

    return CircuitResult.Ok(
      BandGapResult(
        materialClass = matClass,
        bandGapEv = bandGapEv,
        temperatureK = temperatureK,
        thermalEnergyEv = kBTEv,
        fermiProbAtEc = fEc,
        fermiProbAtEv = fEv,
        energyAxisEv = energies,
        fermiOccupancy = occ,
        compareGapsEv = doubleArrayOf(0.0, 0.67, 1.12, 1.42, 3.4, 5.5),
      ),
    )
  }

  // C77 — Intrinsic semiconductor via CondensedMatterEngine.intrinsicSemiconductor
  fun evaluateIntrinsic(material: MaterialSample, temperatureK: Double): CircuitResult<IntrinsicResult> {
    if (!temperatureK.isFinite() || temperatureK !in 100.0..900.0) {
      return invalid("Temperature must be in [100, 900] K")
    }
    val m0 = PhysicalConstants.ELECTRON_MASS_KG
    val eQ = PhysicalConstants.ELEMENTARY_CHARGE_E
    val res = CondensedMatterEngine.intrinsicSemiconductor(
      bandGapJ = material.bandGapEv * eQ,
      effMassElectronKg = material.meRel * m0,
      effMassHoleKg = material.mhRel * m0,
      temperatureK = temperatureK,
    )
    val r = when (res) {
      is CondensedMatterResult.Ok -> res.value
      is CondensedMatterResult.Err -> return invalid("Intrinsic evaluation failed")
    }
    val sigma = eQ * r.intrinsicCarrierDensityM3 * (material.muE + material.muH)
    val rho = if (sigma > 0.0) 1.0 / sigma else Double.POSITIVE_INFINITY

    val samples = 41
    val temps = DoubleArray(samples)
    val logNi = DoubleArray(samples)
    for (i in 0 until samples) {
      val t = 200.0 + 500.0 * i / (samples - 1)
      temps[i] = t
      val tr = CondensedMatterEngine.intrinsicSemiconductor(
        bandGapJ = material.bandGapEv * eQ,
        effMassElectronKg = material.meRel * m0,
        effMassHoleKg = material.mhRel * m0,
        temperatureK = t,
      )
      val ni = (tr as? CondensedMatterResult.Ok)?.value?.intrinsicCarrierDensityM3 ?: 0.0
      logNi[i] = if (ni > 0.0) kotlin.math.log10(ni) else 0.0
    }

    return CircuitResult.Ok(
      IntrinsicResult(
        material = material,
        temperatureK = temperatureK,
        niM3 = r.intrinsicCarrierDensityM3,
        ncM3 = r.effectiveDosNcM3,
        nvM3 = r.effectiveDosNvM3,
        efOffsetFromMidEv = r.intrinsicFermiOffsetFromMidGapJ / eQ,
        conductivitySPerM = sigma,
        resistivityOhmM = rho,
        tempsK = temps,
        log10Ni = logNi,
      ),
    )
  }

  // C78 & C79 — Extrinsic semiconductor + P/N Fermi-level shift
  fun evaluateExtrinsic(
    material: MaterialSample,
    temperatureK: Double,
    log10NdCm3: Double,
    log10NaCm3: Double,
  ): CircuitResult<ExtrinsicResult> {
    if (!temperatureK.isFinite() || !log10NdCm3.isFinite() || !log10NaCm3.isFinite()) {
      return invalid("Doping and temperature must be finite")
    }
    if (temperatureK !in 100.0..900.0) return invalid("Temperature must be in [100, 900] K")
    val intr = evaluateIntrinsic(material, temperatureK)
    val intrVal = when (intr) {
      is CircuitResult.Ok -> intr.value
      is CircuitResult.Err -> return intr
    }

    val ndM3 = if (log10NdCm3 <= 10.0) 0.0 else Math.pow(10.0, log10NdCm3.coerceIn(10.0, 20.0)) * 1e6
    val naM3 = if (log10NaCm3 <= 10.0) 0.0 else Math.pow(10.0, log10NaCm3.coerceIn(10.0, 20.0)) * 1e6

    val extRes = CondensedMatterEngine.extrinsicSemiconductor(
      intrinsicDensityNiM3 = intrVal.niM3,
      donorDensityNdM3 = ndM3,
      acceptorDensityNaM3 = naM3,
    )
    val ext = when (extRes) {
      is CondensedMatterResult.Ok -> extRes.value
      is CondensedMatterResult.Err -> return invalid("Extrinsic carrier evaluation failed")
    }

    val eQ = PhysicalConstants.ELEMENTARY_CHARGE_E
    val kBTEv = (PhysicalConstants.BOLTZMANN_CONSTANT_KB * temperatureK) / eQ
    val sigma = eQ * (ext.electronDensityM3 * material.muE + ext.holeDensityM3 * material.muH)
    val neutScale = max(1.0, max(max(ext.electronDensityM3, ext.holeDensityM3), max(ndM3, naM3)))
    val neutErr = abs((ext.electronDensityM3 + naM3) - (ext.holeDensityM3 + ndM3)) / neutScale
    val efShift = if (intrVal.niM3 > 0.0 && ext.electronDensityM3 > 0.0) {
      kBTEv * ln(ext.electronDensityM3 / intrVal.niM3)
    } else 0.0

    val netDopant = abs(ndM3 - naM3)
    val isDegenerate = max(ndM3, naM3) > 0.5 * min(intrVal.ncM3, intrVal.nvM3)
    val warning = when {
      temperatureK < 170.0 -> "Freeze-out warning: complete-ionization assumption weakens below ~170 K."
      isDegenerate -> "Degeneracy warning: doping approaches effective DOS; Boltzmann relation degrades."
      netDopant < 5.0 * intrVal.niM3 -> "Intrinsic regime: thermal carriers dominate over doping."
      else -> "Extrinsic exhaustion regime: complete-ionization mass-action model valid."
    }

    return CircuitResult.Ok(
      ExtrinsicResult(
        material = material,
        temperatureK = temperatureK,
        niM3 = intrVal.niM3,
        donorNdM3 = ndM3,
        acceptorNaM3 = naM3,
        electronNM3 = ext.electronDensityM3,
        holePM3 = ext.holeDensityM3,
        majorityLabel = ext.majorityType,
        chargeNeutralityErr = neutErr,
        massActionErr = ext.massActionCheckError,
        conductivitySPerM = sigma,
        fermiShiftFromEiEv = efShift,
        regimeWarning = warning,
        isDegenerateWarning = isDegenerate,
      ),
    )
  }

  // C80 — Abrupt PN junction depletion electrostatics
  fun evaluatePnJunction(
    log10NaCm3: Double,
    log10NdCm3: Double,
    biasV: Double,
    temperatureK: Double = 300.0,
  ): CircuitResult<PnJunctionResult> {
    if (!log10NaCm3.isFinite() || !log10NdCm3.isFinite() || !biasV.isFinite() || !temperatureK.isFinite()) {
      return invalid("PN junction inputs must be finite")
    }
    if (temperatureK !in 200.0..500.0) return invalid("Temperature must be in [200, 500] K")
    val na = Math.pow(10.0, log10NaCm3.coerceIn(14.0, 18.0)) * 1e6
    val nd = Math.pow(10.0, log10NdCm3.coerceIn(14.0, 18.0)) * 1e6

    val intr = evaluateIntrinsic(MaterialSample.SILICON, temperatureK)
    val ni = when (intr) {
      is CircuitResult.Ok -> max(1.0, intr.value.niM3)
      is CircuitResult.Err -> return intr
    }

    val eQ = PhysicalConstants.ELEMENTARY_CHARGE_E
    val eps = PhysicalConstants.VACUUM_PERMITTIVITY_EPS0 * MaterialSample.SILICON.epsR
    val vT = (PhysicalConstants.BOLTZMANN_CONSTANT_KB * temperatureK) / eQ
    val vBi = (vT * ln((na * nd) / (ni * ni))).coerceIn(0.2, 1.12)
    val vBarrier = (vBi - biasV).coerceAtLeast(0.05)

    val wM = sqrt((2.0 * eps / eQ) * ((na + nd) / (na * nd)) * vBarrier)
    val xpM = wM * (nd / (na + nd))
    val xnM = wM * (na / (na + nd))
    val ePeakVm = (eQ * nd * xnM) / eps
    val cJPerM2 = eps / wM

    val samples = 101
    val xMaxUm = max(0.2, wM * 1e6 * 1.4)
    val posUm = DoubleArray(samples)
    val eField = DoubleArray(samples)
    val potV = DoubleArray(samples)
    for (i in 0 until samples) {
      val xUm = -xMaxUm + 2.0 * xMaxUm * i / (samples - 1)
      val xM = xUm * 1e-6
      posUm[i] = xUm
      val eVal = when {
        xM < -xpM -> 0.0
        xM <= 0.0 -> -(eQ * na / eps) * (xM + xpM)
        xM <= xnM -> -(eQ * nd / eps) * (xnM - xM)
        else -> 0.0
      }
      eField[i] = eVal / 1e5 // V/m -> kV/cm
      potV[i] = when {
        xM < -xpM -> 0.0
        xM <= 0.0 -> (eQ * na / (2.0 * eps)) * (xM + xpM) * (xM + xpM)
        xM <= xnM -> vBarrier - (eQ * nd / (2.0 * eps)) * (xnM - xM) * (xnM - xM)
        else -> vBarrier
      }
    }

    val note = if (biasV > vBi - 0.1) {
      "Near/above V_bi: ideal abrupt depletion approximation breaks down under strong forward injection."
    } else {
      "Ideal abrupt Silicon PN junction with full depletion (constant space-charge slabs)."
    }

    return CircuitResult.Ok(
      PnJunctionResult(
        temperatureK = temperatureK,
        naM3 = na,
        ndM3 = nd,
        biasV = biasV,
        builtInV = vBi,
        barrierV = vBarrier,
        depletionWidthUm = wM * 1e6,
        xpUm = xpM * 1e6,
        xnUm = xnM * 1e6,
        peakElectricFieldKVPerCm = abs(ePeakVm) / 1e5,
        junctionCapPfPerMm2 = cJPerM2 * 1e6, // F/m^2 * 1e-6 m^2/mm^2 * 1e12 pF/F = 1e6
        positionsUm = posUm,
        eFieldKVPerCm = eField,
        potentialV = potV,
        approximationNote = note,
      ),
    )
  }

  // C81 — Shockley diode I–V reusing ShockleyDiodeDevice
  fun evaluateDiodeCurve(
    saturationCurrentPa: Double = 1.0,
    idealityN: Double = 1.5,
    temperatureK: Double = 300.0,
    probeVoltageV: Double = 0.68,
  ): CircuitResult<DiodeCurveResult> {
    if (!saturationCurrentPa.isFinite() || !idealityN.isFinite() ||
      !temperatureK.isFinite() || !probeVoltageV.isFinite()
    ) return invalid("Diode parameters must be finite")
    if (saturationCurrentPa <= 0.0 || idealityN !in 0.8..3.0 || temperatureK !in 200.0..450.0) {
      return invalid("Require I_s > 0, n in [0.8, 3], T in [200, 450] K")
    }
    val iSatA = saturationCurrentPa * 1e-12
    val device = ShockleyDiodeDevice(saturationCurrentA = iSatA, idealityFactorN = idealityN, temperatureK = temperatureK)
    val nPts = 121
    val vs = DoubleArray(nPts)
    val iPrac = DoubleArray(nPts)
    val iIdeal = DoubleArray(nPts)
    for (i in 0 until nPts) {
      val v = -0.8 + 1.75 * i / (nPts - 1)
      vs[i] = v
      iPrac[i] = (device.evaluate(v).currentA * 1e3).coerceIn(-0.05, 80.0)
      iIdeal[i] = if (v > 0.7) ((v - 0.7) / 2.5 * 1000.0).coerceAtMost(80.0) else 0.0
    }
    val eval = device.evaluate(probeVoltageV)
    val iProbeMa = (eval.currentA * 1e3)
    val rStatic = if (abs(eval.currentA) > 1e-15) probeVoltageV / eval.currentA else Double.POSITIVE_INFINITY
    val rDyn = if (abs(eval.conductanceS) > 1e-15) 1.0 / eval.conductanceS else Double.POSITIVE_INFINITY
    val iIdealProbe = if (probeVoltageV > 0.7) (probeVoltageV - 0.7) / 2.5 * 1000.0 else 0.0

    return CircuitResult.Ok(
      DiodeCurveResult(
        saturationCurrentA = iSatA,
        idealityN = idealityN,
        temperatureK = temperatureK,
        thermalVoltageMv = device.thermalVoltageV * 1e3,
        probeVoltageV = probeVoltageV,
        probeCurrentMa = iProbeMa,
        staticROhm = rStatic,
        dynamicROhm = rDyn,
        idealCurrentMa = iIdealProbe,
        voltagesV = vs,
        practicalCurrentMa = iPrac,
        idealThresholdCurrentMa = iIdeal,
      ),
    )
  }

  // C82 — Zener diode shunt voltage regulator
  fun evaluateZenerRegulator(
    vInV: Double,
    vZenerV: Double,
    rSeriesOhm: Double,
    rLoadOhm: Double,
    rZenerDynamicOhm: Double = 5.0,
    pZenerMaxW: Double = 0.5,
    iZenerMinMa: Double = 2.0,
  ): CircuitResult<ZenerRegulatorResult> {
    if (!vInV.isFinite() || !vZenerV.isFinite() || !rSeriesOhm.isFinite() ||
      !rLoadOhm.isFinite() || !rZenerDynamicOhm.isFinite() || !pZenerMaxW.isFinite()
    ) return invalid("Zener inputs must be finite")
    if (vInV < 0.0 || vZenerV <= 0.5 || rSeriesOhm <= 0.0 || rLoadOhm <= 0.0 || rZenerDynamicOhm < 0.0 || pZenerMaxW <= 0.0) {
      return invalid("Require V_in >= 0, V_z > 0.5, R_s, R_L, P_max > 0")
    }

    val vTh = vInV * rLoadOhm / (rSeriesOhm + rLoadOhm)
    val rTh = (rSeriesOhm * rLoadOhm) / (rSeriesOhm + rLoadOhm)
    val vOut: Double
    val iZ: Double
    if (vTh <= vZenerV) {
      vOut = vTh
      iZ = 0.0
    } else {
      iZ = (vTh - vZenerV) / (rTh + rZenerDynamicOhm)
      vOut = vZenerV + iZ * rZenerDynamicOhm
    }
    val iL = vOut / rLoadOhm
    val iS = (vInV - vOut) / rSeriesOhm
    val pZ = vOut * iZ
    val pS = iS * iS * rSeriesOhm
    val iZMa = iZ * 1e3
    val overPower = pZ > pZenerMaxW
    val regulating = iZMa >= iZenerMinMa && !overPower
    val status = when {
      overPower -> "OVER-POWER! Exceeds P_z,max"
      vTh <= vZenerV -> "DROPOUT (unregulated)"
      iZMa < iZenerMinMa -> "BELOW KNEE (weak regulation)"
      else -> "REGULATING (safe)"
    }

    val sweepN = 61
    val vInSweep = DoubleArray(sweepN)
    val vOutSweep = DoubleArray(sweepN)
    val vMaxSweep = max(vInV * 1.4, vZenerV * 2.5)
    for (i in 0 until sweepN) {
      val vs = vMaxSweep * i / (sweepN - 1)
      vInSweep[i] = vs
      val vt = vs * rLoadOhm / (rSeriesOhm + rLoadOhm)
      vOutSweep[i] = if (vt <= vZenerV) vt else vZenerV + (vt - vZenerV) * rZenerDynamicOhm / (rTh + rZenerDynamicOhm)
    }

    return CircuitResult.Ok(
      ZenerRegulatorResult(
        vInV = vInV,
        vZenerV = vZenerV,
        rSeriesOhm = rSeriesOhm,
        rLoadOhm = rLoadOhm,
        rZenerDynamicOhm = rZenerDynamicOhm,
        pZenerMaxW = pZenerMaxW,
        iZenerMinMa = iZenerMinMa,
        vOutV = vOut,
        iSeriesMa = iS * 1e3,
        iLoadMa = iL * 1e3,
        iZenerMa = iZMa,
        pZenerW = pZ,
        pSeriesW = pS,
        status = status,
        isRegulating = regulating,
        isOverPower = overPower,
        vInSweepV = vInSweep,
        vOutSweepV = vOutSweep,
      ),
    )
  }

  // C83 — LED circuit & band-gap wavelength model
  fun evaluateLed(
    led: LedColor,
    supplyV: Double,
    targetCurrentMa: Double,
    seriesResistorOhm: Double? = null,
    maxRatedCurrentMa: Double = 30.0,
  ): CircuitResult<LedCircuitResult> {
    if (!supplyV.isFinite() || !targetCurrentMa.isFinite() || (seriesResistorOhm != null && !seriesResistorOhm.isFinite())) {
      return invalid("LED parameters must be finite")
    }
    if (supplyV <= 0.0 || targetCurrentMa <= 0.0) return invalid("Require V_s > 0 and I_target > 0")

    val photonEv = (PhysicalConstants.PLANCK_CONSTANT_H * PhysicalConstants.SPEED_OF_LIGHT_C) /
      (led.wavelengthNm * 1e-9 * PhysicalConstants.ELEMENTARY_CHARGE_E)
    val iSat = 1e-18
    val n = 2.2
    val tempK = 300.0
    val vT = (PhysicalConstants.BOLTZMANN_CONSTANT_KB * tempK) / PhysicalConstants.ELEMENTARY_CHARGE_E
    val iSatAdj = (targetCurrentMa * 1e-3) / (exp(led.forwardVoltageV / (n * vT)) - 1.0)
    val diode = ShockleyDiodeDevice(
      saturationCurrentA = max(1e-30, iSatAdj),
      idealityFactorN = n,
      temperatureK = tempK,
    )

    val rSized = if (supplyV > led.forwardVoltageV) {
      (supplyV - led.forwardVoltageV) / (targetCurrentMa * 1e-3)
    } else 0.0
    val rUse = (seriesResistorOhm ?: rSized).coerceAtLeast(1.0)
    val actualI = if (supplyV > led.forwardVoltageV) {
      (supplyV - led.forwardVoltageV) / rUse
    } else 0.0
    val actualMa = actualI * 1e3
    val ledPowerMw = led.forwardVoltageV * actualMa
    val resPowerMw = actualI * actualI * rUse * 1e3
    val eff = if (supplyV > 0.0 && actualMa > 0.0) 100.0 * led.forwardVoltageV / supplyV else 0.0
    // Explicitly simplified relative flux model with mild thermal droop above rated current
    val normI = actualMa / 20.0
    val flux = (normI / (1.0 + 0.12 * normI * normI)).coerceAtLeast(0.0)

    val pts = 81
    val vs = DoubleArray(pts)
    val cs = DoubleArray(pts)
    for (i in 0 until pts) {
      val v = led.forwardVoltageV * 1.25 * i / (pts - 1)
      vs[i] = v
      cs[i] = (diode.evaluate(v).currentA * 1e3).coerceIn(0.0, 60.0)
    }
    // Keep unused iSat ref clean
    val _unused = iSat

    return CircuitResult.Ok(
      LedCircuitResult(
        led = led,
        supplyV = supplyV,
        targetCurrentMa = targetCurrentMa,
        seriesResistorOhm = rUse,
        actualCurrentMa = actualMa,
        forwardVoltageAtOpV = led.forwardVoltageV,
        ledPowerMw = ledPowerMw,
        resistorPowerMw = resPowerMw,
        efficiencyPct = eff,
        photonEnergyEv = photonEv,
        bandGapApproxEv = photonEv,
        relativeOpticalFlux = flux,
        isOverCurrent = actualMa > maxRatedCurrentMa,
        voltagesV = vs,
        currentsMa = cs,
      ),
    )
  }

  // C84 — Photodiode (photovoltaic & photoconductive modes)
  fun evaluatePhotodiode(
    irradianceMwPerCm2: Double,
    wavelengthNm: Double,
    biasV: Double,
    loadResistanceOhm: Double = 1000.0,
    areaMm2: Double = 1.0,
    quantumEfficiency: Double = 0.78,
  ): CircuitResult<PhotodiodeResult> {
    if (!irradianceMwPerCm2.isFinite() || !wavelengthNm.isFinite() || !biasV.isFinite() || !loadResistanceOhm.isFinite()) {
      return invalid("Photodiode inputs must be finite")
    }
    if (irradianceMwPerCm2 < 0.0 || wavelengthNm !in 300.0..1200.0 || loadResistanceOhm <= 0.0) {
      return invalid("Require irradiance >= 0, λ in [300, 1200] nm, R_L > 0")
    }
    val eQ = PhysicalConstants.ELEMENTARY_CHARGE_E
    val hc = PhysicalConstants.PLANCK_CONSTANT_H * PhysicalConstants.SPEED_OF_LIGHT_C
    // Responsivity R(λ) = η q λ / (h c) (A/W)
    val responsivity = (quantumEfficiency * eQ * (wavelengthNm * 1e-9)) / hc
    // Optical power in watts = (mW/cm^2) * 1e-3 * (areaMm2 * 1e-2 cm^2)
    val pOptW = irradianceMwPerCm2 * 1e-3 * areaMm2 * 1e-2
    val iPhA = responsivity * pOptW
    val iSatA = 1e-9
    val diode = ShockleyDiodeDevice(saturationCurrentA = iSatA, idealityFactorN = 1.2, temperatureK = 300.0)
    val vT = diode.thermalVoltageV
    val vOc = if (iPhA > 0.0) 1.2 * vT * ln(1.0 + iPhA / iSatA) else 0.0
    val iDarkOp = diode.evaluate(biasV).currentA
    val iTotalOp = iDarkOp - iPhA
    val modeLabel = when {
      biasV < -0.05 -> "Photoconductive (reverse bias)"
      biasV > 0.05 -> "Forward-biased"
      else -> "Photovoltaic (0 V bias)"
    }

    val pts = 91
    val vs = DoubleArray(pts)
    val darkC = DoubleArray(pts)
    val illumC = DoubleArray(pts)
    for (i in 0 until pts) {
      val v = -5.0 + 5.75 * i / (pts - 1)
      vs[i] = v
      val id = diode.evaluate(v).currentA
      darkC[i] = (id * 1e3).coerceIn(-1.0, 2.0)
      illumC[i] = ((id - iPhA) * 1e3).coerceIn(-1.0, 2.0)
    }

    return CircuitResult.Ok(
      PhotodiodeResult(
        irradianceMwPerCm2 = irradianceMwPerCm2,
        wavelengthNm = wavelengthNm,
        biasV = biasV,
        loadResistanceOhm = loadResistanceOhm,
        responsivityAPerW = responsivity,
        photocurrentMa = iPhA * 1e3,
        darkCurrentNa = abs(diode.evaluate(min(0.0, biasV)).currentA) * 1e9,
        diodeCurrentMa = iTotalOp * 1e3,
        vOpenCircuitV = vOc,
        iShortCircuitMa = iPhA * 1e3,
        operatingVoltageV = biasV,
        operatingCurrentMa = iTotalOp * 1e3,
        modeLabel = modeLabel,
        voltagesV = vs,
        darkCurveMa = darkC,
        illuminatedCurveMa = illumC,
      ),
    )
  }
}
