package com.example.ui.optics

import com.example.physics.optics.ApparentDepthEngine
import com.example.physics.optics.ApparentDepthParams
import com.example.physics.optics.ApparentDepthResult
import com.example.physics.optics.LensCombinationEngine
import com.example.physics.optics.LensCombinationParams
import com.example.physics.optics.LensCombinationResult
import com.example.physics.optics.LensMakersEngine
import com.example.physics.optics.LensMakersParams
import com.example.physics.optics.LensMakersResult
import com.example.physics.optics.LensPowerResult
import com.example.physics.optics.LensShapePreset
import com.example.physics.optics.OpticalFibreEngine
import com.example.physics.optics.OpticalFibreParams
import com.example.physics.optics.OpticalFibreResult
import com.example.physics.optics.PrismDispersionEngine
import com.example.physics.optics.PrismDispersionParams
import com.example.physics.optics.PrismDispersionResult
import com.example.physics.optics.PrismGlassPreset
import com.example.physics.optics.ThinLensEngine
import com.example.physics.optics.ThinLensParams
import com.example.physics.optics.ThinLensRegime
import com.example.physics.optics.ThinLensResult
import com.example.physics.optics.ThinLensType
import com.example.physics.optics.TirApplicationParams
import com.example.physics.optics.TirApplicationResult
import com.example.physics.optics.TirApplicationType
import com.example.physics.optics.TotalInternalReflectionEngine
import com.example.ui.designsystem.LabStatusKind
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class ApparentDepthController(initial: ApparentDepthParams = ApparentDepthParams()) {
  private val _params = MutableStateFlow(initial)
  val params: StateFlow<ApparentDepthParams> = _params.asStateFlow()
  private val _result = MutableStateFlow(ApparentDepthEngine.solve(initial))
  val result: StateFlow<ApparentDepthResult> = _result.asStateFlow()

  fun setRealDepth(m: Double) = update(_params.value.copy(realDepthMeters = m.coerceIn(0.2, 6.0)))
  fun setViewingAngle(deg: Double) = update(_params.value.copy(viewingAngleDeg = deg.coerceIn(0.0, 75.0)))
  fun setMedia(n1: Double, n2: Double) = update(_params.value.copy(objectMediumN1 = n1, observerMediumN2 = n2))
  fun reset() = update(ApparentDepthParams())

  private fun update(next: ApparentDepthParams) {
    _params.value = next
    _result.value = ApparentDepthEngine.solve(next)
  }
}

class TirApplicationController(initial: TirApplicationParams = TirApplicationParams()) {
  private val _params = MutableStateFlow(initial)
  val params: StateFlow<TirApplicationParams> = _params.asStateFlow()
  private val _result = MutableStateFlow(TotalInternalReflectionEngine.solve(initial))
  val result: StateFlow<TirApplicationResult> = _result.asStateFlow()

  fun setApplication(app: TirApplicationType) = update(_params.value.copy(application = app))
  fun setCoreIndex(n1: Double) = update(_params.value.copy(coreIndexN1 = n1.coerceIn(1.0, 2.6)))
  fun setSlabIncidence(deg: Double) = update(_params.value.copy(slabIncidenceDeg = deg.coerceIn(10.0, 86.0)))
  fun reset() = update(TirApplicationParams())

  private fun update(next: TirApplicationParams) {
    _params.value = next
    _result.value = TotalInternalReflectionEngine.solve(next)
  }
}

class OpticalFibreController(initial: OpticalFibreParams = OpticalFibreParams()) {
  private val _params = MutableStateFlow(initial)
  val params: StateFlow<OpticalFibreParams> = _params.asStateFlow()
  private val _result = MutableStateFlow(OpticalFibreEngine.solve(initial))
  val result: StateFlow<OpticalFibreResult> = _result.asStateFlow()

  fun setCoreIndex(n: Double) = update(_params.value.copy(coreIndex = n.coerceIn(1.30, 1.80)))
  fun setCladdingIndex(n: Double) = update(_params.value.copy(claddingIndex = n.coerceIn(1.25, 1.79)))
  fun setLaunchAngle(deg: Double) = update(_params.value.copy(launchAngleDeg = deg.coerceIn(0.0, 45.0)))
  fun setCoreDiameter(um: Double) = update(_params.value.copy(coreDiameterUm = um.coerceIn(4.0, 200.0)))
  fun applyPreset(core: Double, clad: Double, diamUm: Double, wlNm: Double) =
    update(_params.value.copy(coreIndex = core, claddingIndex = clad, coreDiameterUm = diamUm, wavelengthNm = wlNm))
  fun reset() = update(OpticalFibreParams())

