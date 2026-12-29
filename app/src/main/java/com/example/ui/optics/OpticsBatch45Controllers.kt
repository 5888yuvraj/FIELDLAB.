package com.example.ui.optics

import com.example.physics.optics.AbcdMatrixEngine
import com.example.physics.optics.AbcdSystemParams
import com.example.physics.optics.AbcdSystemResult
import com.example.physics.optics.AstronomicalTelescopeEngine
import com.example.physics.optics.AstronomicalTelescopeParams
import com.example.physics.optics.AstronomicalTelescopeResult
import com.example.physics.optics.CameraOpticsEngine
import com.example.physics.optics.CameraOpticsParams
import com.example.physics.optics.CameraOpticsResult
import com.example.physics.optics.ChromaticAberrationEngine
import com.example.physics.optics.ChromaticAberrationParams
import com.example.physics.optics.ChromaticAberrationResult
import com.example.physics.optics.CompoundMicroscopeEngine
import com.example.physics.optics.CompoundMicroscopeParams
import com.example.physics.optics.CompoundMicroscopeResult
import com.example.physics.optics.HumanEyeEngine
import com.example.physics.optics.HumanEyeParams
import com.example.physics.optics.HumanEyeResult
import com.example.physics.optics.LensOrientation
import com.example.physics.optics.PrismGlassPreset
import com.example.physics.optics.ProjectorEngine
import com.example.physics.optics.ProjectorParams
import com.example.physics.optics.ProjectorResult
import com.example.physics.optics.ReflectingTelescopeEngine
import com.example.physics.optics.ReflectingTelescopeParams
import com.example.physics.optics.ReflectingTelescopeResult
import com.example.physics.optics.ReflectorDesign
import com.example.physics.optics.SphericalAberrationEngine
import com.example.physics.optics.SphericalAberrationParams
import com.example.physics.optics.SphericalAberrationResult
import com.example.physics.optics.VisionDefectEngine
import com.example.physics.optics.VisionDefectParams
import com.example.physics.optics.VisionDefectResult
import com.example.physics.optics.VisionDefectType
import com.example.ui.designsystem.LabStatusKind
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

// --- O28: Chromatic Aberration ---
class ChromaticAberrationController(
  initial: ChromaticAberrationParams = ChromaticAberrationParams(),
) {
  private val _params = MutableStateFlow(initial)
  val params: StateFlow<ChromaticAberrationParams> = _params.asStateFlow()
  private val _result = MutableStateFlow(ChromaticAberrationEngine.solve(initial))
  val result: StateFlow<ChromaticAberrationResult> = _result.asStateFlow()

  fun setGlass(glass: PrismGlassPreset) = update(_params.value.copy(glass = glass))
  fun setFocalLength(m: Double) = update(_params.value.copy(focalLengthDM = m.coerceIn(0.10, 1.50)))
  fun setAperture(mm: Double) = update(_params.value.copy(apertureDiameterMm = mm.coerceIn(10.0, 120.0)))
  fun setDoublet(enabled: Boolean) = update(_params.value.copy(isAchromaticDoublet = enabled))
  fun reset() = update(ChromaticAberrationParams())

  private fun update(next: ChromaticAberrationParams) {
    _params.value = next
    _result.value = ChromaticAberrationEngine.solve(next)
  }
}

// --- O29: Spherical Aberration ---
class SphericalAberrationController(
  initial: SphericalAberrationParams = SphericalAberrationParams(),
) {
  private val _params = MutableStateFlow(initial)
  val params: StateFlow<SphericalAberrationParams> = _params.asStateFlow()
  private val _result = MutableStateFlow(SphericalAberrationEngine.solve(initial))
  val result: StateFlow<SphericalAberrationResult> = _result.asStateFlow()

  fun setFocalLength(m: Double) = update(_params.value.copy(focalLengthM = m.coerceIn(0.08, 1.0)))
  fun setApertureRadius(mm: Double) = update(_params.value.copy(apertureRadiusMm = mm.coerceIn(5.0, 60.0)))
  fun setRefractiveIndex(n: Double) = update(_params.value.copy(refractiveIndex = n.coerceIn(1.35, 2.0)))
  fun setOrientation(orientation: LensOrientation) = update(_params.value.copy(orientation = orientation))
  fun reset() = update(SphericalAberrationParams())

  private fun update(next: SphericalAberrationParams) {
    _params.value = next
    _result.value = SphericalAberrationEngine.solve(next)
  }
}

