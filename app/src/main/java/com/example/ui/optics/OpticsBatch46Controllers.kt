package com.example.ui.optics

import com.example.physics.optics.CoherentSourcesEngine
import com.example.physics.optics.CoherentSourcesParams
import com.example.physics.optics.CoherentSourcesResult
import com.example.physics.optics.DiffractionGratingEngine
import com.example.physics.optics.FringeWidthEngine
import com.example.physics.optics.FringeWidthParams
import com.example.physics.optics.FringeWidthResult
import com.example.physics.optics.GratingParams
import com.example.physics.optics.GratingResult
import com.example.physics.optics.HuygensMode
import com.example.physics.optics.HuygensParams
import com.example.physics.optics.HuygensPrincipleEngine
import com.example.physics.optics.HuygensResult
import com.example.physics.optics.LightSourcePreset
import com.example.physics.optics.MichelsonEngine
import com.example.physics.optics.MichelsonParams
import com.example.physics.optics.MichelsonResult
import com.example.physics.optics.NewtonsRingsEngine
import com.example.physics.optics.NewtonsRingsParams
import com.example.physics.optics.NewtonsRingsResult
import com.example.physics.optics.ThinFilmEngine
import com.example.physics.optics.ThinFilmParams
import com.example.physics.optics.ThinFilmPreset
import com.example.physics.optics.ThinFilmResult
import com.example.physics.optics.WavefrontEngine
import com.example.physics.optics.WavefrontGeometry
import com.example.physics.optics.WavefrontParams
import com.example.physics.optics.WavefrontResult
import com.example.physics.optics.YdseParams
import com.example.physics.optics.YdseResult
import com.example.physics.optics.YoungDoubleSlitEngine
import com.example.ui.designsystem.LabStatusKind
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

// --- O39: Wavefronts ---
class WavefrontController(initial: WavefrontParams = WavefrontParams()) {
  private val _params = MutableStateFlow(initial)
  val params: StateFlow<WavefrontParams> = _params.asStateFlow()
  private val _result = MutableStateFlow(WavefrontEngine.solve(initial))
  val result: StateFlow<WavefrontResult> = _result.asStateFlow()

  fun setGeometry(g: WavefrontGeometry) = update(_params.value.copy(geometry = g))
  fun setWavelength(nm: Double) = update(_params.value.copy(wavelengthNm = nm.coerceIn(380.0, 750.0)))
  fun setIndex(n: Double) = update(_params.value.copy(refractiveIndex = n.coerceIn(1.0, 2.5)))
  fun setProbeRadius(mm: Double) = update(_params.value.copy(probeRadiusMm = mm.coerceIn(0.5, 5.0)))
  private fun update(next: WavefrontParams) { _params.value = next; _result.value = WavefrontEngine.solve(next) }
}

// --- O40: Huygens' Principle ---
class HuygensController(initial: HuygensParams = HuygensParams()) {
  private val _params = MutableStateFlow(initial)
  val params: StateFlow<HuygensParams> = _params.asStateFlow()
  private val _result = MutableStateFlow(HuygensPrincipleEngine.solve(initial))
  val result: StateFlow<HuygensResult> = _result.asStateFlow()

  fun setMode(mode: HuygensMode) = update(_params.value.copy(mode = mode))
  fun setIncidence(deg: Double) = update(_params.value.copy(incidenceAngleDeg = deg.coerceIn(0.0, 75.0)))
  fun setN1(n: Double) = update(_params.value.copy(n1 = n.coerceIn(1.0, 2.2)))
  fun setN2(n: Double) = update(_params.value.copy(n2 = n.coerceIn(1.0, 2.2)))
  fun setTimeStep(dt: Double) = update(_params.value.copy(timeStepScale = dt.coerceIn(0.35, 1.45)))
  private fun update(next: HuygensParams) { _params.value = next; _result.value = HuygensPrincipleEngine.solve(next) }
}

// --- O42: Young's Double-Slit ---
class YdseController(initial: YdseParams = YdseParams()) {
  private val _params = MutableStateFlow(initial)
  val params: StateFlow<YdseParams> = _params.asStateFlow()
  private val _result = MutableStateFlow(YoungDoubleSlitEngine.solve(initial))
  val result: StateFlow<YdseResult> = _result.asStateFlow()

