package com.example.ui.optics

import com.example.physics.optics.FourierApertureKind
import com.example.physics.optics.FourierOpticsEngine
import com.example.physics.optics.FourierOpticsParams
import com.example.physics.optics.FourierOpticsResult
import com.example.physics.optics.HolographyEngine
import com.example.physics.optics.HolographyParams
import com.example.physics.optics.HolographyResult
import com.example.physics.optics.KerrMediumPreset
import com.example.physics.optics.LaserFundamentalsEngine
import com.example.physics.optics.LaserFundamentalsParams
import com.example.physics.optics.LaserFundamentalsResult
import com.example.physics.optics.LaserLevelScheme
import com.example.physics.optics.LaserModesEngine
import com.example.physics.optics.LaserModesParams
import com.example.physics.optics.LaserModesResult
import com.example.physics.optics.LightSourceStatistics
import com.example.physics.optics.NonlinearOpticsEngine
import com.example.physics.optics.NonlinearOpticsParams
import com.example.physics.optics.NonlinearOpticsResult
import com.example.physics.optics.OpticalKerrEngine
import com.example.physics.optics.OpticalKerrParams
import com.example.physics.optics.OpticalKerrResult
import com.example.physics.optics.OpticalTrappingEngine
import com.example.physics.optics.OpticalTrappingParams
import com.example.physics.optics.OpticalTrappingResult
import com.example.physics.optics.PhotonStatisticsEngine
import com.example.physics.optics.PhotonStatisticsParams
import com.example.physics.optics.PhotonStatisticsResult
import com.example.physics.optics.PopulationInversionEngine
import com.example.physics.optics.PopulationInversionParams
import com.example.physics.optics.PopulationInversionResult
import com.example.physics.optics.PulseShape
import com.example.physics.optics.QuantumOpticsEngine
import com.example.physics.optics.QuantumOpticsParams
import com.example.physics.optics.QuantumOpticsResult
import com.example.physics.optics.SecondHarmonicEngine
import com.example.physics.optics.SecondHarmonicParams
import com.example.physics.optics.SecondHarmonicResult
import com.example.physics.optics.SinglePhotonInterferenceEngine
import com.example.physics.optics.SinglePhotonInterferenceParams
import com.example.physics.optics.SinglePhotonInterferenceResult
import com.example.physics.optics.SpatialFilterType
import com.example.physics.optics.SpatialFilteringEngine
import com.example.physics.optics.SpatialFilteringParams
import com.example.physics.optics.SpatialFilteringResult
import com.example.physics.optics.StimulatedEmissionEngine
import com.example.physics.optics.StimulatedEmissionParams
import com.example.physics.optics.StimulatedEmissionResult
import com.example.physics.optics.TransverseMode
import com.example.physics.optics.TrappedBeadPreset
import com.example.physics.optics.UltrafastOpticsEngine
import com.example.physics.optics.UltrafastParams
import com.example.physics.optics.UltrafastResult
import com.example.ui.designsystem.LabStatusKind
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.PI
import kotlin.math.pow

// ==================== Cluster A: Fourier & Holography (O67–O69) ====================
class FourierOpticsController(initial: FourierOpticsParams = FourierOpticsParams()) {
  private val _params = MutableStateFlow(initial)
  val params: StateFlow<FourierOpticsParams> = _params.asStateFlow()
  private val _result = MutableStateFlow(FourierOpticsEngine.solve(initial))
  val result: StateFlow<FourierOpticsResult> = _result.asStateFlow()
  fun setAperture(a: FourierApertureKind) = update(_params.value.copy(aperture = a))
  fun setWidth(mm: Double) = update(_params.value.copy(featureWidthMm = mm.coerceIn(0.05, 1.0)))
  fun setFocalLength(cm: Double) = update(_params.value.copy(lensFocalLengthCm = cm.coerceIn(5.0, 100.0)))
  fun setWavelength(nm: Double) = update(_params.value.copy(wavelengthNm = nm.coerceIn(380.0, 1550.0)))
  private fun update(next: FourierOpticsParams) { _params.value = next; _result.value = FourierOpticsEngine.solve(next) }
}

