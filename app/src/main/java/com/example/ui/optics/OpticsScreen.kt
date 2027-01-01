package com.example.ui.optics

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.R
import com.example.ui.designsystem.LabBranchId
import com.example.ui.designsystem.LabEquationCard
import com.example.ui.designsystem.LabMetricTile
import com.example.ui.designsystem.LabPresetChip
import com.example.ui.designsystem.LabStatusBadge
import com.example.ui.designsystem.LabSurface
import com.example.ui.designsystem.LabSurfaceTone
import com.example.ui.designsystem.LabTokens
import kotlinx.coroutines.isActive

/**
 * Dedicated Precision Bench workspace for **Branch O — Geometrical & Wave Optics**.
 *
 * Features:
 * - Searchable and grouped concept browser (`All`, `Reflection`, `Refraction`) with empty state.
 * - Canvas-first optical bench stage for verified geometrical optics concepts (`O5`, `O6`, `O10`,
 *   `O14`, `O17`).
 * - Docked inspector panel (`Controls` / `Measurements` / `Theory`) on wide windows (`>= 720.dp`)
 *   and modal bottom sheet on compact windows.
 * - Lifecycle-aware `withFrameNanos` pulse animation scoped strictly to animated ray modes.
 */
@Composable
fun OpticsScreen(
  initialMode: OpticsMode = OpticsMode.REFLECTION_LAWS,
  launchKey: String? = null,
  modifier: Modifier = Modifier,
  workspaceViewModel: OpticsWorkspaceViewModel = viewModel(),
) {
  var activeMode by rememberSaveable { mutableStateOf(initialMode) }
  var appliedLaunchKey by rememberSaveable { mutableStateOf<String?>(null) }
  var selectedGroup by rememberSaveable { mutableStateOf(OpticsModeGroup.ALL) }
  var searchQuery by rememberSaveable { mutableStateOf("") }
  var showSearch by rememberSaveable { mutableStateOf(false) }
  var activeInspectorTab by rememberSaveable { mutableStateOf(OpticsInspectorTab.CONTROLS) }
  var showInspectorSheet by rememberSaveable { mutableStateOf(false) }

  LaunchedEffect(launchKey, initialMode) {
    if (launchKey != null && launchKey != appliedLaunchKey) {
      appliedLaunchKey = launchKey
      activeMode = initialMode
    }
  }

  val filteredModes = remember(selectedGroup, searchQuery) {
    OpticsMode.filterModes(group = selectedGroup, query = searchQuery)
  }

  // Lifecycle-aware pulse animation strictly for optical ray modes that animate photon travel.
  val needsPulse = activeMode == OpticsMode.REFLECTION_LAWS ||
    activeMode == OpticsMode.SNELLS_LAW ||
    activeMode == OpticsMode.OPTICAL_FIBRES
  var pulsePhase by remember { mutableFloatStateOf(0.22f) }
  var isLifecycleResumed by remember { mutableStateOf(true) }
  val lifecycleOwner = LocalLifecycleOwner.current

  DisposableEffect(lifecycleOwner) {
    val observer = LifecycleEventObserver { _, event ->
      when (event) {
        Lifecycle.Event.ON_RESUME -> isLifecycleResumed = true
        Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> isLifecycleResumed = false
        else -> Unit
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
  }

  LaunchedEffect(needsPulse, isLifecycleResumed) {
    if (!needsPulse || !isLifecycleResumed) return@LaunchedEffect
    var lastNanos = 0L
    while (isActive) {
      withFrameNanos { frameNanos ->
        if (lastNanos != 0L) {
          val dtSec = ((frameNanos - lastNanos) / 1_000_000_000.0).coerceIn(0.0, 0.05)
          pulsePhase = ((pulsePhase + dtSec * 0.42) % 1.0).toFloat()
        }
        lastNanos = frameNanos
      }
    }
  }

  // Collect only the active mode's state to keep recomposition tight.
  val reflParams by workspaceViewModel.reflectionLaws.params.collectAsStateWithLifecycle()
  val reflResult by workspaceViewModel.reflectionLaws.result.collectAsStateWithLifecycle()
  val planeParams by workspaceViewModel.planeMirror.params.collectAsStateWithLifecycle()
  val planeResult by workspaceViewModel.planeMirror.result.collectAsStateWithLifecycle()
  val sphParams by workspaceViewModel.sphericalMirror.params.collectAsStateWithLifecycle()
  val sphResult by workspaceViewModel.sphericalMirror.result.collectAsStateWithLifecycle()
  val snellParams by workspaceViewModel.snellsLaw.params.collectAsStateWithLifecycle()
  val snellResult by workspaceViewModel.snellsLaw.result.collectAsStateWithLifecycle()
  val appDepthParams by workspaceViewModel.apparentDepth.params.collectAsStateWithLifecycle()
  val appDepthResult by workspaceViewModel.apparentDepth.result.collectAsStateWithLifecycle()
  val tirAppParams by workspaceViewModel.tirApplication.params.collectAsStateWithLifecycle()
  val tirAppResult by workspaceViewModel.tirApplication.result.collectAsStateWithLifecycle()
  val critParams by workspaceViewModel.criticalAngle.params.collectAsStateWithLifecycle()
  val critResult by workspaceViewModel.criticalAngle.result.collectAsStateWithLifecycle()
  val fibreParams by workspaceViewModel.opticalFibre.params.collectAsStateWithLifecycle()
  val fibreResult by workspaceViewModel.opticalFibre.result.collectAsStateWithLifecycle()
  val dispParams by workspaceViewModel.prismDispersion.params.collectAsStateWithLifecycle()
  val dispResult by workspaceViewModel.prismDispersion.result.collectAsStateWithLifecycle()
  val convexParams by workspaceViewModel.convexLens.params.collectAsStateWithLifecycle()
  val convexResult by workspaceViewModel.convexLens.result.collectAsStateWithLifecycle()
  val concaveParams by workspaceViewModel.concaveLens.params.collectAsStateWithLifecycle()
  val concaveResult by workspaceViewModel.concaveLens.result.collectAsStateWithLifecycle()
  val lensFormParams by workspaceViewModel.lensFormula.params.collectAsStateWithLifecycle()
  val lensFormResult by workspaceViewModel.lensFormula.result.collectAsStateWithLifecycle()
  val makersParams by workspaceViewModel.lensMakers.params.collectAsStateWithLifecycle()
  val makersResult by workspaceViewModel.lensMakers.result.collectAsStateWithLifecycle()
  val powerD by workspaceViewModel.lensPower.powerD.collectAsStateWithLifecycle()
  val powerHeightCm by workspaceViewModel.lensPower.heightCm.collectAsStateWithLifecycle()
  val powerResult by workspaceViewModel.lensPower.result.collectAsStateWithLifecycle()
  val comboParams by workspaceViewModel.lensCombination.params.collectAsStateWithLifecycle()
  val comboResult by workspaceViewModel.lensCombination.result.collectAsStateWithLifecycle()
  val chromParams by workspaceViewModel.chromaticAberration.params.collectAsStateWithLifecycle()
  val chromResult by workspaceViewModel.chromaticAberration.result.collectAsStateWithLifecycle()
  val sphAbParams by workspaceViewModel.sphericalAberration.params.collectAsStateWithLifecycle()
  val sphAbResult by workspaceViewModel.sphericalAberration.result.collectAsStateWithLifecycle()
  val scopeParams by workspaceViewModel.compoundMicroscope.params.collectAsStateWithLifecycle()
  val scopeResult by workspaceViewModel.compoundMicroscope.result.collectAsStateWithLifecycle()
  val astroParams by workspaceViewModel.astronomicalTelescope.params.collectAsStateWithLifecycle()
  val astroResult by workspaceViewModel.astronomicalTelescope.result.collectAsStateWithLifecycle()
  val reflScopeParams by workspaceViewModel.reflectingTelescope.params.collectAsStateWithLifecycle()
  val reflScopeResult by workspaceViewModel.reflectingTelescope.result.collectAsStateWithLifecycle()
  val eyeParams by workspaceViewModel.humanEye.params.collectAsStateWithLifecycle()
  val eyeResult by workspaceViewModel.humanEye.result.collectAsStateWithLifecycle()
  val visionParams by workspaceViewModel.visionDefect.params.collectAsStateWithLifecycle()
  val visionResult by workspaceViewModel.visionDefect.result.collectAsStateWithLifecycle()
  val camParams by workspaceViewModel.cameraOptics.params.collectAsStateWithLifecycle()
  val camResult by workspaceViewModel.cameraOptics.result.collectAsStateWithLifecycle()
  val projParams by workspaceViewModel.projector.params.collectAsStateWithLifecycle()
  val projResult by workspaceViewModel.projector.result.collectAsStateWithLifecycle()
  val abcdParams by workspaceViewModel.abcdMatrix.params.collectAsStateWithLifecycle()
  val abcdResult by workspaceViewModel.abcdMatrix.result.collectAsStateWithLifecycle()
  val wfParams by workspaceViewModel.wavefront.params.collectAsStateWithLifecycle()
  val wfResult by workspaceViewModel.wavefront.result.collectAsStateWithLifecycle()
  val huyParams by workspaceViewModel.huygens.params.collectAsStateWithLifecycle()
  val huyResult by workspaceViewModel.huygens.result.collectAsStateWithLifecycle()
  val ydseParams by workspaceViewModel.ydse.params.collectAsStateWithLifecycle()
  val ydseResult by workspaceViewModel.ydse.result.collectAsStateWithLifecycle()
  val cohParams by workspaceViewModel.coherentSources.params.collectAsStateWithLifecycle()
  val cohResult by workspaceViewModel.coherentSources.result.collectAsStateWithLifecycle()
  val fwParams by workspaceViewModel.fringeWidth.params.collectAsStateWithLifecycle()
  val fwResult by workspaceViewModel.fringeWidth.result.collectAsStateWithLifecycle()
  val tfParams by workspaceViewModel.thinFilm.params.collectAsStateWithLifecycle()
  val tfResult by workspaceViewModel.thinFilm.result.collectAsStateWithLifecycle()
  val nrParams by workspaceViewModel.newtonsRings.params.collectAsStateWithLifecycle()
  val nrResult by workspaceViewModel.newtonsRings.result.collectAsStateWithLifecycle()
  val michParams by workspaceViewModel.michelson.params.collectAsStateWithLifecycle()
  val michResult by workspaceViewModel.michelson.result.collectAsStateWithLifecycle()
  val gratParams by workspaceViewModel.diffractionGrating.params.collectAsStateWithLifecycle()
  val gratResult by workspaceViewModel.diffractionGrating.result.collectAsStateWithLifecycle()
  val fresnelParams by workspaceViewModel.fresnel.params.collectAsStateWithLifecycle()
  val fresnelResult by workspaceViewModel.fresnel.result.collectAsStateWithLifecycle()
  val fraunhoferParams by workspaceViewModel.fraunhofer.params.collectAsStateWithLifecycle()
  val fraunhoferResult by workspaceViewModel.fraunhofer.result.collectAsStateWithLifecycle()
  val resolvingParams by workspaceViewModel.resolvingPower.params.collectAsStateWithLifecycle()
  val resolvingResult by workspaceViewModel.resolvingPower.result.collectAsStateWithLifecycle()
  val rayleighParams by workspaceViewModel.rayleigh.params.collectAsStateWithLifecycle()
  val rayleighResult by workspaceViewModel.rayleigh.result.collectAsStateWithLifecycle()
  val birefParams by workspaceViewModel.birefringence.params.collectAsStateWithLifecycle()
  val birefResult by workspaceViewModel.birefringence.result.collectAsStateWithLifecycle()
  val doubleRefParams by workspaceViewModel.doubleRefraction.params.collectAsStateWithLifecycle()
  val doubleRefResult by workspaceViewModel.doubleRefraction.result.collectAsStateWithLifecycle()
  val optActParams by workspaceViewModel.opticalActivity.params.collectAsStateWithLifecycle()
  val optActResult by workspaceViewModel.opticalActivity.result.collectAsStateWithLifecycle()
  val resonatorParams by workspaceViewModel.laserResonator.params.collectAsStateWithLifecycle()
  val resonatorResult by workspaceViewModel.laserResonator.result.collectAsStateWithLifecycle()
  val gaussParams by workspaceViewModel.gaussianBeam.params.collectAsStateWithLifecycle()
  val gaussResult by workspaceViewModel.gaussianBeam.result.collectAsStateWithLifecycle()
  val divParams by workspaceViewModel.beamDivergence.params.collectAsStateWithLifecycle()
  val divResult by workspaceViewModel.beamDivergence.result.collectAsStateWithLifecycle()
  val fourierParams by workspaceViewModel.fourierOptics.params.collectAsStateWithLifecycle()
  val fourierResult by workspaceViewModel.fourierOptics.result.collectAsStateWithLifecycle()
  val spatialParams by workspaceViewModel.spatialFiltering.params.collectAsStateWithLifecycle()
  val spatialResult by workspaceViewModel.spatialFiltering.result.collectAsStateWithLifecycle()
  val holoParams by workspaceViewModel.holography.params.collectAsStateWithLifecycle()
  val holoResult by workspaceViewModel.holography.result.collectAsStateWithLifecycle()
  val laserFundParams by workspaceViewModel.laserFundamentals.params.collectAsStateWithLifecycle()
  val laserFundResult by workspaceViewModel.laserFundamentals.result.collectAsStateWithLifecycle()
  val stimParams by workspaceViewModel.stimulatedEmission.params.collectAsStateWithLifecycle()
  val stimResult by workspaceViewModel.stimulatedEmission.result.collectAsStateWithLifecycle()
  val popParams by workspaceViewModel.populationInversion.params.collectAsStateWithLifecycle()
  val popResult by workspaceViewModel.populationInversion.result.collectAsStateWithLifecycle()
  val laserModeParams by workspaceViewModel.laserModes.params.collectAsStateWithLifecycle()
  val laserModeResult by workspaceViewModel.laserModes.result.collectAsStateWithLifecycle()
  val nlParams by workspaceViewModel.nonlinearOptics.params.collectAsStateWithLifecycle()
  val nlResult by workspaceViewModel.nonlinearOptics.result.collectAsStateWithLifecycle()
  val shgParams by workspaceViewModel.secondHarmonic.params.collectAsStateWithLifecycle()
  val shgResult by workspaceViewModel.secondHarmonic.result.collectAsStateWithLifecycle()
  val kerrParams by workspaceViewModel.opticalKerr.params.collectAsStateWithLifecycle()
  val kerrResult by workspaceViewModel.opticalKerr.result.collectAsStateWithLifecycle()
  val ultraParams by workspaceViewModel.ultrafastOptics.params.collectAsStateWithLifecycle()
  val ultraResult by workspaceViewModel.ultrafastOptics.result.collectAsStateWithLifecycle()
  val qOptParams by workspaceViewModel.quantumOptics.params.collectAsStateWithLifecycle()
  val qOptResult by workspaceViewModel.quantumOptics.result.collectAsStateWithLifecycle()
  val pStatParams by workspaceViewModel.photonStatistics.params.collectAsStateWithLifecycle()
  val pStatResult by workspaceViewModel.photonStatistics.result.collectAsStateWithLifecycle()
  val singlePhParams by workspaceViewModel.singlePhoton.params.collectAsStateWithLifecycle()
  val singlePhResult by workspaceViewModel.singlePhoton.result.collectAsStateWithLifecycle()
  val trapParams by workspaceViewModel.opticalTrapping.params.collectAsStateWithLifecycle()
  val trapResult by workspaceViewModel.opticalTrapping.result.collectAsStateWithLifecycle()
  val closureState by workspaceViewModel.closure.state.collectAsStateWithLifecycle()

  val snapshot = when (activeMode) {
    OpticsMode.REFLECTION_LAWS -> buildReflectionSnapshot(reflResult)
    OpticsMode.PLANE_MIRROR -> buildPlaneMirrorSnapshot(planeResult)
    OpticsMode.SPHERICAL_MIRROR -> buildSphericalMirrorSnapshot(sphResult)
    OpticsMode.SNELLS_LAW -> buildSnellSnapshot(snellResult)
    OpticsMode.APPARENT_DEPTH -> buildApparentDepthSnapshot(appDepthResult)
    OpticsMode.TOTAL_INTERNAL_REFLECTION -> buildTirAppSnapshot(tirAppResult)
    OpticsMode.CRITICAL_ANGLE -> buildCriticalSnapshot(critResult)
    OpticsMode.OPTICAL_FIBRES -> buildFibreSnapshot(fibreResult)
    OpticsMode.DISPERSION -> buildDispersionSnapshot(dispResult)
    OpticsMode.CONVEX_LENS -> buildThinLensSnapshot(OpticsMode.CONVEX_LENS, convexResult)
    OpticsMode.CONCAVE_LENS -> buildThinLensSnapshot(OpticsMode.CONCAVE_LENS, concaveResult)
    OpticsMode.LENS_FORMULA -> buildThinLensSnapshot(OpticsMode.LENS_FORMULA, lensFormResult)
    OpticsMode.LENS_MAKERS -> buildLensMakersSnapshot(makersResult)
    OpticsMode.LENS_POWER -> buildLensPowerSnapshot(powerResult)
    OpticsMode.LENS_COMBINATION -> buildLensCombinationSnapshot(comboResult)
    OpticsMode.CHROMATIC_ABERRATION -> buildChromaticSnapshot(chromResult)
    OpticsMode.SPHERICAL_ABERRATION -> buildSphericalSnapshot(sphAbResult)
    OpticsMode.COMPOUND_MICROSCOPE -> buildMicroscopeSnapshot(scopeResult)
    OpticsMode.ASTRONOMICAL_TELESCOPE -> buildTelescopeSnapshot(astroResult)
    OpticsMode.REFLECTING_TELESCOPE -> buildReflectorSnapshot(reflScopeResult)
    OpticsMode.HUMAN_EYE -> buildHumanEyeSnapshot(eyeResult)
    OpticsMode.VISION_DEFECTS -> buildVisionDefectSnapshot(visionResult)
    OpticsMode.CAMERA_OPTICS -> buildCameraSnapshot(camResult)
    OpticsMode.PROJECTORS -> buildProjectorSnapshot(projResult)
    OpticsMode.ABCD_RAY_TRACING -> buildAbcdSnapshot(abcdResult)
    OpticsMode.WAVEFRONTS -> buildWavefrontSnapshot(wfResult)
    OpticsMode.HUYGENS_PRINCIPLE -> buildHuygensSnapshot(huyResult)
    OpticsMode.YOUNG_DOUBLE_SLIT -> buildYdseSnapshot(ydseResult)
    OpticsMode.COHERENT_SOURCES -> buildCoherenceSnapshot(cohResult)
    OpticsMode.FRINGE_WIDTH -> buildFringeWidthSnapshot(fwResult)
    OpticsMode.THIN_FILM_INTERFERENCE -> buildThinFilmSnapshot(tfResult)
    OpticsMode.NEWTONS_RINGS -> buildNewtonsRingsSnapshot(nrResult)
    OpticsMode.MICHELSON_INTERFEROMETER -> buildMichelsonSnapshot(michResult)
    OpticsMode.DIFFRACTION_GRATINGS -> buildGratingSnapshot(gratResult)
    OpticsMode.FRESNEL_DIFFRACTION -> buildFresnelSnapshot(fresnelResult)
    OpticsMode.FRAUNHOFER_DIFFRACTION -> buildFraunhoferSnapshot(fraunhoferResult)
    OpticsMode.RESOLVING_POWER -> buildResolvingPowerSnapshot(resolvingResult)
    OpticsMode.RAYLEIGH_CRITERION -> buildRayleighSnapshot(rayleighResult)
    OpticsMode.BIREFRINGENCE -> buildBirefringenceSnapshot(birefResult)
    OpticsMode.DOUBLE_REFRACTION -> buildDoubleRefractionSnapshot(doubleRefResult)
    OpticsMode.OPTICAL_ACTIVITY -> buildOpticalActivitySnapshot(optActResult)
    OpticsMode.LASER_RESONATORS -> buildResonatorSnapshot(resonatorResult)
    OpticsMode.GAUSSIAN_BEAMS -> buildGaussianBeamSnapshot(gaussResult)
    OpticsMode.BEAM_DIVERGENCE -> buildDivergenceSnapshot(divResult)
    OpticsMode.FOURIER_OPTICS -> buildFourierSnapshot(fourierResult)
    OpticsMode.SPATIAL_FILTERING -> buildSpatialFilterSnapshot(spatialResult)
    OpticsMode.HOLOGRAPHY -> buildHolographySnapshot(holoResult)
    OpticsMode.LASER_FUNDAMENTALS -> buildLaserFundamentalsSnapshot(laserFundResult)
    OpticsMode.STIMULATED_EMISSION -> buildStimulatedEmissionSnapshot(stimResult)
    OpticsMode.POPULATION_INVERSION -> buildPopulationInversionSnapshot(popResult)
    OpticsMode.LASER_MODES -> buildLaserModesSnapshot(laserModeResult)
    OpticsMode.NONLINEAR_OPTICS -> buildNonlinearSnapshot(nlResult)
    OpticsMode.SECOND_HARMONIC -> buildShgSnapshot(shgResult)
    OpticsMode.OPTICAL_KERR -> buildKerrSnapshot(kerrResult)
    OpticsMode.ULTRAFAST_OPTICS -> buildUltrafastSnapshot(ultraResult)
    OpticsMode.QUANTUM_OPTICS -> buildQuantumOpticsSnapshot(qOptResult)
    OpticsMode.PHOTON_STATISTICS -> buildPhotonStatsSnapshot(pStatResult)
    OpticsMode.SINGLE_PHOTON_INTERFERENCE -> buildSinglePhotonSnapshot(singlePhResult)
    OpticsMode.OPTICAL_TRAPPING -> buildOpticalTrappingSnapshot(trapResult)
    else -> buildClosureSnapshot(activeMode, closureState)
  }

  val activeControls: @Composable () -> Unit = {
    when (activeMode) {
      OpticsMode.REFLECTION_LAWS -> ReflectionLawsControls(reflParams, workspaceViewModel.reflectionLaws)
      OpticsMode.PLANE_MIRROR -> PlaneMirrorControls(planeParams, workspaceViewModel.planeMirror)
      OpticsMode.SPHERICAL_MIRROR -> SphericalMirrorControls(sphParams, workspaceViewModel.sphericalMirror)
      OpticsMode.SNELLS_LAW -> SnellsLawControls(snellParams, workspaceViewModel.snellsLaw)
      OpticsMode.APPARENT_DEPTH -> ApparentDepthControls(appDepthParams, workspaceViewModel.apparentDepth)
      OpticsMode.TOTAL_INTERNAL_REFLECTION -> TirApplicationControls(tirAppParams, workspaceViewModel.tirApplication)
      OpticsMode.CRITICAL_ANGLE -> CriticalAngleControls(
        incidenceAngleDeg = critParams.incidenceAngleDeg,
        n1 = critParams.n1,
        n2 = critParams.n2,
        hasCriticalAngle = critResult.criticalAngleDeg != null,
        controller = workspaceViewModel.criticalAngle,
      )
      OpticsMode.OPTICAL_FIBRES -> OpticalFibreControls(fibreParams, workspaceViewModel.opticalFibre)
      OpticsMode.DISPERSION -> PrismDispersionControls(dispParams, workspaceViewModel.prismDispersion)
      OpticsMode.CONVEX_LENS -> ConvexLensControls(convexParams, workspaceViewModel.convexLens)
      OpticsMode.CONCAVE_LENS -> ConcaveLensControls(concaveParams, workspaceViewModel.concaveLens)
      OpticsMode.LENS_FORMULA -> LensFormulaControls(lensFormParams, workspaceViewModel.lensFormula)
      OpticsMode.LENS_MAKERS -> LensMakersControls(makersParams, workspaceViewModel.lensMakers)
      OpticsMode.LENS_POWER -> LensPowerControls(powerD, powerHeightCm, workspaceViewModel.lensPower)
      OpticsMode.LENS_COMBINATION -> LensCombinationControls(comboParams, workspaceViewModel.lensCombination)
      OpticsMode.CHROMATIC_ABERRATION -> ChromaticAberrationControls(chromParams, workspaceViewModel.chromaticAberration)
      OpticsMode.SPHERICAL_ABERRATION -> SphericalAberrationControls(sphAbParams, workspaceViewModel.sphericalAberration)
      OpticsMode.COMPOUND_MICROSCOPE -> CompoundMicroscopeControls(scopeParams, workspaceViewModel.compoundMicroscope)
      OpticsMode.ASTRONOMICAL_TELESCOPE -> AstronomicalTelescopeControls(astroParams, workspaceViewModel.astronomicalTelescope)
      OpticsMode.REFLECTING_TELESCOPE -> ReflectingTelescopeControls(reflScopeParams, workspaceViewModel.reflectingTelescope)
      OpticsMode.HUMAN_EYE -> HumanEyeControls(eyeParams, workspaceViewModel.humanEye)
      OpticsMode.VISION_DEFECTS -> VisionDefectControls(visionParams, workspaceViewModel.visionDefect)
      OpticsMode.CAMERA_OPTICS -> CameraOpticsControls(camParams, workspaceViewModel.cameraOptics)
      OpticsMode.PROJECTORS -> ProjectorControls(projParams, workspaceViewModel.projector)
      OpticsMode.ABCD_RAY_TRACING -> AbcdMatrixControls(abcdParams, workspaceViewModel.abcdMatrix)
      OpticsMode.WAVEFRONTS -> WavefrontControls(wfParams, workspaceViewModel.wavefront)
      OpticsMode.HUYGENS_PRINCIPLE -> HuygensControls(huyParams, workspaceViewModel.huygens)
      OpticsMode.YOUNG_DOUBLE_SLIT -> YdseControls(ydseParams, workspaceViewModel.ydse)
      OpticsMode.COHERENT_SOURCES -> CoherentSourcesControls(cohParams, workspaceViewModel.coherentSources)
      OpticsMode.FRINGE_WIDTH -> FringeWidthControls(fwParams, workspaceViewModel.fringeWidth)
      OpticsMode.THIN_FILM_INTERFERENCE -> ThinFilmControls(tfParams, workspaceViewModel.thinFilm)
      OpticsMode.NEWTONS_RINGS -> NewtonsRingsControls(nrParams, workspaceViewModel.newtonsRings)
      OpticsMode.MICHELSON_INTERFEROMETER -> MichelsonControls(michParams, workspaceViewModel.michelson)
      OpticsMode.DIFFRACTION_GRATINGS -> DiffractionGratingControls(gratParams, workspaceViewModel.diffractionGrating)
      OpticsMode.FRESNEL_DIFFRACTION -> FresnelControls(fresnelParams, workspaceViewModel.fresnel)
      OpticsMode.FRAUNHOFER_DIFFRACTION -> FraunhoferControls(fraunhoferParams, workspaceViewModel.fraunhofer)
      OpticsMode.RESOLVING_POWER -> ResolvingPowerControls(resolvingParams, workspaceViewModel.resolvingPower)
      OpticsMode.RAYLEIGH_CRITERION -> RayleighControls(rayleighParams, workspaceViewModel.rayleigh)
      OpticsMode.BIREFRINGENCE -> BirefringenceControls(birefParams, workspaceViewModel.birefringence)
      OpticsMode.DOUBLE_REFRACTION -> DoubleRefractionControls(doubleRefParams, workspaceViewModel.doubleRefraction)
      OpticsMode.OPTICAL_ACTIVITY -> OpticalActivityControls(optActParams, workspaceViewModel.opticalActivity)
      OpticsMode.LASER_RESONATORS -> LaserResonatorControls(resonatorParams, workspaceViewModel.laserResonator)
      OpticsMode.GAUSSIAN_BEAMS -> GaussianBeamControls(gaussParams, workspaceViewModel.gaussianBeam)
      OpticsMode.BEAM_DIVERGENCE -> BeamDivergenceControls(divParams, workspaceViewModel.beamDivergence)
      OpticsMode.FOURIER_OPTICS -> FourierOpticsControls(fourierParams, workspaceViewModel.fourierOptics)
      OpticsMode.SPATIAL_FILTERING -> SpatialFilteringControls(spatialParams, workspaceViewModel.spatialFiltering)
      OpticsMode.HOLOGRAPHY -> HolographyControls(holoParams, workspaceViewModel.holography)
      OpticsMode.LASER_FUNDAMENTALS -> LaserFundamentalsControls(laserFundParams, workspaceViewModel.laserFundamentals)
      OpticsMode.STIMULATED_EMISSION -> StimulatedEmissionControls(stimParams, workspaceViewModel.stimulatedEmission)
      OpticsMode.POPULATION_INVERSION -> PopulationInversionControls(popParams, workspaceViewModel.populationInversion)
      OpticsMode.LASER_MODES -> LaserModesControls(laserModeParams, workspaceViewModel.laserModes)
      OpticsMode.NONLINEAR_OPTICS -> NonlinearOpticsControls(nlParams, workspaceViewModel.nonlinearOptics)
      OpticsMode.SECOND_HARMONIC -> SecondHarmonicControls(shgParams, workspaceViewModel.secondHarmonic)
      OpticsMode.OPTICAL_KERR -> OpticalKerrControls(kerrParams, workspaceViewModel.opticalKerr)
      OpticsMode.ULTRAFAST_OPTICS -> UltrafastOpticsControls(ultraParams, workspaceViewModel.ultrafastOptics)
      OpticsMode.QUANTUM_OPTICS -> QuantumOpticsControls(qOptParams, workspaceViewModel.quantumOptics)
      OpticsMode.PHOTON_STATISTICS -> PhotonStatisticsControls(pStatParams, workspaceViewModel.photonStatistics)
      OpticsMode.SINGLE_PHOTON_INTERFERENCE -> SinglePhotonControls(singlePhParams, workspaceViewModel.singlePhoton)
      OpticsMode.OPTICAL_TRAPPING -> OpticalTrappingControls(trapParams, workspaceViewModel.opticalTrapping)
      else -> OpticsClosureControls(activeMode, closureState, workspaceViewModel.closure)
    }
  }

  val colors = LabTokens.colors
  val spacing = LabTokens.spacing
  val opticsAccent = colors.branches.accentFor(LabBranchId.OPTICS)

  BoxWithConstraints(
    modifier = modifier
      .fillMaxSize()
      .background(colors.canvasBg)
      .testTag("optics_screen"),
  ) {
    val isWide = maxWidth >= 720.dp
    val inspectorWidth = (maxWidth * 0.34f).coerceIn(296.dp, 340.dp)

    val openInspector: (OpticsInspectorTab) -> Unit = { tab ->
      activeInspectorTab = tab
      if (!isWide) {
        showInspectorSheet = true
      }
    }

    Row(modifier = Modifier.fillMaxSize()) {
      Column(
        modifier = Modifier
          .weight(1f)
          .fillMaxHeight(),
        horizontalAlignment = Alignment.CenterHorizontally,
      ) {
        // Workspace header.
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .background(colors.surface)
            .padding(horizontal = spacing.sm, vertical = spacing.xs),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(spacing.xs),
        ) {
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = stringResource(activeMode.titleRes),
              style = LabTokens.typography.cardTitle,
              color = colors.textPrimary,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.semantics { heading() },
            )
            Text(
              text = "${activeMode.curriculumId} · ${activeMode.engineName}",
              style = LabTokens.typography.microLabel,
              color = opticsAccent,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }

          LabStatusBadge(
            label = snapshot.statusLabel,
            kind = snapshot.statusKind,
            testTag = "optics_status_badge",
          )

          IconButton(
            onClick = { showSearch = !showSearch },
            modifier = Modifier.testTag("optics_search_toggle_button"),
          ) {
            Icon(
              imageVector = if (showSearch) Icons.Outlined.Close else Icons.Outlined.Search,
              contentDescription = stringResource(R.string.cd_optics_toggle_search),
              tint = colors.textSecondary,
            )
          }

          if (!isWide) {
            IconButton(
              onClick = { openInspector(OpticsInspectorTab.CONTROLS) },
              modifier = Modifier.testTag("optics_inspector_open_button"),
            ) {
              Icon(
                imageVector = Icons.Outlined.Tune,
                contentDescription = stringResource(R.string.cd_optics_open_inspector),
                tint = opticsAccent,
              )
            }
          }
        }
        HorizontalDivider(color = colors.divider)

        // Optional inline search box + grouped concept browser strip.
        if (showSearch) {
          OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            singleLine = true,
            placeholder = { Text(stringResource(R.string.optics_search_hint)) },
            trailingIcon = {
              if (searchQuery.isNotEmpty()) {
                IconButton(
                  onClick = { searchQuery = "" },
                  modifier = Modifier.testTag("optics_search_clear_button"),
                ) {
                  Icon(
                    imageVector = Icons.Outlined.Close,
                    contentDescription = stringResource(R.string.cd_optics_clear_search),
                  )
                }
              }
            },
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = spacing.sm, vertical = spacing.xs)
              .testTag("optics_search_input"),
          )
        }

        Column(
          modifier = Modifier
            .fillMaxWidth()
            .background(colors.surface)
            .padding(horizontal = spacing.sm, vertical = spacing.xxs),
          verticalArrangement = Arrangement.spacedBy(spacing.xxs),
        ) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(spacing.xs),
          ) {
            OpticsModeGroup.entries.forEach { group ->
              LabPresetChip(
                label = stringResource(group.labelRes),
                selected = selectedGroup == group,
                onClick = { selectedGroup = group },
                accentColor = opticsAccent,
                testTag = "optics_group_${group.name.lowercase()}",
              )
            }
          }

          if (filteredModes.isNotEmpty()) {
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
              horizontalArrangement = Arrangement.spacedBy(spacing.xs),
            ) {
              filteredModes.forEach { mode ->
                LabPresetChip(
                  label = "${mode.curriculumId} · ${stringResource(mode.shortLabelRes)}",
                  selected = activeMode == mode,
                  onClick = { activeMode = mode },
                  accentColor = opticsAccent,
                  testTag = "optics_mode_chip_${mode.curriculumId.lowercase()}",
                )
              }
            }
          }
        }
        HorizontalDivider(color = colors.divider)

        // Scrollable canvas-first simulation stage.
        Column(
          modifier = Modifier
            .weight(1f)
            .widthIn(max = 720.dp)
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = spacing.sm, vertical = spacing.xs),
          verticalArrangement = Arrangement.spacedBy(spacing.sm),
        ) {
          if (filteredModes.isEmpty()) {
            LabSurface(
              tone = LabSurfaceTone.CONTAINER,
              testTag = "optics_search_empty_state",
              modifier = Modifier.fillMaxWidth(),
            ) {
              Text(
                text = stringResource(R.string.optics_empty_search_title),
                style = LabTokens.typography.cardTitle,
                color = colors.textPrimary,
              )
              Spacer(modifier = Modifier.height(spacing.xxs))
              Text(
                text = stringResource(R.string.optics_empty_search_body),
                style = LabTokens.typography.bodySecondary,
                color = colors.textSecondary,
              )
              Spacer(modifier = Modifier.height(spacing.xs))
              OutlinedButton(
                onClick = {
                  searchQuery = ""
                  selectedGroup = OpticsModeGroup.ALL
                },
                modifier = Modifier
                  .heightIn(min = spacing.minTouchTarget)
                  .testTag("optics_empty_reset_button"),
              ) {
                Text(stringResource(R.string.optics_action_clear_filters))
              }
            }
          } else {
            Text(
              text = stringResource(activeMode.summaryRes),
              style = LabTokens.typography.bodySecondary,
              color = colors.textSecondary,
            )

            when (activeMode) {
              OpticsMode.REFLECTION_LAWS -> ReflectionLawsStage(reflResult, pulsePhase)
              OpticsMode.PLANE_MIRROR -> PlaneMirrorStage(planeResult)
              OpticsMode.SPHERICAL_MIRROR -> SphericalMirrorStage(sphResult)
              OpticsMode.SNELLS_LAW -> SnellsLawStage(snellResult, pulsePhase)
              OpticsMode.APPARENT_DEPTH -> ApparentDepthStage(appDepthResult)
              OpticsMode.TOTAL_INTERNAL_REFLECTION -> TirApplicationStage(tirAppResult)
              OpticsMode.CRITICAL_ANGLE -> CriticalAngleStage(critResult)
              OpticsMode.OPTICAL_FIBRES -> OpticalFibreStage(fibreResult, pulsePhase)
              OpticsMode.DISPERSION -> PrismDispersionStage(dispResult)
              OpticsMode.CONVEX_LENS -> ThinLensStage(convexResult, testTag = "o21_convex_lens_content")
              OpticsMode.CONCAVE_LENS -> ThinLensStage(concaveResult, testTag = "o22_concave_lens_content")
              OpticsMode.LENS_FORMULA -> ThinLensStage(lensFormResult, testTag = "o23_lens_formula_content", showHyperbolaPlot = true)
              OpticsMode.LENS_MAKERS -> LensMakersStage(makersResult)
              OpticsMode.LENS_POWER -> LensPowerStage(powerResult)
              OpticsMode.LENS_COMBINATION -> LensCombinationStage(comboResult)
              OpticsMode.CHROMATIC_ABERRATION -> ChromaticAberrationStage(chromResult)
              OpticsMode.SPHERICAL_ABERRATION -> SphericalAberrationStage(sphAbResult)
              OpticsMode.COMPOUND_MICROSCOPE -> CompoundMicroscopeStage(scopeResult)
              OpticsMode.ASTRONOMICAL_TELESCOPE -> AstronomicalTelescopeStage(astroResult)
              OpticsMode.REFLECTING_TELESCOPE -> ReflectingTelescopeStage(reflScopeResult)
              OpticsMode.HUMAN_EYE -> HumanEyeStage(eyeResult)
              OpticsMode.VISION_DEFECTS -> VisionDefectStage(visionResult)
              OpticsMode.CAMERA_OPTICS -> CameraOpticsStage(camResult)
              OpticsMode.PROJECTORS -> ProjectorStage(projResult)
              OpticsMode.ABCD_RAY_TRACING -> AbcdMatrixStage(abcdResult)
              OpticsMode.WAVEFRONTS -> WavefrontStage(wfResult)
              OpticsMode.HUYGENS_PRINCIPLE -> HuygensStage(huyResult)
              OpticsMode.YOUNG_DOUBLE_SLIT -> YdseStage(ydseResult)
              OpticsMode.COHERENT_SOURCES -> CoherentSourcesStage(cohResult)
              OpticsMode.FRINGE_WIDTH -> FringeWidthStage(fwResult)
              OpticsMode.THIN_FILM_INTERFERENCE -> ThinFilmStage(tfResult)
              OpticsMode.NEWTONS_RINGS -> NewtonsRingsStage(nrResult, nrParams.wavelengthNm)
              OpticsMode.MICHELSON_INTERFEROMETER -> MichelsonStage(michResult, michParams.wavelengthNm)
              OpticsMode.DIFFRACTION_GRATINGS -> DiffractionGratingStage(gratResult, gratParams.wavelengthNm)
              OpticsMode.FRESNEL_DIFFRACTION -> FresnelStage(fresnelResult, fresnelParams.wavelengthNm)
              OpticsMode.FRAUNHOFER_DIFFRACTION -> FraunhoferStage(fraunhoferResult, fraunhoferParams.wavelengthNm)
              OpticsMode.RESOLVING_POWER -> ResolvingPowerStage(resolvingResult, resolvingParams.wavelengthNm)
              OpticsMode.RAYLEIGH_CRITERION -> RayleighStage(rayleighResult, rayleighParams.wavelengthNm)
              OpticsMode.BIREFRINGENCE -> BirefringenceStage(birefResult, birefParams.wavelengthNm)
              OpticsMode.DOUBLE_REFRACTION -> DoubleRefractionStage(doubleRefParams, doubleRefResult)
              OpticsMode.OPTICAL_ACTIVITY -> OpticalActivityStage(optActParams, optActResult)
              OpticsMode.LASER_RESONATORS -> LaserResonatorStage(resonatorParams, resonatorResult)
              OpticsMode.GAUSSIAN_BEAMS -> GaussianBeamStage(gaussParams, gaussResult)
              OpticsMode.BEAM_DIVERGENCE -> BeamDivergenceStage(divParams, divResult)
              OpticsMode.FOURIER_OPTICS -> FourierOpticsStage(fourierParams, fourierResult)
              OpticsMode.SPATIAL_FILTERING -> SpatialFilteringStage(spatialResult)
              OpticsMode.HOLOGRAPHY -> HolographyStage(holoParams, holoResult)
              OpticsMode.LASER_FUNDAMENTALS -> LaserFundamentalsStage(laserFundParams, laserFundResult)
              OpticsMode.STIMULATED_EMISSION -> StimulatedEmissionStage(stimParams, stimResult)
              OpticsMode.POPULATION_INVERSION -> PopulationInversionStage(popParams, popResult)
              OpticsMode.LASER_MODES -> LaserModesStage(laserModeResult)
              OpticsMode.NONLINEAR_OPTICS -> NonlinearOpticsStage(nlResult)
              OpticsMode.SECOND_HARMONIC -> SecondHarmonicStage(shgParams, shgResult)
              OpticsMode.OPTICAL_KERR -> OpticalKerrStage(kerrResult)
              OpticsMode.ULTRAFAST_OPTICS -> UltrafastOpticsStage(ultraResult)
              OpticsMode.QUANTUM_OPTICS -> QuantumOpticsStage(qOptParams, qOptResult)
              OpticsMode.PHOTON_STATISTICS -> PhotonStatisticsStage(pStatResult)
              OpticsMode.SINGLE_PHOTON_INTERFERENCE -> SinglePhotonStage(singlePhParams, singlePhResult)
              OpticsMode.OPTICAL_TRAPPING -> OpticalTrappingStage(trapResult)
              else -> OpticsClosureStage(activeMode, closureState)
            }

            // Live 3-tile SI readout strip.
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(spacing.xs),
            ) {
              snapshot.readouts.take(3).forEachIndexed { idx, item ->
                LabMetricTile(
                  label = item.label,
                  value = item.value,
                  unit = item.unit.ifBlank { null },
                  accentColor = opticsAccent,
                  testTag = "optics_strip_metric_$idx",
                  modifier = Modifier.weight(1f),
                )
              }
            }

            // On compact windows keep controls directly reachable below the stage.
            if (!isWide) {
              LabSurface(
                tone = LabSurfaceTone.BASE,
                contentPadding = PaddingValues(spacing.sm),
                modifier = Modifier.fillMaxWidth(),
              ) {
                Text(
                  text = stringResource(R.string.optics_section_controls),
                  style = LabTokens.typography.microLabel,
                  color = colors.textMuted,
                )
                Spacer(modifier = Modifier.height(spacing.xs))
                activeControls()
              }
            }

            LabEquationCard(
              label = "${activeMode.curriculumId} · ${stringResource(R.string.optics_tab_theory)}",
              formula = snapshot.formula,
              explanation = snapshot.assumptions,
              accentColor = opticsAccent,
              testTag = "optics_equation_card",
            )
          }
        }
      }

      if (isWide) {
        VerticalDivider(color = colors.divider)
        OpticsInspectorPanel(
          snapshot = snapshot,
          activeTab = activeInspectorTab,
          onSelectTab = { activeInspectorTab = it },
          controlsContent = activeControls,
          modifier = Modifier
            .width(inspectorWidth)
            .fillMaxHeight(),
        )
      }
    }

    if (!isWide && showInspectorSheet) {
      OpticsInspectorSheet(
        snapshot = snapshot,
        activeTab = activeInspectorTab,
        onSelectTab = { activeInspectorTab = it },
        controlsContent = activeControls,
        onDismiss = { showInspectorSheet = false },
      )
    }
  }
}

