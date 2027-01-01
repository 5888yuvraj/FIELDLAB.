package com.example.ui.optics

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import com.example.physics.optics.CriticalAngleEngine
import com.example.physics.optics.CriticalAngleParams
import com.example.physics.optics.CriticalAngleRegime
import com.example.physics.optics.CriticalAngleResult
import com.example.physics.optics.OpticalMediaCatalog
import com.example.physics.optics.PlaneMirrorEngine
import com.example.physics.optics.PlaneMirrorParams
import com.example.physics.optics.PlaneMirrorResult
import com.example.physics.optics.ReflectionLawsEngine
import com.example.physics.optics.ReflectionLawsParams
import com.example.physics.optics.ReflectionLawsResult
import com.example.physics.optics.RefractionRegime
import com.example.physics.optics.SnellsLawEngine
import com.example.physics.optics.SnellsLawParams
import com.example.physics.optics.SnellsLawResult
import com.example.physics.optics.SphericalImageRegime
import com.example.physics.optics.SphericalMirrorEngine
import com.example.physics.optics.SphericalMirrorParams
import com.example.physics.optics.SphericalMirrorResult
import com.example.physics.optics.SphericalMirrorType
import com.example.ui.designsystem.LabStatusKind
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

@Immutable
data class OpticsMetricItem(
  val label: String,
  val value: String,
  val unit: String = "",
)

@Immutable
data class OpticsInspectorSnapshot(
  val mode: OpticsMode,
  val statusLabel: String,
  val statusKind: LabStatusKind,
  val readouts: List<OpticsMetricItem>,
  val formula: String,
  val assumptions: String,
)

class ReflectionLawsController(
  initial: ReflectionLawsParams = ReflectionLawsParams(),
) {
  private val _params = MutableStateFlow(initial)
  val params: StateFlow<ReflectionLawsParams> = _params.asStateFlow()

  private val _result = MutableStateFlow(ReflectionLawsEngine.solve(initial))
  val result: StateFlow<ReflectionLawsResult> = _result.asStateFlow()

  fun setIncidenceAngle(deg: Double) {
    update(_params.value.copy(incidenceAngleDeg = deg.coerceIn(ReflectionLawsEngine.MIN_INCIDENCE_DEG, ReflectionLawsEngine.MAX_INCIDENCE_DEG)))
  }

  fun setSurfaceTilt(deg: Double) {
    update(_params.value.copy(surfaceTiltDeg = deg.coerceIn(ReflectionLawsEngine.MIN_TILT_DEG, ReflectionLawsEngine.MAX_TILT_DEG)))
  }

  fun reset() {
    update(ReflectionLawsParams())
  }

  private fun update(next: ReflectionLawsParams) {
    _params.value = next
    _result.value = ReflectionLawsEngine.solve(next)
  }
}

class PlaneMirrorController(
  initial: PlaneMirrorParams = PlaneMirrorParams(),
) {
  private val _params = MutableStateFlow(initial)
  val params: StateFlow<PlaneMirrorParams> = _params.asStateFlow()

  private val _result = MutableStateFlow(PlaneMirrorEngine.solve(initial))
  val result: StateFlow<PlaneMirrorResult> = _result.asStateFlow()

  fun setObjectDistance(meters: Double) {
    update(_params.value.copy(objectDistanceM = meters.coerceIn(PlaneMirrorEngine.MIN_DISTANCE_M, PlaneMirrorEngine.MAX_DISTANCE_M)))
  }

  fun setObjectHeight(meters: Double) {
    val h = meters.coerceIn(PlaneMirrorEngine.MIN_HEIGHT_M, PlaneMirrorEngine.MAX_HEIGHT_M)
    update(_params.value.copy(objectHeightM = h, eyeHeightM = _params.value.eyeHeightM.coerceAtMost(h + 0.3)))
  }

  fun setObserverDistance(meters: Double) {
    update(_params.value.copy(observerDistanceM = meters.coerceIn(PlaneMirrorEngine.MIN_DISTANCE_M, PlaneMirrorEngine.MAX_DISTANCE_M)))
  }

  fun setEyeHeight(meters: Double) {
    update(_params.value.copy(eyeHeightM = meters.coerceIn(0.2, _params.value.objectHeightM + 0.3)))
  }

  fun matchSelfView() {
    update(_params.value.copy(observerDistanceM = _params.value.objectDistanceM))
  }

  fun reset() {
    update(PlaneMirrorParams())
  }

  private fun update(next: PlaneMirrorParams) {
    _params.value = next
    _result.value = PlaneMirrorEngine.solve(next)
  }
}