  fun setWavelength(nm: Double) = update(_params.value.copy(wavelengthNm = nm.coerceIn(380.0, 750.0)))
  fun setSlitSeparation(mm: Double) = update(_params.value.copy(slitSeparationMm = mm.coerceIn(0.10, 2.0)))
  fun setScreenDistance(m: Double) = update(_params.value.copy(screenDistanceM = m.coerceIn(0.4, 4.0)))
  fun setSlabThickness(um: Double) = update(_params.value.copy(slabThicknessUm = um.coerceIn(0.0, 12.0)))
  private fun update(next: YdseParams) { _params.value = next; _result.value = YoungDoubleSlitEngine.solve(next) }
}

// --- O43: Coherent Sources ---
class CoherentSourcesController(initial: CoherentSourcesParams = CoherentSourcesParams()) {
  private val _params = MutableStateFlow(initial)
  val params: StateFlow<CoherentSourcesParams> = _params.asStateFlow()
  private val _result = MutableStateFlow(CoherentSourcesEngine.solve(initial))
  val result: StateFlow<CoherentSourcesResult> = _result.asStateFlow()

  fun setSource(preset: LightSourcePreset) = update(_params.value.copy(sourcePreset = preset))
  fun setIntensity2(i2: Double) = update(_params.value.copy(intensity2 = i2.coerceIn(0.05, 2.0)))
  fun setPathDiff(um: Double) = update(_params.value.copy(pathDifferenceUm = um.coerceIn(0.0, 60.0)))
  private fun update(next: CoherentSourcesParams) { _params.value = next; _result.value = CoherentSourcesEngine.solve(next) }
}

// --- O44: Fringe Width ---
class FringeWidthController(initial: FringeWidthParams = FringeWidthParams()) {
  private val _params = MutableStateFlow(initial)
  val params: StateFlow<FringeWidthParams> = _params.asStateFlow()
  private val _result = MutableStateFlow(FringeWidthEngine.solve(initial))
  val result: StateFlow<FringeWidthResult> = _result.asStateFlow()

  fun setWavelength(nm: Double) = update(_params.value.copy(wavelengthNm = nm.coerceIn(380.0, 750.0)))
  fun setSlitSeparation(mm: Double) = update(_params.value.copy(slitSeparationMm = mm.coerceIn(0.10, 2.0)))
  fun setScreenDistance(m: Double) = update(_params.value.copy(screenDistanceM = m.coerceIn(0.30, 4.0)))
  fun setMediumIndex(n: Double) = update(_params.value.copy(mediumIndex = n.coerceIn(1.0, 2.0)))
  private fun update(next: FringeWidthParams) { _params.value = next; _result.value = FringeWidthEngine.solve(next) }
}

// --- O45: Thin-Film Interference ---
class ThinFilmController(initial: ThinFilmParams = ThinFilmParams()) {
  private val _params = MutableStateFlow(initial)
  val params: StateFlow<ThinFilmParams> = _params.asStateFlow()
  private val _result = MutableStateFlow(ThinFilmEngine.solve(initial))
  val result: StateFlow<ThinFilmResult> = _result.asStateFlow()

  fun setPreset(preset: ThinFilmPreset) = update(_params.value.copy(preset = preset))
  fun setThickness(nm: Double) = update(_params.value.copy(thicknessNm = nm.coerceIn(40.0, 900.0)))
  fun setAngle(deg: Double) = update(_params.value.copy(incidenceAngleDeg = deg.coerceIn(0.0, 65.0)))
  fun setTargetWavelength(nm: Double) = update(_params.value.copy(targetWavelengthNm = nm.coerceIn(380.0, 740.0)))
  private fun update(next: ThinFilmParams) { _params.value = next; _result.value = ThinFilmEngine.solve(next) }
}

// --- O46: Newton's Rings ---
class NewtonsRingsController(initial: NewtonsRingsParams = NewtonsRingsParams()) {
  private val _params = MutableStateFlow(initial)
  val params: StateFlow<NewtonsRingsParams> = _params.asStateFlow()
  private val _result = MutableStateFlow(NewtonsRingsEngine.solve(initial))
  val result: StateFlow<NewtonsRingsResult> = _result.asStateFlow()