@Composable
private fun OpticsInspectorPanel(
  snapshot: OpticsInspectorSnapshot,
  activeTab: OpticsInspectorTab,
  onSelectTab: (OpticsInspectorTab) -> Unit,
  controlsContent: @Composable () -> Unit,
  modifier: Modifier = Modifier,
) {
  val colors = LabTokens.colors
  val spacing = LabTokens.spacing
  val opticsAccent = colors.branches.accentFor(LabBranchId.OPTICS)

  Column(
    modifier = modifier
      .background(colors.surface)
      .testTag("optics_inspector_panel"),
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = spacing.xs, vertical = spacing.xs),
      horizontalArrangement = Arrangement.spacedBy(spacing.xxs),
    ) {
      OpticsInspectorTab.entries.forEach { tab ->
        LabPresetChip(
          label = stringResource(tab.labelRes),
          selected = activeTab == tab,
          onClick = { onSelectTab(tab) },
          accentColor = opticsAccent,
          testTag = "optics_inspector_tab_${tab.name.lowercase()}",
          modifier = Modifier.weight(1f),
        )
      }
    }
    HorizontalDivider(color = colors.divider)

    Column(
      modifier = Modifier
        .weight(1f)
        .fillMaxWidth()
        .verticalScroll(rememberScrollState())
        .padding(spacing.sm),
      verticalArrangement = Arrangement.spacedBy(spacing.sm),
    ) {
      when (activeTab) {
        OpticsInspectorTab.CONTROLS -> controlsContent()
        OpticsInspectorTab.MEASUREMENTS -> {
          snapshot.readouts.forEach { item ->
            LabMetricTile(
              label = item.label,
              value = item.value,
              unit = item.unit.ifBlank { null },
              accentColor = opticsAccent,
              modifier = Modifier.fillMaxWidth(),
            )
          }
        }
        OpticsInspectorTab.THEORY -> {
          LabEquationCard(
            label = "${snapshot.mode.curriculumId} Governing Relation",
            formula = snapshot.formula,
            explanation = snapshot.assumptions,
            accentColor = opticsAccent,
          )
          Surface(
            color = colors.surfaceContainer,
            shape = LabTokens.shapes.control,
            border = BorderStroke(LabTokens.shapes.borderWidth, colors.borderSubtle),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Column(modifier = Modifier.padding(spacing.sm)) {
              Text(
                text = "Engine: ${snapshot.mode.engineName}",
                style = LabTokens.typography.microLabel,
                color = opticsAccent,
              )
              Spacer(modifier = Modifier.height(spacing.xxs))
              Text(
                text = stringResource(snapshot.mode.summaryRes),
                style = LabTokens.typography.bodySecondary,
                color = colors.textSecondary,
              )
            }
          }
        }
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun OpticsInspectorSheet(
  snapshot: OpticsInspectorSnapshot,
  activeTab: OpticsInspectorTab,
  onSelectTab: (OpticsInspectorTab) -> Unit,
  controlsContent: @Composable () -> Unit,
  onDismiss: () -> Unit,
) {
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    containerColor = LabTokens.colors.surface,
    modifier = Modifier.testTag("optics_inspector_sheet"),
  ) {
    OpticsInspectorPanel(
      snapshot = snapshot,
      activeTab = activeTab,
      onSelectTab = onSelectTab,
      controlsContent = controlsContent,
      modifier = Modifier
        .fillMaxWidth()
        .heightIn(min = 320.dp, max = 560.dp),
    )
  }
}