class SphericalMirrorController(
  initial: SphericalMirrorParams = SphericalMirrorParams(),
) {
  private val _params = MutableStateFlow(initial)
  val params: StateFlow<SphericalMirrorParams> = _params.asStateFlow()

  private val _result = MutableStateFlow(SphericalMirrorEngine.solve(initial))
  val result: StateFlow<SphericalMirrorResult> = _result.asStateFlow()

  fun setMirrorType(type: SphericalMirrorType) {
    update(_params.value.copy(mirrorType = type))
  }

  fun setFocalLengthMagnitude(meters: Double) {
    update(_params.value.copy(focalLengthMagnitudeM = meters.coerceIn(SphericalMirrorEngine.MIN_FOCAL_M, SphericalMirrorEngine.MAX_FOCAL_M)))
  }

  fun setObjectDistance(meters: Double) {
    update(_params.value.copy(objectDistanceM = meters.coerceIn(SphericalMirrorEngine.MIN_OBJECT_DIST_M, SphericalMirrorEngine.MAX_OBJECT_DIST_M)))
  }

  fun setObjectHeight(meters: Double) {
    update(_params.value.copy(objectHeightM = meters.coerceIn(SphericalMirrorEngine.MIN_OBJECT_HEIGHT_M, SphericalMirrorEngine.MAX_OBJECT_HEIGHT_M)))
  }

  fun placeAtFocalPoint() {
    update(_params.value.copy(mirrorType = SphericalMirrorType.CONCAVE, objectDistanceM = _params.value.focalLengthMagnitudeM))
  }

  fun reset() {
    update(SphericalMirrorParams())
  }

  private fun update(next: SphericalMirrorParams) {
    _params.value = next
    _result.value = SphericalMirrorEngine.solve(next)
  }
}

class SnellsLawController(
  initial: SnellsLawParams = SnellsLawParams(),
) {
  private val _params = MutableStateFlow(initial)
  val params: StateFlow<SnellsLawParams> = _params.asStateFlow()

  private val _result = MutableStateFlow(SnellsLawEngine.solve(initial))
  val result: StateFlow<SnellsLawResult> = _result.asStateFlow()

  fun setN1(n: Double) {
    update(_params.value.copy(n1 = n.coerceIn(SnellsLawEngine.MIN_INDEX, SnellsLawEngine.MAX_INDEX)))
  }

  fun setN2(n: Double) {
    update(_params.value.copy(n2 = n.coerceIn(SnellsLawEngine.MIN_INDEX, SnellsLawEngine.MAX_INDEX)))
  }

  fun setMediaPair(n1: Double, n2: Double) {
    update(_params.value.copy(n1 = n1, n2 = n2))
  }

  fun swapMedia() {
    val p = _params.value
    update(p.copy(n1 = p.n2, n2 = p.n1))
  }

  fun setIncidenceAngle(deg: Double) {
    update(_params.value.copy(incidenceAngleDeg = deg.coerceIn(SnellsLawEngine.MIN_ANGLE_DEG, SnellsLawEngine.MAX_ANGLE_DEG)))
  }

  fun setWavelengthNm(nm: Double) {
    update(_params.value.copy(vacuumWavelengthNm = nm.coerceIn(380.0, 750.0)))
  }

  fun reset() {
    update(SnellsLawParams())
  }

  private fun update(next: SnellsLawParams) {
    _params.value = next
    _result.value = SnellsLawEngine.solve(next)
  }
}

class CriticalAngleController(
  initial: CriticalAngleParams = CriticalAngleParams(),
) {
  private val _params = MutableStateFlow(initial)
  val params: StateFlow<CriticalAngleParams> = _params.asStateFlow()

  private val _result = MutableStateFlow(CriticalAngleEngine.solve(initial))
  val result: StateFlow<CriticalAngleResult> = _result.asStateFlow()

  fun setMediaPair(n1: Double, n2: Double) {
    update(_params.value.copy(n1 = n1, n2 = n2))
  }

  fun setIncidenceAngle(deg: Double) {
    update(_params.value.copy(incidenceAngleDeg = deg.coerceIn(SnellsLawEngine.MIN_ANGLE_DEG, SnellsLawEngine.MAX_ANGLE_DEG)))
  }

  fun jumpToCritical() {
    val c = _result.value.criticalAngleDeg ?: return
    update(_params.value.copy(incidenceAngleDeg = c.coerceIn(SnellsLawEngine.MIN_ANGLE_DEG, SnellsLawEngine.MAX_ANGLE_DEG)))
  }

  fun applyPreset(n1: Double, n2: Double, angleDeg: Double) {
    update(_params.value.copy(n1 = n1, n2 = n2, incidenceAngleDeg = angleDeg))
  }

  fun reset() {
    update(
      CriticalAngleParams(
        n1 = OpticalMediaCatalog.CROWN_GLASS.refractiveIndex,
        n2 = OpticalMediaCatalog.AIR.refractiveIndex,
        incidenceAngleDeg = 35.0,
      ),
    )
  }

  private fun update(next: CriticalAngleParams) {
    _params.value = next
    _result.value = CriticalAngleEngine.solve(next)
  }
}

