package com.example.ui.optics

import com.example.physics.optics.BeamDivergenceEngine
import com.example.physics.optics.BeamDivergenceParams
import com.example.physics.optics.BeamDivergenceResult
import com.example.physics.optics.BirefringenceEngine
import com.example.physics.optics.BirefringenceParams
import com.example.physics.optics.BirefringenceResult
import com.example.physics.optics.ChiralPreset
import com.example.physics.optics.CrystalPreset
import com.example.physics.optics.DoubleRefractionEngine
import com.example.physics.optics.DoubleRefractionParams
import com.example.physics.optics.DoubleRefractionResult
import com.example.physics.optics.FraunhoferDiffractionEngine
import com.example.physics.optics.FraunhoferParams
import com.example.physics.optics.FraunhoferResult
import com.example.physics.optics.FresnelDiffractionEngine
import com.example.physics.optics.FresnelParams
import com.example.physics.optics.FresnelResult
import com.example.physics.optics.GaussianBeamEngine
import com.example.physics.optics.GaussianBeamParams
import com.example.physics.optics.GaussianBeamResult
import com.example.physics.optics.InstrumentKind
import com.example.physics.optics.LaserResonatorEngine
import com.example.physics.optics.LaserResonatorParams
import com.example.physics.optics.LaserResonatorResult
import com.example.physics.optics.OpticalActivityEngine
import com.example.physics.optics.OpticalActivityParams
import com.example.physics.optics.OpticalActivityResult
import com.example.physics.optics.RayleighCriterionEngine
import com.example.physics.optics.RayleighParams
import com.example.physics.optics.RayleighResult
import com.example.physics.optics.ResolutionVerdict
import com.example.physics.optics.ResolvingPowerEngine
import com.example.physics.optics.ResolvingPowerParams
import com.example.physics.optics.ResolvingPowerResult
import com.example.ui.designsystem.LabStatusKind
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

// --- O49: Fresnel Diffraction ---
class FresnelController(initial: FresnelParams = FresnelParams()) {
  private val _params = MutableStateFlow(initial)
  val params: StateFlow<FresnelParams> = _params.asStateFlow()
  private val _result = MutableStateFlow(FresnelDiffractionEngine.solve(initial))
  val result: StateFlow<FresnelResult> = _result.asStateFlow()
  fun setAperture(mm: Double) = update(_params.value.copy(apertureWidthMm = mm.coerceIn(0.2, 5.0)))
  fun setWavelength(nm: Double) = update(_params.value.copy(wavelengthNm = nm.coerceIn(380.0, 750.0)))
  fun setDistance(m: Double) = update(_params.value.copy(screenDistanceM = m.coerceIn(0.02, 5.0)))
  private fun update(next: FresnelParams) { _params.value = next; _result.value = FresnelDiffractionEngine.solve(next) }
}

// --- O50: Fraunhofer Diffraction ---
class FraunhoferController(initial: FraunhoferParams = FraunhoferParams()) {
  private val _params = MutableStateFlow(initial)
  val params: StateFlow<FraunhoferParams> = _params.asStateFlow()
  private val _result = MutableStateFlow(FraunhoferDiffractionEngine.solve(initial))
  val result: StateFlow<FraunhoferResult> = _result.asStateFlow()
  fun setAperture(mm: Double) = update(_params.value.copy(apertureWidthMm = mm.coerceIn(0.04, 1.0)))
  fun setWavelength(nm: Double) = update(_params.value.copy(wavelengthNm = nm.coerceIn(380.0, 750.0)))
  fun setDistance(m: Double) = update(_params.value.copy(screenDistanceM = m.coerceIn(0.2, 6.0)))
  private fun update(next: FraunhoferParams) { _params.value = next; _result.value = FraunhoferDiffractionEngine.solve(next) }
}

// --- O54: Resolving Power ---
class ResolvingPowerController(initial: ResolvingPowerParams = ResolvingPowerParams()) {
  private val _params = MutableStateFlow(initial)
  val params: StateFlow<ResolvingPowerParams> = _params.asStateFlow()
  private val _result = MutableStateFlow(ResolvingPowerEngine.solve(initial))
  val result: StateFlow<ResolvingPowerResult> = _result.asStateFlow()
  fun setInstrument(kind: InstrumentKind) = update(
    when (kind) {
      InstrumentKind.TELESCOPE -> _params.value.copy(instrument = kind, apertureOrNa = 100.0)
      InstrumentKind.MICROSCOPE -> _params.value.copy(instrument = kind, apertureOrNa = 0.85)
      InstrumentKind.GRATING -> _params.value.copy(instrument = kind)
    },
  )
  fun setApertureOrNa(v: Double) = update(_params.value.copy(apertureOrNa = v))
  fun setWavelength(nm: Double) = update(_params.value.copy(wavelengthNm = nm.coerceIn(380.0, 750.0)))
  fun setGratingMn(mn: Int) = update(_params.value.copy(gratingOrderTimesN = mn.coerceIn(20, 10000)))
  private fun update(next: ResolvingPowerParams) { _params.value = next; _result.value = ResolvingPowerEngine.solve(next) }
}