class SpatialFilteringController(initial: SpatialFilteringParams = SpatialFilteringParams()) {
  private val _params = MutableStateFlow(initial)
  val params: StateFlow<SpatialFilteringParams> = _params.asStateFlow()
  private val _result = MutableStateFlow(SpatialFilteringEngine.solve(initial))
  val result: StateFlow<SpatialFilteringResult> = _result.asStateFlow()
  fun setFilterType(t: SpatialFilterType) = update(_params.value.copy(filterType = t))
  fun setCutoff(c: Double) = update(_params.value.copy(cutoffNormalized = c.coerceIn(0.08, 0.85)))
  fun setFocalLength(cm: Double) = update(_params.value.copy(focalLengthCm = cm.coerceIn(5.0, 60.0)))
  private fun update(next: SpatialFilteringParams) { _params.value = next; _result.value = SpatialFilteringEngine.solve(next) }
}

class HolographyController(initial: HolographyParams = HolographyParams()) {
  private val _params = MutableStateFlow(initial)
  val params: StateFlow<HolographyParams> = _params.asStateFlow()
  private val _result = MutableStateFlow(HolographyEngine.solve(initial))
  val result: StateFlow<HolographyResult> = _result.asStateFlow()
  fun setWavelength(nm: Double) = update(_params.value.copy(wavelengthNm = nm.coerceIn(400.0, 1064.0)))
  fun setReferenceAngle(deg: Double) = update(_params.value.copy(referenceAngleDeg = deg.coerceIn(5.0, 60.0)))
  fun setReconstructionAngle(deg: Double) = update(_params.value.copy(reconstructionAngleDeg = deg.coerceIn(5.0, 60.0)))
  fun setModulation(m: Double) = update(_params.value.copy(modulationDepth = m.coerceIn(0.1, 1.0)))
  private fun update(next: HolographyParams) { _params.value = next; _result.value = HolographyEngine.solve(next) }
}

// ==================== Cluster B: Laser Physics (O70, O71, O72, O74) ====================
class LaserFundamentalsController(initial: LaserFundamentalsParams = LaserFundamentalsParams()) {
  private val _params = MutableStateFlow(initial)
  val params: StateFlow<LaserFundamentalsParams> = _params.asStateFlow()
  private val _result = MutableStateFlow(LaserFundamentalsEngine.solve(initial))
  val result: StateFlow<LaserFundamentalsResult> = _result.asStateFlow()
  fun setLength(cm: Double) = update(_params.value.copy(cavityLengthCm = cm.coerceIn(5.0, 200.0)))
  fun setCouplerR2(r: Double) = update(_params.value.copy(outputCouplerR2 = r.coerceIn(0.40, 0.99)))
  fun setLoss(l: Double) = update(_params.value.copy(internalLossPerRoundTrip = l.coerceIn(0.0, 0.25)))
  fun setPump(w: Double) = update(_params.value.copy(pumpPowerW = w.coerceIn(0.0, 15.0)))
  private fun update(next: LaserFundamentalsParams) { _params.value = next; _result.value = LaserFundamentalsEngine.solve(next) }
}

class StimulatedEmissionController(initial: StimulatedEmissionParams = StimulatedEmissionParams()) {
  private val _params = MutableStateFlow(initial)
  val params: StateFlow<StimulatedEmissionParams> = _params.asStateFlow()
  private val _result = MutableStateFlow(StimulatedEmissionEngine.solve(initial))
  val result: StateFlow<StimulatedEmissionResult> = _result.asStateFlow()
  fun setWavelength(nm: Double) = update(_params.value.copy(wavelengthNm = nm.coerceIn(250.0, 5000.0)))
  fun setTemperature(k: Double) = update(_params.value.copy(temperatureK = k.coerceIn(100.0, 12000.0)))
  private fun update(next: StimulatedEmissionParams) { _params.value = next; _result.value = StimulatedEmissionEngine.solve(next) }
}