  fun setWavelength(nm: Double) = update(_params.value.copy(wavelengthNm = nm.coerceIn(400.0, 700.0)))
  fun setLensRadius(m: Double) = update(_params.value.copy(lensRadiusM = m.coerceIn(0.25, 4.0)))
  fun setGapIndex(n: Double) = update(_params.value.copy(gapIndex = n.coerceIn(1.0, 1.8)))
  fun setOrder(order: Int) = update(_params.value.copy(highlightOrder = order.coerceIn(1, 10)))
  private fun update(next: NewtonsRingsParams) { _params.value = next; _result.value = NewtonsRingsEngine.solve(next) }
}

// --- O47: Michelson Interferometer ---
class MichelsonController(initial: MichelsonParams = MichelsonParams()) {
  private val _params = MutableStateFlow(initial)
  val params: StateFlow<MichelsonParams> = _params.asStateFlow()
  private val _result = MutableStateFlow(MichelsonEngine.solve(initial))
  val result: StateFlow<MichelsonResult> = _result.asStateFlow()

  fun setWavelength(nm: Double) = update(_params.value.copy(wavelengthNm = nm.coerceIn(400.0, 700.0)))
  fun setMirrorShift(um: Double) = update(_params.value.copy(mirrorShiftUm = um.coerceIn(0.0, 10.0)))
  fun setCellIndex(n: Double) = update(_params.value.copy(cellIndex = n.coerceIn(1.0, 1.5)))
  private fun update(next: MichelsonParams) { _params.value = next; _result.value = MichelsonEngine.solve(next) }
}

// --- O53: Diffraction Gratings ---
class DiffractionGratingController(initial: GratingParams = GratingParams()) {
  private val _params = MutableStateFlow(initial)
  val params: StateFlow<GratingParams> = _params.asStateFlow()
  private val _result = MutableStateFlow(DiffractionGratingEngine.solve(initial))
  val result: StateFlow<GratingResult> = _result.asStateFlow()

  fun setLinesPerMm(lpmm: Double) = update(_params.value.copy(linesPerMm = lpmm.coerceIn(100.0, 1500.0)))
  fun setSlitCount(n: Int) = update(_params.value.copy(slitCountN = n.coerceIn(2, 24)))
  fun setWavelength(nm: Double) = update(_params.value.copy(wavelengthNm = nm.coerceIn(380.0, 750.0)))
  fun setOrder(m: Int) = update(_params.value.copy(diffractionOrder = m.coerceIn(1, 5)))
  private fun update(next: GratingParams) { _params.value = next; _result.value = DiffractionGratingEngine.solve(next) }
}

// --- Snapshot builders ---
internal fun buildWavefrontSnapshot(r: WavefrontResult) = OpticsInspectorSnapshot(
  mode = OpticsMode.WAVEFRONTS,
  statusLabel = r.geometry.label.uppercase(),
  statusKind = LabStatusKind.READY,
  readouts = listOf(
    OpticsMetricItem("λ in medium", fmtOpt(r.mediumWavelengthNm, 1), "nm"),
    OpticsMetricItem("OPL = n·d", fmtOpt(r.opticalPathLengthMm, 2), "mm"),
    OpticsMetricItem("Rel. intensity", fmtOpt(r.relativeIntensityAtProbe, 3), "×"),
    OpticsMetricItem("Phase speed", fmtOpt(r.phaseSpeedMPerS * 1e-8, 2), "×10⁸ m/s"),
    OpticsMetricItem("Curvature 1/r", fmtOpt(r.wavefrontCurvaturePerM, 0), "m⁻¹"),
    OpticsMetricItem("Phase @ probe", fmtOpt(r.phaseShiftDeg, 0), "°"),
  ),
  formula = OpticsMode.WAVEFRONTS.formula,
  assumptions = OpticsMode.WAVEFRONTS.assumptions,
)

internal fun buildHuygensSnapshot(r: HuygensResult) = OpticsInspectorSnapshot(
  mode = OpticsMode.HUYGENS_PRINCIPLE,
  statusLabel = if (r.isTotalInternalReflection) "TIR ENVELOPE" else r.mode.label.uppercase(),
  statusKind = if (r.isTotalInternalReflection) LabStatusKind.WARNING else LabStatusKind.READY,
  readouts = listOf(
    OpticsMetricItem("v₂/v₁ = r₂/r₁", fmtOpt(r.speedRatioV2OverV1, 3), ""),
    OpticsMetricItem("θ₁ → θ₂", "${fmtOpt(r.incidenceAngleDeg, 1)}° → ${r.refractedAngleDeg?.let { "${fmtOpt(it, 1)}°" } ?: "TIR"}", ""),
    OpticsMetricItem("Snell residual", r.snellResidual?.let { fmtOpt(it, 5) } ?: "—", ""),
  ),
  formula = OpticsMode.HUYGENS_PRINCIPLE.formula,
  assumptions = OpticsMode.HUYGENS_PRINCIPLE.assumptions,
)