/** ViewModel container owning all Optics controllers across configuration changes. */
class OpticsWorkspaceViewModel : ViewModel() {
  val reflectionLaws = ReflectionLawsController()
  val planeMirror = PlaneMirrorController()
  val sphericalMirror = SphericalMirrorController()
  val snellsLaw = SnellsLawController()
  val apparentDepth = ApparentDepthController()
  val tirApplication = TirApplicationController()
  val criticalAngle = CriticalAngleController()
  val opticalFibre = OpticalFibreController()
  val prismDispersion = PrismDispersionController()
  val convexLens = ThinLensController(
    com.example.physics.optics.ThinLensParams(
      lensType = com.example.physics.optics.ThinLensType.CONVERGING_CONVEX,
      focalLengthMagnitudeM = 0.5,
      objectDistanceM = 1.4,
    ),
  )
  val concaveLens = ThinLensController(
    com.example.physics.optics.ThinLensParams(
      lensType = com.example.physics.optics.ThinLensType.DIVERGING_CONCAVE,
      focalLengthMagnitudeM = 0.5,
      objectDistanceM = 1.1,
    ),
  )
  val lensFormula = ThinLensController(
    com.example.physics.optics.ThinLensParams(
      lensType = com.example.physics.optics.ThinLensType.CONVERGING_CONVEX,
      focalLengthMagnitudeM = 0.5,
      objectDistanceM = 0.9,
    ),
  )
  val lensMakers = LensMakersController()
  val lensPower = LensPowerController()
  val lensCombination = LensCombinationController()
  val chromaticAberration = ChromaticAberrationController()
  val sphericalAberration = SphericalAberrationController()
  val compoundMicroscope = CompoundMicroscopeController()
  val astronomicalTelescope = AstronomicalTelescopeController()
  val reflectingTelescope = ReflectingTelescopeController()
  val humanEye = HumanEyeController()
  val visionDefect = VisionDefectController()
  val cameraOptics = CameraOpticsController()
  val projector = ProjectorController()
  val abcdMatrix = AbcdMatrixController()
  val wavefront = WavefrontController()
  val huygens = HuygensController()
  val ydse = YdseController()
  val coherentSources = CoherentSourcesController()
  val fringeWidth = FringeWidthController()
  val thinFilm = ThinFilmController()
  val newtonsRings = NewtonsRingsController()
  val michelson = MichelsonController()
  val diffractionGrating = DiffractionGratingController()
  val fresnel = FresnelController()
  val fraunhofer = FraunhoferController()
  val resolvingPower = ResolvingPowerController()
  val rayleigh = RayleighController()
  val birefringence = BirefringenceController()
  val doubleRefraction = DoubleRefractionController()
  val opticalActivity = OpticalActivityController()
  val laserResonator = LaserResonatorController()
  val gaussianBeam = GaussianBeamController()
  val beamDivergence = BeamDivergenceController()
  // Batch 48 controllers (O67–O72, O74, O77–O84)
  val fourierOptics = FourierOpticsController()
  val spatialFiltering = SpatialFilteringController()
  val holography = HolographyController()
  val laserFundamentals = LaserFundamentalsController()
  val stimulatedEmission = StimulatedEmissionController()
  val populationInversion = PopulationInversionController()
  val laserModes = LaserModesController()
  val nonlinearOptics = NonlinearOpticsController()
  val secondHarmonic = SecondHarmonicController()
  val opticalKerr = OpticalKerrController()
  val ultrafastOptics = UltrafastOpticsController()
  val quantumOptics = QuantumOpticsController()
  val photonStatistics = PhotonStatisticsController()
  val singlePhoton = SinglePhotonInterferenceController()
  val opticalTrapping = OpticalTrappingController()
  val closure = OpticsClosureController()
}

internal fun fmtOpt(value: Double, decimals: Int = 2): String =
  String.format(Locale.US, "%.${decimals}f", value)

