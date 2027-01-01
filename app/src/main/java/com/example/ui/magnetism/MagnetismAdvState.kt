package com.example.ui.magnetism

import androidx.compose.runtime.Immutable

@Immutable
data class MagnetismAdvState(
  // EM-C: Currents & potentials
  val currentA: Double = 10.0,
  val current2A: Double = 6.0,
  val wireLenM: Double = 1.0,
  val probeRCm: Double = 4.0,
  val wireRadCm: Double = 2.0,
  val loopRadCm: Double = 5.0,
  val zCm: Double = 3.0,
  val turns: Int = 200,
  val solLenCm: Double = 20.0,
  val toroidOuterCm: Double = 8.0,
  val muR: Double = 1.0,
  // EM36–EM39: Dedicated square-loop, wire-superposition, and vector-potential gauge reference
  val sqLoopSideCm: Double = 8.0,
  val sqLoopZCm: Double = 2.0,
  val wireSepCm: Double = 8.0,
  val probeXCm: Double = 2.0,
  val aRefRadiusM: Double = 1.0,
  // EM-D: Induction, inductance, energy, braking, generator
  val bMt: Double = 120.0,
  val areaCm2: Double = 50.0,
  val freqHz: Double = 10.0,
  val timeMs: Double = 12.0,
  val speedMps: Double = 8.0,
  val railLenCm: Double = 25.0,
  val plateThicknessMm: Double = 3.0,
  val plateSigmaMsPerM: Double = 35.0,
  val rOhm: Double = 10.0,
  val dBdtTPerS: Double = 2.0,
  val couplingK: Double = 0.75,
  val coil2Turns: Int = 160,
  val energyBFieldT: Double = 0.5,
  val lMh: Double = 200.0,
  val supplyV: Double = 24.0,
  val rpm: Double = 600.0,
  // EM-E: Devices & motors (EM57–EM59 separated, EM62–EM64 distinct)
  val gapMm: Double = 2.0,
  val springN: Double = 1.5,
  val poles: Int = 4,
  val isInductionMotor: Boolean = false,
  val syncExcitationV: Double = 140.0,
  val syncReactanceOhm: Double = 4.0,
  val syncLoadAngleDeg: Double = 25.0,
  val nPrimary: Int = 100,
  val nSecondary: Int = 250,
  val massKg: Double = 0.5,
  val bGapT: Double = 0.8,
  val maglevGainK: Double = 25.0,
  val bearingOffsetMm: Double = 0.3,
  val bearingRpm: Double = 6000.0,
  val actuatorSpringK: Double = 400.0,
  val actuatorStrokeMm: Double = 2.5,
  val relayContactClosed: Boolean = false,
  // EM-F: Maxwell equations (EM65–EM70 dedicated physical inputs)
  val qEncNc: Double = 5.0,
  val gaussRadiusCm: Double = 10.0,
  val gaussDipoleM: Double = 2.0,
  val maxwellLoopRadiusCm: Double = 6.0,
  val iCondA: Double = 2.5,
  val dRhoDt: Double = 0.0,
  val divJ: Double = 0.0,
  // EM-F: Waves, Fresnel, polarization & spectrum (EM80–EM86 dedicated per-band log10(f))
  val epsR: Double = 2.25,
  val epsR2: Double = 4.0,
  val waveFreqMhz: Double = 300.0,
  val sigmaSPerM: Double = 0.0,
  val eAmpVPerM: Double = 120.0,
  val exAmp: Double = 1.0,
  val eyAmp: Double = 1.0,
  val deltaDeg: Double = 90.0,
  val phaseDeg: Double = 0.0,
  val logFreqHz: Double = 14.7,
  val specRadioLogF: Double = 7.0,
  val specMicroLogF: Double = 10.0,
  val specIrLogF: Double = 13.0,
  val specVisLogF: Double = 14.7,
  val specUvLogF: Double = 15.5,
  val specXGammaLogF: Double = 18.5,
  // EM87: Independent boundary conditions (defaults satisfy both E & B interface laws)
  val bcElectricTab: Boolean = true,
  val bcEpsR1: Double = 1.0,
  val bcEpsR2: Double = 4.0,
  val bcE1Norm: Double = 400.0,
  val bcE1Tang: Double = 150.0,
  val bcE2Norm: Double = 100.0,
  val bcE2Tang: Double = 150.0,
  val bcSigmaNc: Double = 0.0,
  val bcMuR1: Double = 1.0,
  val bcMuR2: Double = 4.0,
  val bcB1Norm: Double = 0.2,
  val bcB1Tang: Double = 0.1,
  val bcB2Norm: Double = 0.2,
  val bcB2Tang: Double = 0.4,
  val bcKFree: Double = 0.0,
  // EM88–EM89: Waveguides & resonant cavities
  val wgACm: Double = 2.286,
  val wgBCm: Double = 1.016,
  val wgDCm: Double = 3.0,
  val wgFreqGhz: Double = 10.0,
  val wgEpsR: Double = 1.0,
  val wgCircular: Boolean = false,
  val wgTe: Boolean = true,
  val modeM: Int = 1,
  val modeN: Int = 0,
  val modeP: Int = 1,
  // EM90–EM93: Antennas & scattering
  val isHalfWaveDipole: Boolean = true,
  val antennaRangeM: Double = 2.0,
  val particleRadNm: Double = 30.0,
  val wavelengthNm: Double = 550.0,
  val scatterRefractiveIndex: Double = 1.50,
  // EM94–EM96: Skin effect, dielectric loss, magnetic dispersion
  val skinLogSigma: Double = 7.76, // ~5.8e7 S/m (copper)
  val skinMuR: Double = 1.0,
  val dielSigmaSPerM: Double = 0.05,
  val muStatic: Double = 200.0,
  val muRelaxFreqMhz: Double = 50.0,
  // EM97–EM99: Plasma & MHD
  val logPlasmaDensity: Double = 16.0,
  val plasmaBT: Double = 0.5,
  val plasmaFreqRatio: Double = 1.5,
  val mhdPressureLogPa: Double = -2.0,
  val mhdAngleDeg: Double = 45.0,
  // EM100–EM101: Relativistic EM & tensors (isolated from EM97–EM99 plasmaBT and EM104 cherenkovBeta)
  val betaBoost: Double = 0.6,
  val relEyMvPerM: Double = 12.0,
  val relBzT: Double = 0.8,
  val tensorShowBoosted: Boolean = true,
  // EM102–EM104: Larmor, Synchrotron, Cherenkov
  val larmorChargeE: Double = 1.0,
  val larmorLogAccel: Double = 18.0,
  val synchGamma: Double = 200.0,
  val synchBendRadiusM: Double = 5.0,
  val synchChargeE: Double = 1.0,
  val cherenkovBeta: Double = 0.85,
  val mediumIndexN: Double = 1.33,
  // EM105: FDTD
  val fdtdSteps: Int = 36,
  val fdtdEpsSlab: Double = 1.0,
)