// --- O30: Compound Microscope ---
class CompoundMicroscopeController(
  initial: CompoundMicroscopeParams = CompoundMicroscopeParams(),
) {
  private val _params = MutableStateFlow(initial)
  val params: StateFlow<CompoundMicroscopeParams> = _params.asStateFlow()
  private val _result = MutableStateFlow(CompoundMicroscopeEngine.solve(initial))
  val result: StateFlow<CompoundMicroscopeResult> = _result.asStateFlow()

  fun setObjectiveFocal(mm: Double) = update(_params.value.copy(objectiveFocalMm = mm.coerceIn(2.0, 40.0)))
  fun setEyepieceFocal(mm: Double) = update(_params.value.copy(eyepieceFocalMm = mm.coerceIn(10.0, 60.0)))
  fun setTubeLength(mm: Double) = update(_params.value.copy(tubeLengthMm = mm.coerceIn(100.0, 220.0)))
  fun setNumericalAperture(na: Double) = update(_params.value.copy(numericalAperture = na.coerceIn(0.10, 1.40)))
  fun setAccommodated(accommodated: Boolean) = update(_params.value.copy(nearPointAccommodated = accommodated))
  fun reset() = update(CompoundMicroscopeParams())

  private fun update(next: CompoundMicroscopeParams) {
    _params.value = next
    _result.value = CompoundMicroscopeEngine.solve(next)
  }
}

// --- O31: Astronomical Telescope ---
class AstronomicalTelescopeController(
  initial: AstronomicalTelescopeParams = AstronomicalTelescopeParams(),
) {
  private val _params = MutableStateFlow(initial)
  val params: StateFlow<AstronomicalTelescopeParams> = _params.asStateFlow()
  private val _result = MutableStateFlow(AstronomicalTelescopeEngine.solve(initial))
  val result: StateFlow<AstronomicalTelescopeResult> = _result.asStateFlow()

  fun setObjectiveFocal(mm: Double) = update(_params.value.copy(objectiveFocalMm = mm.coerceIn(300.0, 2500.0)))
  fun setEyepieceFocal(mm: Double) = update(_params.value.copy(eyepieceFocalMm = mm.coerceIn(5.0, 60.0)))
  fun setObjectiveDiameter(mm: Double) = update(_params.value.copy(objectiveDiameterMm = mm.coerceIn(40.0, 350.0)))
  fun setAccommodated(accommodated: Boolean) = update(_params.value.copy(nearPointAccommodated = accommodated))
  fun reset() = update(AstronomicalTelescopeParams())

  private fun update(next: AstronomicalTelescopeParams) {
    _params.value = next
    _result.value = AstronomicalTelescopeEngine.solve(next)
  }
}

// --- O33: Reflecting Telescope ---
class ReflectingTelescopeController(
  initial: ReflectingTelescopeParams = ReflectingTelescopeParams(),
) {
  private val _params = MutableStateFlow(initial)
  val params: StateFlow<ReflectingTelescopeParams> = _params.asStateFlow()
  private val _result = MutableStateFlow(ReflectingTelescopeEngine.solve(initial))
  val result: StateFlow<ReflectingTelescopeResult> = _result.asStateFlow()

  fun setDesign(design: ReflectorDesign) = update(_params.value.copy(design = design))
  fun setPrimaryDiameter(mm: Double) = update(_params.value.copy(primaryDiameterMm = mm.coerceIn(75.0, 600.0)))
  fun setPrimaryFocal(mm: Double) = update(_params.value.copy(primaryFocalMm = mm.coerceIn(400.0, 3000.0)))
  fun setObstructionRatio(eps: Double) = update(_params.value.copy(obstructionRatio = eps.coerceIn(0.10, 0.45)))
  fun setSecondaryMultiplier(mult: Double) = update(_params.value.copy(secondaryMultiplier = mult.coerceIn(2.0, 6.0)))
  fun setEyepieceFocal(mm: Double) = update(_params.value.copy(eyepieceFocalMm = mm.coerceIn(6.0, 50.0)))
  fun reset() = update(ReflectingTelescopeParams())

  private fun update(next: ReflectingTelescopeParams) {
    _params.value = next
    _result.value = ReflectingTelescopeEngine.solve(next)
  }
}