internal fun buildYdseSnapshot(r: YdseResult) = OpticsInspectorSnapshot(
  mode = OpticsMode.YOUNG_DOUBLE_SLIT,
  statusLabel = if (r.slabPathShiftUm > 0.01) "SLAB SHIFTED" else "SYMMETRIC",
  statusKind = LabStatusKind.READY,
  readouts = listOf(
    OpticsMetricItem("Fringe width β", fmtOpt(r.fringeWidthMm, 2), "mm"),
    OpticsMetricItem("Angular Δθ", fmtOpt(r.angularSpacingMrad, 2), "mrad"),
    OpticsMetricItem("Central shift", fmtOpt(r.centralMaximumShiftMm, 2), "mm"),
    OpticsMetricItem("Order shift", fmtOpt(r.fringeOrderShift, 2), "λ"),
    OpticsMetricItem("Slab ΔOPL", fmtOpt(r.slabPathShiftUm, 2), "µm"),
  ),
  formula = OpticsMode.YOUNG_DOUBLE_SLIT.formula,
  assumptions = OpticsMode.YOUNG_DOUBLE_SLIT.assumptions,
)

internal fun buildCoherenceSnapshot(r: CoherentSourcesResult) = OpticsInspectorSnapshot(
  mode = OpticsMode.COHERENT_SOURCES,
  statusLabel = if (r.visibility > 0.5) "HIGH CONTRAST" else if (r.visibility > 0.1) "PARTIAL" else "INCOHERENT",
  statusKind = if (r.visibility > 0.5) LabStatusKind.READY else LabStatusKind.WARNING,
  readouts = listOf(
    OpticsMetricItem("Visibility V", fmtOpt(r.visibility, 3), ""),
    OpticsMetricItem("Coherence L_c", if (r.coherenceLengthUm > 1000.0) fmtOpt(r.coherenceLengthUm / 1000.0, 1) else fmtOpt(r.coherenceLengthUm, 1), if (r.coherenceLengthUm > 1000.0) "mm" else "µm"),
    OpticsMetricItem("|γ₁₂(τ)|", fmtOpt(r.temporalDegreeGamma, 3), ""),
    OpticsMetricItem("I_max / I_min", "${fmtOpt(r.iMax, 2)} / ${fmtOpt(r.iMin, 2)}", ""),
    OpticsMetricItem("Coherence τ_c", fmtOpt(r.coherenceTimeFs, 1), "fs"),
  ),
  formula = OpticsMode.COHERENT_SOURCES.formula,
  assumptions = OpticsMode.COHERENT_SOURCES.assumptions,
)

internal fun buildFringeWidthSnapshot(r: FringeWidthResult) = OpticsInspectorSnapshot(
  mode = OpticsMode.FRINGE_WIDTH,
  statusLabel = "${fmtOpt(r.ratioToAir * 100.0, 0)}% OF AIR",
  statusKind = LabStatusKind.READY,
  readouts = listOf(
    OpticsMetricItem("β (medium)", fmtOpt(r.mediumFringeWidthMm, 2), "mm"),
    OpticsMetricItem("β (air ref)", fmtOpt(r.airFringeWidthMm, 2), "mm"),
    OpticsMetricItem("Density", fmtOpt(r.fringesPerCm, 1), "/cm"),
    OpticsMetricItem("λ in medium", fmtOpt(r.mediumWavelengthNm, 1), "nm"),
    OpticsMetricItem("Angular β", fmtOpt(r.angularWidthDeg, 3), "°"),
  ),
  formula = OpticsMode.FRINGE_WIDTH.formula,
  assumptions = OpticsMode.FRINGE_WIDTH.assumptions,
)