class PopulationInversionController(initial: PopulationInversionParams = PopulationInversionParams()) {
  private val _params = MutableStateFlow(initial)
  val params: StateFlow<PopulationInversionParams> = _params.asStateFlow()
  private val _result = MutableStateFlow(PopulationInversionEngine.solve(initial))
  val result: StateFlow<PopulationInversionResult> = _result.asStateFlow()
  fun setScheme(s: LaserLevelScheme) = update(_params.value.copy(scheme = s))
  fun setPumpRate(wp: Double) = update(_params.value.copy(normalizedPumpRate = wp.coerceIn(0.0, 5.0)))
  fun setCrossSection(sig: Double) = update(_params.value.copy(crossSectionM2Scale = sig.coerceIn(0.5, 10.0)))
  private fun update(next: PopulationInversionParams) { _params.value = next; _result.value = PopulationInversionEngine.solve(next) }
}

class LaserModesController(initial: LaserModesParams = LaserModesParams()) {
  private val _params = MutableStateFlow(initial)
  val params: StateFlow<LaserModesParams> = _params.asStateFlow()
  private val _result = MutableStateFlow(LaserModesEngine.solve(initial))
  val result: StateFlow<LaserModesResult> = _result.asStateFlow()
  fun setLength(cm: Double) = update(_params.value.copy(cavityLengthCm = cm.coerceIn(2.0, 100.0)))
  fun setIndex(n: Double) = update(_params.value.copy(refractiveIndex = n.coerceIn(1.0, 2.5)))
  fun setBandwidth(ghz: Double) = update(_params.value.copy(gainBandwidthGhz = ghz.coerceIn(0.5, 10.0)))
  fun setTransverseMode(m: TransverseMode) = update(_params.value.copy(transverseMode = m))
  private fun update(next: LaserModesParams) { _params.value = next; _result.value = LaserModesEngine.solve(next) }
}

// ==================== Cluster C: Nonlinear & Ultrafast (O77–O80) ====================
class NonlinearOpticsController(initial: NonlinearOpticsParams = NonlinearOpticsParams()) {
  private val _params = MutableStateFlow(initial)
  val params: StateFlow<NonlinearOpticsParams> = _params.asStateFlow()
  private val _result = MutableStateFlow(NonlinearOpticsEngine.solve(initial))
  val result: StateFlow<NonlinearOpticsResult> = _result.asStateFlow()
  fun setField(e: Double) = update(_params.value.copy(fieldStrengthNorm = e.coerceIn(0.1, 1.4)))
  fun setChi2(c: Double) = update(_params.value.copy(chi2Strength = c.coerceIn(0.0, 0.8)))
  fun setChi3(c: Double) = update(_params.value.copy(chi3Strength = c.coerceIn(0.0, 0.8)))
  private fun update(next: NonlinearOpticsParams) { _params.value = next; _result.value = NonlinearOpticsEngine.solve(next) }
}

class SecondHarmonicController(initial: SecondHarmonicParams = SecondHarmonicParams()) {
  private val _params = MutableStateFlow(initial)
  val params: StateFlow<SecondHarmonicParams> = _params.asStateFlow()
  private val _result = MutableStateFlow(SecondHarmonicEngine.solve(initial))
  val result: StateFlow<SecondHarmonicResult> = _result.asStateFlow()
  fun setLength(mm: Double) = update(_params.value.copy(crystalLengthMm = mm.coerceIn(0.5, 20.0)))
  fun setMismatch(dk: Double) = update(_params.value.copy(phaseMismatchPerMm = dk.coerceIn(0.0, 5.0)))
  fun setCoupling(g: Double) = update(_params.value.copy(effectiveCoupling = g.coerceIn(0.02, 0.35)))
  private fun update(next: SecondHarmonicParams) { _params.value = next; _result.value = SecondHarmonicEngine.solve(next) }
}