// --- O34: Human Eye ---
class HumanEyeController(
  initial: HumanEyeParams = HumanEyeParams(),
) {
  private val _params = MutableStateFlow(initial)
  val params: StateFlow<HumanEyeParams> = _params.asStateFlow()
  private val _result = MutableStateFlow(HumanEyeEngine.solve(initial))
  val result: StateFlow<HumanEyeResult> = _result.asStateFlow()

  fun setObjectDistance(m: Double) = update(_params.value.copy(objectDistanceM = m.coerceIn(0.10, 10.0)))
  fun setPupilDiameter(mm: Double) = update(_params.value.copy(pupilDiameterMm = mm.coerceIn(2.0, 8.0)))
  fun setMaxAccommodation(d: Double) = update(_params.value.copy(maxAccommodationD = d.coerceIn(0.5, 12.0)))
  fun reset() = update(HumanEyeParams())

  private fun update(next: HumanEyeParams) {
    _params.value = next
    _result.value = HumanEyeEngine.solve(next)
  }
}

// --- O35: Vision Defects & Correction ---
class VisionDefectController(
  initial: VisionDefectParams = VisionDefectParams(),
) {
  private val _params = MutableStateFlow(initial)
  val params: StateFlow<VisionDefectParams> = _params.asStateFlow()
  private val _result = MutableStateFlow(VisionDefectEngine.solve(initial))
  val result: StateFlow<VisionDefectResult> = _result.asStateFlow()

  fun setDefect(defect: VisionDefectType) = update(_params.value.copy(defect = defect))
  fun setFarPoint(m: Double) = update(_params.value.copy(farPointM = m.coerceIn(0.15, 5.0)))
  fun setNearPoint(m: Double) = update(_params.value.copy(nearPointM = m.coerceIn(0.35, 3.0)))
  fun setCorrectiveLens(enabled: Boolean) = update(_params.value.copy(correctiveLensEnabled = enabled))
  fun reset() = update(VisionDefectParams())

  private fun update(next: VisionDefectParams) {
    _params.value = next
    _result.value = VisionDefectEngine.solve(next)
  }
}

// --- O36: Camera Optics ---
class CameraOpticsController(
  initial: CameraOpticsParams = CameraOpticsParams(),
) {
  private val _params = MutableStateFlow(initial)
  val params: StateFlow<CameraOpticsParams> = _params.asStateFlow()
  private val _result = MutableStateFlow(CameraOpticsEngine.solve(initial))
  val result: StateFlow<CameraOpticsResult> = _result.asStateFlow()

  fun setFocalLength(mm: Double) = update(_params.value.copy(focalLengthMm = mm.coerceIn(14.0, 200.0)))
  fun setFNumber(fNum: Double) = update(_params.value.copy(fNumber = fNum.coerceIn(1.4, 22.0)))
  fun setFocusDistance(m: Double) = update(_params.value.copy(focusDistanceM = m.coerceIn(0.5, 40.0)))
  fun reset() = update(CameraOpticsParams())

  private fun update(next: CameraOpticsParams) {
    _params.value = next
    _result.value = CameraOpticsEngine.solve(next)
  }
}