  private fun update(next: OpticalFibreParams) {
    _params.value = next
    _result.value = OpticalFibreEngine.solve(next)
  }
}

class PrismDispersionController(initial: PrismDispersionParams = PrismDispersionParams()) {
  private val _params = MutableStateFlow(initial)
  val params: StateFlow<PrismDispersionParams> = _params.asStateFlow()
  private val _result = MutableStateFlow(PrismDispersionEngine.solve(initial))
  val result: StateFlow<PrismDispersionResult> = _result.asStateFlow()

  fun setGlass(glass: PrismGlassPreset) = update(_params.value.copy(glass = glass))
  fun setApexAngle(deg: Double) = update(_params.value.copy(apexAngleDeg = deg.coerceIn(20.0, 75.0)))
  fun setIncidenceAngle(deg: Double) = update(_params.value.copy(incidenceAngleDeg = deg.coerceIn(15.0, 82.0)))
  fun reset() = update(PrismDispersionParams())

  private fun update(next: PrismDispersionParams) {
    _params.value = next
    _result.value = PrismDispersionEngine.solve(next)
  }
}

class ThinLensController(
  private val defaultParams: ThinLensParams = ThinLensParams(),
) {
  private val _params = MutableStateFlow(defaultParams)
  val params: StateFlow<ThinLensParams> = _params.asStateFlow()
  private val _result = MutableStateFlow(ThinLensEngine.solve(defaultParams))
  val result: StateFlow<ThinLensResult> = _result.asStateFlow()

  fun setLensType(type: ThinLensType) = update(_params.value.copy(lensType = type))
  fun setFocalMagnitude(m: Double) = update(_params.value.copy(focalLengthMagnitudeM = m.coerceIn(0.25, 1.5)))
  fun setObjectDistance(m: Double) = update(_params.value.copy(objectDistanceM = m.coerceIn(0.10, 3.2)))
  fun reset() = update(defaultParams)

  private fun update(next: ThinLensParams) {
    _params.value = next
    _result.value = ThinLensEngine.solve(next)
  }
}

class LensMakersController(initial: LensMakersParams = LensMakersParams()) {
  private val _params = MutableStateFlow(initial)
  val params: StateFlow<LensMakersParams> = _params.asStateFlow()
  private val _result = MutableStateFlow(LensMakersEngine.solve(initial))
  val result: StateFlow<LensMakersResult> = _result.asStateFlow()

  fun applyShape(preset: LensShapePreset) = update(_params.value.copy(curvature1InvM = preset.curvature1InvM, curvature2InvM = preset.curvature2InvM))
  fun setLensIndex(n: Double) = update(_params.value.copy(lensIndex = n.coerceIn(1.30, 2.45)))
  fun setMediumIndex(n: Double) = update(_params.value.copy(mediumIndex = n.coerceIn(1.0, 2.0)))
  fun reset() = update(LensMakersParams())

  private fun update(next: LensMakersParams) {
    _params.value = next
    _result.value = LensMakersEngine.solve(next)
  }
}

class LensPowerController(
  initialPowerD: Double = 2.5,
  initialHeightCm: Double = 2.0,
) {
  private val _powerD = MutableStateFlow(initialPowerD)
  val powerD: StateFlow<Double> = _powerD.asStateFlow()
  private val _heightCm = MutableStateFlow(initialHeightCm)
  val heightCm: StateFlow<Double> = _heightCm.asStateFlow()
  private val _result = MutableStateFlow(ThinLensEngine.solvePower(initialPowerD, initialHeightCm))
  val result: StateFlow<LensPowerResult> = _result.asStateFlow()

  fun setPower(d: Double) {
    val clamped = d.coerceIn(-10.0, 10.0)
    _powerD.value = clamped
    _result.value = ThinLensEngine.solvePower(clamped, _heightCm.value)
  }

  fun setHeightCm(cm: Double) {
    val clamped = cm.coerceIn(0.5, 5.0)
    _heightCm.value = clamped
    _result.value = ThinLensEngine.solvePower(_powerD.value, clamped)
  }

  fun reset() {
    _powerD.value = 2.5
    _heightCm.value = 2.0
    _result.value = ThinLensEngine.solvePower(2.5, 2.0)
  }
}