class OpticalKerrController(initial: OpticalKerrParams = OpticalKerrParams()) {
  private val _params = MutableStateFlow(initial)
  val params: StateFlow<OpticalKerrParams> = _params.asStateFlow()
  private val _result = MutableStateFlow(OpticalKerrEngine.solve(initial))
  val result: StateFlow<OpticalKerrResult> = _result.asStateFlow()
  fun setMedium(m: KerrMediumPreset) = update(_params.value.copy(medium = m))
  fun setIntensity(gw: Double) = update(_params.value.copy(intensityGwPerCm2 = gw.coerceIn(0.1, 100.0)))
  fun setLength(cm: Double) = update(_params.value.copy(interactionLengthCm = cm.coerceIn(0.5, 30.0)))
  fun setWavelength(nm: Double) = update(_params.value.copy(wavelengthNm = nm.coerceIn(400.0, 1550.0)))
  private fun update(next: OpticalKerrParams) { _params.value = next; _result.value = OpticalKerrEngine.solve(next) }
}

class UltrafastOpticsController(initial: UltrafastParams = UltrafastParams()) {
  private val _params = MutableStateFlow(initial)
  val params: StateFlow<UltrafastParams> = _params.asStateFlow()
  private val _result = MutableStateFlow(UltrafastOpticsEngine.solve(initial))
  val result: StateFlow<UltrafastResult> = _result.asStateFlow()
  fun setShape(s: PulseShape) = update(_params.value.copy(pulseShape = s))
  fun setDuration(fs: Double) = update(_params.value.copy(transformLimitedDurationFs = fs.coerceIn(10.0, 500.0)))
  fun setGdd(g: Double) = update(_params.value.copy(gddFs2 = g.coerceIn(0.0, 20000.0)))
  fun setEnergy(nj: Double) = update(_params.value.copy(pulseEnergyNj = nj.coerceIn(0.1, 1000.0)))
  private fun update(next: UltrafastParams) { _params.value = next; _result.value = UltrafastOpticsEngine.solve(next) }
}

// ==================== Cluster D: Quantum Optics & Trapping (O81–O84) ====================
class QuantumOpticsController(initial: QuantumOpticsParams = QuantumOpticsParams()) {
  private val _params = MutableStateFlow(initial)
  val params: StateFlow<QuantumOpticsParams> = _params.asStateFlow()
  private val _result = MutableStateFlow(QuantumOpticsEngine.solve(initial))
  val result: StateFlow<QuantumOpticsResult> = _result.asStateFlow()
  fun setWavelength(nm: Double) = update(_params.value.copy(wavelengthNm = nm.coerceIn(200.0, 2000.0)))
  fun setPower(mw: Double) = update(_params.value.copy(opticalPowerMw = mw.coerceIn(1e-6, 100.0)))
  fun setGateNs(ns: Double) = update(_params.value.copy(gateWindowNs = ns.coerceIn(0.1, 1000.0)))
  private fun update(next: QuantumOpticsParams) { _params.value = next; _result.value = QuantumOpticsEngine.solve(next) }
}

class PhotonStatisticsController(initial: PhotonStatisticsParams = PhotonStatisticsParams()) {
  private val _params = MutableStateFlow(initial)
  val params: StateFlow<PhotonStatisticsParams> = _params.asStateFlow()
  private val _result = MutableStateFlow(PhotonStatisticsEngine.solve(initial))
  val result: StateFlow<PhotonStatisticsResult> = _result.asStateFlow()
  fun setSource(s: LightSourceStatistics) = update(_params.value.copy(source = s))
  fun setMean(mu: Double) = update(_params.value.copy(meanPhotonNumber = mu.coerceIn(0.5, 10.0)))
  private fun update(next: PhotonStatisticsParams) { _params.value = next; _result.value = PhotonStatisticsEngine.solve(next) }
}

