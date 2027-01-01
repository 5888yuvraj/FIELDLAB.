package com.example.ui.magnetism

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.example.physics.electromagnetism.AdvancedEmFacade
import com.example.physics.electromagnetism.EmDevicesAndMaxwellWavesFacade
import com.example.physics.electromagnetism.EmResult
import com.example.ui.designsystem.LabPresetChip
import com.example.ui.electrostatics.ElectroSliderRow
import com.example.ui.electrostatics.drawBarPair
import com.example.ui.electrostatics.drawCurvePlot
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin

private fun fmt(p: String, v: Double): String = if (v.isFinite()) p.format(v) else "—"
private fun sci(v: Double): String = if (v.isFinite()) "%.2e".format(v) else "—"

internal fun metricsForMaxwell(mode: MagnetismMode, s: MagnetismUiState): Pair<List<MagnetismMetric>, String> {
  val a = s.adv
  return when (mode) {
    MagnetismMode.GAUSS_ELECTRICITY ->
      when (val r = EmDevicesAndMaxwellWavesFacade.evaluateGaussElectricity(a.qEncNc, a.gaussRadiusCm, a.epsR)) {
        is EmResult.Err -> listOf(MagnetismMetric("Status", "Invalid")) to "Out of range"
        is EmResult.Ok -> listOf(
          MagnetismMetric("Φ_E = ∮E·dA", sci(r.value.integratedFluxNm2PerC), "N·m²/C"),
          MagnetismMetric("Q_enc / ε", sci(r.value.expectedFluxNm2PerC), "N·m²/C"),
          MagnetismMetric("E(R)", sci(r.value.surfaceFieldVPerM), "V/m"),
          MagnetismMetric("Residual", sci(r.value.fluxResidualNm2PerC), "N·m²/C"),
        ) to "Midpoint spherical surface integral vs ElectrostaticsFieldEngine.gaussFlux"
      }
    MagnetismMode.GAUSS_MAGNETISM ->
      when (val r = EmDevicesAndMaxwellWavesFacade.evaluateGaussMagnetism(a.gaussDipoleM, a.gaussRadiusCm)) {
        is EmResult.Err -> listOf(MagnetismMetric("Status", "Invalid")) to "Out of range"
        is EmResult.Ok -> listOf(
          MagnetismMetric("Φ_N (+)", sci(r.value.positiveHemisphereFluxWb), "Wb"),
          MagnetismMetric("Φ_S (−)", sci(r.value.negativeHemisphereFluxWb), "Wb"),
          MagnetismMetric("Net ∮B·dA", sci(r.value.netFluxWb), "Wb"),
        ) to "Dipole flux integrated over closed sphere; north & south hemispheres cancel numerically"
      }
    MagnetismMode.FARADAY_MAXWELL ->
      when (val r = EmDevicesAndMaxwellWavesFacade.evaluateFaradayMaxwell(a.maxwellLoopRadiusCm, a.dBdtTPerS)) {
        is EmResult.Err -> listOf(MagnetismMetric("Status", "Invalid")) to "Out of range"
        is EmResult.Ok -> listOf(
          MagnetismMetric("∮E·dl", fmt("%.4f", r.value.eCirculationV), "V"),
          MagnetismMetric("−dΦ_B/dt", fmt("%.4f", r.value.inducedEmfV), "V"),
          MagnetismMetric("E_φ(R)", fmt("%.4f", r.value.eTangentialVPerM), "V/m"),
          MagnetismMetric("Residual", sci(r.value.residualV), "V"),
        ) to "Circular loop circulation equals −dΦ_B/dt using faradayInducedEmf"
      }
    MagnetismMode.AMPERE_MAXWELL ->
      when (val r = EmDevicesAndMaxwellWavesFacade.evaluateAmpereMaxwell(a.iCondA, a.areaCm2, a.dBdtTPerS * 100.0, a.epsR, a.maxwellLoopRadiusCm)) {
        is EmResult.Err -> listOf(MagnetismMetric("Status", "Invalid")) to "Out of range"
        is EmResult.Ok -> listOf(
          MagnetismMetric("I_cond", fmt("%.3f", r.value.iConductionA), "A"),
          MagnetismMetric("I_disp", sci(r.value.iDisplacementA), "A"),
          MagnetismMetric("B(R)", fmt("%.2f", r.value.bLoopUt), "μT"),
          MagnetismMetric("Residual", sci(r.value.residualTm), "T·m"),
        ) to "∮B·dl = μ₀(I_cond + I_disp) combining conduction & displacement currents"
      }
    MagnetismMode.DISPLACEMENT_CURRENT ->
      when (val r = EmDevicesAndMaxwellWavesFacade.evaluateMaxwellSuite(a.areaCm2, a.dBdtTPerS * 100.0, a.epsR, a.freqHz.coerceAtLeast(10.0), a.dRhoDt, a.divJ, a.iCondA, a.dBdtTPerS, a.qEncNc, a.maxwellLoopRadiusCm)) {
        is EmResult.Err -> listOf(MagnetismMetric("Status", "Invalid")) to "Out of range"
        is EmResult.Ok -> listOf(
          MagnetismMetric("I_disp", sci(r.value.displacementCurrentA), "A"),
          MagnetismMetric("A", fmt("%.1f", a.areaCm2), "cm²"),
          MagnetismMetric("ε_r", fmt("%.2f", a.epsR)),
        ) to "I_d = ε₀ε_r A dE/dt completes Ampère–Maxwell law across capacitor gap"
      }
    MagnetismMode.MAXWELLS_EQUATIONS ->
      when (val r = EmDevicesAndMaxwellWavesFacade.evaluateMaxwellSuite(a.areaCm2, a.dBdtTPerS * 100.0, a.epsR, a.freqHz.coerceAtLeast(10.0), a.dRhoDt, a.divJ, a.iCondA, a.dBdtTPerS, a.qEncNc, a.maxwellLoopRadiusCm)) {
        is EmResult.Err -> listOf(MagnetismMetric("Status", "Invalid")) to "Out of range"
        is EmResult.Ok -> listOf(
          MagnetismMetric("Gauss E res", sci(r.value.gaussEResidual)),
          MagnetismMetric("∮B·dA net", sci(r.value.gaussBNetFluxWb), "Wb"),
          MagnetismMetric("Faraday res", sci(r.value.faradayResidualV), "V"),
          MagnetismMetric("∂ρ/∂t+∇·J", fmt("%.2f", r.value.continuityResidual), "A/m³"),
        ) to "Coupled Maxwell residuals computed from live inputs (adjust ∂ρ/∂t & ∇·J to test continuity)"
      }
    MagnetismMode.EM_WAVE_EQUATION, MagnetismMode.EM_WAVE_PROPAGATION ->
      when (val r = EmDevicesAndMaxwellWavesFacade.evaluatePlaneWave(a.waveFreqMhz, a.epsR, 1.0, 0.0, a.eAmpVPerM, a.phaseDeg)) {
        is EmResult.Err -> listOf(MagnetismMetric("Status", "Invalid")) to "Out of range"
        is EmResult.Ok -> listOf(
          MagnetismMetric("v_phase", sci(r.value.lossy.phaseSpeedMps), "m/s"),
          MagnetismMetric("E₀ / B₀", sci(r.value.eOverBRatioMps), "m/s"),
          MagnetismMetric("η", fmt("%.1f", r.value.lossy.intrinsicImpedanceOhm.re), "Ω"),
          MagnetismMetric("λ", fmt("%.2f", r.value.lossy.wavelengthM), "m"),
        ) to "Lossless plane wave E(z,t) = E₀ sin(βz − ωt)"
      }
    MagnetismMode.E_B_RELATIONSHIPS ->
      when (val r = EmDevicesAndMaxwellWavesFacade.evaluatePlaneWave(a.waveFreqMhz, a.epsR, 1.0, 0.0, a.eAmpVPerM, a.phaseDeg)) {
        is EmResult.Err -> listOf(MagnetismMetric("Status", "Invalid")) to "Out of range"
        is EmResult.Ok -> listOf(
          MagnetismMetric("E₀ / B₀", sci(r.value.eOverBRatioMps), "m/s"),
          MagnetismMetric("v_phase", sci(r.value.lossy.phaseSpeedMps), "m/s"),
          MagnetismMetric("B_peak", fmt("%.1f", r.value.bPeakNt), "nT"),
          MagnetismMetric("ε_r", fmt("%.2f", a.epsR)),
        ) to "B(z) = E(z) / v_phase (plot scales B by v_phase for direct phase overlay)"
      }
    MagnetismMode.ENERGY_TRANSPORT_EM ->
      when (val r = EmDevicesAndMaxwellWavesFacade.evaluatePlaneWave(a.waveFreqMhz, a.epsR, 1.0, 0.0, a.eAmpVPerM, a.phaseDeg)) {
        is EmResult.Err -> listOf(MagnetismMetric("Status", "Invalid")) to "Out of range"
        is EmResult.Ok -> listOf(
          MagnetismMetric("⟨u_E⟩", fmt("%.2f", r.value.uElectricAvgNjPerM3), "nJ/m³"),
          MagnetismMetric("⟨u_B⟩", fmt("%.2f", r.value.uMagneticAvgNjPerM3), "nJ/m³"),
          MagnetismMetric("⟨u_tot⟩", fmt("%.2f", r.value.uTotalAvgNjPerM3), "nJ/m³"),
          MagnetismMetric("⟨S⟩ = ⟨u⟩v", fmt("%.2f", r.value.poyntingAvgWPerM2), "W/m²"),
        ) to "Equipartition: ⟨u_E⟩ = ⟨u_B⟩ in lossless dielectric; energy moves at v_phase"
      }
    MagnetismMode.POYNTING_VECTOR ->
      when (val r = EmDevicesAndMaxwellWavesFacade.evaluatePlaneWave(a.waveFreqMhz, a.epsR, 1.0, a.sigmaSPerM, a.eAmpVPerM, a.phaseDeg)) {
        is EmResult.Err -> listOf(MagnetismMetric("Status", "Invalid")) to "Out of range"
        is EmResult.Ok -> listOf(
          MagnetismMetric("|⟨S⟩|", fmt("%.2f", r.value.poyntingAvgWPerM2), "W/m²"),
          MagnetismMetric("S_peak", fmt("%.2f", r.value.sInstantCurveWPerM2.maxOrNull() ?: 0.0), "W/m²"),
          MagnetismMetric("Direction", "+ẑ (E × B)"),
          MagnetismMetric("α (loss)", sci(r.value.lossy.attenuationAlphaNpPerM), "Np/m"),
        ) to "Instantaneous Poynting flux S(z) = (E×B)/μ with envelope ⟨S⟩ e^{−2αz}"
      }
    MagnetismMode.RADIATION_PRESSURE ->
      when (val r = EmDevicesAndMaxwellWavesFacade.evaluatePlaneWave(a.waveFreqMhz, a.epsR, 1.0, 0.0, a.eAmpVPerM, a.phaseDeg)) {
        is EmResult.Err -> listOf(MagnetismMetric("Status", "Invalid")) to "Out of range"
        is EmResult.Ok -> listOf(
          MagnetismMetric("P_abs = I/v", sci(r.value.radPressureAbsorbPa), "Pa"),
          MagnetismMetric("P_ref = 2I/v", sci(r.value.radPressureReflectPa), "Pa"),
          MagnetismMetric("P_ref / P_abs", fmt("%.2f", if (r.value.radPressureAbsorbPa > 0.0) r.value.radPressureReflectPa / r.value.radPressureAbsorbPa else 2.0)),
          MagnetismMetric("I = ⟨S⟩", fmt("%.2f", r.value.poyntingAvgWPerM2), "W/m²"),
        ) to "Perfect reflection doubles momentum transfer compared to absorption"
      }
    MagnetismMode.POLARIZATION_EM -> {
      val p = EmDevicesAndMaxwellWavesFacade.evaluatePolarization(a.exAmp, a.eyAmp, a.deltaDeg)
      listOf(
        MagnetismMetric("State", p.stateLabel),
        MagnetismMetric("a / b", "${fmt("%.2f", p.semiMajor)} / ${fmt("%.2f", p.semiMinor)}"),
        MagnetismMetric("b/a · δ", "${fmt("%.2f", p.ellipticity)} · ${fmt("%.0f", a.deltaDeg)}°"),
      ) to "Lissajous ellipse traced by electric field vector over one cycle"
    }
    MagnetismMode.REFLECTION_TRANSMISSION_EM, MagnetismMode.STANDING_EM_WAVES ->
      when (val r = EmDevicesAndMaxwellWavesFacade.evaluateFresnelAndStanding(a.epsR, a.epsR2, a.phaseDeg)) {
        is EmResult.Err -> listOf(MagnetismMetric("Status", "Invalid")) to "Out of range"
        is EmResult.Ok -> listOf(
          MagnetismMetric("R / T", "${fmt("%.3f", r.value.fresnel.powerReflectance)} / ${fmt("%.3f", r.value.fresnel.powerTransmittance)}"),
          MagnetismMetric("VSWR", fmt("%.2f", r.value.fresnel.vswr)),
          MagnetismMetric("Residual", sci(r.value.fresnel.conservationResidual)),
        ) to "Normal-incidence Fresnel interface satisfies R + T = 1"
      }
    MagnetismMode.EM_SPECTRUM, MagnetismMode.RADIO_WAVES, MagnetismMode.MICROWAVES,
    MagnetismMode.INFRARED_RADIATION, MagnetismMode.VISIBLE_LIGHT, MagnetismMode.ULTRAVIOLET_RADIATION,
    MagnetismMode.X_RAYS_GAMMA_RAYS,
    -> {
      val lf = spectrumLogFreq(mode, a)
      when (val r = EmDevicesAndMaxwellWavesFacade.evaluateSpectrum(lf)) {
        is EmResult.Err -> listOf(MagnetismMetric("Status", "Invalid")) to "Out of range"
        is EmResult.Ok -> listOf(
          MagnetismMetric("Band", r.value.band.label),
          MagnetismMetric("f", sci(r.value.frequencyHz), "Hz"),
          MagnetismMetric("λ", sci(r.value.wavelengthM), "m"),
          MagnetismMetric("E = hf", sci(r.value.photonEnergyEv), "eV"),
        ) to r.value.applicationNote
      }
    }
    MagnetismMode.EM_BOUNDARY_CONDITIONS ->
      when (
        val r = AdvancedEmFacade.evaluateIndependentBoundary(
          epsR1 = a.bcEpsR1, epsR2 = a.bcEpsR2,
          e1NormVPerM = a.bcE1Norm, e1TangVPerM = a.bcE1Tang,
          e2NormVPerM = a.bcE2Norm, e2TangVPerM = a.bcE2Tang,
          sigmaFreeCPerM2 = a.bcSigmaNc * 1e-9,
          muR1 = a.bcMuR1, muR2 = a.bcMuR2,
          b1NormT = a.bcB1Norm, b1TangT = a.bcB1Tang,
          b2NormT = a.bcB2Norm, b2TangT = a.bcB2Tang,
          kFreeAPerM = a.bcKFree,
        )
      ) {
        is EmResult.Err -> listOf(MagnetismMetric("Status", "Invalid")) to "Out of range"
        is EmResult.Ok -> if (a.bcElectricTab) {
          listOf(
            MagnetismMetric("ΔE_t res", sci(r.value.electrostatic.tangentialResidualVPerM), "V/m"),
            MagnetismMetric("ΔD_n−σ", sci(r.value.electrostatic.normalDisplacementResidualCPerM2), "C/m²"),
            MagnetismMetric("Status", if (r.value.electrostatic.satisfied) "SATISFIED" else "VIOLATED"),
          ) to "Independent medium 1 & 2 E fields: E₁t = E₂t and D₂n − D₁n = σ_f"
        } else {
          listOf(
            MagnetismMetric("ΔB_n res", sci(r.value.magnetostatic.normalBResidualT), "T"),
            MagnetismMetric("ΔH_t−K", sci(r.value.magnetostatic.tangentialHResidualAPerM), "A/m"),
            MagnetismMetric("Status", if (r.value.magnetostatic.satisfied) "SATISFIED" else "VIOLATED"),
          ) to "Independent medium 1 & 2 B fields: B₁n = B₂n and n̂×(H₂−H₁) = K_f"
        }
      }
    MagnetismMode.WAVEGUIDES ->
      when (val r = AdvancedEmFacade.evaluateWaveguide(a.wgACm, a.wgBCm, a.wgFreqGhz, a.wgCircular, a.wgTe, a.modeM, a.modeN, a.wgEpsR)) {
        is EmResult.Err -> listOf(MagnetismMetric("Status", "Invalid mode"), MagnetismMetric("Tip", "Check m,n")) to r.failure.toString()
        is EmResult.Ok -> listOf(
          MagnetismMetric("Cutoff f_c", fmt("%.2f", r.value.cutoffFrequencyHz * 1e-9), "GHz"),
          MagnetismMetric("Region", if (r.value.isPropagating) "Propagating" else "Cutoff (evanescent)"),
          MagnetismMetric("λ_g", r.value.guideWavelengthM?.let { fmt("%.2f cm", it * 100.0) } ?: "—"),
          MagnetismMetric(if (r.value.isPropagating) "β" else "α", fmt("%.1f", if (r.value.isPropagating) r.value.propagationConstantBetaRadPerM else r.value.attenuationAlphaNpPerM), if (r.value.isPropagating) "rad/m" else "Np/m"),
        ) to "${if (a.wgCircular) "Circular" else "Rect"} ${if (a.wgTe) "TE" else "TM"}(${a.modeM},${a.modeN}), ε_r=${fmt("%.1f", a.wgEpsR)}"
      }
    MagnetismMode.RESONANT_CAVITIES ->
      when (val r = AdvancedEmFacade.evaluateCavity(a.wgACm, a.wgBCm, a.wgDCm, a.modeM, a.modeN, a.modeP, a.wgEpsR)) {
        is EmResult.Err -> listOf(MagnetismMetric("Status", "Invalid mode")) to "Need ≤ 1 zero index"
        is EmResult.Ok -> listOf(
          MagnetismMetric("f_res", fmt("%.2f", r.value.resonantFrequencyHz * 1e-9), "GHz"),
          MagnetismMetric("k", fmt("%.1f", r.value.wavenumberRadPerM), "rad/m"),
          MagnetismMetric("Mode", "(${r.value.m},${r.value.n},${r.value.p})"),
          MagnetismMetric("ε_r", fmt("%.2f", a.wgEpsR)),
        ) to "PEC cavity ${fmt("%.1f", a.wgACm)}×${fmt("%.1f", a.wgBCm)}×${fmt("%.1f", a.wgDCm)} cm (spectrum shows lowest 12 modes)"
      }
    MagnetismMode.ANTENNA_FUNDAMENTALS, MagnetismMode.ANTENNA_RADIATION_PATTERNS ->
      when (val r = AdvancedEmFacade.evaluateAntenna(a.waveFreqMhz, a.currentA, a.isHalfWaveDipole)) {
        is EmResult.Err -> listOf(MagnetismMetric("Status", "Invalid")) to "Out of range"
        is EmResult.Ok -> listOf(
          MagnetismMetric("R_rad", fmt("%.2f", r.value.antenna.radiationResistanceOhm), "Ω"),
          MagnetismMetric("D", fmt("%.2f", r.value.antenna.directivityDbi), "dBi"),
          MagnetismMetric("P_rad", fmt("%.1f", r.value.antenna.radiatedPowerW), "W"),
          MagnetismMetric("Far-field >", fmt("%.2f", r.value.radiatingNearFieldM), "m"),
        ) to (if (a.isHalfWaveDipole) "Half-wave dipole (≈73.13 Ω)" else "Short Hertzian dipole")
      }
    MagnetismMode.NEAR_FAR_FIELD ->
      when (val r = AdvancedEmFacade.evaluateDipoleNearFarField(a.waveFreqMhz, a.currentA, a.isHalfWaveDipole, a.antennaRangeM)) {
        is EmResult.Err -> listOf(MagnetismMetric("Status", "Invalid")) to "Out of range"
        is EmResult.Ok -> listOf(
          MagnetismMetric("Region", r.value.regionLabel),
          MagnetismMetric("R_F (2D²/λ)", fmt("%.2f", r.value.fraunhoferDistanceM), "m"),
          MagnetismMetric("Far-field ≥", fmt("%.2f", maxOf(r.value.fraunhoferDistanceM, 2.0 * r.value.wavelengthM)), "m"),
          MagnetismMetric("r / λ", fmt("%.2f", r.value.probeRangeM / r.value.wavelengthM)),
        ) to "Far-field uses max(2D²/λ, 2λ); curves show 1/(kr)³, 1/(kr)², 1/(kr) decay"
      }
    MagnetismMode.EM_SCATTERING ->
      when (val r = AdvancedEmFacade.evaluateScattering(a.particleRadNm, a.wavelengthNm, a.scatterRefractiveIndex)) {
        is EmResult.Err -> listOf(MagnetismMetric("Status", "Invalid")) to "Out of range"
        is EmResult.Ok -> listOf(
          MagnetismMetric("Q_sca (= Q_ext)", fmt("%.3f", r.value.qSca)),
          MagnetismMetric("g = ⟨cos θ⟩", fmt("%.3f", r.value.gAsymmetry)),
          MagnetismMetric("x = 2πa/λ", fmt("%.2f", r.value.sizeParameterX)),
          MagnetismMetric("Regime", r.value.regime),
        ) to "Exact Mie theory (homogeneous sphere, real m=${fmt("%.2f", a.scatterRefractiveIndex)}, nonabsorbing host)"
      }
    MagnetismMode.SKIN_EFFECT -> {
      val sigma = 10.0.pow(a.skinLogSigma)
      when (val r = AdvancedEmFacade.evaluateSkinEffect(a.waveFreqMhz, sigma, a.skinMuR)) {
        is EmResult.Err -> listOf(MagnetismMetric("Status", "Invalid")) to "Out of range"
        is EmResult.Ok -> listOf(
          MagnetismMetric("Skin δ", sci(r.value.wave.skinDepthM), "m"),
          MagnetismMetric("R_s", sci(r.value.wave.surfaceResistanceOhmPerSq), "Ω/sq"),
          MagnetismMetric("σ", sci(sigma), "S/m"),
        ) to "Field decays exponentially |E(z)|/E₀ = e^{−z/δ}; marker sits at z = δ (36.8%)"
      }
    }
    MagnetismMode.DIELECTRIC_LOSS ->
      when (val r = AdvancedEmFacade.evaluateDielectricLoss(a.waveFreqMhz, a.epsR, a.dielSigmaSPerM)) {
        is EmResult.Err -> listOf(MagnetismMetric("Status", "Invalid")) to "Out of range"
        is EmResult.Ok -> listOf(
          MagnetismMetric("tan δ", sci(r.value.wave.lossTangent)),
          MagnetismMetric("ε''_eff", sci(r.value.epsImagEffective)),
          MagnetismMetric("α", sci(r.value.wave.attenuationAlphaNpPerM), "Np/m"),
        ) to "Conductive-dielectric model tan δ = σ/(ωε₀ε_r); omits dipolar Debye peaks"
      }
    MagnetismMode.MAGNETIC_DISPERSION ->
      when (val r = AdvancedEmFacade.evaluateSkinDielectricDispersion(a.waveFreqMhz, 1.0, 0.0, a.muStatic, a.muRelaxFreqMhz)) {
        is EmResult.Err -> listOf(MagnetismMetric("Status", "Invalid")) to "Out of range"
        is EmResult.Ok -> listOf(
          MagnetismMetric("μ'(f)", fmt("%.1f", r.value.muReal)),
          MagnetismMetric("μ''(f)", fmt("%.1f", r.value.muImag)),
          MagnetismMetric("f_relax", fmt("%.0f", a.muRelaxFreqMhz), "MHz"),
        ) to "Single-pole Debye/Snoek permeability relaxation (omits domain-wall resonance)"
      }
    MagnetismMode.PLASMA_OSCILLATIONS, MagnetismMode.PLASMA_EM_WAVES ->
      when (val r = AdvancedEmFacade.evaluatePlasma(a.logPlasmaDensity, a.plasmaBT, a.plasmaFreqRatio)) {
        is EmResult.Err -> listOf(MagnetismMetric("Status", "Invalid")) to "Out of range"
        is EmResult.Ok -> listOf(
          MagnetismMetric("f_pe", sci(r.value.scales.electronPlasmaFreqHz), "Hz"),
          MagnetismMetric("λ_D", sci(r.value.scales.electronDebyeLengthM), "m"),
          MagnetismMetric("ε_r(ω)", fmt("%.2f", r.value.epsRealAtFreq)),
          MagnetismMetric("Cutoff?", if (r.value.isCutoff) "YES (evanescent)" else "No (propagates)"),
        ) to "Reuses PlasmaAndMhdEngine Stix O-mode & X-mode dispersion"
      }
    MagnetismMode.MAGNETOHYDRODYNAMICS ->
      when (val r = AdvancedEmFacade.evaluateMhdFromDensity(a.logPlasmaDensity, a.plasmaBT, 10.0.pow(a.mhdPressureLogPa), a.mhdAngleDeg)) {
        is EmResult.Err -> listOf(MagnetismMetric("Status", "Invalid")) to "Out of range"
        is EmResult.Ok -> listOf(
          MagnetismMetric("v_fast", fmt("%.1f", r.value.wavesAtAngle.fastMagnetosonicSpeedMps * 1e-3), "km/s"),
          MagnetismMetric("v_A(θ)", fmt("%.1f", r.value.wavesAtAngle.shearAlfvenPhaseSpeedMps * 1e-3), "km/s"),
          MagnetismMetric("v_slow", fmt("%.1f", r.value.wavesAtAngle.slowMagnetosonicSpeedMps * 1e-3), "km/s"),
          MagnetismMetric("β / ρ", "${sci(r.value.diagnostics.plasmaBeta)} / ${sci(r.value.massDensityKgPerM3)}"),
        ) to "Pure H-plasma ρ = n_e(m_p+m_e) · θ = ${fmt("%.0f", a.mhdAngleDeg)}° · P = ${sci(10.0.pow(a.mhdPressureLogPa))} Pa"
      }
    MagnetismMode.RELATIVISTIC_EM ->
      when (val r = AdvancedEmFacade.evaluateRelativisticEm(a.relEyMvPerM * 1e6, a.relBzT, a.betaBoost)) {
        is EmResult.Err -> listOf(MagnetismMetric("Status", "Invalid")) to "Out of range"
        is EmResult.Ok -> listOf(
          MagnetismMetric("E_y' (boosted)", sci(r.value.boosted.ePrimeVPerM.y), "V/m"),
          MagnetismMetric("B_z' (boosted)", fmt("%.3f", r.value.boosted.bPrimeT.z), "T"),
          MagnetismMetric("ΔInv₁", sci(abs(r.value.inv1After - r.value.inv1Before))),
          MagnetismMetric("ΔInv₂", sci(abs(r.value.inv2After - r.value.inv2Before))),
        ) to "E'⊥ = γ(E⊥ + v×B), B'⊥ = γ(B⊥ − v×E/c²); E_x' = 100 V/m unchanged"
      }
    MagnetismMode.EM_FIELD_TENSORS ->
      when (val r = AdvancedEmFacade.evaluateRelativisticEm(a.relEyMvPerM * 1e6, a.relBzT, a.betaBoost)) {
        is EmResult.Err -> listOf(MagnetismMetric("Status", "Invalid")) to "Out of range"
        is EmResult.Ok -> listOf(
          MagnetismMetric("View", if (a.tensorShowBoosted) "Boosted F'^{μν}" else "Lab F^{μν}"),
          MagnetismMetric("B² − E²/c²", sci(r.value.inv1After), "T²"),
          MagnetismMetric("E · B", sci(r.value.inv2After), "V·T/m"),
          MagnetismMetric("ΔInv₁", sci(abs(r.value.inv1After - r.value.inv1Before))),
        ) to "4×4 antisymmetric tensor (SI scaled: F^{0i} = −E_i/c, F^{ij} = −ε_{ijk}B_k)"
      }
    MagnetismMode.ACCELERATING_CHARGE_RADIATION ->
      when (val r = AdvancedEmFacade.evaluateLarmorRadiation(a.larmorChargeE, a.larmorLogAccel)) {
        is EmResult.Err -> listOf(MagnetismMetric("Status", "Invalid")) to "Out of range"
        is EmResult.Ok -> listOf(
          MagnetismMetric("P_Larmor", sci(r.value.totalPowerW), "W"),
          MagnetismMetric("Peak dP/dΩ", sci(r.value.peakDPdOmegaWPerSr), "W/sr"),
          MagnetismMetric("a", sci(r.value.accelMps2), "m/s²"),
        ) to "Non-relativistic Larmor sin²θ dipole pattern (v ≪ c, omits radiation reaction)"
      }
    MagnetismMode.SYNCHROTRON_RADIATION ->
      when (val r = AdvancedEmFacade.evaluateSynchrotronRadiation(a.synchGamma, a.synchBendRadiusM, a.synchChargeE)) {
        is EmResult.Err -> listOf(MagnetismMetric("Status", "Invalid")) to "Out of range"
        is EmResult.Ok -> listOf(
          MagnetismMetric("P_synch", sci(r.value.totalPowerW), "W"),
          MagnetismMetric("E_crit", sci(r.value.criticalEnergyEv), "eV"),
          MagnetismMetric("f_crit", sci(r.value.criticalFrequencyHz), "Hz"),
          MagnetismMetric("1/γ cone", fmt("%.2f", r.value.beamingHalfAngleMrad), "mrad"),
        ) to "Classical relativistic Liénard beaming ±5/γ (ignores quantum recoil)"
      }
    MagnetismMode.CHERENKOV_RADIATION ->
      when (val r = AdvancedEmFacade.evaluateExoticRadiation(1e18, a.synchGamma, 5.0, a.mediumIndexN, a.cherenkovBeta)) {
        is EmResult.Err -> listOf(MagnetismMetric("Status", "Invalid")) to "Out of range"
        is EmResult.Ok -> listOf(
          MagnetismMetric("Active?", if (r.value.cherenkovActive) "YES (βn > 1)" else "Below thresh"),
          MagnetismMetric("θ_Cherenkov", if (r.value.cherenkovActive) fmt("%.1f°", r.value.cherenkovAngleDeg) else "—"),
          MagnetismMetric("β · n", fmt("%.2f", a.cherenkovBeta * a.mediumIndexN)),
        ) to "Cherenkov shock cone forms when charged particle speed exceeds c/n"
      }
    MagnetismMode.COMPUTATIONAL_EM_SIM ->
      when (val r = AdvancedEmFacade.runFdtdSimulation(a.fdtdSteps, a.fdtdEpsSlab)) {
        is EmResult.Err -> listOf(MagnetismMetric("Status", "Invalid")) to "Simulation failed"
        is EmResult.Ok -> listOf(
          MagnetismMetric("Steps", r.value.stepsCompleted.toString()),
          MagnetismMetric("CFL S", fmt("%.3f", r.value.courantNumber)),
          MagnetismMetric("U_total", sci(r.value.totalEnergyJPerM), "J/m"),
          MagnetismMetric("Stable", if (r.value.stable) "YES" else "NO"),
        ) to "2D TM_z PEC Yee-grid FDTD (reuses EF-5 MaxwellFdtd2DSolver)"
      }
    else -> listOf(MagnetismMetric("Mode", mode.curriculumId)) to ""
  }
}