class LensCombinationController(initial: LensCombinationParams = LensCombinationParams()) {
  private val _params = MutableStateFlow(initial)
  val params: StateFlow<LensCombinationParams> = _params.asStateFlow()
  private val _result = MutableStateFlow(LensCombinationEngine.solve(initial))
  val result: StateFlow<LensCombinationResult> = _result.asStateFlow()

  fun setPower1(d: Double) = update(_params.value.copy(power1Diopters = d.coerceIn(-8.0, 8.0)))
  fun setPower2(d: Double) = update(_params.value.copy(power2Diopters = d.coerceIn(-8.0, 8.0)))
  fun setSeparation(m: Double) = update(_params.value.copy(separationM = m.coerceIn(0.0, 1.5)))
  fun setObjectDistance(m: Double) = update(_params.value.copy(objectDistance1M = m.coerceIn(0.15, 3.0)))
  fun applyPreset(p1: Double, p2: Double, d: Double, do1: Double = 0.8) =
    update(_params.value.copy(power1Diopters = p1, power2Diopters = p2, separationM = d, objectDistance1M = do1))
  fun reset() = update(LensCombinationParams())

  private fun update(next: LensCombinationParams) {
    _params.value = next
    _result.value = LensCombinationEngine.solve(next)
  }
}

internal fun buildApparentDepthSnapshot(r: ApparentDepthResult) = OpticsInspectorSnapshot(
  mode = OpticsMode.APPARENT_DEPTH,
  statusLabel = if (r.isAppearsShallower) "SHALLOWER" else if (r.isAppearsDeeper) "DEEPER" else "MATCHED",
  statusKind = if (r.isAppearsShallower) LabStatusKind.READY else LabStatusKind.INFO,
  readouts = listOf(
    OpticsMetricItem("d_app (Paraxial)", fmtOpt(r.paraxialApparentDepthM, 2), "m"),
    OpticsMetricItem("d_app (Ray θ₂)", fmtOpt(r.obliqueRayApparentDepthM, 2), "m"),
    OpticsMetricItem("Normal shift", fmtOpt(r.normalShiftM, 2), "m"),
    OpticsMetricItem("Meridional d_app", fmtOpt(r.meridionalApparentDepthM, 2), "m"),
    OpticsMetricItem("Internal θ₁", fmtOpt(r.internalAngleDeg, 1), "°"),
    OpticsMetricItem("Surface offset", fmtOpt(r.surfaceOffsetM, 2), "m"),
  ),
  formula = OpticsMode.APPARENT_DEPTH.formula,
  assumptions = OpticsMode.APPARENT_DEPTH.assumptions,
)

internal fun buildTirAppSnapshot(r: TirApplicationResult) = OpticsInspectorSnapshot(
  mode = OpticsMode.TOTAL_INTERNAL_REFLECTION,
  statusLabel = if (r.isTirAchieved) "100% TIR" else "LEAKING",
  statusKind = if (r.isTirAchieved) LabStatusKind.READY else LabStatusKind.WARNING,
  readouts = listOf(
    OpticsMetricItem("Bounce count N", "${r.bounceCount}", ""),
    OpticsMetricItem("TIR Reflectance", fmtOpt(r.totalReflectance * 100.0, 1), "%"),
    OpticsMetricItem("Metal (0.90^N)", fmtOpt(r.metallicMirrorComparisonReflectance * 100.0, 1), "%"),
    OpticsMetricItem("Min index n_min", fmtOpt(r.minimumIndexForTir, 3), ""),
    OpticsMetricItem("Incidence θᵢ", fmtOpt(r.effectiveIncidenceDeg, 1), "°"),
    OpticsMetricItem("Exit dev. δ", fmtOpt(r.exitDeviationDeg, 1), "°"),
  ),
  formula = OpticsMode.TOTAL_INTERNAL_REFLECTION.formula,
  assumptions = OpticsMode.TOTAL_INTERNAL_REFLECTION.assumptions,
)