class SinglePhotonInterferenceController(initial: SinglePhotonInterferenceParams = SinglePhotonInterferenceParams()) {
  private val _params = MutableStateFlow(initial)
  val params: StateFlow<SinglePhotonInterferenceParams> = _params.asStateFlow()
  private val _result = MutableStateFlow(SinglePhotonInterferenceEngine.solve(initial))
  val result: StateFlow<SinglePhotonInterferenceResult> = _result.asStateFlow()
  fun setPhase(rad: Double) = update(_params.value.copy(phaseShiftRad = rad.coerceIn(-2.0 * PI, 2.0 * PI)))
  fun setWhichPath(d: Double) = update(_params.value.copy(whichPathStrength = d.coerceIn(0.0, 1.0)))
  fun setSplitRatio(t: Double) = update(_params.value.copy(pathSplitRatio = t.coerceIn(0.1, 0.9)))
  private fun update(next: SinglePhotonInterferenceParams) { _params.value = next; _result.value = SinglePhotonInterferenceEngine.solve(next) }
}

class OpticalTrappingController(initial: OpticalTrappingParams = OpticalTrappingParams()) {
  private val _params = MutableStateFlow(initial)
  val params: StateFlow<OpticalTrappingParams> = _params.asStateFlow()
  private val _result = MutableStateFlow(OpticalTrappingEngine.solve(initial))
  val result: StateFlow<OpticalTrappingResult> = _result.asStateFlow()
  fun setBead(b: TrappedBeadPreset) = update(_params.value.copy(bead = b))
  fun setRadius(nm: Double) = update(_params.value.copy(beadRadiusNm = nm.coerceIn(15.0, 180.0)))
  fun setPower(mw: Double) = update(_params.value.copy(laserPowerMw = mw.coerceIn(5.0, 500.0)))
  fun setNa(na: Double) = update(_params.value.copy(objectiveNa = na.coerceIn(0.4, 1.45)))
  private fun update(next: OpticalTrappingParams) { _params.value = next; _result.value = OpticalTrappingEngine.solve(next) }
}

// ==================== Snapshot Builders ====================
internal fun buildFourierSnapshot(r: FourierOpticsResult) = OpticsInspectorSnapshot(
  mode = OpticsMode.FOURIER_OPTICS,
  statusLabel = r.aperture.label.uppercase(),
  statusKind = LabStatusKind.READY,
  readouts = listOf(
    OpticsMetricItem("Char. ν = 1/a", fmtOpt(r.characteristicFreqCyclesPerMm, 2), "cyc/mm"),
    OpticsMetricItem("1st spot λf/a", fmtOpt(r.firstOrderSpotMm, 2), "mm"),
    OpticsMetricItem("Scale 1/(λf)", fmtOpt(r.frequencyScaleCyclesPerMmPerMm, 2), "cyc/mm²"),
  ),
  formula = OpticsMode.FOURIER_OPTICS.formula,
  assumptions = OpticsMode.FOURIER_OPTICS.assumptions,
)

internal fun buildSpatialFilterSnapshot(r: SpatialFilteringResult) = OpticsInspectorSnapshot(
  mode = OpticsMode.SPATIAL_FILTERING,
  statusLabel = r.filterType.label.uppercase(),
  statusKind = LabStatusKind.READY,
  readouts = listOf(
    OpticsMetricItem("Pinhole r_c", fmtOpt(r.pinholeRadiusMm, 2), "mm"),
    OpticsMetricItem("Energy kept", fmtOpt(r.energyRetainedFraction * 100.0, 1), "%"),
    OpticsMetricItem("Edge boost", fmtOpt(r.edgeEnhancementRatio, 2), "×"),
  ),
  formula = OpticsMode.SPATIAL_FILTERING.formula,
  assumptions = OpticsMode.SPATIAL_FILTERING.assumptions,
)

internal fun buildHolographySnapshot(r: HolographyResult) = OpticsInspectorSnapshot(
  mode = OpticsMode.HOLOGRAPHY,
  statusLabel = if (r.braggMatched) "BRAGG MATCHED" else "ANGLE MISMATCH",
  statusKind = if (r.braggMatched) LabStatusKind.READY else LabStatusKind.WARNING,
  readouts = listOf(
    OpticsMetricItem("Pitch Λ", fmtOpt(r.fringeSpacingUm, 2), "µm"),
    OpticsMetricItem("Carrier freq", fmtOpt(r.spatialCarrierLinesPerMm, 0), "lp/mm"),
    OpticsMetricItem("Eff. η₁", fmtOpt(r.diffractionEfficiencyPct, 2), "%"),
    OpticsMetricItem("θ_virt / θ_real", "${fmtOpt(r.virtualOrderAngleDeg, 1)} / ${fmtOpt(r.realOrderAngleDeg, 1)}", "°"),
  ),
  formula = OpticsMode.HOLOGRAPHY.formula,
  assumptions = OpticsMode.HOLOGRAPHY.assumptions,
)