// --- O55: Rayleigh Criterion ---
class RayleighController(initial: RayleighParams = RayleighParams()) {
  private val _params = MutableStateFlow(initial)
  val params: StateFlow<RayleighParams> = _params.asStateFlow()
  private val _result = MutableStateFlow(RayleighCriterionEngine.solve(initial))
  val result: StateFlow<RayleighResult> = _result.asStateFlow()
  fun setRatio(r: Double) = update(_params.value.copy(separationRatioToRayleigh = r.coerceIn(0.2, 2.2)))
  fun setAperture(mm: Double) = update(_params.value.copy(apertureMm = mm.coerceIn(0.2, 20.0)))
  fun setWavelength(nm: Double) = update(_params.value.copy(wavelengthNm = nm.coerceIn(380.0, 750.0)))
  private fun update(next: RayleighParams) { _params.value = next; _result.value = RayleighCriterionEngine.solve(next) }
}

// --- O59: Birefringence ---
class BirefringenceController(initial: BirefringenceParams = BirefringenceParams()) {
  private val _params = MutableStateFlow(initial)
  val params: StateFlow<BirefringenceParams> = _params.asStateFlow()
  private val _result = MutableStateFlow(BirefringenceEngine.solve(initial))
  val result: StateFlow<BirefringenceResult> = _result.asStateFlow()
  fun setCrystal(c: CrystalPreset) = update(_params.value.copy(crystal = c))
  fun setThickness(um: Double) = update(_params.value.copy(thicknessUm = um.coerceIn(0.5, 120.0)))
  fun setWavelength(nm: Double) = update(_params.value.copy(wavelengthNm = nm.coerceIn(380.0, 750.0)))
  private fun update(next: BirefringenceParams) { _params.value = next; _result.value = BirefringenceEngine.solve(next) }
}

// --- O60: Double Refraction ---
class DoubleRefractionController(initial: DoubleRefractionParams = DoubleRefractionParams()) {
  private val _params = MutableStateFlow(initial)
  val params: StateFlow<DoubleRefractionParams> = _params.asStateFlow()
  private val _result = MutableStateFlow(DoubleRefractionEngine.solve(initial))
  val result: StateFlow<DoubleRefractionResult> = _result.asStateFlow()
  fun setCrystal(c: CrystalPreset) = update(_params.value.copy(crystal = c))
  fun setIncidence(deg: Double) = update(_params.value.copy(incidenceAngleDeg = deg.coerceIn(0.0, 75.0)))
  fun setOpticAxis(deg: Double) = update(_params.value.copy(opticAxisAngleDeg = deg.coerceIn(0.0, 90.0)))
  fun setThickness(mm: Double) = update(_params.value.copy(slabThicknessMm = mm.coerceIn(2.0, 40.0)))
  private fun update(next: DoubleRefractionParams) { _params.value = next; _result.value = DoubleRefractionEngine.solve(next) }
}

// --- O61: Optical Activity ---
class OpticalActivityController(initial: OpticalActivityParams = OpticalActivityParams()) {
  private val _params = MutableStateFlow(initial)
  val params: StateFlow<OpticalActivityParams> = _params.asStateFlow()
  private val _result = MutableStateFlow(OpticalActivityEngine.solve(initial))
  val result: StateFlow<OpticalActivityResult> = _result.asStateFlow()
  fun setSubstance(s: ChiralPreset) = update(_params.value.copy(substance = s))
  fun setLength(dm: Double) = update(_params.value.copy(pathLengthDm = dm.coerceIn(0.2, 5.0)))
  fun setConcentration(c: Double) = update(_params.value.copy(concentrationGPerMl = c.coerceIn(0.0, 0.80)))
  fun setWavelength(nm: Double) = update(_params.value.copy(wavelengthNm = nm.coerceIn(400.0, 700.0)))
  fun setAnalyzer(deg: Double) = update(_params.value.copy(analyzerAngleDeg = deg.coerceIn(-120.0, 120.0)))
  private fun update(next: OpticalActivityParams) { _params.value = next; _result.value = OpticalActivityEngine.solve(next) }
}