internal fun DrawScope.drawMaxwellStage(
  mode: MagnetismMode,
  s: MagnetismUiState,
  accent: Color,
  warn: Color,
  success: Color,
  secondary: Color,
  axis: Color,
) {
  val a = s.adv
  when (mode) {
    MagnetismMode.GAUSS_ELECTRICITY, MagnetismMode.GAUSS_MAGNETISM,
    MagnetismMode.FARADAY_MAXWELL, MagnetismMode.AMPERE_MAXWELL,
    MagnetismMode.MAXWELLS_EQUATIONS, MagnetismMode.EM_BOUNDARY_CONDITIONS,
    MagnetismMode.WAVEGUIDES, MagnetismMode.RESONANT_CAVITIES,
    MagnetismMode.SKIN_EFFECT, MagnetismMode.DIELECTRIC_LOSS,
    MagnetismMode.MAGNETIC_DISPERSION, MagnetismMode.MAGNETOHYDRODYNAMICS,
    MagnetismMode.ACCELERATING_CHARGE_RADIATION, MagnetismMode.SYNCHROTRON_RADIATION,
    -> drawMaxwellLawStage(mode, a, accent, warn, success, secondary, axis)
    MagnetismMode.DISPLACEMENT_CURRENT -> {
      val r = (EmDevicesAndMaxwellWavesFacade.evaluateMaxwellSuite(a.areaCm2, a.dBdtTPerS * 100.0, a.epsR, a.freqHz.coerceAtLeast(10.0), a.dRhoDt, a.divJ, a.iCondA, a.dBdtTPerS, a.qEncNc, a.maxwellLoopRadiusCm) as? EmResult.Ok)?.value ?: return
      drawCurvePlot(r.tSweepMs.toList(), listOf(r.idCurveA.toList() to accent), axis)
    }
    MagnetismMode.EM_WAVE_EQUATION, MagnetismMode.EM_WAVE_PROPAGATION, MagnetismMode.E_B_RELATIONSHIPS -> {
      val r = (EmDevicesAndMaxwellWavesFacade.evaluatePlaneWave(a.waveFreqMhz, a.epsR, 1.0, 0.0, a.eAmpVPerM, a.phaseDeg) as? EmResult.Ok)?.value ?: return
      drawCurvePlot(r.zSweepM.toList(), listOf(r.eWaveVPerM.toList() to accent, r.bWaveScaled.toList() to warn.copy(alpha = 0.8f)), axis)
    }
    MagnetismMode.ENERGY_TRANSPORT_EM -> {
      val r = (EmDevicesAndMaxwellWavesFacade.evaluatePlaneWave(a.waveFreqMhz, a.epsR, 1.0, 0.0, a.eAmpVPerM, a.phaseDeg) as? EmResult.Ok)?.value ?: return
      drawCurvePlot(r.zSweepM.toList(), listOf(r.uElectricCurveNjPerM3.toList() to accent, r.uMagneticCurveNjPerM3.toList() to warn), axis)
    }
    MagnetismMode.POYNTING_VECTOR -> {
      val r = (EmDevicesAndMaxwellWavesFacade.evaluatePlaneWave(a.waveFreqMhz, a.epsR, 1.0, a.sigmaSPerM, a.eAmpVPerM, a.phaseDeg) as? EmResult.Ok)?.value ?: return
      drawCurvePlot(r.zSweepM.toList(), listOf(r.sInstantCurveWPerM2.toList() to accent, r.sAvgEnvelopeWPerM2.toList() to success), axis)
    }
    MagnetismMode.RADIATION_PRESSURE -> {
      val r = (EmDevicesAndMaxwellWavesFacade.evaluatePlaneWave(a.waveFreqMhz, a.epsR, 1.0, 0.0, a.eAmpVPerM, a.phaseDeg) as? EmResult.Ok)?.value ?: return
      drawBarPair(listOf(r.radPressureAbsorbPa, r.radPressureReflectPa), listOf(accent, warn), axis)
    }
    MagnetismMode.POLARIZATION_EM -> {
      val p = EmDevicesAndMaxwellWavesFacade.evaluatePolarization(a.exAmp, a.eyAmp, a.deltaDeg)
      val cx = size.width * 0.5f; val cy = size.height * 0.5f
      val sc = minOf(size.width, size.height) * 0.34f
      drawLine(axis, Offset(0f, cy), Offset(size.width, cy), 1.5f)
      drawLine(axis, Offset(cx, 0f), Offset(cx, size.height), 1.5f)
      val path = Path()
      p.exCurve.indices.forEach { i ->
        val x = cx + p.exCurve[i].toFloat() * sc
        val y = cy - p.eyCurve[i].toFloat() * sc
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
      }
      drawPath(path, accent, style = Stroke(4f))
    }
    MagnetismMode.REFLECTION_TRANSMISSION_EM, MagnetismMode.STANDING_EM_WAVES -> {
      val r = (EmDevicesAndMaxwellWavesFacade.evaluateFresnelAndStanding(a.epsR, a.epsR2, a.phaseDeg) as? EmResult.Ok)?.value ?: return
      drawCurvePlot(r.zSweep.toList(), listOf(r.standingEnvelope.toList() to accent, r.incidentWave.toList() to warn.copy(alpha = 0.7f)), axis)
    }
    MagnetismMode.EM_SPECTRUM, MagnetismMode.RADIO_WAVES, MagnetismMode.MICROWAVES,
    MagnetismMode.INFRARED_RADIATION, MagnetismMode.VISIBLE_LIGHT, MagnetismMode.ULTRAVIOLET_RADIATION,
    MagnetismMode.X_RAYS_GAMMA_RAYS,
    -> {
      val bandColors = listOf(Color(0xFF9E3C24), Color(0xFFD97706), Color(0xFFDC2626), Color(0xFF22C55E), Color(0xFF7C3AED), Color(0xFF2563EB), Color(0xFF06B6D4))
      val w = size.width / bandColors.size
      bandColors.forEachIndexed { idx, col ->
        drawRect(col.copy(alpha = 0.6f), Offset(idx * w, size.height * 0.28f), androidx.compose.ui.geometry.Size(w - 2f, size.height * 0.44f))
      }
      val lf = spectrumLogFreq(mode, a)
      val frac = ((lf - 3.0) / 19.0).coerceIn(0.0, 1.0).toFloat()
      val mx = frac * size.width
      drawLine(Color.White, Offset(mx, size.height * 0.16f), Offset(mx, size.height * 0.84f), 4f)
    }
    MagnetismMode.ANTENNA_FUNDAMENTALS, MagnetismMode.ANTENNA_RADIATION_PATTERNS -> {
      val r = (AdvancedEmFacade.evaluateAntenna(a.waveFreqMhz, a.currentA, a.isHalfWaveDipole) as? EmResult.Ok)?.value ?: return
      val cx = size.width * 0.5f; val cy = size.height * 0.5f
      val rad = minOf(size.width, size.height) * 0.4f
      val path = Path()
      for (i in 0..72) {
        val th = i * 2.0 * PI / 72.0
        val idx = (i.coerceAtMost(72).let { if (it > 36) 72 - it else it } * 2).coerceIn(0, 72)
        val g = r.gainPattern[idx].toFloat() * rad
        val x = cx + g * sin(th).toFloat()
        val y = cy - g * cos(th).toFloat()
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
      }
      path.close()
      drawPath(path, accent.copy(alpha = 0.25f))
      drawPath(path, accent, style = Stroke(3.5f))
    }
    MagnetismMode.NEAR_FAR_FIELD -> {
      val r = (AdvancedEmFacade.evaluateDipoleNearFarField(a.waveFreqMhz, a.currentA, a.isHalfWaveDipole, a.antennaRangeM) as? EmResult.Ok)?.value ?: return
      drawCurvePlot(
        r.logROverLambdaSweep.toList(),
        listOf(
          r.logReactiveCurve.toList() to warn,
          r.logInductionCurve.toList() to secondary,
          r.logRadiationCurve.toList() to success,
          r.logTotalEThetaCurve.toList() to accent,
        ),
        axis,
        highlightX = log10((a.antennaRangeM / r.wavelengthM).coerceAtLeast(1e-3)),
        highlightColor = Color.White,
      )
    }
    MagnetismMode.EM_SCATTERING -> {
      val r = (AdvancedEmFacade.evaluateScattering(a.particleRadNm, a.wavelengthNm, a.scatterRefractiveIndex) as? EmResult.Ok)?.value ?: return
      drawCurvePlot(r.lambdaSweepNm.toList(), listOf(r.qScaCurve.toList() to accent), axis, highlightX = a.wavelengthNm, highlightColor = warn)
    }
    MagnetismMode.PLASMA_OSCILLATIONS, MagnetismMode.PLASMA_EM_WAVES -> {
      val r = (AdvancedEmFacade.evaluatePlasma(a.logPlasmaDensity, a.plasmaBT, a.plasmaFreqRatio) as? EmResult.Ok)?.value ?: return
      drawCurvePlot(r.ratioSweep.toList(), listOf(r.oModeN2.toList() to accent, r.xModeN2.toList() to warn), axis, highlightX = a.plasmaFreqRatio, highlightColor = success)
    }
    MagnetismMode.RELATIVISTIC_EM -> {
      val r = (AdvancedEmFacade.evaluateRelativisticEm(a.relEyMvPerM * 1e6, a.relBzT, a.betaBoost) as? EmResult.Ok)?.value ?: return
      drawBarPair(
        listOf(abs(a.relEyMvPerM), abs(r.boosted.ePrimeVPerM.y) * 1e-6, abs(a.relBzT) * 10.0, abs(r.boosted.bPrimeT.z) * 10.0),
        listOf(accent.copy(alpha = 0.65f), accent, warn.copy(alpha = 0.65f), warn),
        axis,
      )
    }
    MagnetismMode.EM_FIELD_TENSORS -> {
      val r = (AdvancedEmFacade.evaluateRelativisticEm(a.relEyMvPerM * 1e6, a.relBzT, a.betaBoost) as? EmResult.Ok)?.value ?: return
      val mat = if (a.tensorShowBoosted) r.tensorAfterMatrix else r.tensorMatrix
      val title = if (a.tensorShowBoosted) "F'^{μν} (boosted, β=${fmt("%.2f", a.betaBoost)})" else "F^{μν} (lab frame)"
      drawTensorMatrixWithLabels(mat, title, accent, warn, axis)
    }
    MagnetismMode.CHERENKOV_RADIATION -> {
      val r = (AdvancedEmFacade.evaluateExoticRadiation(1e18, a.synchGamma, 5.0, a.mediumIndexN, a.cherenkovBeta) as? EmResult.Ok)?.value ?: return
      drawCurvePlot(r.betaSweep.toList(), listOf(r.angleCurveDeg.toList() to accent), axis, highlightX = a.cherenkovBeta, highlightColor = warn)
    }
    MagnetismMode.COMPUTATIONAL_EM_SIM -> {
      val r = (AdvancedEmFacade.runFdtdSimulation(a.fdtdSteps, a.fdtdEpsSlab) as? EmResult.Ok)?.value ?: return
      val nx = r.grid.nx; val ny = r.grid.ny
      val maxEz = r.maxAbsEzVPerM.coerceAtLeast(1e-9)
      val cw = size.width / nx; val ch = size.height / ny
      for (iy in 0 until ny) {
        for (ix in 0 until nx) {
          val norm = (r.ezAt(ix, iy) / maxEz).toFloat().coerceIn(-1f, 1f)
          val col = if (norm >= 0f) accent.copy(alpha = (0.08f + 0.9f * norm)) else warn.copy(alpha = (0.08f + 0.9f * -norm))
          drawRect(col, Offset(ix * cw, iy * ch), androidx.compose.ui.geometry.Size(cw + 0.5f, ch + 0.5f))
        }
      }
    }
    else -> Unit
  }
}