// --- O37: Projectors ---
class ProjectorController(
  initial: ProjectorParams = ProjectorParams(),
) {
  private val _params = MutableStateFlow(initial)
  val params: StateFlow<ProjectorParams> = _params.asStateFlow()
  private val _result = MutableStateFlow(ProjectorEngine.solve(initial))
  val result: StateFlow<ProjectorResult> = _result.asStateFlow()

  fun setFocalLength(mm: Double) = update(_params.value.copy(focalLengthMm = mm.coerceIn(30.0, 200.0)))
  fun setThrowDistance(m: Double) = update(_params.value.copy(throwDistanceM = m.coerceIn(1.0, 12.0)))
  fun setLuminousFlux(lm: Double) = update(_params.value.copy(luminousFluxLm = lm.coerceIn(300.0, 8000.0)))
  fun reset() = update(ProjectorParams())

  private fun update(next: ProjectorParams) {
    _params.value = next
    _result.value = ProjectorEngine.solve(next)
  }
}

// --- O38: ABCD Matrix Ray Tracing ---
class AbcdMatrixController(
  initial: AbcdSystemParams = AbcdSystemParams(),
) {
  private val _params = MutableStateFlow(initial)
  val params: StateFlow<AbcdSystemParams> = _params.asStateFlow()
  private val _result = MutableStateFlow(AbcdMatrixEngine.solve(initial))
  val result: StateFlow<AbcdSystemResult> = _result.asStateFlow()

  fun setFocal1(m: Double) = update(_params.value.copy(focal1M = safeFocal(m)))
  fun setFocal2(m: Double) = update(_params.value.copy(focal2M = safeFocal(m)))
  fun setGap(m: Double) = update(_params.value.copy(gapDistanceM = m.coerceIn(0.05, 1.2)))
  fun setInputHeight(mm: Double) = update(_params.value.copy(inputHeightMm = mm.coerceIn(-30.0, 30.0)))
  fun setInputAngle(deg: Double) = update(_params.value.copy(inputAngleDeg = deg.coerceIn(-8.0, 8.0)))
  fun reset() = update(AbcdSystemParams())

  private fun safeFocal(m: Double): Double {
    val c = m.coerceIn(-1.5, 1.5)
    return if (kotlin.math.abs(c) < 0.1) if (c < 0) -0.1 else 0.1 else c
  }

  private fun update(next: AbcdSystemParams) {
    _params.value = next
    _result.value = AbcdMatrixEngine.solve(next)
  }
}

// --- Snapshot builders ---
internal fun buildChromaticSnapshot(r: ChromaticAberrationResult): OpticsInspectorSnapshot =
  OpticsInspectorSnapshot(
    mode = OpticsMode.CHROMATIC_ABERRATION,
    statusLabel = if (r.isAchromaticDoublet) "ACHROMAT" else "SINGLET DISP.",
    statusKind = if (r.isAchromaticDoublet) LabStatusKind.READY else LabStatusKind.WARNING,
    readouts = listOf(
      OpticsMetricItem("Axial spread Δf", fmtOpt(r.longitudinalSpreadMm, 2), "mm"),
      OpticsMetricItem("Transverse blur", fmtOpt(r.transverseBlurMm, 3), "mm"),
      OpticsMetricItem("Abbe V_d", fmtOpt(r.abbeNumberVd, 1), ""),
      OpticsMetricItem("f_C (656 nm)", fmtOpt(r.focalRedM * 100.0, 2), "cm"),
      OpticsMetricItem("f_d (588 nm)", fmtOpt(r.focalYellowDM * 100.0, 2), "cm"),
      OpticsMetricItem("f_F (486 nm)", fmtOpt(r.focalBlueFM * 100.0, 2), "cm"),
      OpticsMetricItem("P₁ / P₂", r.doubletCrownPowerD?.let { "${fmtOpt(it, 2)} / ${fmtOpt(r.doubletFlintPowerD ?: 0.0, 2)}" } ?: "Singlet", "D"),
    ),
    formula = OpticsMode.CHROMATIC_ABERRATION.formula,
    assumptions = OpticsMode.CHROMATIC_ABERRATION.assumptions,
  )