// --- O73: Laser Resonators ---
class LaserResonatorController(initial: LaserResonatorParams = LaserResonatorParams()) {
  private val _params = MutableStateFlow(initial)
  val params: StateFlow<LaserResonatorParams> = _params.asStateFlow()
  private val _result = MutableStateFlow(LaserResonatorEngine.solve(initial))
  val result: StateFlow<LaserResonatorResult> = _result.asStateFlow()
  fun setLength(cm: Double) = update(_params.value.copy(cavityLengthCm = cm.coerceIn(5.0, 200.0)))
  fun setR1(cm: Double) = update(_params.value.copy(radius1Cm = cm.coerceIn(10.0, 500.0)))
  fun setR2(cm: Double) = update(_params.value.copy(radius2Cm = cm.coerceIn(10.0, 500.0)))
  fun setReflectivity(r: Double) = update(_params.value.copy(mirrorReflectivity = r.coerceIn(0.50, 0.995)))
  private fun update(next: LaserResonatorParams) { _params.value = next; _result.value = LaserResonatorEngine.solve(next) }
}

// --- O75: Gaussian Beams ---
class GaussianBeamController(initial: GaussianBeamParams = GaussianBeamParams()) {
  private val _params = MutableStateFlow(initial)
  val params: StateFlow<GaussianBeamParams> = _params.asStateFlow()
  private val _result = MutableStateFlow(GaussianBeamEngine.solve(initial))
  val result: StateFlow<GaussianBeamResult> = _result.asStateFlow()
  fun setWaist(mm: Double) = update(_params.value.copy(waistRadiusMm = mm.coerceIn(0.05, 5.0)))
  fun setWavelength(nm: Double) = update(_params.value.copy(wavelengthNm = nm.coerceIn(380.0, 1550.0)))
  fun setProbeZ(m: Double) = update(_params.value.copy(probePositionM = m.coerceIn(-8.0, 8.0)))
  private fun update(next: GaussianBeamParams) { _params.value = next; _result.value = GaussianBeamEngine.solve(next) }
}

// --- O76: Beam Divergence ---
class BeamDivergenceController(initial: BeamDivergenceParams = BeamDivergenceParams()) {
  private val _params = MutableStateFlow(initial)
  val params: StateFlow<BeamDivergenceParams> = _params.asStateFlow()
  private val _result = MutableStateFlow(BeamDivergenceEngine.solve(initial))
  val result: StateFlow<BeamDivergenceResult> = _result.asStateFlow()
  fun setWaist(mm: Double) = update(_params.value.copy(waistRadiusMm = mm.coerceIn(0.05, 25.0)))
  fun setWavelength(nm: Double) = update(_params.value.copy(wavelengthNm = nm.coerceIn(380.0, 1550.0)))
  fun setMSquared(m2: Double) = update(_params.value.copy(mSquared = m2.coerceIn(1.0, 5.0)))
  fun setRange(m: Double) = update(_params.value.copy(targetRangeM = m.coerceIn(1.0, 2000.0)))
  private fun update(next: BeamDivergenceParams) { _params.value = next; _result.value = BeamDivergenceEngine.solve(next) }
}

// --- Snapshot builders ---
internal fun buildFresnelSnapshot(r: FresnelResult) = OpticsInspectorSnapshot(
  mode = OpticsMode.FRESNEL_DIFFRACTION,
  statusLabel = r.regimeLabel.uppercase(),
  statusKind = if (r.fresnelNumber > 1.0) LabStatusKind.ACTIVE else LabStatusKind.READY,
  readouts = listOf(
    OpticsMetricItem("Fresnel N_F", fmtOpt(r.fresnelNumber, 2), ""),
    OpticsMetricItem("Zone r₁", fmtOpt(r.firstZoneRadiusMm, 2), "mm"),
    OpticsMetricItem("On-axis I/I₀", fmtOpt(r.onAxisRelativeIntensity, 2), "×"),
  ),
  formula = OpticsMode.FRESNEL_DIFFRACTION.formula,
  assumptions = OpticsMode.FRESNEL_DIFFRACTION.assumptions,
)