/**
 * Resets ONLY the parameters owned by [mode], never wiping unrelated mode-group state.
 */
internal fun resetAdvStateForMode(mode: MagnetismMode, a: MagnetismAdvState): MagnetismAdvState {
  val d = MagnetismAdvState()
  return when (mode) {
    MagnetismMode.BIOT_SAVART_LAW, MagnetismMode.MAGNETIC_FIELD_STRAIGHT_WIRE ->
      a.copy(currentA = d.currentA, wireLenM = d.wireLenM, probeRCm = d.probeRCm, muR = d.muR)
    MagnetismMode.AMPERE_CIRCUITAL_LAW ->
      a.copy(currentA = d.currentA, wireRadCm = d.wireRadCm, probeRCm = d.probeRCm, muR = d.muR)
    MagnetismMode.MAGNETIC_FIELD_CIRCULAR_LOOP, MagnetismMode.MAGNETIC_FIELD_LOOP_AXIS ->
      a.copy(currentA = d.currentA, loopRadCm = d.loopRadCm, zCm = d.zCm, turns = d.turns, muR = d.muR)
    MagnetismMode.MAGNETIC_FIELD_SOLENOID, MagnetismMode.MAGNETIC_FIELD_TOROID ->
      a.copy(turns = d.turns, currentA = d.currentA, solLenCm = d.solLenCm, loopRadCm = d.loopRadCm, toroidOuterCm = d.toroidOuterCm, zCm = d.zCm, muR = d.muR)
    MagnetismMode.MAGNETIC_FIELD_CURRENT_DISTRIBUTIONS ->
      a.copy(currentA = d.currentA, sqLoopSideCm = d.sqLoopSideCm, sqLoopZCm = d.sqLoopZCm, muR = d.muR)
    MagnetismMode.SUPERPOSITION_MAGNETIC_FIELDS ->
      a.copy(currentA = d.currentA, current2A = d.current2A, wireSepCm = d.wireSepCm, probeXCm = d.probeXCm, muR = d.muR)
    MagnetismMode.MAGNETIC_VECTOR_POTENTIAL ->
      a.copy(currentA = d.currentA, probeRCm = d.probeRCm, aRefRadiusM = d.aRefRadiusM, muR = d.muR)
    MagnetismMode.MAGNETIC_SCALAR_POTENTIAL ->
      a.copy(currentA = d.currentA, loopRadCm = d.loopRadCm, zCm = d.zCm, muR = d.muR)
    MagnetismMode.ELECTROMAGNETIC_INDUCTION, MagnetismMode.FARADAYS_LAW, MagnetismMode.LENZS_LAW ->
      a.copy(bMt = d.bMt, freqHz = d.freqHz, timeMs = d.timeMs, turns = d.turns, areaCm2 = d.areaCm2)
    MagnetismMode.MOTIONAL_EMF ->
      a.copy(bMt = d.bMt, speedMps = d.speedMps, railLenCm = d.railLenCm, rOhm = d.rOhm)
    MagnetismMode.INDUCED_ELECTRIC_FIELDS ->
      a.copy(dBdtTPerS = d.dBdtTPerS, loopRadCm = d.loopRadCm)
    MagnetismMode.EDDY_CURRENTS ->
      a.copy(bMt = d.bMt, speedMps = d.speedMps, plateThicknessMm = d.plateThicknessMm, plateSigmaMsPerM = d.plateSigmaMsPerM, areaCm2 = d.areaCm2)
    MagnetismMode.ELECTROMAGNETIC_BRAKING ->
      a.copy(bMt = d.bMt, speedMps = d.speedMps, plateThicknessMm = d.plateThicknessMm, plateSigmaMsPerM = d.plateSigmaMsPerM, areaCm2 = d.areaCm2, massKg = d.massKg)
    MagnetismMode.SELF_INDUCTANCE ->
      a.copy(turns = d.turns, areaCm2 = d.areaCm2, solLenCm = d.solLenCm, muR = d.muR)
    MagnetismMode.MUTUAL_INDUCTANCE ->
      a.copy(turns = d.turns, coil2Turns = d.coil2Turns, areaCm2 = d.areaCm2, solLenCm = d.solLenCm, couplingK = d.couplingK, currentA = d.currentA, muR = d.muR)
    MagnetismMode.ENERGY_STORED_MAGNETIC ->
      a.copy(turns = d.turns, areaCm2 = d.areaCm2, solLenCm = d.solLenCm, currentA = d.currentA, muR = d.muR)
    MagnetismMode.MAGNETIC_ENERGY_DENSITY ->
      a.copy(energyBFieldT = d.energyBFieldT, muR = d.muR)
    MagnetismMode.RL_CIRCUIT_INDUCTION ->
      a.copy(rOhm = d.rOhm, lMh = d.lMh, supplyV = d.supplyV)
    MagnetismMode.GENERATORS_ALTERNATORS ->
      a.copy(turns = d.turns, bMt = d.bMt, areaCm2 = d.areaCm2, rpm = d.rpm)
    MagnetismMode.ELECTROMAGNETS, MagnetismMode.SOLENOID_DEVICES ->
      a.copy(turns = d.turns, currentA = d.currentA, areaCm2 = d.areaCm2, gapMm = d.gapMm)
    MagnetismMode.ELECTROMAGNETIC_ACTUATORS ->
      a.copy(turns = d.turns, currentA = d.currentA, areaCm2 = d.areaCm2, gapMm = d.gapMm, massKg = d.massKg, actuatorSpringK = d.actuatorSpringK, actuatorStrokeMm = d.actuatorStrokeMm)
    MagnetismMode.RELAYS ->
      a.copy(supplyV = d.supplyV, rOhm = d.rOhm, turns = d.turns, springN = d.springN, relayContactClosed = d.relayContactClosed)
    MagnetismMode.ELECTRIC_MOTORS, MagnetismMode.DC_MOTORS, MagnetismMode.INDUCTION_MOTORS ->
      a.copy(supplyV = d.supplyV, rOhm = d.rOhm, rpm = d.rpm, freqHz = d.freqHz, poles = d.poles, isInductionMotor = d.isInductionMotor)
    MagnetismMode.AC_MOTORS ->
      a.copy(supplyV = d.supplyV, syncExcitationV = d.syncExcitationV, syncReactanceOhm = d.syncReactanceOhm, syncLoadAngleDeg = d.syncLoadAngleDeg, freqHz = d.freqHz, poles = d.poles)
    MagnetismMode.TRANSFORMERS, MagnetismMode.STEP_UP_DOWN_TRANSFORMERS ->
      a.copy(nPrimary = d.nPrimary, nSecondary = d.nSecondary, supplyV = d.supplyV, rOhm = d.rOhm)
    MagnetismMode.MAGNETIC_LEVITATION ->
      a.copy(massKg = d.massKg, bGapT = d.bGapT, areaCm2 = d.areaCm2, gapMm = d.gapMm, maglevGainK = d.maglevGainK)
    MagnetismMode.MAGNETIC_BEARINGS ->
      a.copy(massKg = d.massKg, bGapT = d.bGapT, areaCm2 = d.areaCm2, gapMm = d.gapMm, maglevGainK = d.maglevGainK, bearingOffsetMm = d.bearingOffsetMm, bearingRpm = d.bearingRpm)
    MagnetismMode.GAUSS_ELECTRICITY ->
      a.copy(qEncNc = d.qEncNc, gaussRadiusCm = d.gaussRadiusCm, epsR = d.epsR)
    MagnetismMode.GAUSS_MAGNETISM ->
      a.copy(gaussDipoleM = d.gaussDipoleM, gaussRadiusCm = d.gaussRadiusCm)
    MagnetismMode.FARADAY_MAXWELL ->
      a.copy(maxwellLoopRadiusCm = d.maxwellLoopRadiusCm, dBdtTPerS = d.dBdtTPerS)
    MagnetismMode.AMPERE_MAXWELL ->
      a.copy(iCondA = d.iCondA, areaCm2 = d.areaCm2, dBdtTPerS = d.dBdtTPerS, epsR = d.epsR, maxwellLoopRadiusCm = d.maxwellLoopRadiusCm)
    MagnetismMode.DISPLACEMENT_CURRENT ->
      a.copy(areaCm2 = d.areaCm2, dBdtTPerS = d.dBdtTPerS, epsR = d.epsR, freqHz = d.freqHz)
    MagnetismMode.MAXWELLS_EQUATIONS ->
      a.copy(qEncNc = d.qEncNc, dBdtTPerS = d.dBdtTPerS, iCondA = d.iCondA, dRhoDt = d.dRhoDt, divJ = d.divJ, maxwellLoopRadiusCm = d.maxwellLoopRadiusCm, areaCm2 = d.areaCm2, epsR = d.epsR)
    MagnetismMode.EM_WAVE_EQUATION, MagnetismMode.EM_WAVE_PROPAGATION, MagnetismMode.E_B_RELATIONSHIPS,
    MagnetismMode.ENERGY_TRANSPORT_EM, MagnetismMode.POYNTING_VECTOR, MagnetismMode.RADIATION_PRESSURE,
    -> a.copy(waveFreqMhz = d.waveFreqMhz, epsR = d.epsR, sigmaSPerM = d.sigmaSPerM, eAmpVPerM = d.eAmpVPerM, phaseDeg = d.phaseDeg)
    MagnetismMode.POLARIZATION_EM ->
      a.copy(exAmp = d.exAmp, eyAmp = d.eyAmp, deltaDeg = d.deltaDeg)
    MagnetismMode.REFLECTION_TRANSMISSION_EM, MagnetismMode.STANDING_EM_WAVES ->
      a.copy(epsR = d.epsR, epsR2 = d.epsR2, phaseDeg = d.phaseDeg)
    MagnetismMode.EM_SPECTRUM -> a.copy(logFreqHz = d.logFreqHz)
    MagnetismMode.RADIO_WAVES -> a.copy(specRadioLogF = d.specRadioLogF)
    MagnetismMode.MICROWAVES -> a.copy(specMicroLogF = d.specMicroLogF)
    MagnetismMode.INFRARED_RADIATION -> a.copy(specIrLogF = d.specIrLogF)
    MagnetismMode.VISIBLE_LIGHT -> a.copy(specVisLogF = d.specVisLogF)
    MagnetismMode.ULTRAVIOLET_RADIATION -> a.copy(specUvLogF = d.specUvLogF)
    MagnetismMode.X_RAYS_GAMMA_RAYS -> a.copy(specXGammaLogF = d.specXGammaLogF)
    MagnetismMode.EM_BOUNDARY_CONDITIONS -> a.copy(
      bcElectricTab = d.bcElectricTab,
      bcEpsR1 = d.bcEpsR1, bcEpsR2 = d.bcEpsR2, bcE1Norm = d.bcE1Norm, bcE1Tang = d.bcE1Tang, bcE2Norm = d.bcE2Norm, bcE2Tang = d.bcE2Tang, bcSigmaNc = d.bcSigmaNc,
      bcMuR1 = d.bcMuR1, bcMuR2 = d.bcMuR2, bcB1Norm = d.bcB1Norm, bcB1Tang = d.bcB1Tang, bcB2Norm = d.bcB2Norm, bcB2Tang = d.bcB2Tang, bcKFree = d.bcKFree,
    )
    MagnetismMode.WAVEGUIDES ->
      a.copy(wgACm = d.wgACm, wgBCm = d.wgBCm, wgFreqGhz = d.wgFreqGhz, wgEpsR = d.wgEpsR, wgCircular = d.wgCircular, wgTe = d.wgTe, modeM = d.modeM, modeN = d.modeN)
    MagnetismMode.RESONANT_CAVITIES ->
      a.copy(wgACm = d.wgACm, wgBCm = d.wgBCm, wgDCm = d.wgDCm, wgEpsR = d.wgEpsR, modeM = d.modeM, modeN = d.modeN, modeP = d.modeP)
    MagnetismMode.ANTENNA_FUNDAMENTALS, MagnetismMode.ANTENNA_RADIATION_PATTERNS ->
      a.copy(isHalfWaveDipole = d.isHalfWaveDipole, waveFreqMhz = d.waveFreqMhz, currentA = d.currentA)
    MagnetismMode.NEAR_FAR_FIELD ->
      a.copy(isHalfWaveDipole = d.isHalfWaveDipole, waveFreqMhz = d.waveFreqMhz, currentA = d.currentA, antennaRangeM = d.antennaRangeM)
    MagnetismMode.EM_SCATTERING ->
      a.copy(particleRadNm = d.particleRadNm, wavelengthNm = d.wavelengthNm, scatterRefractiveIndex = d.scatterRefractiveIndex)
    MagnetismMode.SKIN_EFFECT ->
      a.copy(waveFreqMhz = d.waveFreqMhz, skinLogSigma = d.skinLogSigma, skinMuR = d.skinMuR)
    MagnetismMode.DIELECTRIC_LOSS ->
      a.copy(waveFreqMhz = d.waveFreqMhz, epsR = d.epsR, dielSigmaSPerM = d.dielSigmaSPerM)
    MagnetismMode.MAGNETIC_DISPERSION ->
      a.copy(waveFreqMhz = d.waveFreqMhz, muStatic = d.muStatic, muRelaxFreqMhz = d.muRelaxFreqMhz)
    MagnetismMode.PLASMA_OSCILLATIONS, MagnetismMode.PLASMA_EM_WAVES ->
      a.copy(logPlasmaDensity = d.logPlasmaDensity, plasmaBT = d.plasmaBT, plasmaFreqRatio = d.plasmaFreqRatio)
    MagnetismMode.MAGNETOHYDRODYNAMICS ->
      a.copy(logPlasmaDensity = d.logPlasmaDensity, plasmaBT = d.plasmaBT, mhdPressureLogPa = d.mhdPressureLogPa, mhdAngleDeg = d.mhdAngleDeg)
    MagnetismMode.RELATIVISTIC_EM ->
      a.copy(betaBoost = d.betaBoost, relBzT = d.relBzT, relEyMvPerM = d.relEyMvPerM)
    MagnetismMode.EM_FIELD_TENSORS ->
      a.copy(betaBoost = d.betaBoost, relBzT = d.relBzT, relEyMvPerM = d.relEyMvPerM, tensorShowBoosted = d.tensorShowBoosted)
    MagnetismMode.ACCELERATING_CHARGE_RADIATION ->
      a.copy(larmorChargeE = d.larmorChargeE, larmorLogAccel = d.larmorLogAccel)
    MagnetismMode.SYNCHROTRON_RADIATION ->
      a.copy(synchGamma = d.synchGamma, synchBendRadiusM = d.synchBendRadiusM, synchChargeE = d.synchChargeE)
    MagnetismMode.CHERENKOV_RADIATION ->
      a.copy(cherenkovBeta = d.cherenkovBeta, mediumIndexN = d.mediumIndexN)
    MagnetismMode.COMPUTATIONAL_EM_SIM ->
      a.copy(fdtdSteps = d.fdtdSteps, fdtdEpsSlab = d.fdtdEpsSlab)
    else -> a
  }
}