internal fun buildFibreSnapshot(r: OpticalFibreResult) = OpticsInspectorSnapshot(
  mode = OpticsMode.OPTICAL_FIBRES,
  statusLabel = if (!r.isGuided) "REJECTED" else if (r.isSingleMode) "SINGLE-MODE" else "GUIDED",
  statusKind = if (!r.isGuided) LabStatusKind.WARNING else if (r.isSingleMode) LabStatusKind.INFO else LabStatusKind.READY,
  readouts = listOf(
    OpticsMetricItem("Aperture NA", fmtOpt(r.numericalAperture, 3), ""),
    OpticsMetricItem("Accept. θ_acc", fmtOpt(r.acceptanceAngleDeg, 1), "°"),
    OpticsMetricItem("V-number", fmtOpt(r.vNumber, 2), ""),
    OpticsMetricItem("Modes M", "${r.approxGuidedModes}", ""),
    OpticsMetricItem("Pulse Δt / L", fmtOpt(r.intermodalDispersionNs, 1), "ns"),
    OpticsMetricItem("Critical θc", r.criticalAngleDeg?.let { fmtOpt(it, 1) } ?: "—", "°"),
  ),
  formula = OpticsMode.OPTICAL_FIBRES.formula,
  assumptions = OpticsMode.OPTICAL_FIBRES.assumptions,
)

internal fun buildDispersionSnapshot(r: PrismDispersionResult) = OpticsInspectorSnapshot(
  mode = OpticsMode.DISPERSION,
  statusLabel = if (r.angularSpreadDeg != null) "DISPERSING" else "EXIT TIR",
  statusKind = if (r.angularSpreadDeg != null) LabStatusKind.READY else LabStatusKind.WARNING,
  readouts = listOf(
    OpticsMetricItem("Spread Δδ (V−R)", r.angularSpreadDeg?.let { fmtOpt(it, 2) } ?: "TIR", "°"),
    OpticsMetricItem("Abbe V_d", fmtOpt(r.abbeNumberVd, 1), ""),
    OpticsMetricItem("δ_min (d-line)", r.minDeviationDegD?.let { fmtOpt(it, 1) } ?: "—", "°"),
    OpticsMetricItem("n_violet (400)", fmtOpt(r.nViolet, 3), ""),
    OpticsMetricItem("n_red (700)", fmtOpt(r.nRed, 3), ""),
    OpticsMetricItem("Apex A", fmtOpt(r.apexAngleDeg, 1), "°"),
  ),
  formula = OpticsMode.DISPERSION.formula,
  assumptions = OpticsMode.DISPERSION.assumptions,
)

internal fun buildThinLensSnapshot(mode: OpticsMode, r: ThinLensResult): OpticsInspectorSnapshot {
  val (label, kind) = when (r.regime) {
    ThinLensRegime.BEYOND_2F_REAL_DIMINISHED -> "REAL · DIM." to LabStatusKind.READY
    ThinLensRegime.AT_2F_REAL_SAME_SIZE -> "REAL · 1:1" to LabStatusKind.ACTIVE
    ThinLensRegime.BETWEEN_F_AND_2F_REAL_MAGNIFIED -> "REAL · MAG." to LabStatusKind.ACTIVE
    ThinLensRegime.AT_FOCUS_INFINITY -> "AT INFINITY" to LabStatusKind.WARNING
    ThinLensRegime.INSIDE_F_VIRTUAL_MAGNIFIED -> "VIRTUAL · MAG." to LabStatusKind.INFO
    ThinLensRegime.DIVERGING_VIRTUAL_DIMINISHED -> "VIRTUAL · DIM." to LabStatusKind.INFO
  }
  return OpticsInspectorSnapshot(
    mode = mode,
    statusLabel = label,
    statusKind = kind,
    readouts = listOf(
      OpticsMetricItem("f (Signed)", fmtOpt(r.signedFocalLengthM, 2), "m"),
      OpticsMetricItem("dᵢ (Image)", r.imageDistanceSignedM?.let { fmtOpt(it, 2) } ?: "∞", "m"),
      OpticsMetricItem("Mag. m", r.magnification?.let { fmtOpt(it, 2) } ?: "∞", "×"),
      OpticsMetricItem("Power P = 1/f", fmtOpt(r.opticalPowerDiopters, 2), "D"),
      OpticsMetricItem("dₒ (Object)", fmtOpt(r.objectDistanceM, 2), "m"),
      OpticsMetricItem("Separation", r.objectToImageSeparationM?.let { fmtOpt(it, 2) } ?: "∞", "m"),
    ),
    formula = mode.formula,
    assumptions = mode.assumptions,
  )
}