internal fun buildSphericalSnapshot(r: SphericalAberrationResult): OpticsInspectorSnapshot =
  OpticsInspectorSnapshot(
    mode = OpticsMode.SPHERICAL_ABERRATION,
    statusLabel = if (r.orientation == LensOrientation.BEST_FORM) "BEST-FORM" else "ABERRATED",
    statusKind = if (r.orientation == LensOrientation.BEST_FORM) LabStatusKind.READY else LabStatusKind.ACTIVE,
    readouts = listOf(
      OpticsMetricItem("LSA (axial)", fmtOpt(r.longitudinalSaMm, 2), "mm"),
      OpticsMetricItem("CoLC Ø", fmtOpt(r.circleOfLeastConfusionMm, 2), "mm"),
      OpticsMetricItem("Seidel B", fmtOpt(r.seidelCoefficientB, 2), ""),
      OpticsMetricItem("f_paraxial", fmtOpt(r.paraxialFocalM * 100.0, 2), "cm"),
      OpticsMetricItem("f_marginal", fmtOpt(r.marginalFocalM * 100.0, 2), "cm"),
      OpticsMetricItem("CoLC offset", fmtOpt(r.leastConfusionPositionMm, 2), "mm"),
    ),
    formula = OpticsMode.SPHERICAL_ABERRATION.formula,
    assumptions = OpticsMode.SPHERICAL_ABERRATION.assumptions,
  )

internal fun buildMicroscopeSnapshot(r: CompoundMicroscopeResult): OpticsInspectorSnapshot =
  OpticsInspectorSnapshot(
    mode = OpticsMode.COMPOUND_MICROSCOPE,
    statusLabel = if (kotlin.math.abs(r.totalMagnification) > r.maxUsefulMagnification) "EMPTY MAG." else "RESOLVED",
    statusKind = if (kotlin.math.abs(r.totalMagnification) > r.maxUsefulMagnification) LabStatusKind.WARNING else LabStatusKind.READY,
    readouts = listOf(
      OpticsMetricItem("Total M", fmtOpt(r.totalMagnification, 1), "×"),
      OpticsMetricItem("Rayleigh d_min", fmtOpt(r.rayleighResolutionUm, 3), "µm"),
      OpticsMetricItem("m_obj / M_eye", "${fmtOpt(r.objectiveMagnification, 1)} / ${fmtOpt(r.eyepieceMagnification, 1)}", "×"),
      OpticsMetricItem("Working dist.", fmtOpt(r.workingDistanceMm, 2), "mm"),
      OpticsMetricItem("Tube span", fmtOpt(r.physicalLengthMm, 1), "mm"),
      OpticsMetricItem("Max useful M", fmtOpt(r.maxUsefulMagnification, 0), "×"),
    ),
    formula = OpticsMode.COMPOUND_MICROSCOPE.formula,
    assumptions = OpticsMode.COMPOUND_MICROSCOPE.assumptions,
  )

internal fun buildTelescopeSnapshot(r: AstronomicalTelescopeResult): OpticsInspectorSnapshot =
  OpticsInspectorSnapshot(
    mode = OpticsMode.ASTRONOMICAL_TELESCOPE,
    statusLabel = "INVERTED · ${fmtOpt(kotlin.math.abs(r.angularMagnification), 0)}×",
    statusKind = if (r.exitPupilMm > 7.0) LabStatusKind.WARNING else LabStatusKind.READY,
    readouts = listOf(
      OpticsMetricItem("Angular M", fmtOpt(r.angularMagnification, 1), "×"),
      OpticsMetricItem("Rayleigh θ", fmtOpt(r.rayleighLimitArcsec, 2), "″"),
      OpticsMetricItem("Exit pupil", fmtOpt(r.exitPupilMm, 2), "mm"),
      OpticsMetricItem("Focal ratio", "f/${fmtOpt(r.fRatio, 1)}", ""),
      OpticsMetricItem("Tube length", fmtOpt(r.tubeLengthMm, 0), "mm"),
      OpticsMetricItem("Light gain", "${fmtOpt(r.lightGatheringFactor, 0)}×", "eye"),
    ),
    formula = OpticsMode.ASTRONOMICAL_TELESCOPE.formula,
    assumptions = OpticsMode.ASTRONOMICAL_TELESCOPE.assumptions,
  )