internal fun spectrumBandRange(mode: MagnetismMode): ClosedFloatingPointRange<Double> = when (mode) {
  MagnetismMode.RADIO_WAVES -> 3.0..8.49
  MagnetismMode.MICROWAVES -> 8.5..11.47
  MagnetismMode.INFRARED_RADIATION -> 11.48..14.59
  MagnetismMode.VISIBLE_LIGHT -> 14.60..14.89
  MagnetismMode.ULTRAVIOLET_RADIATION -> 14.90..16.47
  MagnetismMode.X_RAYS_GAMMA_RAYS -> 16.48..22.0
  else -> 3.5..21.0
}

internal fun spectrumLogFreq(mode: MagnetismMode, a: MagnetismAdvState): Double = when (mode) {
  MagnetismMode.RADIO_WAVES -> a.specRadioLogF.coerceIn(spectrumBandRange(mode))
  MagnetismMode.MICROWAVES -> a.specMicroLogF.coerceIn(spectrumBandRange(mode))
  MagnetismMode.INFRARED_RADIATION -> a.specIrLogF.coerceIn(spectrumBandRange(mode))
  MagnetismMode.VISIBLE_LIGHT -> a.specVisLogF.coerceIn(spectrumBandRange(mode))
  MagnetismMode.ULTRAVIOLET_RADIATION -> a.specUvLogF.coerceIn(spectrumBandRange(mode))
  MagnetismMode.X_RAYS_GAMMA_RAYS -> a.specXGammaLogF.coerceIn(spectrumBandRange(mode))
  else -> a.logFreqHz.coerceIn(spectrumBandRange(mode))
}