internal fun buildLensMakersSnapshot(r: LensMakersResult) = OpticsInspectorSnapshot(
  mode = OpticsMode.LENS_MAKERS,
  statusLabel = if (r.isFlippedByImmersion) "SIGN FLIPPED" else if (r.isConverging) "CONVERGING" else "DIVERGING",
  statusKind = if (r.isFlippedByImmersion) LabStatusKind.WARNING else LabStatusKind.READY,
  readouts = listOf(
    OpticsMetricItem("Focal f", r.focalLengthM?.let { fmtOpt(it, 2) } ?: "∞", "m"),
    OpticsMetricItem("Power P", fmtOpt(r.opticalPowerDiopters, 2), "D"),
    OpticsMetricItem("n_lens / n_med", fmtOpt(r.relativeIndex, 3), ""),
    OpticsMetricItem("R₁", r.radius1M?.let { fmtOpt(it, 2) } ?: "∞", "m"),
    OpticsMetricItem("R₂", r.radius2M?.let { fmtOpt(it, 2) } ?: "∞", "m"),
    OpticsMetricItem("1/R₁ − 1/R₂", fmtOpt(r.curvature1InvM - r.curvature2InvM, 2), "m⁻¹"),
  ),
  formula = OpticsMode.LENS_MAKERS.formula,
  assumptions = OpticsMode.LENS_MAKERS.assumptions,
)

internal fun buildLensPowerSnapshot(r: LensPowerResult) = OpticsInspectorSnapshot(
  mode = OpticsMode.LENS_POWER,
  statusLabel = if (r.isPlano) "PLANO" else if (r.isConverging) "CONVERGING (+D)" else "DIVERGING (−D)",
  statusKind = if (r.isPlano) LabStatusKind.INFO else LabStatusKind.READY,
  readouts = listOf(
    OpticsMetricItem("Power P", fmtOpt(r.powerDiopters, 2), "D"),
    OpticsMetricItem("Focal f", r.focalLengthMeters?.let { fmtOpt(it, 2) } ?: "∞", "m"),
    OpticsMetricItem("Focal f (cm)", r.focalLengthCm?.let { fmtOpt(it, 1) } ?: "∞", "cm"),
    OpticsMetricItem("Deflection θ", fmtOpt(r.deflectionAngleDeg, 2), "°"),
    OpticsMetricItem("Ray height h", fmtOpt(r.marginalRayHeightM * 100.0, 1), "cm"),
    OpticsMetricItem("Sign", if (r.isConverging) "+" else if (r.isPlano) "0" else "−", ""),
  ),
  formula = OpticsMode.LENS_POWER.formula,
  assumptions = OpticsMode.LENS_POWER.assumptions,
)

internal fun buildLensCombinationSnapshot(r: LensCombinationResult) = OpticsInspectorSnapshot(
  mode = OpticsMode.LENS_COMBINATION,
  statusLabel = if (r.isAfocal) "AFOCAL" else if (r.isInContact) "CONTACT" else "SEPARATED",
  statusKind = if (r.isAfocal) LabStatusKind.ACTIVE else LabStatusKind.READY,
  readouts = listOf(
    OpticsMetricItem("P_eq", fmtOpt(r.equivalentPowerDiopters, 2), "D"),
    OpticsMetricItem("f_eq", r.equivalentFocalM?.let { fmtOpt(it, 2) } ?: "∞", "m"),
    OpticsMetricItem("Total m", r.totalMagnification?.let { fmtOpt(it, 2) } ?: "∞", "×"),
    OpticsMetricItem("Stage 1 dᵢ₁", r.intermediateImageD1M?.let { fmtOpt(it, 2) } ?: "∞", "m"),
    OpticsMetricItem("Final dᵢ₂", r.finalImageFromLens2M?.let { fmtOpt(it, 2) } ?: "∞", "m"),
    OpticsMetricItem("Gap d", fmtOpt(r.separationM, 2), "m"),
  ),
  formula = OpticsMode.LENS_COMBINATION.formula,
  assumptions = OpticsMode.LENS_COMBINATION.assumptions,
)