internal fun buildReflectorSnapshot(r: ReflectingTelescopeResult): OpticsInspectorSnapshot =
  OpticsInspectorSnapshot(
    mode = OpticsMode.REFLECTING_TELESCOPE,
    statusLabel = r.design.label.uppercase(),
    statusKind = LabStatusKind.READY,
    readouts = listOf(
      OpticsMetricItem("Angular M", fmtOpt(r.angularMagnification, 1), "×"),
      OpticsMetricItem("Chromatic Δf", fmtOpt(r.chromaticAberrationMm, 2), "mm"),
      OpticsMetricItem("Obstruct loss", fmtOpt(r.obstructionLossPercent, 1), "%"),
      OpticsMetricItem("Eff. focal f", fmtOpt(r.effectiveFocalMm, 0), "mm"),
      OpticsMetricItem("Collect area", fmtOpt(r.effectiveCollectingAreaCm2, 0), "cm²"),
      OpticsMetricItem("Exit pupil", fmtOpt(r.exitPupilMm, 2), "mm"),
    ),
    formula = OpticsMode.REFLECTING_TELESCOPE.formula,
    assumptions = OpticsMode.REFLECTING_TELESCOPE.assumptions,
  )

internal fun buildHumanEyeSnapshot(r: HumanEyeResult): OpticsInspectorSnapshot =
  OpticsInspectorSnapshot(
    mode = OpticsMode.HUMAN_EYE,
    statusLabel = if (r.isFocusedOnRetina) "RETINAL FOCUS" else "NEAR BLUR",
    statusKind = if (r.isFocusedOnRetina) LabStatusKind.READY else LabStatusKind.WARNING,
    readouts = listOf(
      OpticsMetricItem("Req. power", fmtOpt(r.requiredPowerD, 2), "D"),
      OpticsMetricItem("Accom. used", fmtOpt(r.accommodationUsedD, 2), "D"),
      OpticsMetricItem("Near point", fmtOpt(r.nearPointCm, 1), "cm"),
      OpticsMetricItem("Base power", fmtOpt(r.basePowerD, 2), "D"),
      OpticsMetricItem("Airy spot Ø", fmtOpt(r.diffractionSpotUm, 2), "µm"),
      OpticsMetricItem("Image height", fmtOpt(r.imageHeightMm, 2), "mm"),
    ),
    formula = OpticsMode.HUMAN_EYE.formula,
    assumptions = OpticsMode.HUMAN_EYE.assumptions,
  )

internal fun buildVisionDefectSnapshot(r: VisionDefectResult): OpticsInspectorSnapshot =
  OpticsInspectorSnapshot(
    mode = OpticsMode.VISION_DEFECTS,
    statusLabel = if (r.isRetinalFocusRestored) "CORRECTED" else "UNCORRECTED",
    statusKind = if (r.isRetinalFocusRestored) LabStatusKind.READY else LabStatusKind.WARNING,
    readouts = listOf(
      OpticsMetricItem("Rx power", fmtOpt(r.requiredPrescriptionD, 2), "D"),
      OpticsMetricItem("Lens focal f", r.focalLengthCm?.let { fmtOpt(it, 1) } ?: "∞", "cm"),
      OpticsMetricItem("Lens type", r.lensTypeLabel, ""),
      OpticsMetricItem("Axial blur", fmtOpt(kotlin.math.abs(r.focusErrorBeforeCorrectionMm), 2), "mm"),
      OpticsMetricItem("Focus site", if (r.focusErrorBeforeCorrectionMm > 0) "Front of retina" else "Behind retina", ""),
    ),
    formula = OpticsMode.VISION_DEFECTS.formula,
    assumptions = OpticsMode.VISION_DEFECTS.assumptions,
  )