internal fun buildReflectionSnapshot(r: ReflectionLawsResult): OpticsInspectorSnapshot =
  OpticsInspectorSnapshot(
    mode = OpticsMode.REFLECTION_LAWS,
    statusLabel = when {
      r.isNormalIncidence -> "NORMAL"
      r.isGrazingIncidence -> "GRAZING"
      else -> "SPECULAR"
    },
    statusKind = LabStatusKind.READY,
    readouts = listOf(
      OpticsMetricItem("θᵢ (Incidence)", fmtOpt(r.incidenceAngleDeg, 1), "°"),
      OpticsMetricItem("θᵣ (Reflection)", fmtOpt(r.reflectionAngleDeg, 1), "°"),
      OpticsMetricItem("δ (Deviation)", fmtOpt(r.deviationAngleDeg, 1), "°"),
      OpticsMetricItem("Glancing angle", fmtOpt(r.glancingAngleDeg, 1), "°"),
      OpticsMetricItem("2α Mirror shift", fmtOpt(r.rayRotationFromTiltDeg, 1), "°"),
      OpticsMetricItem("|θᵢ − θᵣ| residual", fmtOpt(r.specularResidualDeg, 4), "°"),
    ),
    formula = OpticsMode.REFLECTION_LAWS.formula,
    assumptions = OpticsMode.REFLECTION_LAWS.assumptions,
  )

internal fun buildPlaneMirrorSnapshot(r: PlaneMirrorResult): OpticsInspectorSnapshot =
  OpticsInspectorSnapshot(
    mode = OpticsMode.PLANE_MIRROR,
    statusLabel = if (r.isSelfView) "SELF-VIEW" else "VIRTUAL",
    statusKind = LabStatusKind.READY,
    readouts = listOf(
      OpticsMetricItem("dₒ (Object)", fmtOpt(r.objectDistanceM, 2), "m"),
      OpticsMetricItem("dᵢ (Signed)", fmtOpt(r.imageDistanceSignedM, 2), "m"),
      OpticsMetricItem("Magnification m", "+${fmtOpt(r.magnification, 2)}", "×"),
      OpticsMetricItem("Min mirror H", fmtOpt(r.minimumMirrorHeightM, 2), "m"),
      OpticsMetricItem("Top / foot hit", "${fmtOpt(r.topMirrorHitYM, 2)} / ${fmtOpt(r.bottomMirrorHitYM, 2)}", "m"),
      OpticsMetricItem("Separation", fmtOpt(r.objectToImageSeparationM, 2), "m"),
    ),
    formula = OpticsMode.PLANE_MIRROR.formula,
    assumptions = OpticsMode.PLANE_MIRROR.assumptions,
  )

internal fun buildSphericalMirrorSnapshot(r: SphericalMirrorResult): OpticsInspectorSnapshot {
  val (label, kind) = when (r.regime) {
    SphericalImageRegime.REAL_INVERTED_DIMINISHED -> "REAL · DIMINISHED" to LabStatusKind.READY
    SphericalImageRegime.REAL_INVERTED_SAME_SIZE -> "REAL · 1:1" to LabStatusKind.ACTIVE
    SphericalImageRegime.REAL_INVERTED_MAGNIFIED -> "REAL · MAGNIFIED" to LabStatusKind.ACTIVE
    SphericalImageRegime.AT_INFINITY -> "AT INFINITY" to LabStatusKind.WARNING
    SphericalImageRegime.VIRTUAL_UPRIGHT_MAGNIFIED -> "VIRTUAL · MAG." to LabStatusKind.INFO
    SphericalImageRegime.VIRTUAL_UPRIGHT_DIMINISHED -> "VIRTUAL · DIM." to LabStatusKind.INFO
  }
  return OpticsInspectorSnapshot(
    mode = OpticsMode.SPHERICAL_MIRROR,
    statusLabel = label,
    statusKind = kind,
    readouts = listOf(
      OpticsMetricItem("f (Signed)", fmtOpt(r.signedFocalLengthM, 2), "m"),
      OpticsMetricItem("R = 2f", fmtOpt(r.signedRadiusM, 2), "m"),
      OpticsMetricItem("dₒ (Object)", fmtOpt(r.objectDistanceM, 2), "m"),
      OpticsMetricItem("dᵢ (Image)", r.imageDistanceSignedM?.let { fmtOpt(it, 2) } ?: "∞", "m"),
      OpticsMetricItem("m = −dᵢ/dₒ", r.magnification?.let { fmtOpt(it, 2) } ?: "∞", "×"),
      OpticsMetricItem("Power 1/f", fmtOpt(r.opticalPowerDiopters, 2), "m⁻¹"),
    ),
    formula = OpticsMode.SPHERICAL_MIRROR.formula,
    assumptions = OpticsMode.SPHERICAL_MIRROR.assumptions,
  )
}