internal fun buildLaserFundamentalsSnapshot(r: LaserFundamentalsResult) = OpticsInspectorSnapshot(
  mode = OpticsMode.LASER_FUNDAMENTALS,
  statusLabel = if (r.isLasing) "LASING" else "BELOW THRESHOLD",
  statusKind = if (r.isLasing) LabStatusKind.READY else LabStatusKind.WARNING,
  readouts = listOf(
    OpticsMetricItem("Output P_out", fmtOpt(r.outputPowerW, 2), "W"),
    OpticsMetricItem("Threshold P_th", fmtOpt(r.thresholdPumpW, 2), "W"),
    OpticsMetricItem("Gain g_th", fmtOpt(r.thresholdGainPerM, 3), "m⁻¹"),
    OpticsMetricItem("Efficiency", fmtOpt(r.opticalEfficiency * 100.0, 1), "%"),
  ),
  formula = OpticsMode.LASER_FUNDAMENTALS.formula,
  assumptions = OpticsMode.LASER_FUNDAMENTALS.assumptions,
)

internal fun buildStimulatedEmissionSnapshot(r: StimulatedEmissionResult) = OpticsInspectorSnapshot(
  mode = OpticsMode.STIMULATED_EMISSION,
  statusLabel = r.regimeLabel.uppercase(),
  statusKind = if (r.stimToSpontRatioThermal > 1.0) LabStatusKind.READY else LabStatusKind.ACTIVE,
  readouts = listOf(
    OpticsMetricItem("Photon hν", fmtOpt(r.photonEnergyEv, 2), "eV"),
    OpticsMetricItem("R_stim / R_spon", fmtOpt(r.stimToSpontRatioThermal, 3), ""),
    OpticsMetricItem("A/B (×10⁻¹⁵)", fmtOpt(r.einsteinRatioAB * 1e15, 2), "J·s/m³"),
  ),
  formula = OpticsMode.STIMULATED_EMISSION.formula,
  assumptions = OpticsMode.STIMULATED_EMISSION.assumptions,
)

internal fun buildPopulationInversionSnapshot(r: PopulationInversionResult) = OpticsInspectorSnapshot(
  mode = OpticsMode.POPULATION_INVERSION,
  statusLabel = if (r.isInverted) "INVERTED" else "ABSORBING",
  statusKind = if (r.isInverted) LabStatusKind.READY else LabStatusKind.WARNING,
  readouts = listOf(
    OpticsMetricItem("ΔN / N", "${if (r.inversionFraction >= 0) "+" else ""}${fmtOpt(r.inversionFraction * 100.0, 1)}", "%"),
    OpticsMetricItem("Gain g₀", fmtOpt(r.smallSignalGainPerM, 1), "m⁻¹"),
    OpticsMetricItem("N₂ / N₁", "${fmtOpt(r.n2Fraction * 100.0, 0)} / ${fmtOpt(r.n1Fraction * 100.0, 0)}", "%"),
  ),
  formula = OpticsMode.POPULATION_INVERSION.formula,
  assumptions = OpticsMode.POPULATION_INVERSION.assumptions,
)

internal fun buildLaserModesSnapshot(r: LaserModesResult) = OpticsInspectorSnapshot(
  mode = OpticsMode.LASER_MODES,
  statusLabel = r.transverseMode.label,
  statusKind = LabStatusKind.READY,
  readouts = listOf(
    OpticsMetricItem("Mode spacing Δν", fmtOpt(r.longitudinalSpacingGhz, 2), "GHz"),
    OpticsMetricItem("Active modes", r.activeLongitudinalModes.toString(), ""),
    OpticsMetricItem("Transverse", r.transverseMode.label, ""),
  ),
  formula = OpticsMode.LASER_MODES.formula,
  assumptions = OpticsMode.LASER_MODES.assumptions,
)