internal fun buildCameraSnapshot(r: CameraOpticsResult): OpticsInspectorSnapshot =
  OpticsInspectorSnapshot(
    mode = OpticsMode.CAMERA_OPTICS,
    statusLabel = "f/${fmtOpt(r.fNumber, 1)}",
    statusKind = if (r.farDofM == null) LabStatusKind.ACTIVE else LabStatusKind.READY,
    readouts = listOf(
      OpticsMetricItem("Hyperfocal H", fmtOpt(r.hyperfocalDistanceM, 2), "m"),
      OpticsMetricItem("Near / Far", "${fmtOpt(r.nearDofM, 2)} / ${r.farDofM?.let { fmtOpt(it, 2) } ?: "∞"}", "m"),
      OpticsMetricItem("Horiz. FOV", fmtOpt(r.horizontalFovDeg, 1), "°"),
      OpticsMetricItem("Aperture Ø", fmtOpt(r.apertureDiameterMm, 2), "mm"),
      OpticsMetricItem("Total DOF", r.totalDofM?.let { fmtOpt(it, 2) } ?: "∞", "m"),
    ),
    formula = OpticsMode.CAMERA_OPTICS.formula,
    assumptions = OpticsMode.CAMERA_OPTICS.assumptions,
  )

internal fun buildProjectorSnapshot(r: ProjectorResult): OpticsInspectorSnapshot =
  OpticsInspectorSnapshot(
    mode = OpticsMode.PROJECTORS,
    statusLabel = "THROW ${fmtOpt(r.throwRatio, 2)}:1",
    statusKind = if (r.illuminanceLux < 150.0) LabStatusKind.WARNING else LabStatusKind.READY,
    readouts = listOf(
      OpticsMetricItem("Illuminance", fmtOpt(r.illuminanceLux, 0), "lx"),
      OpticsMetricItem("Screen W×H", "${fmtOpt(r.screenWidthM, 2)}×${fmtOpt(r.screenHeightM, 2)}", "m"),
      OpticsMetricItem("Slide dₒ", fmtOpt(r.slideDistanceMm, 2), "mm"),
      OpticsMetricItem("Mag. |m|", fmtOpt(kotlin.math.abs(r.magnification), 1), "×"),
      OpticsMetricItem("Screen area", fmtOpt(r.screenAreaM2, 2), "m²"),
    ),
    formula = OpticsMode.PROJECTORS.formula,
    assumptions = OpticsMode.PROJECTORS.assumptions,
  )

internal fun buildAbcdSnapshot(r: AbcdSystemResult): OpticsInspectorSnapshot =
  OpticsInspectorSnapshot(
    mode = OpticsMode.ABCD_RAY_TRACING,
    statusLabel = "det = ${fmtOpt(r.determinant, 4)}",
    statusKind = LabStatusKind.READY,
    readouts = listOf(
      OpticsMetricItem("f_eff", r.effectiveFocalLengthM?.let { fmtOpt(it * 100.0, 1) } ?: "∞", "cm"),
      OpticsMetricItem("BFD / FFD", "${r.backFocalDistanceM?.let { fmtOpt(it * 100.0, 1) } ?: "∞"} / ${r.frontFocalDistanceM?.let { fmtOpt(it * 100.0, 1) } ?: "∞"}", "cm"),
      OpticsMetricItem("det(M)", fmtOpt(r.determinant, 4), ""),
      OpticsMetricItem("y_out", fmtOpt(r.outputHeightMm, 2), "mm"),
      OpticsMetricItem("θ_out", fmtOpt(r.outputAngleDeg, 2), "°"),
      OpticsMetricItem("A / D", "${fmtOpt(r.systemMatrix.a, 3)} / ${fmtOpt(r.systemMatrix.d, 3)}", ""),
    ),
    formula = OpticsMode.ABCD_RAY_TRACING.formula,
    assumptions = OpticsMode.ABCD_RAY_TRACING.assumptions,
  )