internal fun buildThinFilmSnapshot(r: ThinFilmResult) = OpticsInspectorSnapshot(
  mode = OpticsMode.THIN_FILM_INTERFERENCE,
  statusLabel = if (r.reflectanceAtTarget < 0.02) "ANTI-REFL." else if (r.hasHalfWaveShift) "π-SHIFT FILM" else "0-SHIFT FILM",
  statusKind = if (r.reflectanceAtTarget < 0.02) LabStatusKind.READY else LabStatusKind.ACTIVE,
  readouts = listOf(
    OpticsMetricItem("R(λ_target)", fmtOpt(r.reflectanceAtTarget * 100.0, 1), "%"),
    OpticsMetricItem("Peak λ", fmtOpt(r.dominantConstructiveNm, 0), "nm"),
    OpticsMetricItem("2n₂t cos θ₂", fmtOpt(r.opticalPathDiffNm, 0), "nm"),
    OpticsMetricItem("Internal θ₂", fmtOpt(r.refractedAngleDeg, 1), "°"),
    OpticsMetricItem("Net π shift", if (r.hasHalfWaveShift) "Yes (π)" else "No (0)", ""),
  ),
  formula = OpticsMode.THIN_FILM_INTERFERENCE.formula,
  assumptions = OpticsMode.THIN_FILM_INTERFERENCE.assumptions,
)

internal fun buildNewtonsRingsSnapshot(r: NewtonsRingsResult) = OpticsInspectorSnapshot(
  mode = OpticsMode.NEWTONS_RINGS,
  statusLabel = "DARK CENTER",
  statusKind = LabStatusKind.READY,
  readouts = listOf(
    OpticsMetricItem("Dark Ø_m", fmtOpt(r.highlightedDarkDiameterMm, 2), "mm"),
    OpticsMetricItem("Air gap t_m", fmtOpt(r.highlightedAirGapUm, 2), "µm"),
    OpticsMetricItem("Slope Δ(D²)", fmtOpt(r.dmSquaredSlopeMm2, 2), "mm²/ord"),
    OpticsMetricItem("1st dark r₁", fmtOpt(r.darkRadiiMm.first(), 2), "mm"),
    OpticsMetricItem("5th dark r₅", fmtOpt(r.darkRadiiMm[4], 2), "mm"),
  ),
  formula = OpticsMode.NEWTONS_RINGS.formula,
  assumptions = OpticsMode.NEWTONS_RINGS.assumptions,
)

internal fun buildMichelsonSnapshot(r: MichelsonResult) = OpticsInspectorSnapshot(
  mode = OpticsMode.MICHELSON_INTERFEROMETER,
  statusLabel = "ΔN = ${fmtOpt(r.fringeShiftCount, 2)}",
  statusKind = LabStatusKind.READY,
  readouts = listOf(
    OpticsMetricItem("Fringe shift N", fmtOpt(r.fringeShiftCount, 2), "λ"),
    OpticsMetricItem("OPD = 2nΔd", fmtOpt(r.opticalPathDiffUm, 2), "µm"),
    OpticsMetricItem("Center I/I₀", fmtOpt(r.centerIntensity * 100.0, 0), "%"),
  ),
  formula = OpticsMode.MICHELSON_INTERFEROMETER.formula,
  assumptions = OpticsMode.MICHELSON_INTERFEROMETER.assumptions,
)

internal fun buildGratingSnapshot(r: GratingResult) = OpticsInspectorSnapshot(
  mode = OpticsMode.DIFFRACTION_GRATINGS,
  statusLabel = "R = ${r.resolvingPowerR}",
  statusKind = if (r.orderAngleDeg != null) LabStatusKind.READY else LabStatusKind.WARNING,
  readouts = listOf(
    OpticsMetricItem("Order angle θ", r.orderAngleDeg?.let { fmtOpt(it, 1) } ?: "Cutoff", "°"),
    OpticsMetricItem("Resolving R", "${r.resolvingPowerR}", ""),
    OpticsMetricItem("Min Δλ", fmtOpt(r.minResolvableDeltaLambdaNm, 1), "nm"),
    OpticsMetricItem("Pitch d", fmtOpt(r.grooveSpacingUm, 2), "µm"),
    OpticsMetricItem("Max order", "${r.maxVisibleOrder}", ""),
    OpticsMetricItem("Dispersion", r.angularDispersionDegPerNm?.let { fmtOpt(it, 3) } ?: "—", "°/nm"),
  ),
  formula = OpticsMode.DIFFRACTION_GRATINGS.formula,
  assumptions = OpticsMode.DIFFRACTION_GRATINGS.assumptions,
)