internal fun buildNonlinearSnapshot(r: NonlinearOpticsResult) = OpticsInspectorSnapshot(
  mode = OpticsMode.NONLINEAR_OPTICS,
  statusLabel = "χ⁽²⁾ + χ⁽³⁾",
  statusKind = LabStatusKind.READY,
  readouts = listOf(
    OpticsMetricItem("DC / 2ω amp", fmtOpt(r.secondOrderDcAnd2w, 3), "a.u."),
    OpticsMetricItem("3ω amp", fmtOpt(r.thirdOrder3w, 3), "a.u."),
    OpticsMetricItem("Linear E₀", fmtOpt(r.linearPeak, 2), "a.u."),
  ),
  formula = OpticsMode.NONLINEAR_OPTICS.formula,
  assumptions = OpticsMode.NONLINEAR_OPTICS.assumptions,
)

internal fun buildShgSnapshot(r: SecondHarmonicResult) = OpticsInspectorSnapshot(
  mode = OpticsMode.SECOND_HARMONIC,
  statusLabel = if (r.phaseMatched) "PHASE MATCHED" else "MISMATCHED",
  statusKind = if (r.phaseMatched) LabStatusKind.READY else LabStatusKind.ACTIVE,
  readouts = listOf(
    OpticsMetricItem("Efficiency η", fmtOpt(r.conversionEfficiency * 100.0, 1), "%"),
    OpticsMetricItem("Coherence L_c", r.coherenceLengthMm?.let { fmtOpt(it, 2) } ?: "∞", "mm"),
    OpticsMetricItem("sinc²(ΔkL/2)", fmtOpt(r.sincSquaredFactor, 3), ""),
  ),
  formula = OpticsMode.SECOND_HARMONIC.formula,
  assumptions = OpticsMode.SECOND_HARMONIC.assumptions,
)

internal fun buildKerrSnapshot(r: OpticalKerrResult) = OpticsInspectorSnapshot(
  mode = OpticsMode.OPTICAL_KERR,
  statusLabel = if (r.bIntegralRad > PI) "STRONG SPM" else "WEAK KERR",
  statusKind = if (r.bIntegralRad > PI) LabStatusKind.ACTIVE else LabStatusKind.READY,
  readouts = listOf(
    OpticsMetricItem("Δn (×10⁻⁴)", fmtOpt(r.deltaN * 1e4, 3), ""),
    OpticsMetricItem("B-integral", fmtOpt(r.bIntegralRad, 2), "rad"),
    OpticsMetricItem("P_cr (MW)", fmtOpt(r.criticalPowerMw, 2), "MW"),
  ),
  formula = OpticsMode.OPTICAL_KERR.formula,
  assumptions = OpticsMode.OPTICAL_KERR.assumptions,
)

internal fun buildUltrafastSnapshot(r: UltrafastResult) = OpticsInspectorSnapshot(
  mode = OpticsMode.ULTRAFAST_OPTICS,
  statusLabel = if (r.stretchFactor < 1.05) "TRANSFORM LTD." else "CHIRPED ${fmtOpt(r.stretchFactor, 1)}×",
  statusKind = LabStatusKind.READY,
  readouts = listOf(
    OpticsMetricItem("Stretched τ", fmtOpt(r.stretchedDurationFs, 1), "fs"),
    OpticsMetricItem("Bandwidth Δν", fmtOpt(r.spectralBandwidthThz, 2), "THz"),
    OpticsMetricItem("Peak power", fmtOpt(r.peakPowerKw, 1), "kW"),
    OpticsMetricItem("TBP Δν·τ", fmtOpt(r.timeBandwidthProduct, 3), ""),
  ),
  formula = OpticsMode.ULTRAFAST_OPTICS.formula,
  assumptions = OpticsMode.ULTRAFAST_OPTICS.assumptions,
)