internal fun buildFraunhoferSnapshot(r: FraunhoferResult) = OpticsInspectorSnapshot(
  mode = OpticsMode.FRAUNHOFER_DIFFRACTION,
  statusLabel = if (r.isValidFarField) "FAR-FIELD VALID" else "NEAR-FIELD",
  statusKind = if (r.isValidFarField) LabStatusKind.READY else LabStatusKind.WARNING,
  readouts = listOf(
    OpticsMetricItem("Central width", fmtOpt(r.centralMaxWidthMm, 1), "mm"),
    OpticsMetricItem("Half-angle θ₁", fmtOpt(r.centralMaxHalfAngleDeg, 2), "°"),
    OpticsMetricItem("Min L (2a²/λ)", fmtOpt(r.fraunhoferMinDistanceM, 2), "m"),
  ),
  formula = OpticsMode.FRAUNHOFER_DIFFRACTION.formula,
  assumptions = OpticsMode.FRAUNHOFER_DIFFRACTION.assumptions,
)

internal fun buildResolvingPowerSnapshot(r: ResolvingPowerResult) = OpticsInspectorSnapshot(
  mode = OpticsMode.RESOLVING_POWER,
  statusLabel = r.instrument.label.uppercase(),
  statusKind = LabStatusKind.READY,
  readouts = listOf(
    OpticsMetricItem("Limit", fmtOpt(r.limitValue, 2), r.limitUnit),
    OpticsMetricItem("Resolving RP", fmtOpt(r.resolvingPower, 0), ""),
    OpticsMetricItem("Relation", r.formulaLabel, ""),
  ),
  formula = OpticsMode.RESOLVING_POWER.formula,
  assumptions = OpticsMode.RESOLVING_POWER.assumptions,
)

internal fun buildRayleighSnapshot(r: RayleighResult) = OpticsInspectorSnapshot(
  mode = OpticsMode.RAYLEIGH_CRITERION,
  statusLabel = r.verdict.label.uppercase(),
  statusKind = when (r.verdict) {
    ResolutionVerdict.RESOLVED, ResolutionVerdict.JUST_RESOLVED -> LabStatusKind.READY
    ResolutionVerdict.SPARROW_LIMIT -> LabStatusKind.ACTIVE
    ResolutionVerdict.UNRESOLVED -> LabStatusKind.WARNING
  },
  readouts = listOf(
    OpticsMetricItem("Dip I(0)/I_pk", fmtOpt(r.centralDipRatio * 100.0, 1), "%"),
    OpticsMetricItem("Rayleigh θ_R", fmtOpt(r.rayleighAngleArcsec, 1), "″"),
    OpticsMetricItem("Sep. Δθ", fmtOpt(r.separationAngleArcsec, 1), "″"),
  ),
  formula = OpticsMode.RAYLEIGH_CRITERION.formula,
  assumptions = OpticsMode.RAYLEIGH_CRITERION.assumptions,
)

internal fun buildBirefringenceSnapshot(r: BirefringenceResult) = OpticsInspectorSnapshot(
  mode = OpticsMode.BIREFRINGENCE,
  statusLabel = if (r.isPositiveUniaxial) "POSITIVE (+)" else "NEGATIVE (−)",
  statusKind = LabStatusKind.READY,
  readouts = listOf(
    OpticsMetricItem("Δn = n_e−n_o", fmtOpt(r.deltaN, 3), ""),
    OpticsMetricItem("Retardance", fmtOpt(r.retardanceWaves, 2), "λ"),
    OpticsMetricItem("d_λ/4 / d_λ/2", "${fmtOpt(r.quarterWaveThicknessUm, 1)} / ${fmtOpt(r.halfWaveThicknessUm, 1)}", "µm"),
    OpticsMetricItem("Output state", r.outputEllipticityLabel, ""),
  ),
  formula = OpticsMode.BIREFRINGENCE.formula,
  assumptions = OpticsMode.BIREFRINGENCE.assumptions,
)

internal fun buildDoubleRefractionSnapshot(r: DoubleRefractionResult) = OpticsInspectorSnapshot(
  mode = OpticsMode.DOUBLE_REFRACTION,
  statusLabel = "SPLIT ${fmtOpt(r.angularSeparationDeg, 1)}°",
  statusKind = LabStatusKind.READY,
  readouts = listOf(
    OpticsMetricItem("θ_o / θ_e", "${fmtOpt(r.ordinaryAngleDeg, 1)} / ${fmtOpt(r.extraordinaryAngleDeg, 1)}", "°"),
    OpticsMetricItem("Lateral split", fmtOpt(r.exitLateralSplitMm, 2), "mm"),
    OpticsMetricItem("Walk-off ρ", fmtOpt(r.walkOffAngleDeg, 2), "°"),
    OpticsMetricItem("n_e(ψ)", fmtOpt(r.effectiveExtraordinaryIndex, 3), ""),
  ),
  formula = OpticsMode.DOUBLE_REFRACTION.formula,
  assumptions = OpticsMode.DOUBLE_REFRACTION.assumptions,
)