@Composable
internal fun MagnetismMaxwellControlsPanel(
  mode: MagnetismMode,
  s: MagnetismUiState,
  accent: Color,
  vm: MagnetismViewModel,
) {
  val a = s.adv
  fun upd(f: (MagnetismAdvState) -> MagnetismAdvState) = vm.update { it.copy(adv = f(it.adv)) }
  when (mode) {
    MagnetismMode.GAUSS_ELECTRICITY -> {
      ElectroSliderRow("Charge Q_enc", a.qEncNc, -20.0..20.0, "nC", accent, "em65_q") { v -> upd { it.copy(qEncNc = v) } }
      ElectroSliderRow("Sphere R", a.gaussRadiusCm, 2.0..30.0, "cm", accent, "em65_r") { v -> upd { it.copy(gaussRadiusCm = v) } }
      ElectroSliderRow("Permittivity ε_r", a.epsR, 1.0..12.0, "", accent, "em65_eps") { v -> upd { it.copy(epsR = v) } }
    }
    MagnetismMode.GAUSS_MAGNETISM -> {
      ElectroSliderRow("Dipole m", a.gaussDipoleM, 0.2..10.0, "A·m²", accent, "em66_m") { v -> upd { it.copy(gaussDipoleM = v) } }
      ElectroSliderRow("Sphere R", a.gaussRadiusCm, 2.0..30.0, "cm", accent, "em66_r") { v -> upd { it.copy(gaussRadiusCm = v) } }
    }
    MagnetismMode.FARADAY_MAXWELL -> {
      ElectroSliderRow("Loop R", a.maxwellLoopRadiusCm, 1.0..20.0, "cm", accent, "em67_r") { v -> upd { it.copy(maxwellLoopRadiusCm = v) } }
      ElectroSliderRow("dB/dt", a.dBdtTPerS, -20.0..20.0, "T/s", accent, "em67_db") { v -> upd { it.copy(dBdtTPerS = v) } }
    }
    MagnetismMode.AMPERE_MAXWELL -> {
      ElectroSliderRow("I_cond", a.iCondA, -10.0..10.0, "A", accent, "em68_ic") { v -> upd { it.copy(iCondA = v) } }
      ElectroSliderRow("dE/dt scale", a.dBdtTPerS, 0.0..20.0, "×100 V/ms", accent, "em68_de") { v -> upd { it.copy(dBdtTPerS = v) } }
      ElectroSliderRow("Loop R", a.maxwellLoopRadiusCm, 1.0..20.0, "cm", accent, "em68_r") { v -> upd { it.copy(maxwellLoopRadiusCm = v) } }
    }
    MagnetismMode.DISPLACEMENT_CURRENT -> {
      ElectroSliderRow("Area A", a.areaCm2, 10.0..200.0, "cm²", accent, "em69_a") { v -> upd { it.copy(areaCm2 = v) } }
      ElectroSliderRow("dE/dt scale", a.dBdtTPerS, 0.2..20.0, "×100 V/ms", accent, "em69_e") { v -> upd { it.copy(dBdtTPerS = v) } }
      ElectroSliderRow("ε_r", a.epsR, 1.0..12.0, "", accent, "em69_eps") { v -> upd { it.copy(epsR = v) } }
    }
    MagnetismMode.MAXWELLS_EQUATIONS -> {
      ElectroSliderRow("Q_enc", a.qEncNc, -20.0..20.0, "nC", accent, "em70_q") { v -> upd { it.copy(qEncNc = v) } }
      ElectroSliderRow("∂ρ/∂t", a.dRhoDt, -5.0..5.0, "C/m³·s", accent, "em70_rho") { v -> upd { it.copy(dRhoDt = v) } }
      ElectroSliderRow("∇·J", a.divJ, -5.0..5.0, "A/m³", accent, "em70_divj") { v -> upd { it.copy(divJ = v) } }
      ElectroSliderRow("dB/dt", a.dBdtTPerS, -10.0..10.0, "T/s", accent, "em70_db") { v -> upd { it.copy(dBdtTPerS = v) } }
    }
    MagnetismMode.EM_WAVE_EQUATION, MagnetismMode.EM_WAVE_PROPAGATION, MagnetismMode.E_B_RELATIONSHIPS,
    MagnetismMode.ENERGY_TRANSPORT_EM, MagnetismMode.POYNTING_VECTOR, MagnetismMode.RADIATION_PRESSURE,
    -> {
      ElectroSliderRow("Freq f", a.waveFreqMhz, 50.0..1000.0, "MHz", accent, "em72_f") { v -> upd { it.copy(waveFreqMhz = v) } }
      ElectroSliderRow("E₀ Amp", a.eAmpVPerM, 10.0..500.0, "V/m", accent, "em75_e") { v -> upd { it.copy(eAmpVPerM = v) } }
      ElectroSliderRow("Medium ε_r", a.epsR, 1.0..9.0, "", accent, "em73_eps") { v -> upd { it.copy(epsR = v) } }
      if (mode == MagnetismMode.POYNTING_VECTOR) {
        ElectroSliderRow("Cond. σ", a.sigmaSPerM, 0.0..0.05, "S/m", accent, "em75_sig") { v -> upd { it.copy(sigmaSPerM = v) } }
      } else {
        ElectroSliderRow("Phase", a.phaseDeg, 0.0..360.0, "°", accent, "em72_p") { v -> upd { it.copy(phaseDeg = v) } }
      }
    }
    MagnetismMode.POLARIZATION_EM -> {
      ElectroSliderRow("E_x", a.exAmp, 0.0..1.5, "", accent, "em77_x") { v -> upd { it.copy(exAmp = v) } }
      ElectroSliderRow("E_y", a.eyAmp, 0.0..1.5, "", accent, "em77_y") { v -> upd { it.copy(eyAmp = v) } }
      ElectroSliderRow("Phase δ", a.deltaDeg, 0.0..360.0, "°", accent, "em77_d") { v -> upd { it.copy(deltaDeg = v) } }
    }
    MagnetismMode.REFLECTION_TRANSMISSION_EM, MagnetismMode.STANDING_EM_WAVES -> {
      ElectroSliderRow("Medium 1 ε_r1", a.epsR, 1.0..9.0, "", accent, "em78_e1") { v -> upd { it.copy(epsR = v) } }
      ElectroSliderRow("Medium 2 ε_r2", a.epsR2, 1.0..16.0, "", accent, "em78_e2") { v -> upd { it.copy(epsR2 = v) } }
      ElectroSliderRow("Phase", a.phaseDeg, 0.0..360.0, "°", accent, "em79_p") { v -> upd { it.copy(phaseDeg = v) } }
    }
    MagnetismMode.EM_SPECTRUM, MagnetismMode.RADIO_WAVES, MagnetismMode.MICROWAVES,
    MagnetismMode.INFRARED_RADIATION, MagnetismMode.VISIBLE_LIGHT, MagnetismMode.ULTRAVIOLET_RADIATION,
    MagnetismMode.X_RAYS_GAMMA_RAYS,
    -> {
      val range = spectrumBandRange(mode)
      val current = spectrumLogFreq(mode, a)
      ElectroSliderRow("log₁₀(f / Hz)", current, range, "", accent, "em80_lf") { v ->
        upd {
          when (mode) {
            MagnetismMode.RADIO_WAVES -> it.copy(specRadioLogF = v)
            MagnetismMode.MICROWAVES -> it.copy(specMicroLogF = v)
            MagnetismMode.INFRARED_RADIATION -> it.copy(specIrLogF = v)
            MagnetismMode.VISIBLE_LIGHT -> it.copy(specVisLogF = v)
            MagnetismMode.ULTRAVIOLET_RADIATION -> it.copy(specUvLogF = v)
            MagnetismMode.X_RAYS_GAMMA_RAYS -> it.copy(specXGammaLogF = v)
            else -> it.copy(logFreqHz = v)
          }
        }
      }
    }
    MagnetismMode.EM_BOUNDARY_CONDITIONS -> {
      Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        LabPresetChip("Electric (E, D)", a.bcElectricTab, { upd { it.copy(bcElectricTab = true) } }, accentColor = accent)
        LabPresetChip("Magnetic (B, H)", !a.bcElectricTab, { upd { it.copy(bcElectricTab = false) } }, accentColor = accent)
      }
      if (a.bcElectricTab) {
        ElectroSliderRow("ε_r2 (ε_r1 = 1)", a.bcEpsR2, 1.0..10.0, "", accent, "em87_e2r") { v -> upd { it.copy(bcEpsR2 = v) } }
        ElectroSliderRow("E₁n", a.bcE1Norm, 0.0..600.0, "V/m", accent, "em87_e1n") { v -> upd { it.copy(bcE1Norm = v) } }
        ElectroSliderRow("E₂n (indep.)", a.bcE2Norm, 0.0..600.0, "V/m", accent, "em87_e2n") { v -> upd { it.copy(bcE2Norm = v) } }
        ElectroSliderRow("E₂t (indep.)", a.bcE2Tang, 0.0..400.0, "V/m", accent, "em87_e2t") { v -> upd { it.copy(bcE2Tang = v) } }
      } else {
        ElectroSliderRow("μ_r2 (μ_r1 = 1)", a.bcMuR2, 1.0..10.0, "", accent, "em87_m2r") { v -> upd { it.copy(bcMuR2 = v) } }
        ElectroSliderRow("B₂n (indep.)", a.bcB2Norm, 0.0..0.6, "T", accent, "em87_b2n") { v -> upd { it.copy(bcB2Norm = v) } }
        ElectroSliderRow("B₂t (indep.)", a.bcB2Tang, 0.0..1.0, "T", accent, "em87_b2t") { v -> upd { it.copy(bcB2Tang = v) } }
        ElectroSliderRow("Surface K_f", a.bcKFree, -50000.0..50000.0, "A/m", accent, "em87_kf") { v -> upd { it.copy(bcKFree = v) } }
      }
    }
    MagnetismMode.WAVEGUIDES -> {
      Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        LabPresetChip("TE", a.wgTe, { upd { it.copy(wgTe = true) } }, accentColor = accent)
        LabPresetChip("TM", !a.wgTe, { upd { it.copy(wgTe = false, modeM = maxOf(it.modeM, 1), modeN = maxOf(it.modeN, 1)) } }, accentColor = accent)
        LabPresetChip("Rect", !a.wgCircular, { upd { it.copy(wgCircular = false) } }, accentColor = accent)
        LabPresetChip("Circ", a.wgCircular, { upd { it.copy(wgCircular = true, modeN = maxOf(it.modeN, 1)) } }, accentColor = accent)
      }
      ElectroSliderRow("Freq f", a.wgFreqGhz, 2.0..28.0, "GHz", accent, "em88_f") { v -> upd { it.copy(wgFreqGhz = v) } }
      ElectroSliderRow(if (a.wgCircular) "Radius a" else "Width a", a.wgACm, 1.0..5.0, "cm", accent, "em88_a") { v -> upd { it.copy(wgACm = v) } }
      if (!a.wgCircular) {
        ElectroSliderRow("Height b", a.wgBCm, 0.5..4.0, "cm", accent, "em88_b") { v -> upd { it.copy(wgBCm = v) } }
      }
      ElectroSliderRow("Mode m", a.modeM.toDouble(), (if (a.wgTe || a.wgCircular) 0.0 else 1.0)..3.0, "", accent, "em88_m") { v -> upd { it.copy(modeM = v.toInt()) } }
      ElectroSliderRow("Mode n", a.modeN.toDouble(), (if (!a.wgTe || a.wgCircular) 1.0 else 0.0)..3.0, "", accent, "em88_n") { v -> upd { it.copy(modeN = v.toInt()) } }
      ElectroSliderRow("Fill ε_r", a.wgEpsR, 1.0..9.0, "", accent, "em88_eps") { v -> upd { it.copy(wgEpsR = v) } }
    }
    MagnetismMode.RESONANT_CAVITIES -> {
      ElectroSliderRow("Width a", a.wgACm, 1.0..6.0, "cm", accent, "em89_a") { v -> upd { it.copy(wgACm = v) } }
      ElectroSliderRow("Height b", a.wgBCm, 1.0..6.0, "cm", accent, "em89_b") { v -> upd { it.copy(wgBCm = v) } }
      ElectroSliderRow("Length d", a.wgDCm, 1.0..6.0, "cm", accent, "em89_d") { v -> upd { it.copy(wgDCm = v) } }
      ElectroSliderRow("Fill ε_r", a.wgEpsR, 1.0..9.0, "", accent, "em89_eps") { v -> upd { it.copy(wgEpsR = v) } }
      ElectroSliderRow("m", a.modeM.toDouble(), 0.0..3.0, "", accent, "em89_m") { v -> upd { it.copy(modeM = v.toInt()) } }
      ElectroSliderRow("n", a.modeN.toDouble(), 0.0..3.0, "", accent, "em89_n") { v -> upd { it.copy(modeN = v.toInt()) } }
      ElectroSliderRow("p", a.modeP.toDouble(), 0.0..3.0, "", accent, "em89_p") { v -> upd { it.copy(modeP = v.toInt()) } }
    }
    MagnetismMode.ANTENNA_FUNDAMENTALS, MagnetismMode.ANTENNA_RADIATION_PATTERNS -> {
      Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        LabPresetChip("Half-Wave λ/2", a.isHalfWaveDipole, { upd { it.copy(isHalfWaveDipole = true) } }, accentColor = accent)
        LabPresetChip("Short Dipole", !a.isHalfWaveDipole, { upd { it.copy(isHalfWaveDipole = false) } }, accentColor = accent)
      }
      ElectroSliderRow("Freq f", a.waveFreqMhz, 50.0..1000.0, "MHz", accent, "em90_f") { v -> upd { it.copy(waveFreqMhz = v) } }
      ElectroSliderRow("Current I₀", a.currentA, 0.5..10.0, "A", accent, "em90_i") { v -> upd { it.copy(currentA = v) } }
    }
    MagnetismMode.NEAR_FAR_FIELD -> {
      Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        LabPresetChip("Half-Wave λ/2", a.isHalfWaveDipole, { upd { it.copy(isHalfWaveDipole = true) } }, accentColor = accent)
        LabPresetChip("Short Dipole", !a.isHalfWaveDipole, { upd { it.copy(isHalfWaveDipole = false) } }, accentColor = accent)
      }
      ElectroSliderRow("Freq f", a.waveFreqMhz, 50.0..1000.0, "MHz", accent, "em92_f") { v -> upd { it.copy(waveFreqMhz = v) } }
      ElectroSliderRow("Range r", a.antennaRangeM, 0.05..20.0, "m", accent, "em92_r") { v -> upd { it.copy(antennaRangeM = v) } }
    }
    MagnetismMode.EM_SCATTERING -> {
      ElectroSliderRow("Particle a", a.particleRadNm, 5.0..500.0, "nm", accent, "em93_a") { v -> upd { it.copy(particleRadNm = v) } }
      ElectroSliderRow("Wavelength λ", a.wavelengthNm, 250.0..850.0, "nm", accent, "em93_l") { v -> upd { it.copy(wavelengthNm = v) } }
      ElectroSliderRow("Index m = n_p/n_m", a.scatterRefractiveIndex, 1.0..2.6, "", accent, "em93_m") { v -> upd { it.copy(scatterRefractiveIndex = v) } }
    }
    MagnetismMode.SKIN_EFFECT -> {
      ElectroSliderRow("Freq f", a.waveFreqMhz, 1.0..1000.0, "MHz", accent, "em94_f") { v -> upd { it.copy(waveFreqMhz = v) } }
      ElectroSliderRow("log₁₀(σ / S·m⁻¹)", a.skinLogSigma, 2.0..8.0, "", accent, "em94_s") { v -> upd { it.copy(skinLogSigma = v) } }
      ElectroSliderRow("Rel. μ_r", a.skinMuR, 1.0..200.0, "", accent, "em94_mu") { v -> upd { it.copy(skinMuR = v) } }
    }
    MagnetismMode.DIELECTRIC_LOSS -> {
      ElectroSliderRow("Freq f", a.waveFreqMhz, 1.0..1000.0, "MHz", accent, "em95_f") { v -> upd { it.copy(waveFreqMhz = v) } }
      ElectroSliderRow("Permittivity ε_r", a.epsR, 1.0..20.0, "", accent, "em95_e") { v -> upd { it.copy(epsR = v) } }
      ElectroSliderRow("Conductivity σ", a.dielSigmaSPerM, 0.0..2.0, "S/m", accent, "em95_s") { v -> upd { it.copy(dielSigmaSPerM = v) } }
    }
    MagnetismMode.MAGNETIC_DISPERSION -> {
      ElectroSliderRow("Freq f", a.waveFreqMhz, 1.0..1000.0, "MHz", accent, "em96_f") { v -> upd { it.copy(waveFreqMhz = v) } }
      ElectroSliderRow("Static μ_s", a.muStatic, 10.0..500.0, "", accent, "em96_ms") { v -> upd { it.copy(muStatic = v) } }
      ElectroSliderRow("Relax f_r", a.muRelaxFreqMhz, 5.0..500.0, "MHz", accent, "em96_fr") { v -> upd { it.copy(muRelaxFreqMhz = v) } }
    }
    MagnetismMode.PLASMA_OSCILLATIONS, MagnetismMode.PLASMA_EM_WAVES -> {
      ElectroSliderRow("log₁₀(n_e)", a.logPlasmaDensity, 12.0..20.0, "m⁻³", accent, "em97_n") { v -> upd { it.copy(logPlasmaDensity = v) } }
      ElectroSliderRow("B₀ Field", a.plasmaBT, 0.05..5.0, "T", accent, "em98_b") { v -> upd { it.copy(plasmaBT = v) } }
      ElectroSliderRow("ω / ω_pe", a.plasmaFreqRatio, 0.5..4.0, "", accent, "em98_w") { v -> upd { it.copy(plasmaFreqRatio = v) } }
    }
    MagnetismMode.MAGNETOHYDRODYNAMICS -> {
      ElectroSliderRow("log₁₀(n_e) (H⁺)", a.logPlasmaDensity, 12.0..20.0, "m⁻³", accent, "em99_n") { v -> upd { it.copy(logPlasmaDensity = v) } }
      ElectroSliderRow("B₀ Field", a.plasmaBT, 0.05..5.0, "T", accent, "em99_b") { v -> upd { it.copy(plasmaBT = v) } }
      ElectroSliderRow("log₁₀(P / Pa)", a.mhdPressureLogPa, -5.0..4.0, "", accent, "em99_p") { v -> upd { it.copy(mhdPressureLogPa = v) } }
      ElectroSliderRow("Angle θ to B₀", a.mhdAngleDeg, 0.0..90.0, "°", accent, "em99_a") { v -> upd { it.copy(mhdAngleDeg = v) } }
    }
    MagnetismMode.RELATIVISTIC_EM -> {
      ElectroSliderRow("Boost β = v/c", a.betaBoost, -0.95..0.95, "", accent, "em100_b") { v -> upd { it.copy(betaBoost = v) } }
      ElectroSliderRow("E_y", a.relEyMvPerM, -50.0..50.0, "MV/m", accent, "em100_ey") { v -> upd { it.copy(relEyMvPerM = v) } }
      ElectroSliderRow("B_z", a.relBzT, 0.1..5.0, "T", accent, "em100_bz") { v -> upd { it.copy(relBzT = v) } }
    }
    MagnetismMode.EM_FIELD_TENSORS -> {
      Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        LabPresetChip("Boosted F'^{μν}", a.tensorShowBoosted, { upd { it.copy(tensorShowBoosted = true) } }, accentColor = accent)
        LabPresetChip("Pre-boost F^{μν}", !a.tensorShowBoosted, { upd { it.copy(tensorShowBoosted = false) } }, accentColor = accent)
      }
      ElectroSliderRow("Boost β = v/c", a.betaBoost, -0.95..0.95, "", accent, "em101_b") { v -> upd { it.copy(betaBoost = v) } }
      ElectroSliderRow("E_y", a.relEyMvPerM, -50.0..50.0, "MV/m", accent, "em101_ey") { v -> upd { it.copy(relEyMvPerM = v) } }
      ElectroSliderRow("B_z", a.relBzT, 0.1..5.0, "T", accent, "em101_bz") { v -> upd { it.copy(relBzT = v) } }
    }
    MagnetismMode.ACCELERATING_CHARGE_RADIATION -> {
      ElectroSliderRow("Charge q / e", a.larmorChargeE, 1.0..20.0, "e", accent, "em102_q") { v -> upd { it.copy(larmorChargeE = v) } }
      ElectroSliderRow("log₁₀(a / m·s⁻²)", a.larmorLogAccel, 10.0..22.0, "", accent, "em102_a") { v -> upd { it.copy(larmorLogAccel = v) } }
    }
    MagnetismMode.SYNCHROTRON_RADIATION -> {
      ElectroSliderRow("Relativistic γ", a.synchGamma, 2.0..1000.0, "", accent, "em103_g") { v -> upd { it.copy(synchGamma = v) } }
      ElectroSliderRow("Bend Radius R", a.synchBendRadiusM, 0.5..50.0, "m", accent, "em103_r") { v -> upd { it.copy(synchBendRadiusM = v) } }
    }
    MagnetismMode.CHERENKOV_RADIATION -> {
      ElectroSliderRow("Particle β", a.cherenkovBeta, 0.5..0.995, "", accent, "em104_b") { v -> upd { it.copy(cherenkovBeta = v) } }
      ElectroSliderRow("Index n", a.mediumIndexN, 1.0..2.4, "", accent, "em104_n") { v -> upd { it.copy(mediumIndexN = v) } }
    }
    MagnetismMode.COMPUTATIONAL_EM_SIM -> {
      ElectroSliderRow("FDTD Steps", a.fdtdSteps.toDouble(), 5.0..85.0, "", accent, "em105_s") { v -> upd { it.copy(fdtdSteps = v.toInt()) } }
      ElectroSliderRow("Slab ε_r", a.fdtdEpsSlab, 1.0..6.0, "", accent, "em105_e") { v -> upd { it.copy(fdtdEpsSlab = v) } }
    }
    else -> {}
  }
}