internal fun buildQuantumOpticsSnapshot(r: QuantumOpticsResult) = OpticsInspectorSnapshot(
  mode = OpticsMode.QUANTUM_OPTICS,
  statusLabel = "SHOT NOISE",
  statusKind = LabStatusKind.READY,
  readouts = listOf(
    OpticsMetricItem("Energy hν", fmtOpt(r.photonEnergyEv, 2), "eV"),
    OpticsMetricItem("⟨n⟩ / gate", fmtOpt(r.meanPhotonsPerGate, 0), ""),
    OpticsMetricItem("SNR", fmtOpt(r.snrDb, 1), "dB"),
    OpticsMetricItem("p (×10⁻²⁷)", fmtOpt(r.photonMomentumKgMs * 1e27, 2), "kg·m/s"),
  ),
  formula = OpticsMode.QUANTUM_OPTICS.formula,
  assumptions = OpticsMode.QUANTUM_OPTICS.assumptions,
)

internal fun buildPhotonStatsSnapshot(r: PhotonStatisticsResult) = OpticsInspectorSnapshot(
  mode = OpticsMode.PHOTON_STATISTICS,
  statusLabel = "g²(0) = ${fmtOpt(r.g2Zero, 2)}",
  statusKind = LabStatusKind.READY,
  readouts = listOf(
    OpticsMetricItem("Fano Var/⟨n⟩", fmtOpt(r.fanoFactor, 2), ""),
    OpticsMetricItem("g⁽²⁾(0)", fmtOpt(r.g2Zero, 2), ""),
    OpticsMetricItem("Variance", fmtOpt(r.varianceN, 2), ""),
  ),
  formula = OpticsMode.PHOTON_STATISTICS.formula,
  assumptions = OpticsMode.PHOTON_STATISTICS.assumptions,
)

internal fun buildSinglePhotonSnapshot(r: SinglePhotonInterferenceResult) = OpticsInspectorSnapshot(
  mode = OpticsMode.SINGLE_PHOTON_INTERFERENCE,
  statusLabel = r.regimeLabel.uppercase(),
  statusKind = LabStatusKind.READY,
  readouts = listOf(
    OpticsMetricItem("Visibility V", fmtOpt(r.visibility, 2), ""),
    OpticsMetricItem("P(D₁) / P(D₂)", "${fmtOpt(r.probDetector1 * 100.0, 1)} / ${fmtOpt(r.probDetector2 * 100.0, 1)}", "%"),
    OpticsMetricItem("V² + D²", fmtOpt(r.complementaritySum, 2), ""),
  ),
  formula = OpticsMode.SINGLE_PHOTON_INTERFERENCE.formula,
  assumptions = OpticsMode.SINGLE_PHOTON_INTERFERENCE.assumptions,
)

internal fun buildOpticalTrappingSnapshot(r: OpticalTrappingResult) = OpticsInspectorSnapshot(
  mode = OpticsMode.OPTICAL_TRAPPING,
  statusLabel = if (r.isStablyTrapped) "STABLE TRAP" else "UNSTABLE / EJECT",
  statusKind = if (r.isStablyTrapped) LabStatusKind.READY else LabStatusKind.WARNING,
  readouts = listOf(
    OpticsMetricItem("Ratio F_g/F_s", fmtOpt(r.stabilityRatio, 1), "×"),
    OpticsMetricItem("Stiffness k", fmtOpt(r.trapStiffnessPnPerUm, 2), "pN/µm"),
    OpticsMetricItem("Waist w₀", fmtOpt(r.waistRadiusNm, 0), "nm"),
    OpticsMetricItem("F_grad / F_scat", "${fmtOpt(r.peakGradientForcePn, 2)} / ${fmtOpt(r.peakScatteringForcePn, 3)}", "pN"),
  ),
  formula = OpticsMode.OPTICAL_TRAPPING.formula,
  assumptions = OpticsMode.OPTICAL_TRAPPING.assumptions,
)