internal fun buildOpticalActivitySnapshot(r: OpticalActivityResult) = OpticsInspectorSnapshot(
  mode = OpticsMode.OPTICAL_ACTIVITY,
  statusLabel = if (r.isDextrorotatory) "DEXTRO (+)" else "LEVO (−)",
  statusKind = LabStatusKind.READY,
  readouts = listOf(
    OpticsMetricItem("Rotation α", "${if (r.rotationAngleDeg >= 0) "+" else ""}${fmtOpt(r.rotationAngleDeg, 1)}", "°"),
    OpticsMetricItem("Transmitted T", fmtOpt(r.transmittedFraction * 100.0, 1), "%"),
    OpticsMetricItem("ORD (λ₀/λ)²", fmtOpt(r.ordFactor, 2), "×"),
  ),
  formula = OpticsMode.OPTICAL_ACTIVITY.formula,
  assumptions = OpticsMode.OPTICAL_ACTIVITY.assumptions,
)

internal fun buildResonatorSnapshot(r: LaserResonatorResult) = OpticsInspectorSnapshot(
  mode = OpticsMode.LASER_RESONATORS,
  statusLabel = if (r.isStable) r.cavityTypeLabel.uppercase() else "UNSTABLE",
  statusKind = if (r.isStable) LabStatusKind.READY else LabStatusKind.ERROR,
  readouts = listOf(
    OpticsMetricItem("g₁ · g₂", fmtOpt(r.gProduct, 3), ""),
    OpticsMetricItem("FSR c/2L", fmtOpt(r.freeSpectralRangeMhz, 0), "MHz"),
    OpticsMetricItem("Finesse F", fmtOpt(r.finesse, 1), ""),
    OpticsMetricItem("Waist w₀", r.waistRadiusMm?.let { fmtOpt(it, 3) } ?: "—", "mm"),
    OpticsMetricItem("Linewidth Δν", fmtOpt(r.cavityLinewidthMhz, 2), "MHz"),
  ),
  formula = OpticsMode.LASER_RESONATORS.formula,
  assumptions = OpticsMode.LASER_RESONATORS.assumptions,
)

internal fun buildGaussianBeamSnapshot(r: GaussianBeamResult) = OpticsInspectorSnapshot(
  mode = OpticsMode.GAUSSIAN_BEAMS,
  statusLabel = "TEM₀₀",
  statusKind = LabStatusKind.READY,
  readouts = listOf(
    OpticsMetricItem("Rayleigh z_R", fmtOpt(r.rayleighRangeM, 2), "m"),
    OpticsMetricItem("w(z)", fmtOpt(r.beamRadiusAtZMm, 2), "mm"),
    OpticsMetricItem("Gouy ζ(z)", fmtOpt(r.gouyPhaseDeg, 1), "°"),
    OpticsMetricItem("R(z)", r.wavefrontCurvatureM?.let { fmtOpt(it, 2) } ?: "∞", "m"),
    OpticsMetricItem("I(0,z)/I₀", fmtOpt(r.peakIrradianceRatio * 100.0, 1), "%"),
  ),
  formula = OpticsMode.GAUSSIAN_BEAMS.formula,
  assumptions = OpticsMode.GAUSSIAN_BEAMS.assumptions,
)

internal fun buildDivergenceSnapshot(r: BeamDivergenceResult) = OpticsInspectorSnapshot(
  mode = OpticsMode.BEAM_DIVERGENCE,
  statusLabel = if (r.diffractionLimitedRatio <= 1.05) "DIFFRACTION LTD." else "M² = ${fmtOpt(r.diffractionLimitedRatio, 1)}",
  statusKind = LabStatusKind.READY,
  readouts = listOf(
    OpticsMetricItem("Half-angle θ", fmtOpt(r.halfAngleMrad, 2), "mrad"),
    OpticsMetricItem("Spot Ø @ range", fmtOpt(r.spotDiameterAtRangeCm, 1), "cm"),
    OpticsMetricItem("BPP w₀·θ", fmtOpt(r.bppMmMrad, 3), "mm·mrad"),
  ),
  formula = OpticsMode.BEAM_DIVERGENCE.formula,
  assumptions = OpticsMode.BEAM_DIVERGENCE.assumptions,
)