internal fun buildSnellSnapshot(r: SnellsLawResult): OpticsInspectorSnapshot {
  val (label, kind) = when (r.regime) {
    RefractionRegime.TOWARD_NORMAL -> "TOWARD NORMAL" to LabStatusKind.READY
    RefractionRegime.AWAY_FROM_NORMAL -> "AWAY FROM NORMAL" to LabStatusKind.ACTIVE
    RefractionRegime.UNDEVIATED_NORMAL -> "NORMAL INC." to LabStatusKind.INFO
    RefractionRegime.UNDEVIATED_MATCHED -> "INDEX MATCHED" to LabStatusKind.INFO
    RefractionRegime.TOTAL_INTERNAL_REFLECTION -> "TIR" to LabStatusKind.WARNING
  }
  return OpticsInspectorSnapshot(
    mode = OpticsMode.SNELLS_LAW,
    statusLabel = label,
    statusKind = kind,
    readouts = listOf(
      OpticsMetricItem("θ₁ → θ₂", "${fmtOpt(r.incidenceAngleDeg, 1)}° → ${r.refractedAngleDeg?.let { "${fmtOpt(it, 1)}°" } ?: "TIR"}", ""),
      OpticsMetricItem("v₁ / v₂ (×10⁸)", "${fmtOpt(r.speed1MPerS * 1e-8, 2)} / ${fmtOpt(r.speed2MPerS * 1e-8, 2)}", "m/s"),
      OpticsMetricItem("λ₁ / λ₂", "${fmtOpt(r.wavelength1Nm, 0)} / ${fmtOpt(r.wavelength2Nm, 0)}", "nm"),
      OpticsMetricItem("Frequency f", fmtOpt(r.frequencyTHz, 1), "THz"),
      OpticsMetricItem("Fresnel R / T", "${fmtOpt(r.fresnelReflectance * 100.0, 1)} / ${fmtOpt(r.fresnelTransmittance * 100.0, 1)}", "%"),
      OpticsMetricItem("θc (if n₁ > n₂)", r.criticalAngleDeg?.let { fmtOpt(it, 1) } ?: "—", "°"),
    ),
    formula = OpticsMode.SNELLS_LAW.formula,
    assumptions = OpticsMode.SNELLS_LAW.assumptions,
  )
}

internal fun buildCriticalSnapshot(r: CriticalAngleResult): OpticsInspectorSnapshot {
  val (label, kind) = when (r.regime) {
    CriticalAngleRegime.NO_CRITICAL_ANGLE -> "NO θc (n₁ ≤ n₂)" to LabStatusKind.INFO
    CriticalAngleRegime.SUBCRITICAL_TRANSMITTED -> "TRANSMITTED" to LabStatusKind.READY
    CriticalAngleRegime.AT_CRITICAL -> "AT θc (90°)" to LabStatusKind.ACTIVE
    CriticalAngleRegime.TOTAL_INTERNAL_REFLECTION -> "TOTAL INT. REFL." to LabStatusKind.WARNING
  }
  return OpticsInspectorSnapshot(
    mode = OpticsMode.CRITICAL_ANGLE,
    statusLabel = label,
    statusKind = kind,
    readouts = listOf(
      OpticsMetricItem("n₂ / n₁ ratio", fmtOpt(r.indexRatioN2OverN1, 3), ""),
      OpticsMetricItem("Critical θc", r.criticalAngleDeg?.let { fmtOpt(it, 2) } ?: "None", "°"),
      OpticsMetricItem("θ₁ − θc margin", r.marginFromCriticalDeg?.let { fmtOpt(it, 1) } ?: "—", "°"),
      OpticsMetricItem("Refracted θ₂", r.refractedAngleDeg?.let { fmtOpt(it, 1) } ?: "TIR", "°"),
      OpticsMetricItem("Reflectance R", fmtOpt(r.fresnelReflectance * 100.0, 1), "%"),
      OpticsMetricItem("Decay depth dₚ", r.evanescentPenetrationDepthNm?.let { fmtOpt(it, 0) } ?: "—", "nm"),
    ),
    formula = OpticsMode.CRITICAL_ANGLE.formula,
    assumptions = OpticsMode.CRITICAL_ANGLE.assumptions,
  )
}
