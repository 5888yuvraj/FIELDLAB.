package com.example.ui.waves

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Surface
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.R
import com.example.ui.designsystem.LabBranchId
import com.example.ui.designsystem.LabPresetChip
import com.example.ui.designsystem.LabTokens
import kotlinx.coroutines.isActive

/** Available motion modes inside the Oscillations module. */
enum class OscillationsMode {
  SHM,
  DAMPED,
  FORCED,
  COUPLED,
  STRING_WAVES,
  PENDULUM,
  PHYSICAL_PENDULUM,
  TORSIONAL_PENDULUM,
  COUPLED_OSCILLATORS,
  COUPLED_PENDULUMS,
  SUPERPOSITION,
  BEATS,
  LISSAJOUS_FIGURES,
  WAVE_PROPAGATION,
  WAVE_TYPES,
  WAVE_EQUATION,
  WAVE_DISPLACEMENT_PHASE,
  WAVE_ENERGY_POWER,
  WAVE_INTENSITY,
  WAVE_SUPERPOSITION,
  WAVE_REFLECTION,
  WAVE_TRANSMISSION,
  WAVE_DIFFRACTION,
  WAVE_REFRACTION,
  WAVE_INTERFERENCE,
  CONSTRUCTIVE_INTERFERENCE,
  DESTRUCTIVE_INTERFERENCE,
  WAVE_POLARIZATION,
  NODES_ANTINODES,
  NORMAL_MODES,
  HARMONICS,
  WAVE_PACKETS,
  GROUP_VELOCITY,
  PHASE_VELOCITY,
  DISPERSION,
  SPEED_OF_SOUND,
  SOUND_INTENSITY,
  SOUND_PRESSURE,
  DECIBEL_SCALE,
  PITCH_FREQUENCY,
  TIMBRE_HARMONICS,
  DOPPLER_EFFECT,
  MOVING_SOURCE_DOPPLER,
  MOVING_OBSERVER_DOPPLER,
  BOTH_MOVING_DOPPLER,
  SONIC_BOOM,
  ECHOES,
  REVERBERATION,
  AIR_COLUMN_RESONANCE,
  ORGAN_PIPES,
  MUSICAL_INSTRUMENTS,
  ULTRASOUND,
  INFRASOUND,
  SOUND_INSULATION,
  ARCHITECTURAL_ACOUSTICS,
  GAS_SHOCK_WAVES,
  FOURIER_ANALYSIS,
  MULTI_D_SUPERPOSITION,
  NONLINEAR_WAVES,
  SOLITONS,
  KDV_EQUATION,
  WAVE_TURBULENCE,
  COUPLED_WAVE_SYSTEMS,
  EM_WAVE_FUNDAMENTALS,
  SEISMIC_WAVES,
  SURFACE_WAVES,
  PERIODIC_MEDIA,
  PHONON_LATTICE,
  // CI-13 W-A fundamentals (W1–W4, W6–W9; W5 reuses SHM)
  PERIODIC_MOTION,
  OSCILLATORY_MOTION,
  AMPLITUDE_PERIOD_FREQUENCY,
  ANGULAR_FREQUENCY_PHASE,
  SHM_DISPLACEMENT,
  SHM_VELOCITY,
  SHM_ACCELERATION,
  SHM_FORCE,
  // CI-14 W10–W39 completion (16 new; 14 reused)
  SHM_ENERGY,
  MASS_SPRING_SYSTEMS,
  VERTICAL_SPRING,
  UNDERDAMPED_OSCILLATIONS,
  CRITICALLY_DAMPED_MOTION,
  OVERDAMPED_MOTION,
  LOGARITHMIC_DECREMENT,
  QUALITY_FACTOR,
  RESONANCE_CURVES,
  FORCED_PHASE_DIFFERENCE,
  MECHANICAL_IMPEDANCE,
  PARAMETRIC_RESONANCE,
  NONLINEAR_OSCILLATIONS,
  DUFFING_OSCILLATOR,
  CHAOTIC_OSCILLATIONS,
  PROGRESSIVE_WAVES,
  // CI-15 W40–W41 completion (W42–W69 reused unchanged)
  WAVE_SPEED,
  WAVELENGTH_FREQUENCY,
  // CI-16 W70, W84, W96 completion (other 27 in W70–W99 reused unchanged)
  ACOUSTIC_BEATS,
  ACOUSTIC_INTERFERENCE,
  MECHANICAL_DISPERSION,
}

/** Internal sub-experience selector inside the existing String Waves mode. */
enum class StringWaveSubMode {
  SINGLE_WAVE,
  INTERFERENCE,
  STANDING_WAVES,
}

/**
 * Interactive Oscillations module screen hosting mutually exclusive SHM (Stage 6G),
 * Damped Oscillation (Stage 6H), Forced Oscillation (Stage 6I/6J),
 * Coupled Oscillators (Stage 6K), and String Waves (Stage 6M–6P) views.
 *
 * Switching modes cancels the inactive mode's frame loop immediately so only the active
 * physics engine advances.
 */
@Composable
fun OscillationsScreen(
  controller: ShmController? = null,
  dampedController: DampedOscillatorController? = null,
  forcedController: ForcedOscillatorController? = null,
  frequencyResponseController: FrequencyResponseController? = null,
  coupledController: CoupledOscillatorController? = null,
  waveController: WaveController? = null,
  waveInterferenceController: WaveInterferenceController? = null,
  waveStandingController: WaveStandingModesController? = null,
  pendulumController: SimplePendulumController? = null,
  physicalPendulumController: PhysicalPendulumController? = null,
  torsionalPendulumController: TorsionalPendulumController? = null,
  coupledOscillatorsController: CoupledOscillatorsController? = null,
  coupledPendulumsController: CoupledPendulumsController? = null,
  superpositionController: OscillationSuperpositionController? = null,
  beatsController: BeatsController? = null,
  lissajousController: LissajousFiguresController? = null,
  wavePropagationController: WavePropagationController? = null,
  waveTypesController: WaveTypesController? = null,
  waveEquationController: WaveEquationController? = null,
  wavePhaseController: WaveDisplacementPhaseController? = null,
  waveEnergyPowerController: WaveEnergyPowerController? = null,
  waveIntensityController: WaveIntensityController? = null,
  waveSuperpositionController: WaveSuperpositionController? = null,
  waveReflectionController: WaveReflectionController? = null,
  waveTransmissionController: WaveTransmissionController? = null,
  waveDiffractionController: WaveDiffractionController? = null,
  waveRefractionController: WaveRefractionController? = null,
  waveInterferenceLabController: WaveInterferenceLabController? = null,
  constructiveController: ConstructiveInterferenceController? = null,
  destructiveController: DestructiveInterferenceController? = null,
  wavePolarizationController: WavePolarizationController? = null,
  nodesAntinodesController: NodesAntinodesController? = null,
  normalModesController: NormalModesController? = null,
  harmonicsController: HarmonicsController? = null,
  wavePacketsController: WavePacketsController? = null,
  groupVelocityController: GroupVelocityController? = null,
  phaseVelocityController: PhaseVelocityController? = null,
  dispersionController: DispersionController? = null,
  speedOfSoundController: SpeedOfSoundController? = null,
  soundIntensityController: SoundIntensityController? = null,
  soundPressureController: SoundPressureController? = null,
  decibelScaleController: DecibelScaleController? = null,
  pitchFrequencyController: PitchFrequencyController? = null,
  timbreHarmonicsController: TimbreHarmonicsController? = null,
  dopplerEffectController: DopplerEffectController? = null,
  movingSourceDopplerController: MovingSourceDopplerController? = null,
  movingObserverDopplerController: MovingObserverDopplerController? = null,
  bothMovingDopplerController: BothMovingDopplerController? = null,
  sonicBoomController: SonicBoomController? = null,
  echoesController: EchoesController? = null,
  reverberationController: ReverberationController? = null,
  airColumnResonanceController: AirColumnResonanceController? = null,
  organPipesController: OrganPipesController? = null,
  musicalInstrumentsController: MusicalInstrumentsController? = null,
  ultrasoundController: UltrasoundController? = null,
  infrasoundController: InfrasoundController? = null,
  soundInsulationController: SoundInsulationController? = null,
  architecturalAcousticsController: ArchitecturalAcousticsController? = null,
  gasShockWavesController: GasShockWavesController? = null,
  fourierAnalysisController: FourierAnalysisController? = null,
  multiDSuperpositionController: MultiDSuperpositionController? = null,
  nonlinearWavesController: NonlinearWavesController? = null,
  solitonsController: SolitonsController? = null,
  kdvEquationController: KdvEquationController? = null,
  waveTurbulenceController: WaveTurbulenceController? = null,
  coupledWaveSystemsController: CoupledWaveSystemsController? = null,
  emWaveFundamentalsController: EmWaveFundamentalsController? = null,
  seismicWavesController: SeismicWavesController? = null,
  surfaceWavesController: SurfaceWavesController? = null,
  periodicMediaController: PeriodicMediaController? = null,
  phononLatticeController: PhononLatticeController? = null,
  initialMode: OscillationsMode = OscillationsMode.SHM,
  initialWaveSubMode: StringWaveSubMode = StringWaveSubMode.SINGLE_WAVE,
  launchKey: String? = null,
  modifier: Modifier = Modifier,
) {
  var activeMode by rememberSaveable { mutableStateOf(initialMode) }
  var activeWaveSubMode by rememberSaveable { mutableStateOf(initialWaveSubMode) }
  var appliedLaunchKey by rememberSaveable { mutableStateOf<String?>(null) }
  var showModeBrowser by rememberSaveable { mutableStateOf(false) }
  var showInspectorSheet by rememberSaveable { mutableStateOf(false) }
  var activeInspectorTab by rememberSaveable { mutableStateOf(OscillationsInspectorTab.THEORY) }

  LaunchedEffect(launchKey, initialMode, initialWaveSubMode) {
    if (launchKey != null && launchKey != appliedLaunchKey) {
      appliedLaunchKey = launchKey
      activeMode = initialMode
      if (initialMode == OscillationsMode.STRING_WAVES) {
        activeWaveSubMode = initialWaveSubMode
      }
    }
  }

  val colors = LabTokens.colors

  BoxWithConstraints(
    modifier = modifier
      .fillMaxSize()
      .background(colors.canvasBg)
      .testTag("oscillations_screen"),
  ) {
    val isWideLayout = maxWidth >= 720.dp
    val inspectorWidth = (maxWidth * 0.34f).coerceIn(290.dp, 340.dp)

    val openInspector: (OscillationsInspectorTab) -> Unit = { tab ->
      activeInspectorTab = tab
      if (!isWideLayout) {
        showInspectorSheet = true
      }
    }

    Row(modifier = Modifier.fillMaxSize()) {
      Column(
        modifier = Modifier
          .weight(1f)
          .fillMaxHeight()
          .background(colors.canvasBg),
      ) {
        OscillationsWorkspaceHeader(
          activeMode = activeMode,
          onOpenModeBrowser = { showModeBrowser = true },
          onOpenTheory = { openInspector(OscillationsInspectorTab.THEORY) },
          onOpenInspector = { openInspector(OscillationsInspectorTab.CONTROLS) },
          showInspectorAction = !isWideLayout,
        )

        OscillationsQuickModeStrip(
          activeMode = activeMode,
          onSelectMode = { activeMode = it },
          onOpenAllModes = { showModeBrowser = true },
        )

        // Lazily resolve only the active mode's ViewModel so inactive modes never initialize eagerly
        // while preserving ViewModelStoreOwner retention across mode switches.
        Box(
          modifier = Modifier
            .weight(1f)
            .fillMaxWidth(),
        ) {
          when (activeMode) {
            OscillationsMode.SHM -> ShmOscillatorContent(
              controller = controller ?: viewModel<ShmViewModel>().controller,
            )
            OscillationsMode.DAMPED -> DampedOscillatorContent(
              controller = dampedController ?: viewModel<DampedOscillatorViewModel>().controller,
            )
            OscillationsMode.FORCED -> ForcedOscillatorContent(
              controller = forcedController ?: viewModel<ForcedOscillatorViewModel>().controller,
              frequencyResponseController = frequencyResponseController ?: viewModel<FrequencyResponseViewModel>().controller,
            )
            OscillationsMode.COUPLED -> CoupledOscillatorContent(
              controller = coupledController ?: viewModel<CoupledOscillatorViewModel>().controller,
            )
            OscillationsMode.STRING_WAVES -> WaveOscillatorContent(
              controller = waveController ?: viewModel<WaveViewModel>().controller,
              interferenceController = waveInterferenceController ?: viewModel<WaveInterferenceViewModel>().controller,
              standingController = waveStandingController ?: viewModel<WaveStandingModesViewModel>().controller,
              subMode = activeWaveSubMode,
              onSelectSubMode = { activeWaveSubMode = it },
            )
            OscillationsMode.PENDULUM -> SimplePendulumContent(
              controller = pendulumController ?: viewModel<SimplePendulumViewModel>().controller,
            )
            OscillationsMode.PHYSICAL_PENDULUM -> PhysicalPendulumContent(
              controller = physicalPendulumController ?: viewModel<PhysicalPendulumViewModel>().controller,
            )
            OscillationsMode.TORSIONAL_PENDULUM -> TorsionalPendulumContent(
              controller = torsionalPendulumController ?: viewModel<TorsionalPendulumViewModel>().controller,
            )
            OscillationsMode.COUPLED_OSCILLATORS -> CoupledOscillatorsContent(
              controller = coupledOscillatorsController ?: viewModel<CoupledOscillatorsViewModel>().controller,
            )
            OscillationsMode.COUPLED_PENDULUMS -> CoupledPendulumsContent(
              controller = coupledPendulumsController ?: viewModel<CoupledPendulumsViewModel>().controller,
            )
            OscillationsMode.SUPERPOSITION -> OscillationSuperpositionContent(
              controller = superpositionController ?: viewModel<OscillationSuperpositionViewModel>().controller,
            )
            OscillationsMode.BEATS -> BeatsContent(
              controller = beatsController ?: viewModel<BeatsViewModel>().controller,
            )
            OscillationsMode.LISSAJOUS_FIGURES -> LissajousFiguresContent(
              controller = lissajousController ?: viewModel<LissajousFiguresViewModel>().controller,
            )
            OscillationsMode.WAVE_PROPAGATION -> WavePropagationContent(
              controller = wavePropagationController ?: viewModel<WavePropagationViewModel>().controller,
            )
            OscillationsMode.WAVE_TYPES -> WaveTypesContent(
              controller = waveTypesController ?: viewModel<WaveTypesViewModel>().controller,
            )
            OscillationsMode.WAVE_EQUATION -> WaveEquationContent(
              controller = waveEquationController ?: viewModel<WaveEquationViewModel>().controller,
            )
            OscillationsMode.WAVE_DISPLACEMENT_PHASE -> WaveDisplacementPhaseContent(
              controller = wavePhaseController ?: viewModel<WaveDisplacementPhaseViewModel>().controller,
            )
            OscillationsMode.WAVE_ENERGY_POWER -> WaveEnergyPowerContent(
              controller = waveEnergyPowerController ?: viewModel<WaveEnergyPowerViewModel>().controller,
            )
            OscillationsMode.WAVE_INTENSITY -> WaveIntensityContent(
              controller = waveIntensityController ?: viewModel<WaveIntensityViewModel>().controller,
            )
            OscillationsMode.WAVE_SUPERPOSITION -> WaveSuperpositionContent(
              controller = waveSuperpositionController ?: viewModel<WaveSuperpositionViewModel>().controller,
            )
            OscillationsMode.WAVE_REFLECTION -> WaveReflectionContent(
              controller = waveReflectionController ?: viewModel<WaveReflectionViewModel>().controller,
            )
            OscillationsMode.WAVE_TRANSMISSION -> WaveTransmissionContent(
              controller = waveTransmissionController ?: viewModel<WaveTransmissionViewModel>().controller,
            )
            OscillationsMode.WAVE_DIFFRACTION -> WaveDiffractionContent(
              controller = waveDiffractionController ?: viewModel<WaveDiffractionViewModel>().controller,
            )
            OscillationsMode.WAVE_REFRACTION -> WaveRefractionContent(
              controller = waveRefractionController ?: viewModel<WaveRefractionViewModel>().controller,
            )
            OscillationsMode.WAVE_INTERFERENCE -> WaveInterferenceLabContent(
              controller = waveInterferenceLabController ?: viewModel<WaveInterferenceLabViewModel>().controller,
            )
            OscillationsMode.CONSTRUCTIVE_INTERFERENCE -> ConstructiveInterferenceContent(
              controller = constructiveController ?: viewModel<ConstructiveInterferenceViewModel>().controller,
            )
            OscillationsMode.DESTRUCTIVE_INTERFERENCE -> DestructiveInterferenceContent(
              controller = destructiveController ?: viewModel<DestructiveInterferenceViewModel>().controller,
            )
            OscillationsMode.WAVE_POLARIZATION -> WavePolarizationContent(
              controller = wavePolarizationController ?: viewModel<WavePolarizationViewModel>().controller,
            )
            OscillationsMode.NODES_ANTINODES -> NodesAntinodesContent(
              controller = nodesAntinodesController ?: viewModel<NodesAntinodesViewModel>().controller,
            )
            OscillationsMode.NORMAL_MODES -> NormalModesContent(
              controller = normalModesController ?: viewModel<NormalModesViewModel>().controller,
            )
            OscillationsMode.HARMONICS -> HarmonicsContent(
              controller = harmonicsController ?: viewModel<HarmonicsViewModel>().controller,
            )
            OscillationsMode.WAVE_PACKETS -> WavePacketsContent(
              controller = wavePacketsController ?: viewModel<WavePacketsViewModel>().controller,
            )
            OscillationsMode.GROUP_VELOCITY -> GroupVelocityContent(
              controller = groupVelocityController ?: viewModel<GroupVelocityViewModel>().controller,
            )
            OscillationsMode.PHASE_VELOCITY -> PhaseVelocityContent(
              controller = phaseVelocityController ?: viewModel<PhaseVelocityViewModel>().controller,
            )
            OscillationsMode.DISPERSION -> DispersionContent(
              controller = dispersionController ?: viewModel<DispersionViewModel>().controller,
            )
            OscillationsMode.SPEED_OF_SOUND -> SpeedOfSoundContent(
              controller = speedOfSoundController ?: viewModel<SpeedOfSoundViewModel>().controller,
            )
            OscillationsMode.SOUND_INTENSITY -> SoundIntensityContent(
              controller = soundIntensityController ?: viewModel<SoundIntensityViewModel>().controller,
            )
            OscillationsMode.SOUND_PRESSURE -> SoundPressureContent(
              controller = soundPressureController ?: viewModel<SoundPressureViewModel>().controller,
            )
            OscillationsMode.DECIBEL_SCALE -> DecibelScaleContent(
              controller = decibelScaleController ?: viewModel<DecibelScaleViewModel>().controller,
            )
            OscillationsMode.PITCH_FREQUENCY -> PitchFrequencyContent(
              controller = pitchFrequencyController ?: viewModel<PitchFrequencyViewModel>().controller,
            )
            OscillationsMode.TIMBRE_HARMONICS -> TimbreHarmonicsContent(
              controller = timbreHarmonicsController ?: viewModel<TimbreHarmonicsViewModel>().controller,
            )
            OscillationsMode.DOPPLER_EFFECT -> DopplerEffectContent(
              controller = dopplerEffectController ?: viewModel<DopplerEffectViewModel>().controller,
            )
            OscillationsMode.MOVING_SOURCE_DOPPLER -> MovingSourceDopplerContent(
              controller = movingSourceDopplerController ?: viewModel<MovingSourceDopplerViewModel>().controller,
            )
            OscillationsMode.MOVING_OBSERVER_DOPPLER -> MovingObserverDopplerContent(
              controller = movingObserverDopplerController ?: viewModel<MovingObserverDopplerViewModel>().controller,
            )
            OscillationsMode.BOTH_MOVING_DOPPLER -> BothMovingDopplerContent(
              controller = bothMovingDopplerController ?: viewModel<BothMovingDopplerViewModel>().controller,
            )
            OscillationsMode.SONIC_BOOM -> SonicBoomContent(
              controller = sonicBoomController ?: viewModel<SonicBoomViewModel>().controller,
            )
            OscillationsMode.ECHOES -> EchoesContent(
              controller = echoesController ?: viewModel<EchoesViewModel>().controller,
            )
            OscillationsMode.REVERBERATION -> ReverberationContent(
              controller = reverberationController ?: viewModel<ReverberationViewModel>().controller,
            )
            OscillationsMode.AIR_COLUMN_RESONANCE -> AirColumnResonanceContent(
              controller = airColumnResonanceController ?: viewModel<AirColumnResonanceViewModel>().controller,
            )
            OscillationsMode.ORGAN_PIPES -> OrganPipesContent(
              controller = organPipesController ?: viewModel<OrganPipesViewModel>().controller,
            )
            OscillationsMode.MUSICAL_INSTRUMENTS -> MusicalInstrumentsContent(
              controller = musicalInstrumentsController ?: viewModel<MusicalInstrumentsViewModel>().controller,
            )
            OscillationsMode.ULTRASOUND -> UltrasoundContent(
              controller = ultrasoundController ?: viewModel<UltrasoundViewModel>().controller,
            )
            OscillationsMode.INFRASOUND -> InfrasoundContent(
              controller = infrasoundController ?: viewModel<InfrasoundViewModel>().controller,
            )
            OscillationsMode.SOUND_INSULATION -> SoundInsulationContent(
              controller = soundInsulationController ?: viewModel<SoundInsulationViewModel>().controller,
            )
            OscillationsMode.ARCHITECTURAL_ACOUSTICS -> ArchitecturalAcousticsContent(
              controller = architecturalAcousticsController ?: viewModel<ArchitecturalAcousticsViewModel>().controller,
            )
            OscillationsMode.GAS_SHOCK_WAVES -> GasShockWavesContent(
              controller = gasShockWavesController ?: viewModel<GasShockWavesViewModel>().controller,
            )
            OscillationsMode.FOURIER_ANALYSIS -> FourierAnalysisContent(
              controller = fourierAnalysisController ?: viewModel<FourierAnalysisViewModel>().controller,
            )
            OscillationsMode.MULTI_D_SUPERPOSITION -> MultiDSuperpositionContent(
              controller = multiDSuperpositionController ?: viewModel<MultiDSuperpositionViewModel>().controller,
            )
            OscillationsMode.NONLINEAR_WAVES -> NonlinearWavesContent(
              controller = nonlinearWavesController ?: viewModel<NonlinearWavesViewModel>().controller,
            )
            OscillationsMode.SOLITONS -> SolitonsContent(
              controller = solitonsController ?: viewModel<SolitonsViewModel>().controller,
            )
            OscillationsMode.KDV_EQUATION -> KdvEquationContent(
              controller = kdvEquationController ?: viewModel<KdvEquationViewModel>().controller,
            )
            OscillationsMode.WAVE_TURBULENCE -> WaveTurbulenceContent(
              controller = waveTurbulenceController ?: viewModel<WaveTurbulenceViewModel>().controller,
            )
            OscillationsMode.COUPLED_WAVE_SYSTEMS -> CoupledWaveSystemsContent(
              controller = coupledWaveSystemsController ?: viewModel<CoupledWaveSystemsViewModel>().controller,
            )
            OscillationsMode.EM_WAVE_FUNDAMENTALS -> EmWaveFundamentalsContent(
              controller = emWaveFundamentalsController ?: viewModel<EmWaveFundamentalsViewModel>().controller,
            )
            OscillationsMode.SEISMIC_WAVES -> SeismicWavesContent(
              controller = seismicWavesController ?: viewModel<SeismicWavesViewModel>().controller,
            )
            OscillationsMode.SURFACE_WAVES -> SurfaceWavesContent(
              controller = surfaceWavesController ?: viewModel<SurfaceWavesViewModel>().controller,
            )
            OscillationsMode.PERIODIC_MEDIA -> PeriodicMediaContent(
              controller = periodicMediaController ?: viewModel<PeriodicMediaViewModel>().controller,
            )
            OscillationsMode.PHONON_LATTICE -> PhononLatticeContent(
              controller = phononLatticeController ?: viewModel<PhononLatticeViewModel>().controller,
            )
            OscillationsMode.PERIODIC_MOTION,
            OscillationsMode.OSCILLATORY_MOTION,
            OscillationsMode.AMPLITUDE_PERIOD_FREQUENCY,
            OscillationsMode.ANGULAR_FREQUENCY_PHASE,
            OscillationsMode.SHM_DISPLACEMENT,
            OscillationsMode.SHM_VELOCITY,
            OscillationsMode.SHM_ACCELERATION,
            OscillationsMode.SHM_FORCE,
            -> OscillationFundamentalsContent(
              mode = activeMode,
              vm = viewModel<OscillationFundamentalsViewModel>(),
            )
            OscillationsMode.SHM_ENERGY,
            OscillationsMode.MASS_SPRING_SYSTEMS,
            OscillationsMode.VERTICAL_SPRING,
            OscillationsMode.UNDERDAMPED_OSCILLATIONS,
            OscillationsMode.CRITICALLY_DAMPED_MOTION,
            OscillationsMode.OVERDAMPED_MOTION,
            OscillationsMode.LOGARITHMIC_DECREMENT,
            OscillationsMode.QUALITY_FACTOR,
            OscillationsMode.PROGRESSIVE_WAVES,
            -> OscillationSystemsCi14Content(
              mode = activeMode,
              vm = viewModel<OscillationSystemsCi14ViewModel>(),
            )
            OscillationsMode.RESONANCE_CURVES,
            OscillationsMode.FORCED_PHASE_DIFFERENCE,
            OscillationsMode.MECHANICAL_IMPEDANCE,
            OscillationsMode.PARAMETRIC_RESONANCE,
            OscillationsMode.NONLINEAR_OSCILLATIONS,
            OscillationsMode.DUFFING_OSCILLATOR,
            OscillationsMode.CHAOTIC_OSCILLATIONS,
            -> DrivenNonlinearCi14Content(
              mode = activeMode,
              vm = viewModel<DrivenNonlinearCi14ViewModel>(),
            )
            OscillationsMode.WAVE_SPEED,
            OscillationsMode.WAVELENGTH_FREQUENCY,
            -> WaveQuantitiesCi15Content(
              mode = activeMode,
              vm = viewModel<WaveQuantitiesCi15ViewModel>(),
            )
            OscillationsMode.ACOUSTIC_BEATS,
            OscillationsMode.ACOUSTIC_INTERFERENCE,
            OscillationsMode.MECHANICAL_DISPERSION,
            -> AcousticWaveQuantitiesCi16Content(
              mode = activeMode,
              vm = viewModel<AcousticWaveQuantitiesCi16ViewModel>(),
            )
          }
        }
      }

      if (isWideLayout) {
        VerticalDivider(
          thickness = LabTokens.shapes.dividerThickness,
          color = colors.divider,
        )
        OscillationsInspectorPanel(
          activeMode = activeMode,
          activeTab = activeInspectorTab,
          onSelectTab = { activeInspectorTab = it },
          onOpenModeBrowser = { showModeBrowser = true },
          modifier = Modifier
            .width(inspectorWidth)
            .fillMaxHeight(),
        )
      }
    }

    if (showModeBrowser) {
      OscillationsModeBrowserSheet(
        activeMode = activeMode,
        onSelectMode = { activeMode = it },
        onDismiss = { showModeBrowser = false },
      )
    }

    if (!isWideLayout && showInspectorSheet) {
      OscillationsInspectorSheet(
        activeMode = activeMode,
        activeTab = activeInspectorTab,
        onSelectTab = { activeInspectorTab = it },
        onOpenModeBrowser = {
          showInspectorSheet = false
          showModeBrowser = true
        },
        onDismiss = { showInspectorSheet = false },
      )
    }
  }
}

@Composable
private fun ShmOscillatorContent(
  controller: ShmController,
) {
  val uiState by controller.uiState.collectAsStateWithLifecycle()
  val lifecycleOwner = LocalLifecycleOwner.current

  LaunchedEffect(controller) {
    controller.onFrameLoopStarted()
    try {
      while (isActive) {
        withFrameNanos { frameTimeNanos ->
          controller.onAnimationFrame(frameTimeNanos)
        }
      }
    } finally {
      controller.onFrameLoopStopped()
    }
  }

  DisposableEffect(lifecycleOwner, controller) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
        controller.onVisibilityLost()
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose {
      lifecycleOwner.lifecycle.removeObserver(observer)
      controller.onFrameLoopStopped()
    }
  }

  Column(
    modifier = Modifier
      .fillMaxSize()
      .testTag("shm_mode_content"),
  ) {
    Box(
      modifier = Modifier
        .weight(1f)
        .fillMaxWidth(),
      contentAlignment = Alignment.TopCenter,
    ) {
      Column(
        modifier = Modifier
          .widthIn(max = 720.dp)
          .fillMaxWidth()
          .verticalScroll(rememberScrollState())
          .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        ShmOscillatorCard(
          controller = controller,
          amplitudeScaleM = uiState.amplitudeScaleM,
          massKg = uiState.massKg,
        )

        DisplacementTimeGraphCard(
          controller = controller,
          amplitudeScaleM = uiState.amplitudeScaleM,
        )

        ShmMeasurementsCard(
          snapshot = uiState.snapshot,
        )

        ShmParameterControlsCard(
          uiState = uiState,
          onMassChange = { controller.applyParameters(massKg = it) },
          onSpringChange = { controller.applyParameters(springConstantNPerM = it) },
          onInitialDisplacementChange = { controller.applyParameters(initialDisplacementM = it) },
          onInitialVelocityChange = { controller.applyParameters(initialVelocityMPerS = it) },
          onSelectIntegrator = { controller.setIntegrator(it) },
        )
      }
    }

    ShmPlaybackBar(
      playbackState = uiState.playbackState,
      onStart = { controller.start() },
      onPause = { controller.pause() },
      onResume = { controller.resume() },
      onReset = { controller.reset() },
    )
  }
}

@Composable
private fun DampedOscillatorContent(
  controller: DampedOscillatorController,
) {
  val uiState by controller.uiState.collectAsStateWithLifecycle()
  val lifecycleOwner = LocalLifecycleOwner.current

  LaunchedEffect(controller) {
    controller.onFrameLoopStarted()
    try {
      while (isActive) {
        withFrameNanos { frameTimeNanos ->
          controller.onAnimationFrame(frameTimeNanos)
        }
      }
    } finally {
      controller.onFrameLoopStopped()
    }
  }

  DisposableEffect(lifecycleOwner, controller) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
        controller.onVisibilityLost()
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose {
      lifecycleOwner.lifecycle.removeObserver(observer)
      controller.onFrameLoopStopped()
    }
  }

  Column(
    modifier = Modifier
      .fillMaxSize()
      .testTag("damped_mode_content"),
  ) {
    Box(
      modifier = Modifier
        .weight(1f)
        .fillMaxWidth(),
      contentAlignment = Alignment.TopCenter,
    ) {
      Column(
        modifier = Modifier
          .widthIn(max = 720.dp)
          .fillMaxWidth()
          .verticalScroll(rememberScrollState())
          .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        DampedRegimeCard(
          regime = uiState.snapshot.regime,
          dampingRatio = uiState.snapshot.dampingRatio,
        )

        DampedOscillatorCard(
          controller = controller,
          amplitudeScaleM = uiState.amplitudeScaleM,
          massKg = uiState.massKg,
          regime = uiState.snapshot.regime,
        )

        DampedDisplacementTimeGraphCard(
          controller = controller,
          amplitudeScaleM = uiState.amplitudeScaleM,
          regime = uiState.snapshot.regime,
        )

        DampedMeasurementsCard(
          snapshot = uiState.snapshot,
          dampedPeriodSeconds = uiState.dampedPeriodSeconds,
        )

        DampedParameterControlsCard(
          uiState = uiState,
          onMassChange = { controller.applyParameters(massKg = it) },
          onSpringChange = { controller.applyParameters(springConstantNPerM = it) },
          onDampingChange = { controller.applyParameters(dampingCoefficient = it) },
          onInitialDisplacementChange = { controller.applyParameters(initialDisplacementM = it) },
          onInitialVelocityChange = { controller.applyParameters(initialVelocityMPerS = it) },
        )
      }
    }

    ShmPlaybackBar(
      playbackState = uiState.playbackState,
      onStart = { controller.start() },
      onPause = { controller.pause() },
      onResume = { controller.resume() },
      onReset = { controller.reset() },
    )
  }
}

@Composable
private fun ForcedOscillatorContent(
  controller: ForcedOscillatorController,
  frequencyResponseController: FrequencyResponseController,
) {
  val uiState by controller.uiState.collectAsStateWithLifecycle()
  val freqState by frequencyResponseController.uiState.collectAsStateWithLifecycle()
  val lifecycleOwner = LocalLifecycleOwner.current

  LaunchedEffect(
    uiState.massKg,
    uiState.springConstantNPerM,
    uiState.dampingCoefficient,
    uiState.forceAmplitudeN,
    uiState.drivingAngularFrequencyRadS,
  ) {
    frequencyResponseController.syncSourceParameters(
      dampedParameters = controller.engine.parameters.dampedParameters,
      forceAmplitudeN = uiState.forceAmplitudeN,
      drivingAngularFrequencyRadS = uiState.drivingAngularFrequencyRadS,
    )
  }

  LaunchedEffect(controller) {
    controller.onFrameLoopStarted()
    try {
      while (isActive) {
        withFrameNanos { frameTimeNanos ->
          controller.onAnimationFrame(frameTimeNanos)
        }
      }
    } finally {
      controller.onFrameLoopStopped()
    }
  }

  DisposableEffect(lifecycleOwner, controller) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
        controller.onVisibilityLost()
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose {
      lifecycleOwner.lifecycle.removeObserver(observer)
      controller.onFrameLoopStopped()
    }
  }

  Column(
    modifier = Modifier
      .fillMaxSize()
      .testTag("forced_mode_content"),
  ) {
    Box(
      modifier = Modifier
        .weight(1f)
        .fillMaxWidth(),
      contentAlignment = Alignment.TopCenter,
    ) {
      Column(
        modifier = Modifier
          .widthIn(max = 720.dp)
          .fillMaxWidth()
          .verticalScroll(rememberScrollState())
          .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        ForcedStatusBannerCard(
          snapshot = uiState.snapshot,
          dampingCoefficient = uiState.dampingCoefficient,
          forceAmplitudeN = uiState.forceAmplitudeN,
        )

        ForcedOscillatorCard(
          controller = controller,
          amplitudeScaleM = uiState.amplitudeScaleM,
          massKg = uiState.massKg,
          instantaneousForceN = uiState.snapshot.drivingForce,
        )

        ForcedDisplacementTimeGraphCard(
          controller = controller,
          amplitudeScaleM = uiState.amplitudeScaleM,
          steadyStateResponse = uiState.snapshot.steadyStateResponse,
          showSteadyStateReference = uiState.showSteadyStateReference,
          onToggleSteadyStateReference = { controller.setShowSteadyStateReference(it) },
        )

        ForcedMeasurementsCard(
          snapshot = uiState.snapshot,
          forceAmplitudeN = uiState.forceAmplitudeN,
        )

        ForcedParameterControlsCard(
          uiState = uiState,
          onMassChange = { controller.applyParameters(massKg = it) },
          onSpringChange = { controller.applyParameters(springConstantNPerM = it) },
          onDampingChange = { controller.applyParameters(dampingCoefficient = it) },
          onForceAmplitudeChange = { controller.applyParameters(forceAmplitudeN = it) },
          onDrivingFrequencyChange = { controller.applyParameters(drivingAngularFrequencyRadS = it) },
          onDrivingPhaseChange = { controller.applyParameters(drivingPhaseRad = it) },
          onInitialDisplacementChange = { controller.applyParameters(initialDisplacementM = it) },
          onInitialVelocityChange = { controller.applyParameters(initialVelocityMPerS = it) },
        )

        FrequencyResponsePanelCard(
          uiState = freqState,
          onToggleExpanded = { frequencyResponseController.toggleExpanded() },
          onMinFrequencyChange = { frequencyResponseController.onMinFrequencyChanged(it) },
          onMaxFrequencyChange = { frequencyResponseController.onMaxFrequencyChanged(it) },
          onSampleCountChange = { frequencyResponseController.onSampleCountChanged(it) },
          onSpacingChange = { frequencyResponseController.onSpacingChanged(it) },
          onAnalyze = { frequencyResponseController.analyze() },
        )
      }
    }

    ShmPlaybackBar(
      playbackState = uiState.playbackState,
      onStart = { controller.start() },
      onPause = { controller.pause() },
      onResume = { controller.resume() },
      onReset = { controller.reset() },
    )
  }
}

@Composable
private fun CoupledOscillatorContent(
  controller: CoupledOscillatorController,
) {
  val uiState by controller.uiState.collectAsStateWithLifecycle()
  val lifecycleOwner = LocalLifecycleOwner.current

  LaunchedEffect(controller) {
    controller.onFrameLoopStarted()
    try {
      while (isActive) {
        withFrameNanos { frameTimeNanos ->
          controller.onAnimationFrame(frameTimeNanos)
        }
      }
    } finally {
      controller.onFrameLoopStopped()
    }
  }

  DisposableEffect(lifecycleOwner, controller) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
        controller.onVisibilityLost()
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose {
      lifecycleOwner.lifecycle.removeObserver(observer)
      controller.onFrameLoopStopped()
    }
  }

  Column(
    modifier = Modifier
      .fillMaxSize()
      .testTag("coupled_mode_content"),
  ) {
    Box(
      modifier = Modifier
        .weight(1f)
        .fillMaxWidth(),
      contentAlignment = Alignment.TopCenter,
    ) {
      Column(
        modifier = Modifier
          .widthIn(max = 720.dp)
          .fillMaxWidth()
          .verticalScroll(rememberScrollState())
          .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        CoupledOscillatorCard(
          controller = controller,
          amplitudeScaleM = uiState.amplitudeScaleM,
          mass1Kg = uiState.mass1Kg,
          mass2Kg = uiState.mass2Kg,
          spring1NPerM = uiState.spring1NPerM,
          spring2NPerM = uiState.spring2NPerM,
          couplingNPerM = uiState.couplingNPerM,
        )

        CoupledDisplacementTimeGraphCard(
          controller = controller,
          amplitudeScaleM = uiState.amplitudeScaleM,
        )

        CoupledEnergyExchangeCard(
          energy = uiState.snapshot.energy,
          initialTotalEnergy = uiState.snapshot.initialTotalEnergy,
        )

        NormalModeAnalysisPanel(
          normalModes = uiState.normalModes,
          couplingNPerM = uiState.couplingNPerM,
          excitationMode = uiState.excitationMode,
          modeExcitationAmplitudeM = uiState.modeExcitationAmplitudeM,
          isExpanded = uiState.isNormalModesExpanded,
          onToggleExpanded = { controller.toggleNormalModesExpanded() },
          onModeAmplitudeChange = { controller.setModeExcitationAmplitude(it) },
          onInitMode1 = { controller.initializeInMode(1) },
          onInitMode2 = { controller.initializeInMode(2) },
          onInitGeneral = { controller.restoreGeneralInitialConditions() },
        )

        CoupledMeasurementsCard(
          snapshot = uiState.snapshot,
          excitationMode = uiState.excitationMode,
        )

        CoupledParameterControlsCard(
          uiState = uiState,
          onMass1Change = { controller.applyParameters(mass1Kg = it) },
          onMass2Change = { controller.applyParameters(mass2Kg = it) },
          onSpring1Change = { controller.applyParameters(spring1NPerM = it) },
          onSpring2Change = { controller.applyParameters(spring2NPerM = it) },
          onCouplingChange = { controller.applyParameters(couplingNPerM = it) },
          onX1Change = { controller.applyParameters(initialDisplacement1M = it) },
          onX2Change = { controller.applyParameters(initialDisplacement2M = it) },
          onV1Change = { controller.applyParameters(initialVelocity1MPerS = it) },
          onV2Change = { controller.applyParameters(initialVelocity2MPerS = it) },
        )
      }
    }

    ShmPlaybackBar(
      playbackState = uiState.playbackState,
      onStart = { controller.start() },
      onPause = { controller.pause() },
      onResume = { controller.resume() },
      onReset = { controller.reset() },
    )
  }
}

@Composable
private fun WaveOscillatorContent(
  controller: WaveController,
  interferenceController: WaveInterferenceController,
  standingController: WaveStandingModesController,
  subMode: StringWaveSubMode,
  onSelectSubMode: (StringWaveSubMode) -> Unit,
) {

  Column(
    modifier = Modifier
      .fillMaxSize()
      .testTag("wave_mode_content"),
  ) {
    val wavesAccent = LabTokens.colors.branches.accentFor(LabBranchId.OSCILLATIONS_WAVES)
    Surface(
      color = LabTokens.colors.surface,
      modifier = Modifier
        .fillMaxWidth()
        .testTag("wave_submode_selector"),
    ) {
      Column(modifier = Modifier.fillMaxWidth()) {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = LabTokens.spacing.xs, vertical = LabTokens.spacing.xxs),
          horizontalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs),
        ) {
          LabPresetChip(
            label = stringResource(R.string.wave_submode_single),
            selected = subMode == StringWaveSubMode.SINGLE_WAVE,
            accentColor = wavesAccent,
            onClick = { onSelectSubMode(StringWaveSubMode.SINGLE_WAVE) },
            testTag = "wave_submode_single_tab",
            modifier = Modifier.weight(1f),
          )
          LabPresetChip(
            label = stringResource(R.string.wave_submode_interference),
            selected = subMode == StringWaveSubMode.INTERFERENCE,
            accentColor = wavesAccent,
            onClick = { onSelectSubMode(StringWaveSubMode.INTERFERENCE) },
            testTag = "wave_submode_interference_tab",
            modifier = Modifier.weight(1f),
          )
          LabPresetChip(
            label = stringResource(R.string.wave_submode_standing),
            selected = subMode == StringWaveSubMode.STANDING_WAVES,
            accentColor = wavesAccent,
            onClick = { onSelectSubMode(StringWaveSubMode.STANDING_WAVES) },
            testTag = "wave_submode_standing_tab",
            modifier = Modifier.weight(1f),
          )
        }
        HorizontalDivider(
          thickness = LabTokens.shapes.dividerThickness,
          color = LabTokens.colors.divider,
        )
      }
    }

    Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
      when (subMode) {
        StringWaveSubMode.SINGLE_WAVE -> SingleWaveSubContent(controller = controller)
        StringWaveSubMode.INTERFERENCE -> WaveInterferenceSubContent(controller = interferenceController)
        StringWaveSubMode.STANDING_WAVES -> WaveStandingSubContent(controller = standingController)
      }
    }
  }
}

@Composable
private fun SingleWaveSubContent(
  controller: WaveController,
) {
  val uiState by controller.uiState.collectAsStateWithLifecycle()
  val energyUiState by controller.energyTracker.uiState.collectAsStateWithLifecycle()
  val lifecycleOwner = LocalLifecycleOwner.current

  LaunchedEffect(controller) {
    controller.onFrameLoopStarted()
    try {
      while (isActive) {
        withFrameNanos { frameTimeNanos ->
          controller.onAnimationFrame(frameTimeNanos)
        }
      }
    } finally {
      controller.onFrameLoopStopped()
    }
  }

  DisposableEffect(lifecycleOwner, controller) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
        controller.onVisibilityLost()
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose {
      lifecycleOwner.lifecycle.removeObserver(observer)
      controller.onFrameLoopStopped()
    }
  }

  Column(
    modifier = Modifier
      .fillMaxSize()
      .testTag("wave_single_content"),
  ) {
    Box(
      modifier = Modifier
        .weight(1f)
        .fillMaxWidth(),
      contentAlignment = Alignment.TopCenter,
    ) {
      Column(
        modifier = Modifier
          .widthIn(max = 720.dp)
          .fillMaxWidth()
          .verticalScroll(rememberScrollState())
          .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        WaveStringCanvasCard(
          controller = controller,
          lengthMeters = uiState.lengthMeters,
          waveSpeed = uiState.waveSpeed,
          simulationTime = uiState.simulationTime,
          effectiveHalfScaleMeters = uiState.effectiveHalfScaleMeters,
          effectiveGainFactor = uiState.effectiveGainFactor,
          probeIndex = uiState.probeIndex,
          boundaryConditions = uiState.boundaryConditions,
        )

        WaveProbeGraphCard(
          controller = controller,
          probeIndex = uiState.probeIndex,
          gridPointCount = uiState.gridPointCount,
          probePositionMeters = uiState.probePositionMeters,
          probeDisplacementMeters = uiState.probeDisplacementMeters,
          effectiveHalfScaleMeters = uiState.effectiveHalfScaleMeters,
          onProbeFractionChange = { controller.setProbeNormalizedPosition(it) },
        )

        WaveBoundarySelectorCard(
          uiState = uiState,
          onSelectLeft = { controller.setLeftEndCondition(it) },
          onSelectRight = { controller.setRightEndCondition(it) },
        )

        WaveProfileSelectorCard(
          uiState = uiState,
          onSelectProfile = { controller.selectProfile(it) },
          onAmplitudeChange = { controller.applyParameters(amplitudeM = it) },
          onCenterFractionChange = { controller.applyParameters(centerFraction = it) },
          onWidthChange = { controller.applyParameters(widthM = it) },
          onModeNumberChange = { controller.applyParameters(nextModeNumber = it) },
        )

        WaveParameterControlsCard(
          uiState = uiState,
          onLengthChange = { controller.applyParameters(lengthMeters = it) },
          onTensionChange = { controller.applyParameters(tensionNewtons = it) },
          onDensityChange = { controller.applyParameters(linearDensityKgPerM = it) },
          onGridPointCountChange = { controller.applyParameters(gridPointCount = it) },
          onVisualGainChange = { controller.setVisualGain(it) },
          onAutoScaleToggle = { controller.setAutoVisualScale(it) },
        )

        WaveMeasurementsCard(uiState = uiState)

        WaveEnergyAnalysisPanelCard(
          tracker = controller.energyTracker,
          uiState = energyUiState,
          canvasTick = controller.canvasTick,
          tagPrefix = "single",
          onToggleExpanded = { controller.energyTracker.toggleExpanded() },
          onProbeFractionChange = { controller.setEnergyProbeNormalizedPosition(it) },
          onWindowSecondsChange = { controller.energyTracker.setObservationWindowSeconds(it) },
          onResetPowerMeasurement = { controller.energyTracker.resetPowerMeasurement(controller.engine.simulationTime) },
        )
      }
    }

    ShmPlaybackBar(
      playbackState = uiState.playbackState,
      onStart = { controller.start() },
      onPause = { controller.pause() },
      onResume = { controller.resume() },
      onReset = { controller.reset() },
    )
  }
}

@Composable
private fun WaveInterferenceSubContent(
  controller: WaveInterferenceController,
) {
  val uiState by controller.uiState.collectAsStateWithLifecycle()
  val energyUiState by controller.energyTracker.uiState.collectAsStateWithLifecycle()
  val lifecycleOwner = LocalLifecycleOwner.current

  LaunchedEffect(controller) {
    controller.onFrameLoopStarted()
    try {
      while (isActive) {
        withFrameNanos { frameTimeNanos ->
          controller.onAnimationFrame(frameTimeNanos)
        }
      }
    } finally {
      controller.onFrameLoopStopped()
    }
  }

  DisposableEffect(lifecycleOwner, controller) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
        controller.onVisibilityLost()
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose {
      lifecycleOwner.lifecycle.removeObserver(observer)
      controller.onFrameLoopStopped()
    }
  }

  Column(
    modifier = Modifier
      .fillMaxSize()
      .testTag("wave_interference_content"),
  ) {
    Box(
      modifier = Modifier
        .weight(1f)
        .fillMaxWidth(),
      contentAlignment = Alignment.TopCenter,
    ) {
      Column(
        modifier = Modifier
          .widthIn(max = 720.dp)
          .fillMaxWidth()
          .verticalScroll(rememberScrollState())
          .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        WaveInterferenceCanvasCard(
          controller = controller,
          uiState = uiState,
        )

        WaveInterferencePresetsCard(
          activePreset = uiState.preset,
          numericalWarning = uiState.numericalWarning,
          errorMessage = uiState.errorMessage,
          onSelectPreset = { controller.selectPreset(it) },
        )

        WaveInterferencePulsesCard(
          uiState = uiState,
          onComponentCountChange = { controller.setComponentCount(it) },
          onUpdatePulse = { idx, amp, centerFrac, width, dir ->
            controller.updatePulse(
              index = idx,
              signedAmplitudeMeters = amp,
              centerFraction = centerFrac,
              widthMeters = width,
              direction = dir,
            )
          },
        )

        WaveInterferenceSpatialGraphCard(
          controller = controller,
          uiState = uiState,
        )

        WaveBoundarySelectorCard(
          boundaryConditions = uiState.boundaryConditions,
          onSelectLeft = { controller.setLeftEndCondition(it) },
          onSelectRight = { controller.setRightEndCondition(it) },
        )

        WaveInterferenceParametersCard(
          uiState = uiState,
          onLengthChange = { controller.applyParameters(lengthMeters = it) },
          onTensionChange = { controller.applyParameters(tensionNewtons = it) },
          onDensityChange = { controller.applyParameters(linearDensityKgPerM = it) },
          onGridPointCountChange = { controller.applyParameters(gridPointCount = it) },
          onVisualGainChange = { controller.setVisualGain(it) },
          onAutoScaleToggle = { controller.setAutoVisualScale(it) },
        )

        WaveInterferenceMeasurementsCard(uiState = uiState)

        WaveEnergyAnalysisPanelCard(
          tracker = controller.energyTracker,
          uiState = energyUiState,
          canvasTick = controller.canvasTick,
          tagPrefix = "interference",
          onToggleExpanded = { controller.energyTracker.toggleExpanded() },
          onProbeFractionChange = { controller.setEnergyProbeNormalizedPosition(it) },
          onWindowSecondsChange = { controller.energyTracker.setObservationWindowSeconds(it) },
          onResetPowerMeasurement = { controller.energyTracker.resetPowerMeasurement(controller.engine.simulationTime) },
        )
      }
    }

    ShmPlaybackBar(
      playbackState = uiState.playbackState,
      onStart = { controller.start() },
      onPause = { controller.pause() },
      onResume = { controller.resume() },
      onReset = { controller.reset() },
    )
  }
}

@Composable
private fun WaveStandingSubContent(
  controller: WaveStandingModesController,
) {
  val uiState by controller.uiState.collectAsStateWithLifecycle()
  val energyUiState by controller.energyTracker.uiState.collectAsStateWithLifecycle()
  val lifecycleOwner = LocalLifecycleOwner.current

  LaunchedEffect(controller) {
    controller.onFrameLoopStarted()
    try {
      while (isActive) {
        withFrameNanos { frameTimeNanos ->
          controller.onAnimationFrame(frameTimeNanos)
        }
      }
    } finally {
      controller.onFrameLoopStopped()
    }
  }

  DisposableEffect(lifecycleOwner, controller) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
        controller.onVisibilityLost()
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose {
      lifecycleOwner.lifecycle.removeObserver(observer)
      controller.onFrameLoopStopped()
    }
  }

  Column(
    modifier = Modifier
      .fillMaxSize()
      .testTag("wave_standing_content"),
  ) {
    Box(
      modifier = Modifier
        .weight(1f)
        .fillMaxWidth(),
      contentAlignment = Alignment.TopCenter,
    ) {
      Column(
        modifier = Modifier
          .widthIn(max = 720.dp)
          .fillMaxWidth()
          .verticalScroll(rememberScrollState())
          .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        WaveStandingModeCanvasCard(
          controller = controller,
          uiState = uiState,
        )

        WavePureModeControlsCard(
          uiState = uiState,
          onSelectMode = { controller.selectMode(it) },
          onAmplitudeChange = { controller.setDisplacementAmplitude(it) },
          onInitialVelocityChange = { controller.setInitialModalVelocity(it) },
          onInitializeMode = { controller.initializeMode() },
        )

        WaveHarmonicSpectrumCard(
          uiState = uiState,
          onAnalyzeCurrentWave = { controller.analyzeCurrentWave() },
          onSelectMode = { controller.selectMode(it) },
        )

        WaveBoundarySelectorCard(
          boundaryConditions = uiState.boundaryConditions,
          onSelectLeft = { controller.setLeftEndCondition(it) },
          onSelectRight = { controller.setRightEndCondition(it) },
        )

        WaveStandingParametersCard(
          uiState = uiState,
          onLengthChange = { controller.applyParameters(lengthMeters = it) },
          onTensionChange = { controller.applyParameters(tensionNewtons = it) },
          onDensityChange = { controller.applyParameters(linearDensityKgPerM = it) },
          onGridPointCountChange = { controller.applyParameters(gridPointCount = it) },
          onVisualGainChange = { controller.setVisualGain(it) },
          onAutoScaleToggle = { controller.setAutoVisualScale(it) },
        )

        WaveStandingMeasurementsCard(uiState = uiState)

        WaveEnergyAnalysisPanelCard(
          tracker = controller.energyTracker,
          uiState = energyUiState,
          canvasTick = controller.canvasTick,
          tagPrefix = "standing",
          onToggleExpanded = { controller.energyTracker.toggleExpanded() },
          onProbeFractionChange = { controller.setEnergyProbeNormalizedPosition(it) },
          onWindowSecondsChange = { controller.energyTracker.setObservationWindowSeconds(it) },
          onResetPowerMeasurement = { controller.energyTracker.resetPowerMeasurement(controller.engine.simulationTime) },
        )
      }
    }

    ShmPlaybackBar(
      playbackState = uiState.playbackState,
      onStart = { controller.start() },
      onPause = { controller.pause() },
      onResume = { controller.resume() },
      onReset = { controller.reset() },
    )
  }
}

@Composable
private fun SimplePendulumContent(
  controller: SimplePendulumController,
) {
  val uiState by controller.uiState.collectAsStateWithLifecycle()
  val lifecycleOwner = LocalLifecycleOwner.current

  LaunchedEffect(controller) {
    controller.onFrameLoopStarted()
    try {
      while (isActive) {
        withFrameNanos { frameTimeNanos ->
          controller.onAnimationFrame(frameTimeNanos)
        }
      }
    } finally {
      controller.onFrameLoopStopped()
    }
  }

  DisposableEffect(lifecycleOwner, controller) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
        controller.onVisibilityLost()
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose {
      lifecycleOwner.lifecycle.removeObserver(observer)
      controller.onFrameLoopStopped()
    }
  }

  Column(
    modifier = Modifier
      .fillMaxSize()
      .testTag("pendulum_mode_content"),
  ) {
    Box(
      modifier = Modifier
        .weight(1f)
        .fillMaxWidth(),
      contentAlignment = Alignment.TopCenter,
    ) {
      Column(
        modifier = Modifier
          .widthIn(max = 720.dp)
          .fillMaxWidth()
          .verticalScroll(rememberScrollState())
          .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        SimplePendulumCanvasCard(
          controller = controller,
          lengthM = uiState.lengthM,
          massKg = uiState.massKg,
          initialAngleDeg = uiState.initialAngleDeg,
          showShmGhost = uiState.showShmGhost,
        )

        if (uiState.showPhaseTrail) {
          SimplePendulumPhaseSpaceCard(controller = controller)
        }

        SimplePendulumPeriodComparisonCard(periodEstimate = uiState.snapshot.periodEstimate)

        SimplePendulumMeasurementsCard(snapshot = uiState.snapshot)

        SimplePendulumParameterControlsCard(
          uiState = uiState,
          onLengthChange = { controller.applyParameters(lengthM = it) },
          onGravityChange = { controller.applyParameters(gravityMPerS2 = it) },
          onMassChange = { controller.applyParameters(massKg = it) },
          onInitialAngleDegChange = { controller.applyParameters(initialAngleDeg = it) },
          onSelectGravityPreset = { controller.applyGravityPreset(it) },
          onToggleShmGhost = { controller.setShowShmGhost(it) },
          onTogglePhaseTrail = { controller.setShowPhaseTrail(it) },
        )

        SimplePendulumEquationsCard(
          expanded = uiState.isEquationsExpanded,
          onToggleExpanded = { controller.toggleEquationsExpanded() },
        )
      }
    }

    ShmPlaybackBar(
      playbackState = uiState.playbackState,
      onStart = { controller.start() },
      onPause = { controller.pause() },
      onResume = { controller.resume() },
      onReset = { controller.reset() },
    )
  }
}

@Composable
private fun PhysicalPendulumContent(
  controller: PhysicalPendulumController,
) {
  val uiState by controller.uiState.collectAsStateWithLifecycle()
  val lifecycleOwner = LocalLifecycleOwner.current

  LaunchedEffect(controller) {
    controller.onFrameLoopStarted()
    try {
      while (isActive) {
        withFrameNanos { frameTimeNanos ->
          controller.onAnimationFrame(frameTimeNanos)
        }
      }
    } finally {
      controller.onFrameLoopStopped()
    }
  }

  DisposableEffect(lifecycleOwner, controller) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
        controller.onVisibilityLost()
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose {
      lifecycleOwner.lifecycle.removeObserver(observer)
      controller.onFrameLoopStopped()
    }
  }

  Column(
    modifier = Modifier
      .fillMaxSize()
      .testTag("physical_pendulum_mode_content"),
  ) {
    Box(
      modifier = Modifier
        .weight(1f)
        .fillMaxWidth(),
      contentAlignment = Alignment.TopCenter,
    ) {
      Column(
        modifier = Modifier
          .widthIn(max = 720.dp)
          .fillMaxWidth()
          .verticalScroll(rememberScrollState())
          .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        PhysicalPendulumCanvasCard(
          controller = controller,
          bodyShape = uiState.bodyShape,
          comDistanceM = uiState.comDistanceM,
          equivalentLengthM = uiState.snapshot.equivalentLengthM,
          initialAngleDeg = uiState.initialAngleDeg,
          showShmGhost = uiState.showShmGhost,
        )

        if (uiState.showPhaseTrail) {
          PhysicalPendulumPhaseSpaceCard(controller = controller)
        }

        SimplePendulumPeriodComparisonCard(periodEstimate = uiState.snapshot.periodEstimate)

        PhysicalPendulumMeasurementsCard(snapshot = uiState.snapshot)

        PhysicalPendulumParameterControlsCard(
          uiState = uiState,
          onSelectBodyPreset = { controller.applyBodyPreset(it) },
          onMassChange = { controller.applyParameters(massKg = it) },
          onComDistanceChange = { controller.applyParameters(comDistanceM = it) },
          onMomentOfInertiaChange = { controller.applyParameters(momentOfInertiaKgM2 = it) },
          onSelectGravityPreset = { controller.applyGravityPreset(it) },
          onInitialAngleDegChange = { controller.applyParameters(initialAngleDeg = it) },
          onToggleShmGhost = { controller.setShowShmGhost(it) },
          onTogglePhaseTrail = { controller.setShowPhaseTrail(it) },
        )

        PhysicalPendulumEquationsCard(
          expanded = uiState.isEquationsExpanded,
          onToggleExpanded = { controller.toggleEquationsExpanded() },
        )
      }
    }

    ShmPlaybackBar(
      playbackState = uiState.playbackState,
      onStart = { controller.start() },
      onPause = { controller.pause() },
      onResume = { controller.resume() },
      onReset = { controller.reset() },
    )
  }
}

@Composable
private fun TorsionalPendulumContent(
  controller: TorsionalPendulumController,
) {
  val uiState by controller.uiState.collectAsStateWithLifecycle()
  val lifecycleOwner = LocalLifecycleOwner.current

  LaunchedEffect(controller) {
    controller.onFrameLoopStarted()
    try {
      while (isActive) {
        withFrameNanos { frameTimeNanos ->
          controller.onAnimationFrame(frameTimeNanos)
        }
      }
    } finally {
      controller.onFrameLoopStopped()
    }
  }

  DisposableEffect(lifecycleOwner, controller) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
        controller.onVisibilityLost()
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose {
      lifecycleOwner.lifecycle.removeObserver(observer)
      controller.onFrameLoopStopped()
    }
  }

  Column(
    modifier = Modifier
      .fillMaxSize()
      .testTag("torsional_pendulum_mode_content"),
  ) {
    Box(
      modifier = Modifier
        .weight(1f)
        .fillMaxWidth(),
      contentAlignment = Alignment.TopCenter,
    ) {
      Column(
        modifier = Modifier
          .widthIn(max = 720.dp)
          .fillMaxWidth()
          .verticalScroll(rememberScrollState())
          .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        TorsionalPendulumCanvasCard(
          controller = controller,
          bodyShape = uiState.bodyShape,
          momentOfInertiaKgM2 = uiState.momentOfInertiaKgM2,
          torsionalConstantNmPerRad = uiState.torsionalConstantNmPerRad,
          showRotationTrail = uiState.showRotationTrail,
        )

        if (uiState.showTimePlots) {
          TorsionalTimePlotCard(controller = controller)
        }

        TorsionalPendulumMeasurementsCard(snapshot = uiState.snapshot)

        TorsionalPendulumParameterControlsCard(
          uiState = uiState,
          onSelectPreset = { controller.applyBodyPreset(it) },
          onInertiaChange = { controller.applyParameters(momentOfInertiaKgM2 = it) },
          onKappaChange = { controller.applyParameters(torsionalConstantNmPerRad = it) },
          onInitialAngleDegChange = { controller.applyParameters(initialAngleDeg = it) },
          onInitialOmegaChange = { controller.applyParameters(initialAngularVelocityRadPerS = it) },
          onToggleTrail = { controller.setShowRotationTrail(it) },
          onTogglePlots = { controller.setShowTimePlots(it) },
        )

        TorsionalPendulumEquationsCard(
          expanded = uiState.isEquationsExpanded,
          onToggleExpanded = { controller.toggleEquationsExpanded() },
        )
      }
    }

    ShmPlaybackBar(
      playbackState = uiState.playbackState,
      onStart = { controller.start() },
      onPause = { controller.pause() },
      onResume = { controller.resume() },
      onReset = { controller.reset() },
    )
  }
}

@Composable
private fun CoupledOscillatorsContent(
  controller: CoupledOscillatorsController,
) {
  val uiState by controller.uiState.collectAsStateWithLifecycle()
  val lifecycleOwner = LocalLifecycleOwner.current

  LaunchedEffect(controller) {
    controller.onFrameLoopStarted()
    try {
      while (isActive) {
        withFrameNanos { frameTimeNanos ->
          controller.onAnimationFrame(frameTimeNanos)
        }
      }
    } finally {
      controller.onFrameLoopStopped()
    }
  }

  DisposableEffect(lifecycleOwner, controller) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
        controller.onVisibilityLost()
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose {
      lifecycleOwner.lifecycle.removeObserver(observer)
      controller.onFrameLoopStopped()
    }
  }

  Column(
    modifier = Modifier
      .fillMaxSize()
      .testTag("w16_coupled_mode_content"),
  ) {
    Box(
      modifier = Modifier
        .weight(1f)
        .fillMaxWidth(),
      contentAlignment = Alignment.TopCenter,
    ) {
      Column(
        modifier = Modifier
          .widthIn(max = 720.dp)
          .fillMaxWidth()
          .verticalScroll(rememberScrollState())
          .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        CoupledOscillatorsCanvasCard(
          controller = controller,
          amplitudeScaleM = uiState.amplitudeScaleM,
          mass1Kg = uiState.mass1Kg,
          mass2Kg = uiState.mass2Kg,
          showModeOverlay = uiState.showModeOverlay,
        )

        CoupledOscillatorsGraphCard(
          controller = controller,
          amplitudeScaleM = uiState.amplitudeScaleM,
        )

        CoupledOscillatorsModeSummaryCard(
          eigenSolution = uiState.snapshot.eigenSolution,
        )

        CoupledOscillatorsMeasurementsCard(snapshot = uiState.snapshot)

        CoupledOscillatorsParameterControlsCard(
          uiState = uiState,
          onSelectPreset = { controller.applyPreset(it) },
          onMass1Change = { controller.applyParameters(mass1Kg = it) },
          onMass2Change = { controller.applyParameters(mass2Kg = it) },
          onSpring1Change = { controller.applyParameters(spring1NPerM = it) },
          onSpring2Change = { controller.applyParameters(spring2NPerM = it) },
          onSpring3Change = { controller.applyParameters(spring3NPerM = it) },
          onX1Change = { controller.applyParameters(initialX1M = it) },
          onX2Change = { controller.applyParameters(initialX2M = it) },
          onV1Change = { controller.applyParameters(initialV1MPerS = it) },
          onV2Change = { controller.applyParameters(initialV2MPerS = it) },
          onToggleModeOverlay = { controller.setShowModeOverlay(it) },
        )

        CoupledOscillatorsEquationsCard(
          expanded = uiState.isEquationsExpanded,
          onToggleExpanded = { controller.toggleEquationsExpanded() },
        )
      }
    }

    ShmPlaybackBar(
      playbackState = uiState.playbackState,
      onStart = { controller.start() },
      onPause = { controller.pause() },
      onResume = { controller.resume() },
      onReset = { controller.reset() },
    )
  }
}

@Composable
private fun CoupledPendulumsContent(
  controller: CoupledPendulumsController,
) {
  val uiState by controller.uiState.collectAsStateWithLifecycle()
  val lifecycleOwner = LocalLifecycleOwner.current

  LaunchedEffect(controller) {
    controller.onFrameLoopStarted()
    try {
      while (isActive) {
        withFrameNanos { frameTimeNanos ->
          controller.onAnimationFrame(frameTimeNanos)
        }
      }
    } finally {
      controller.onFrameLoopStopped()
    }
  }

  DisposableEffect(lifecycleOwner, controller) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
        controller.onVisibilityLost()
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose {
      lifecycleOwner.lifecycle.removeObserver(observer)
      controller.onFrameLoopStopped()
    }
  }

  Column(
    modifier = Modifier
      .fillMaxSize()
      .testTag("w17_coupled_pendulums_mode_content"),
  ) {
    Box(
      modifier = Modifier
        .weight(1f)
        .fillMaxWidth(),
      contentAlignment = Alignment.TopCenter,
    ) {
      Column(
        modifier = Modifier
          .widthIn(max = 720.dp)
          .fillMaxWidth()
          .verticalScroll(rememberScrollState())
          .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        CoupledPendulumsCanvasCard(
          controller = controller,
          mass1Kg = uiState.mass1Kg,
          mass2Kg = uiState.mass2Kg,
          length1M = uiState.length1M,
          length2M = uiState.length2M,
          couplingSpringNPerM = uiState.couplingSpringNPerM,
          showModeOverlay = uiState.showModeOverlay,
        )

        CoupledPendulumsGraphCard(
          controller = controller,
          angleScaleRad = uiState.angleScaleRad,
        )

        CoupledPendulumsModeSummaryCard(
          eigenSolution = uiState.snapshot.eigenSolution,
          length1M = uiState.length1M,
          length2M = uiState.length2M,
        )

        CoupledPendulumsMeasurementsCard(snapshot = uiState.snapshot)

        CoupledPendulumsParameterControlsCard(
          uiState = uiState,
          onSelectPreset = { controller.applyPreset(it) },
          onMass1Change = { controller.applyParameters(mass1Kg = it) },
          onMass2Change = { controller.applyParameters(mass2Kg = it) },
          onLength1Change = { controller.applyParameters(length1M = it) },
          onLength2Change = { controller.applyParameters(length2M = it) },
          onCouplingChange = { controller.applyParameters(couplingSpringNPerM = it) },
          onGravityChange = { controller.applyParameters(gravityMPerS2 = it) },
          onTheta1DegChange = { controller.applyParameters(initialTheta1Deg = it) },
          onTheta2DegChange = { controller.applyParameters(initialTheta2Deg = it) },
          onOmega1Change = { controller.applyParameters(initialOmega1RadPerS = it) },
          onOmega2Change = { controller.applyParameters(initialOmega2RadPerS = it) },
          onToggleModeOverlay = { controller.setShowModeOverlay(it) },
        )

        CoupledPendulumsEquationsCard(
          expanded = uiState.isEquationsExpanded,
          onToggleExpanded = { controller.toggleEquationsExpanded() },
        )
      }
    }

    ShmPlaybackBar(
      playbackState = uiState.playbackState,
      onStart = { controller.start() },
      onPause = { controller.pause() },
      onResume = { controller.resume() },
      onReset = { controller.reset() },
    )
  }
}

@Composable
private fun OscillationSuperpositionContent(
  controller: OscillationSuperpositionController,
) {
  val uiState by controller.uiState.collectAsStateWithLifecycle()
  val lifecycleOwner = LocalLifecycleOwner.current

  LaunchedEffect(controller) {
    controller.onFrameLoopStarted()
    try {
      while (isActive) {
        withFrameNanos { frameTimeNanos ->
          controller.onAnimationFrame(frameTimeNanos)
        }
      }
    } finally {
      controller.onFrameLoopStopped()
    }
  }

  DisposableEffect(lifecycleOwner, controller) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
        controller.onVisibilityLost()
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose {
      lifecycleOwner.lifecycle.removeObserver(observer)
      controller.onFrameLoopStopped()
    }
  }

  Column(
    modifier = Modifier
      .fillMaxSize()
      .testTag("w18_superposition_mode_content"),
  ) {
    Box(
      modifier = Modifier
        .weight(1f)
        .fillMaxWidth(),
      contentAlignment = Alignment.TopCenter,
    ) {
      Column(
        modifier = Modifier
          .widthIn(max = 720.dp)
          .fillMaxWidth()
          .verticalScroll(rememberScrollState())
          .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        OscillationSuperpositionCanvasCard(
          controller = controller,
          analyticalTrajectory = uiState.analyticalTrajectory,
          axisScaleM = uiState.axisScaleM,
          amplitudeXM = uiState.amplitudeXM,
          amplitudeYM = uiState.amplitudeYM,
          showTrace = uiState.showTrace,
          showComponentOverlays = uiState.showComponentOverlays,
          shape = uiState.snapshot.analysis.shape,
          periodicity = uiState.snapshot.analysis.periodicity,
          ratioLabel = uiState.snapshot.analysis.ratioLabel,
        )

        OscillationSuperpositionTimeGraphsCard(
          controller = controller,
          axisScaleM = uiState.axisScaleM,
        )

        OscillationSuperpositionMeasurementsCard(snapshot = uiState.snapshot)

        OscillationSuperpositionControlsCard(
          uiState = uiState,
          onSelectPreset = { controller.applyPreset(it) },
          onAmplitudeXChange = { controller.applyParameters(amplitudeXM = it) },
          onAmplitudeYChange = { controller.applyParameters(amplitudeYM = it) },
          onOmegaXChange = { controller.applyParameters(omegaXRadPerS = it) },
          onOmegaYChange = { controller.applyParameters(omegaYRadPerS = it) },
          onPhaseXDegChange = { controller.applyParameters(phaseXDeg = it) },
          onPhaseYDegChange = { controller.applyParameters(phaseYDeg = it) },
          onToggleTrace = { controller.setShowTrace(it) },
          onToggleComponents = { controller.setShowComponentOverlays(it) },
        )

        OscillationSuperpositionEquationsCard(
          expanded = uiState.isEquationsExpanded,
          onToggleExpanded = { controller.toggleEquationsExpanded() },
        )
      }
    }

    ShmPlaybackBar(
      playbackState = uiState.playbackState,
      onStart = { controller.start() },
      onPause = { controller.pause() },
      onResume = { controller.resume() },
      onReset = { controller.reset() },
    )
  }
}

@Composable
private fun BeatsContent(
  controller: BeatsController,
) {
  val uiState by controller.uiState.collectAsStateWithLifecycle()
  val lifecycleOwner = LocalLifecycleOwner.current

  LaunchedEffect(controller) {
    controller.onFrameLoopStarted()
    try {
      while (isActive) {
        withFrameNanos { frameTimeNanos ->
          controller.onAnimationFrame(frameTimeNanos)
        }
      }
    } finally {
      controller.onFrameLoopStopped()
    }
  }

  DisposableEffect(lifecycleOwner, controller) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
        controller.onVisibilityLost()
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose {
      lifecycleOwner.lifecycle.removeObserver(observer)
      controller.onFrameLoopStopped()
    }
  }

  Column(
    modifier = Modifier
      .fillMaxSize()
      .testTag("w19_beats_mode_content"),
  ) {
    Box(
      modifier = Modifier
        .weight(1f)
        .fillMaxWidth(),
      contentAlignment = Alignment.TopCenter,
    ) {
      Column(
        modifier = Modifier
          .widthIn(max = 720.dp)
          .fillMaxWidth()
          .verticalScroll(rememberScrollState())
          .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        BeatsResultantCanvasCard(
          controller = controller,
          samples = uiState.windowSamples,
          windowEndSeconds = uiState.windowEndSeconds,
          amplitudeScaleM = uiState.amplitudeScaleM,
          analysis = uiState.snapshot.analysis,
          showEnvelope = uiState.showEnvelope,
          showSignedEnvelope = uiState.showSignedEnvelope,
        )

        BeatsComponentsCanvasCard(
          controller = controller,
          samples = uiState.windowSamples,
          windowEndSeconds = uiState.windowEndSeconds,
          amplitudeScaleM = uiState.amplitudeScaleM,
        )

        BeatsMeasurementsCard(snapshot = uiState.snapshot)

        BeatsControlsCard(
          uiState = uiState,
          onSelectPreset = { controller.applyPreset(it) },
          onAmplitude1Change = { controller.applyParameters(amplitude1M = it) },
          onAmplitude2Change = { controller.applyParameters(amplitude2M = it) },
          onFrequency1Change = { controller.applyParameters(frequency1Hz = it) },
          onFrequency2Change = { controller.applyParameters(frequency2Hz = it) },
          onPhase1DegChange = { controller.applyParameters(phase1Deg = it) },
          onPhase2DegChange = { controller.applyParameters(phase2Deg = it) },
          onToggleEnvelope = { controller.setShowEnvelope(it) },
          onToggleSignedEnvelope = { controller.setShowSignedEnvelope(it) },
        )

        BeatsEquationsCard(
          expanded = uiState.isEquationsExpanded,
          onToggleExpanded = { controller.toggleEquationsExpanded() },
        )
      }
    }

    ShmPlaybackBar(
      playbackState = uiState.playbackState,
      onStart = { controller.start() },
      onPause = { controller.pause() },
      onResume = { controller.resume() },
      onReset = { controller.reset() },
    )
  }
}

@Composable
private fun LissajousFiguresContent(
  controller: LissajousFiguresController,
) {
  val uiState by controller.uiState.collectAsStateWithLifecycle()
  val lifecycleOwner = LocalLifecycleOwner.current

  LaunchedEffect(controller) {
    controller.onFrameLoopStarted()
    try {
      while (isActive) {
        withFrameNanos { frameTimeNanos ->
          controller.onAnimationFrame(frameTimeNanos)
        }
      }
    } finally {
      controller.onFrameLoopStopped()
    }
  }

  DisposableEffect(lifecycleOwner, controller) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
        controller.onVisibilityLost()
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose {
      lifecycleOwner.lifecycle.removeObserver(observer)
      controller.onFrameLoopStopped()
    }
  }

  Column(
    modifier = Modifier
      .fillMaxSize()
      .testTag("w20_lissajous_mode_content"),
  ) {
    Box(
      modifier = Modifier
        .weight(1f)
        .fillMaxWidth(),
      contentAlignment = Alignment.TopCenter,
    ) {
      Column(
        modifier = Modifier
          .widthIn(max = 720.dp)
          .fillMaxWidth()
          .verticalScroll(rememberScrollState())
          .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        LissajousFiguresCanvasCard(
          controller = controller,
          trajectory = uiState.trajectory,
          geometry = uiState.geometry,
          axisScale = uiState.axisScale,
          deltaDeg = uiState.deltaDeg,
          showTrace = uiState.showTrace,
          showGuides = uiState.showGuides,
        )

        LissajousComponentGraphCard(
          controller = controller,
          axisScale = uiState.axisScale,
        )

        LissajousMeasurementsCard(
          geometry = uiState.geometry,
          amplitudeA = uiState.amplitudeA,
          amplitudeB = uiState.amplitudeB,
          isReducible = uiState.isReducible,
          rawRatioLabel = uiState.rawRatioLabel,
        )

        LissajousControlsCard(
          uiState = uiState,
          onSelectPreset = { controller.applyPreset(it) },
          onFreqAChange = { controller.applyParameters(freqA = it) },
          onFreqBChange = { controller.applyParameters(freqB = it) },
          onDeltaDegChange = { controller.applyParameters(deltaDeg = it) },
          onAmplitudeAChange = { controller.applyParameters(amplitudeA = it) },
          onAmplitudeBChange = { controller.applyParameters(amplitudeB = it) },
          onSpeedChange = { controller.setPlaybackSpeed(it) },
          onToggleTrace = { controller.setShowTrace(it) },
          onToggleGuides = { controller.setShowGuides(it) },
        )

        LissajousEquationsCard(
          expanded = uiState.isEquationsExpanded,
          onToggleExpanded = { controller.toggleEquationsExpanded() },
        )
      }
    }

    ShmPlaybackBar(
      playbackState = uiState.playbackState,
      onStart = { controller.start() },
      onPause = { controller.pause() },
      onResume = { controller.resume() },
      onReset = { controller.reset() },
    )
  }
}

@Composable
private fun WavePropagationContent(
  controller: WavePropagationController,
) {
  val uiState by controller.uiState.collectAsStateWithLifecycle()
  val lifecycleOwner = LocalLifecycleOwner.current

  LaunchedEffect(controller) {
    controller.onFrameLoopStarted()
    try {
      while (isActive) {
        withFrameNanos { frameTimeNanos ->
          controller.onAnimationFrame(frameTimeNanos)
        }
      }
    } finally {
      controller.onFrameLoopStopped()
    }
  }

  DisposableEffect(lifecycleOwner, controller) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
        controller.onVisibilityLost()
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose {
      lifecycleOwner.lifecycle.removeObserver(observer)
      controller.onFrameLoopStopped()
    }
  }

  Column(
    modifier = Modifier
      .fillMaxSize()
      .testTag("w21_wave_propagation_mode_content"),
  ) {
    Box(
      modifier = Modifier
        .weight(1f)
        .fillMaxWidth(),
      contentAlignment = Alignment.TopCenter,
    ) {
      Column(
        modifier = Modifier
          .widthIn(max = 720.dp)
          .fillMaxWidth()
          .verticalScroll(rememberScrollState())
          .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        WavePropagationSpatialCanvasCard(
          controller = controller,
          amplitudeM = uiState.amplitudeM,
          direction = uiState.direction,
          selectedXM = uiState.selectedXM,
          comparisonXM = uiState.comparisonXM,
          showPhaseComparison = uiState.showPhaseComparison,
          waveSpeedMPerS = uiState.waveSpeedMPerS,
        )

        WavePropagationTemporalCanvasCard(
          controller = controller,
          particleHistory = uiState.particleHistory,
          comparisonHistory = uiState.comparisonHistory,
          temporalWindowEndSeconds = uiState.temporalWindowEndSeconds,
          amplitudeM = uiState.amplitudeM,
          showPhaseComparison = uiState.showPhaseComparison,
        )

        WavePropagationMeasurementsCard(
          uiState = uiState,
        )

        WavePropagationControlsCard(
          uiState = uiState,
          onSelectPreset = { controller.applyPreset(it) },
          onDirectionChange = { controller.applyParameters(direction = it) },
          onAmplitudeChange = { controller.applyParameters(amplitudeM = it) },
          onWavelengthChange = { controller.applyParameters(wavelengthM = it) },
          onFrequencyChange = { controller.applyParameters(frequencyHz = it) },
          onPhaseDegChange = { controller.applyParameters(initialPhaseDeg = it) },
          onSelectedXMChange = { controller.setSelectedXM(it) },
          onComparisonXMChange = { controller.setComparisonXM(it) },
          onTogglePhaseComparison = { controller.setShowPhaseComparison(it) },
          onSpeedChange = { controller.setPlaybackSpeed(it) },
        )

        WavePropagationEquationsCard(
          expanded = uiState.isEquationsExpanded,
          onToggleExpanded = { controller.toggleEquationsExpanded() },
        )
      }
    }

    ShmPlaybackBar(
      playbackState = uiState.playbackState,
      onStart = { controller.start() },
      onPause = { controller.pause() },
      onResume = { controller.resume() },
      onReset = { controller.reset() },
    )
  }
}

@Composable
private fun WaveTypesContent(
  controller: WaveTypesController,
) {
  val uiState by controller.uiState.collectAsStateWithLifecycle()
  val lifecycleOwner = LocalLifecycleOwner.current

  LaunchedEffect(controller) {
    controller.onFrameLoopStarted()
    try {
      while (isActive) {
        withFrameNanos { frameTimeNanos ->
          controller.onAnimationFrame(frameTimeNanos)
        }
      }
    } finally {
      controller.onFrameLoopStopped()
    }
  }

  DisposableEffect(lifecycleOwner, controller) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
        controller.onVisibilityLost()
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose {
      lifecycleOwner.lifecycle.removeObserver(observer)
      controller.onFrameLoopStopped()
    }
  }

  Column(
    modifier = Modifier
      .fillMaxSize()
      .testTag("w22_wave_types_mode_content"),
  ) {
    Box(
      modifier = Modifier
        .weight(1f)
        .fillMaxWidth(),
      contentAlignment = Alignment.TopCenter,
    ) {
      Column(
        modifier = Modifier
          .widthIn(max = 720.dp)
          .fillMaxWidth()
          .verticalScroll(rememberScrollState())
          .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        WaveTypesSelectorCard(
          selectedType = uiState.waveType,
          onSelectType = { controller.selectWaveType(it) },
        )

        WaveTypesMediumCanvasCard(
          controller = controller,
          waveType = uiState.waveType,
          direction = uiState.direction,
          waveSpeedMPerS = uiState.waveSpeedMPerS,
          selectedXM = uiState.selectedXM,
          isSmallAmplitudeValid = uiState.isSmallAmplitudeValid,
        )

        WaveTypesOrbitCard(
          controller = controller,
          orbit = uiState.selectedOrbit,
          trajectoryKind = uiState.trajectoryKind,
          longitudinalAmplitudeM = uiState.longitudinalAmplitudeM,
          transverseAmplitudeM = uiState.transverseAmplitudeM,
          selectedXM = uiState.selectedXM,
        )

        WaveTypesMeasurementsCard(
          uiState = uiState,
        )

        WaveTypesControlsCard(
          uiState = uiState,
          onSelectPreset = { controller.applyPreset(it) },
          onDirectionChange = { controller.applyParameters(direction = it) },
          onAmplitudeChange = { controller.applyParameters(amplitudeM = it) },
          onWavelengthChange = { controller.applyParameters(wavelengthM = it) },
          onFrequencyChange = { controller.applyParameters(frequencyHz = it) },
          onMixedRatioChange = { controller.applyParameters(mixedLongitudinalRatio = it) },
          onMixedPhaseDegChange = { controller.applyParameters(mixedPhaseDiffDeg = it) },
          onSelectedXMChange = { controller.setSelectedXM(it) },
          onSpeedChange = { controller.setPlaybackSpeed(it) },
        )

        WaveTypesEquationsCard(
          expanded = uiState.isEquationsExpanded,
          onToggleExpanded = { controller.toggleEquationsExpanded() },
        )
      }
    }

    ShmPlaybackBar(
      playbackState = uiState.playbackState,
      onStart = { controller.start() },
      onPause = { controller.pause() },
      onResume = { controller.resume() },
      onReset = { controller.reset() },
    )
  }
}

@Composable
private fun WaveEquationContent(
  controller: WaveEquationController,
) {
  val uiState by controller.uiState.collectAsStateWithLifecycle()
  val lifecycleOwner = LocalLifecycleOwner.current

  LaunchedEffect(controller) {
    controller.onFrameLoopStarted()
    try {
      while (isActive) {
        withFrameNanos { frameTimeNanos ->
          controller.onAnimationFrame(frameTimeNanos)
        }
      }
    } finally {
      controller.onFrameLoopStopped()
    }
  }

  DisposableEffect(lifecycleOwner, controller) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
        controller.onVisibilityLost()
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose {
      lifecycleOwner.lifecycle.removeObserver(observer)
      controller.onFrameLoopStopped()
    }
  }

  Column(
    modifier = Modifier
      .fillMaxSize()
      .testTag("w23_wave_equation_mode_content"),
  ) {
    Box(
      modifier = Modifier
        .weight(1f)
        .fillMaxWidth(),
      contentAlignment = Alignment.TopCenter,
    ) {
      Column(
        modifier = Modifier
          .widthIn(max = 720.dp)
          .fillMaxWidth()
          .verticalScroll(rememberScrollState())
          .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        WaveEquationCanvasCard(
          controller = controller,
          snapshot = uiState.snapshot,
          boundary = uiState.boundary,
          domainLengthM = controller.engine.config.domainLengthM,
          amplitudeScaleM = controller.engine.config.amplitudeM,
          courantNumber = uiState.courantNumber,
          isCflStable = uiState.isCflStable,
          showAnalyticalOverlay = uiState.showAnalyticalOverlay,
          showGridPoints = uiState.showGridPoints,
          showInitialProfile = uiState.showInitialProfile,
        )

        WaveEquationErrorCard(
          snapshot = uiState.snapshot,
          domainLengthM = controller.engine.config.domainLengthM,
        )

        WaveEquationTelemetryCard(
          uiState = uiState,
        )

        WaveEquationControlsCard(
          uiState = uiState,
          onSelectPreset = { controller.applyPreset(it) },
          onSelectProfile = { controller.setProfile(it) },
          onSelectBoundary = { controller.setBoundary(it) },
          onToggleAnalytical = { controller.toggleAnalyticalOverlay() },
          onToggleGrid = { controller.toggleGridPoints() },
          onToggleInitial = { controller.toggleInitialProfile() },
          onWaveSpeedChange = { controller.setWaveSpeed(it) },
          onGridSegmentsChange = { controller.setGridSegments(it) },
          onCflFactorChange = { controller.setCflFactor(it) },
          onPlaybackSpeedChange = { controller.setPlaybackSpeed(it) },
        )

        WaveEquationEquationsCard(
          expanded = uiState.isEquationsExpanded,
          onToggleExpanded = { controller.toggleEquationsExpanded() },
        )
      }
    }

    ShmPlaybackBar(
      playbackState = uiState.playbackState,
      onStart = { controller.start() },
      onPause = { controller.pause() },
      onResume = { controller.resume() },
      onReset = { controller.reset() },
    )
  }
}

@Composable
private fun WaveDisplacementPhaseContent(
  controller: WaveDisplacementPhaseController,
) {
  val uiState by controller.uiState.collectAsStateWithLifecycle()
  val lifecycleOwner = LocalLifecycleOwner.current

  LaunchedEffect(controller) {
    controller.onFrameLoopStarted()
    try {
      while (isActive) {
        withFrameNanos { frameTimeNanos ->
          controller.onAnimationFrame(frameTimeNanos)
        }
      }
    } finally {
      controller.onFrameLoopStopped()
    }
  }

  DisposableEffect(lifecycleOwner, controller) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
        controller.onVisibilityLost()
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose {
      lifecycleOwner.lifecycle.removeObserver(observer)
      controller.onFrameLoopStopped()
    }
  }

  Column(
    modifier = Modifier
      .fillMaxSize()
      .testTag("w24_wave_phase_mode_content"),
  ) {
    Box(
      modifier = Modifier
        .weight(1f)
        .fillMaxWidth(),
      contentAlignment = Alignment.TopCenter,
    ) {
      Column(
        modifier = Modifier
          .widthIn(max = 720.dp)
          .fillMaxWidth()
          .verticalScroll(rememberScrollState())
          .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        WavePhaseSpatialCanvasCard(
          controller = controller,
          selectedX1M = uiState.selectedX1M,
          selectedX2M = uiState.selectedX2M,
          showTwoWaveComparison = uiState.showTwoWaveComparison,
          direction = uiState.direction,
          waveSpeedMPerS = uiState.waveSpeedMPerS,
          wavePhaseRelation = uiState.wavePhaseRelation,
        )

        WavePhaseCircleCard(
          controller = controller,
          selectedX1M = uiState.selectedX1M,
          selectedX2M = uiState.selectedX2M,
          showTwoWaveComparison = uiState.showTwoWaveComparison,
        )

        WavePhaseMeasurementsCard(
          uiState = uiState,
        )

        WavePhaseControlsCard(
          uiState = uiState,
          onSelectPreset = { controller.applyPreset(it) },
          onDirectionChange = { controller.applyParameters(direction = it) },
          onToggleTwoWave = { controller.toggleTwoWaveComparison() },
          onAmplitude1Change = { controller.applyParameters(amplitude1M = it) },
          onAmplitude2Change = { controller.applyParameters(amplitude2M = it) },
          onWavelengthChange = { controller.applyParameters(wavelengthM = it) },
          onFrequencyChange = { controller.applyParameters(frequencyHz = it) },
          onPhase1DegChange = { controller.applyParameters(phase1Deg = it) },
          onPhase2DegChange = { controller.applyParameters(phase2Deg = it) },
          onX1Change = { controller.setSelectedX1M(it) },
          onX2Change = { controller.setSelectedX2M(it) },
          onTimeOffsetChange = { controller.setTimeOffsetSeconds(it) },
          onSpeedChange = { controller.setPlaybackSpeed(it) },
        )

        WavePhaseEquationsCard(
          expanded = uiState.isEquationsExpanded,
          onToggleExpanded = { controller.toggleEquationsExpanded() },
        )
      }
    }

    ShmPlaybackBar(
      playbackState = uiState.playbackState,
      onStart = { controller.start() },
      onPause = { controller.pause() },
      onResume = { controller.resume() },
      onReset = { controller.reset() },
    )
  }
}

@Composable
private fun WaveEnergyPowerContent(
  controller: WaveEnergyPowerController,
) {
  val uiState by controller.uiState.collectAsStateWithLifecycle()
  val lifecycleOwner = LocalLifecycleOwner.current

  LaunchedEffect(controller) {
    controller.onFrameLoopStarted()
    try {
      while (isActive) {
        withFrameNanos { frameTimeNanos ->
          controller.onAnimationFrame(frameTimeNanos)
        }
      }
    } finally {
      controller.onFrameLoopStopped()
    }
  }

  DisposableEffect(lifecycleOwner, controller) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
        controller.onVisibilityLost()
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose {
      lifecycleOwner.lifecycle.removeObserver(observer)
      controller.onFrameLoopStopped()
    }
  }

  Column(
    modifier = Modifier
      .fillMaxSize()
      .testTag("w25_wave_energy_power_mode_content"),
  ) {
    Box(
      modifier = Modifier
        .weight(1f)
        .fillMaxWidth(),
      contentAlignment = Alignment.TopCenter,
    ) {
      Column(
        modifier = Modifier
          .widthIn(max = 720.dp)
          .fillMaxWidth()
          .verticalScroll(rememberScrollState())
          .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        WaveEnergyStringCanvasCard(
          controller = controller,
          mode = uiState.mode,
          direction = uiState.direction,
          waveSpeedMPerS = uiState.waveSpeedMPerS,
          selectedXM = uiState.selectedXM,
          isSmallSlopeValid = uiState.isSmallSlopeValid,
        )

        WaveEnergyDensityCanvasCard(
          controller = controller,
          selectedXM = uiState.selectedXM,
          averageEnergyDensityJPerM = uiState.averageEnergyDensityJPerM,
        )

        WaveEnergyMeasurementsCard(
          uiState = uiState,
        )

        WaveEnergyControlsCard(
          uiState = uiState,
          onSelectPreset = { controller.applyPreset(it) },
          onModeChange = { controller.applyParameters(mode = it) },
          onDirectionChange = { controller.applyParameters(direction = it) },
          onAmplitudeChange = { controller.applyParameters(amplitudeM = it) },
          onFrequencyChange = { controller.applyParameters(frequencyHz = it) },
          onMuChange = { controller.applyParameters(linearMassDensityKgPerM = it) },
          onTensionChange = { controller.applyParameters(tensionNewtons = it) },
          onSelectedXMChange = { controller.setSelectedXM(it) },
          onSpeedChange = { controller.setPlaybackSpeed(it) },
        )

        WaveEnergyEquationsCard(
          expanded = uiState.isEquationsExpanded,
          onToggleExpanded = { controller.toggleEquationsExpanded() },
        )
      }
    }

    ShmPlaybackBar(
      playbackState = uiState.playbackState,
      onStart = { controller.start() },
      onPause = { controller.pause() },
      onResume = { controller.resume() },
      onReset = { controller.reset() },
    )
  }
}

@Composable
private fun WaveIntensityContent(
  controller: WaveIntensityController,
) {
  val uiState by controller.uiState.collectAsStateWithLifecycle()
  val lifecycleOwner = LocalLifecycleOwner.current

  LaunchedEffect(controller) {
    controller.onFrameLoopStarted()
    try {
      while (isActive) {
        withFrameNanos { frameTimeNanos ->
          controller.onAnimationFrame(frameTimeNanos)
        }
      }
    } finally {
      controller.onFrameLoopStopped()
    }
  }

  DisposableEffect(lifecycleOwner, controller) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
        controller.onVisibilityLost()
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose {
      lifecycleOwner.lifecycle.removeObserver(observer)
      controller.onFrameLoopStopped()
    }
  }

  Column(
    modifier = Modifier
      .fillMaxSize()
      .testTag("w26_wave_intensity_mode_content"),
  ) {
    Box(
      modifier = Modifier
        .weight(1f)
        .fillMaxWidth(),
      contentAlignment = Alignment.TopCenter,
    ) {
      Column(
        modifier = Modifier
          .widthIn(max = 720.dp)
          .fillMaxWidth()
          .verticalScroll(rememberScrollState())
          .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        WaveIntensitySourceCanvasCard(
          controller = controller,
          uiState = uiState,
        )

        WaveIntensityGraphCanvasCard(
          controller = controller,
          uiState = uiState,
        )

        WaveIntensityDistinctionAndScalingCard(
          uiState = uiState,
        )

        WaveIntensityMeasurementsCard(
          uiState = uiState,
        )

        WaveIntensityControlsCard(
          uiState = uiState,
          onSelectPreset = { controller.applyPreset(it) },
          onSpreadingModelChange = { controller.applyParameters(spreadingModel = it) },
          onTransportModeChange = { controller.applyParameters(transportMode = it) },
          onPowerChange = { controller.applyParameters(sourcePowerWatts = it) },
          onDistance1Change = { controller.setDistance1M(it) },
          onDistance2Change = { controller.setDistance2M(it) },
          onPlaneAreaChange = { controller.applyParameters(planeAreaM2 = it) },
          onCylinderLengthChange = { controller.applyParameters(cylinderAxialLengthM = it) },
          onAttenuationChange = { controller.applyParameters(intensityAttenuationPerM = it) },
          onDensityChange = { controller.applyParameters(mediumDensityKgPerM3 = it) },
          onWaveSpeedChange = { controller.applyParameters(waveSpeedMPerS = it) },
          onAmplitudeUmChange = { controller.applyParameters(amplitudeM = it * 1e-6) },
          onFrequencyChange = { controller.applyParameters(frequencyHz = it) },
          onTimeChange = { controller.applyParameters(observationTimeSeconds = it) },
          onSpeedChange = { controller.setPlaybackSpeed(it) },
        )

        WaveIntensityEquationsCard(
          expanded = uiState.isEquationsExpanded,
          onToggleExpanded = { controller.toggleEquationsExpanded() },
        )
      }
    }

    ShmPlaybackBar(
      playbackState = uiState.playbackState,
      onStart = { controller.start() },
      onPause = { controller.pause() },
      onResume = { controller.resume() },
      onReset = { controller.reset() },
    )
  }
}

@Composable
private fun WaveSuperpositionContent(
  controller: WaveSuperpositionController,
) {
  val uiState by controller.uiState.collectAsStateWithLifecycle()
  val lifecycleOwner = LocalLifecycleOwner.current

  LaunchedEffect(controller) {
    controller.onFrameLoopStarted()
    try {
      while (isActive) {
        withFrameNanos { frameTimeNanos ->
          controller.onAnimationFrame(frameTimeNanos)
        }
      }
    } finally {
      controller.onFrameLoopStopped()
    }
  }

  DisposableEffect(lifecycleOwner, controller) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
        controller.onVisibilityLost()
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose {
      lifecycleOwner.lifecycle.removeObserver(observer)
      controller.onFrameLoopStopped()
    }
  }

  Column(
    modifier = Modifier
      .fillMaxSize()
      .testTag("w27_wave_superposition_mode_content"),
  ) {
    Box(
      modifier = Modifier
        .weight(1f)
        .fillMaxWidth(),
      contentAlignment = Alignment.TopCenter,
    ) {
      Column(
        modifier = Modifier
          .widthIn(max = 720.dp)
          .fillMaxWidth()
          .verticalScroll(rememberScrollState())
          .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        WaveSuperpositionMainCanvasCard(
          controller = controller,
          uiState = uiState,
        )

        WaveSuperpositionReadoutCard(
          uiState = uiState,
        )

        WaveSuperpositionControlsCard(
          uiState = uiState,
          onSubModeChange = { controller.setSubMode(it) },
          onWavePreset = { controller.applyWavePreset(it) },
          onPulsePreset = { controller.applyPulsePreset(it) },
          onUpdateWave = { idx, amp, lambda, freq, phase, dir ->
            controller.updateWave(idx, amp, lambda, freq, phase, dir)
          },
          onToggleThirdWave = { controller.toggleThirdWave() },
          onUpdatePulse = { idx, sAmp, spd, dir ->
            controller.updatePulse(idx, sAmp, spd, dir)
          },
          onJumpToPulseOverlap = { controller.jumpToPulseOverlap() },
          onUpdateCoherent = { sep, lambda, relPhase, ox, oy ->
            controller.updateCoherent(
              sourceSeparationM = sep ?: uiState.coherent.sourceSeparationM,
              wavelengthM = lambda ?: uiState.coherent.wavelengthM,
              relativePhaseRad = relPhase ?: uiState.coherent.relativePhaseRad,
              observationXM = ox ?: uiState.coherent.observationXM,
              observationYM = oy ?: uiState.coherent.observationYM,
            )
          },
          onProbeXMChange = { controller.setProbeXM(it) },
          onSpeedChange = { controller.setPlaybackSpeed(it) },
        )

        WaveSuperpositionEquationsCard(
          expanded = uiState.isEquationsExpanded,
          onToggleExpanded = { controller.toggleEquationsExpanded() },
        )
      }
    }

    ShmPlaybackBar(
      playbackState = uiState.playbackState,
      onStart = { controller.start() },
      onPause = { controller.pause() },
      onResume = { controller.resume() },
      onReset = { controller.reset() },
    )
  }
}

@Composable
private fun WaveReflectionContent(
  controller: WaveReflectionController,
) {
  val uiState by controller.uiState.collectAsStateWithLifecycle()
  val lifecycleOwner = LocalLifecycleOwner.current

  LaunchedEffect(controller) {
    controller.onFrameLoopStarted()
    try {
      while (isActive) {
        withFrameNanos { frameTimeNanos ->
          controller.onAnimationFrame(frameTimeNanos)
        }
      }
    } finally {
      controller.onFrameLoopStopped()
    }
  }

  DisposableEffect(lifecycleOwner, controller) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
        controller.onVisibilityLost()
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose {
      lifecycleOwner.lifecycle.removeObserver(observer)
      controller.onFrameLoopStopped()
    }
  }

  Column(
    modifier = Modifier
      .fillMaxSize()
      .testTag("w28_wave_reflection_mode_content"),
  ) {
    Box(
      modifier = Modifier
        .weight(1f)
        .fillMaxWidth(),
      contentAlignment = Alignment.TopCenter,
    ) {
      Column(
        modifier = Modifier
          .widthIn(max = 720.dp)
          .fillMaxWidth()
          .verticalScroll(rememberScrollState())
          .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        WaveReflectionCanvasCard(
          controller = controller,
          uiState = uiState,
        )

        WaveReflectionMeasurementsCard(
          uiState = uiState,
        )

        WaveReflectionControlsCard(
          uiState = uiState,
          onSelectPreset = { controller.applyPreset(it) },
          onBoundaryChange = { controller.applyParameters(boundary = it) },
          onViewModeChange = { controller.applyParameters(viewMode = it) },
          onJumpToStage = { controller.jumpToStage(it) },
          onAmplitudeChange = { controller.applyParameters(incidentAmplitudeM = it) },
          onWidthChange = { controller.applyParameters(pulseWidthSigmaM = it) },
          onTensionChange = { controller.applyParameters(tensionNewtons = it) },
          onDensity1Change = { controller.applyParameters(density1KgPerM = it) },
          onDensity2Change = { controller.applyParameters(density2KgPerM = it) },
          onWavelengthChange = { controller.applyParameters(wavelengthM = it) },
          onSpeedChange = { controller.setPlaybackSpeed(it) },
        )

        WaveReflectionEquationsCard(
          expanded = uiState.isEquationsExpanded,
          onToggleExpanded = { controller.toggleEquationsExpanded() },
        )
      }
    }

    ShmPlaybackBar(
      playbackState = uiState.playbackState,
      onStart = { controller.start() },
      onPause = { controller.pause() },
      onResume = { controller.resume() },
      onReset = { controller.reset() },
    )
  }
}

@Composable
private fun WaveTransmissionContent(
  controller: WaveTransmissionController,
) {
  val uiState by controller.uiState.collectAsStateWithLifecycle()
  val lifecycleOwner = LocalLifecycleOwner.current

  LaunchedEffect(controller) {
    controller.onFrameLoopStarted()
    try {
      while (isActive) {
        withFrameNanos { frameTimeNanos ->
          controller.onAnimationFrame(frameTimeNanos)
        }
      }
    } finally {
      controller.onFrameLoopStopped()
    }
  }

  DisposableEffect(lifecycleOwner, controller) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
        controller.onVisibilityLost()
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose {
      lifecycleOwner.lifecycle.removeObserver(observer)
      controller.onFrameLoopStopped()
    }
  }

  Column(
    modifier = Modifier
      .fillMaxSize()
      .testTag("w29_wave_transmission_mode_content"),
  ) {
    Box(
      modifier = Modifier
        .weight(1f)
        .fillMaxWidth(),
      contentAlignment = Alignment.TopCenter,
    ) {
      Column(
        modifier = Modifier
          .widthIn(max = 720.dp)
          .fillMaxWidth()
          .verticalScroll(rememberScrollState())
          .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        WaveTransmissionCanvasCard(
          controller = controller,
          uiState = uiState,
        )

        WaveTransmissionAmplitudeVsEnergyCard(
          uiState = uiState,
        )

        WaveTransmissionMeasurementsCard(
          uiState = uiState,
        )

        WaveTransmissionControlsCard(
          uiState = uiState,
          onSelectPreset = { controller.applyPreset(it) },
          onViewModeChange = { controller.applyParameters(viewMode = it) },
          onTensionChange = { controller.applyParameters(tensionNewtons = it) },
          onDensity1Change = { controller.applyParameters(density1KgPerM = it) },
          onDensity2Change = { controller.applyParameters(density2KgPerM = it) },
          onAmplitudeChange = { controller.applyParameters(incidentAmplitudeM = it) },
          onFrequencyChange = { controller.applyParameters(frequencyHz = it) },
          onJunctionChange = { controller.applyParameters(junctionXM = it) },
          onSpeedChange = { controller.setPlaybackSpeed(it) },
        )

        WaveTransmissionEquationsCard(
          expanded = uiState.isEquationsExpanded,
          onToggleExpanded = { controller.toggleEquationsExpanded() },
        )
      }
    }

    ShmPlaybackBar(
      playbackState = uiState.playbackState,
      onStart = { controller.start() },
      onPause = { controller.pause() },
      onResume = { controller.resume() },
      onReset = { controller.reset() },
    )
  }
}

@Composable
private fun WaveDiffractionContent(
  controller: WaveDiffractionController,
) {
  val uiState by controller.uiState.collectAsStateWithLifecycle()
  val lifecycleOwner = LocalLifecycleOwner.current

  LaunchedEffect(controller) {
    controller.onFrameLoopStarted()
    try {
      while (isActive) {
        withFrameNanos { frameTimeNanos ->
          controller.onAnimationFrame(frameTimeNanos)
        }
      }
    } finally {
      controller.onFrameLoopStopped()
    }
  }

  DisposableEffect(lifecycleOwner, controller) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
        controller.onVisibilityLost()
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose {
      lifecycleOwner.lifecycle.removeObserver(observer)
      controller.onFrameLoopStopped()
    }
  }

  Column(
    modifier = Modifier
      .fillMaxSize()
      .testTag("w30_wave_diffraction_mode_content"),
  ) {
    Box(
      modifier = Modifier
        .weight(1f)
        .fillMaxWidth(),
      contentAlignment = Alignment.TopCenter,
    ) {
      Column(
        modifier = Modifier
          .widthIn(max = 720.dp)
          .fillMaxWidth()
          .verticalScroll(rememberScrollState())
          .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        WaveDiffractionWavefrontCanvasCard(
          controller = controller,
          uiState = uiState,
        )

        WaveDiffractionPatternCanvasCard(
          controller = controller,
          uiState = uiState,
        )

        WaveDiffractionMeasurementsCard(
          uiState = uiState,
        )

        WaveDiffractionControlsCard(
          uiState = uiState,
          onSelectPreset = { controller.applyPreset(it) },
          onGeometryChange = { controller.applyParameters(geometry = it) },
          onWavelengthChange = { controller.applyParameters(wavelengthM = it) },
          onFeatureWidthChange = { controller.applyParameters(featureWidthM = it) },
          onSlitSeparationChange = { controller.applyParameters(slitSeparationM = it) },
          onScreenDistanceChange = { controller.applyParameters(screenDistanceM = it) },
          onSourceSeparationChange = { controller.applyParameters(sourceAngularSeparationDeg = it) },
          onHuygensCountChange = { controller.applyParameters(huygensWaveletCount = it) },
          onToggleComparison = { controller.setShowComparison(it) },
          onReferenceOptionChange = { controller.setReferenceOption(it) },
          onSpeedChange = { controller.setPlaybackSpeed(it) },
        )

        WaveDiffractionEquationsCard(
          expanded = uiState.isEquationsExpanded,
          onToggleExpanded = { controller.toggleEquationsExpanded() },
        )
      }
    }

    ShmPlaybackBar(
      playbackState = uiState.playbackState,
      onStart = { controller.start() },
      onPause = { controller.pause() },
      onResume = { controller.resume() },
      onReset = { controller.reset() },
    )
  }
}

@Composable
private fun WaveRefractionContent(
  controller: WaveRefractionController,
) {
  val uiState by controller.uiState.collectAsStateWithLifecycle()
  val lifecycleOwner = LocalLifecycleOwner.current

  LaunchedEffect(controller) {
    controller.onFrameLoopStarted()
    try {
      while (isActive) {
        withFrameNanos { frameTimeNanos ->
          controller.onAnimationFrame(frameTimeNanos)
        }
      }
    } finally {
      controller.onFrameLoopStopped()
    }
  }

  DisposableEffect(lifecycleOwner, controller) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
        controller.onVisibilityLost()
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose {
      lifecycleOwner.lifecycle.removeObserver(observer)
      controller.onFrameLoopStopped()
    }
  }

  Column(
    modifier = Modifier
      .fillMaxSize()
      .testTag("w31_wave_refraction_mode_content"),
  ) {
    Box(
      modifier = Modifier
        .weight(1f)
        .fillMaxWidth(),
      contentAlignment = Alignment.TopCenter,
    ) {
      Column(
        modifier = Modifier
          .widthIn(max = 720.dp)
          .fillMaxWidth()
          .verticalScroll(rememberScrollState())
          .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        WaveRefractionCanvasCard(
          controller = controller,
          uiState = uiState,
        )

        WaveRefractionInvariantCard(
          uiState = uiState,
        )

        WaveRefractionMeasurementsCard(
          uiState = uiState,
        )

        WaveRefractionControlsCard(
          uiState = uiState,
          onSelectPreset = { controller.applyPreset(it) },
          onSpeed1Change = { controller.applyParameters(speed1MPerS = it) },
          onSpeed2Change = { controller.applyParameters(speed2MPerS = it) },
          onAngleChange = { controller.applyParameters(incidentAngleDeg = it) },
          onFrequencyChange = { controller.applyParameters(frequencyHz = it) },
          onPlaybackSpeedChange = { controller.setPlaybackSpeed(it) },
        )

        WaveRefractionEquationsCard(
          expanded = uiState.isEquationsExpanded,
          onToggleExpanded = { controller.toggleEquationsExpanded() },
        )
      }
    }

    ShmPlaybackBar(
      playbackState = uiState.playbackState,
      onStart = { controller.start() },
      onPause = { controller.pause() },
      onResume = { controller.resume() },
      onReset = { controller.reset() },
    )
  }
}

@Composable
private fun WaveInterferenceLabContent(
  controller: WaveInterferenceLabController,
) {
  val uiState by controller.uiState.collectAsStateWithLifecycle()
  val lifecycleOwner = LocalLifecycleOwner.current

  LaunchedEffect(controller) {
    controller.onFrameLoopStarted()
    try {
      while (isActive) {
        withFrameNanos { frameTimeNanos ->
          controller.onAnimationFrame(frameTimeNanos)
        }
      }
    } finally {
      controller.onFrameLoopStopped()
    }
  }

  DisposableEffect(lifecycleOwner, controller) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
        controller.onVisibilityLost()
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose {
      lifecycleOwner.lifecycle.removeObserver(observer)
      controller.onFrameLoopStopped()
    }
  }

  Column(
    modifier = Modifier
      .fillMaxSize()
      .testTag("w32_wave_interference_mode_content"),
  ) {
    Box(
      modifier = Modifier
        .weight(1f)
        .fillMaxWidth(),
      contentAlignment = Alignment.TopCenter,
    ) {
      Column(
        modifier = Modifier
          .widthIn(max = 720.dp)
          .fillMaxWidth()
          .verticalScroll(rememberScrollState())
          .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        WaveInterferenceLabWavefrontCard(
          controller = controller,
          uiState = uiState,
        )

        WaveInterferenceLabPatternCard(
          controller = controller,
          uiState = uiState,
        )

        WaveInterferenceLabMeasurementsCard(
          uiState = uiState,
        )

        WaveInterferenceLabControlsCard(
          uiState = uiState,
          onSelectPreset = { controller.applyPreset(it) },
          onWavelengthChange = { controller.applyParameters(wavelengthM = it) },
          onSeparationChange = { controller.applyParameters(sourceSeparationM = it) },
          onPhaseChange = { controller.applyParameters(relativePhaseDeg = it, driftPhaseOverTime = false) },
          onAmplitude1Change = { controller.applyParameters(amplitude1M = it) },
          onAmplitude2Change = { controller.applyParameters(amplitude2M = it) },
          onProbeYChange = { controller.applyParameters(observationYM = it) },
          onToggleCoherent = { controller.applyParameters(isCoherent = !uiState.isCoherent) },
          onToggleComparison = { controller.setShowSpacingComparison(!uiState.showSpacingComparison) },
          onPlaybackSpeedChange = { controller.setPlaybackSpeed(it) },
        )

        WaveInterferenceLabEquationsCard(
          expanded = uiState.isEquationsExpanded,
          onToggleExpanded = { controller.toggleEquationsExpanded() },
        )
      }
    }

    ShmPlaybackBar(
      playbackState = uiState.playbackState,
      onStart = { controller.start() },
      onPause = { controller.pause() },
      onResume = { controller.resume() },
      onReset = { controller.reset() },
    )
  }
}

@Composable
private fun ConstructiveInterferenceContent(
  controller: ConstructiveInterferenceController,
) {
  val uiState by controller.uiState.collectAsStateWithLifecycle()
  val lifecycleOwner = LocalLifecycleOwner.current

  LaunchedEffect(controller) {
    controller.onFrameLoopStarted()
    try {
      while (isActive) {
        withFrameNanos { frameTimeNanos ->
          controller.onAnimationFrame(frameTimeNanos)
        }
      }
    } finally {
      controller.onFrameLoopStopped()
    }
  }

  DisposableEffect(lifecycleOwner, controller) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
        controller.onVisibilityLost()
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose {
      lifecycleOwner.lifecycle.removeObserver(observer)
      controller.onFrameLoopStopped()
    }
  }

  Column(
    modifier = Modifier
      .fillMaxSize()
      .testTag("w33_constructive_mode_content"),
  ) {
    Box(
      modifier = Modifier
        .weight(1f)
        .fillMaxWidth(),
      contentAlignment = Alignment.TopCenter,
    ) {
      Column(
        modifier = Modifier
          .widthIn(max = 720.dp)
          .fillMaxWidth()
          .verticalScroll(rememberScrollState())
          .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        ConstructiveAlignmentCanvasCard(
          controller = controller,
          uiState = uiState,
        )

        ConstructiveWavefrontCanvasCard(
          controller = controller,
          uiState = uiState,
        )

        ConstructivePatternAndResponseCard(
          controller = controller,
          uiState = uiState,
        )

        ConstructiveMeasurementsCard(
          uiState = uiState,
        )

        ConstructiveControlsCard(
          uiState = uiState,
          onSelectPreset = { controller.applyPreset(it) },
          onPhaseErrorChange = { controller.applyParameters(phaseErrorDeg = it) },
          onOrderChange = { controller.applyParameters(targetOrderM = it) },
          onWavelengthChange = { controller.applyParameters(wavelengthM = it) },
          onSeparationChange = { controller.applyParameters(sourceSeparationM = it) },
          onDistanceChange = { controller.applyParameters(screenDistanceM = it) },
          onAmplitude1Change = { controller.applyParameters(amplitude1M = it) },
          onAmplitude2Change = { controller.applyParameters(amplitude2M = it) },
          onToggleCoherent = { controller.applyParameters(isCoherent = !uiState.isCoherent) },
          onToggleComparison = { controller.setShowComparison(!uiState.showComparison) },
          onPlaybackSpeedChange = { controller.setPlaybackSpeed(it) },
        )

        ConstructiveEquationsCard(
          expanded = uiState.isEquationsExpanded,
          onToggleExpanded = { controller.toggleEquationsExpanded() },
        )
      }
    }

    ShmPlaybackBar(
      playbackState = uiState.playbackState,
      onStart = { controller.start() },
      onPause = { controller.pause() },
      onResume = { controller.resume() },
      onReset = { controller.reset() },
    )
  }
}

@Composable
private fun DestructiveInterferenceContent(
  controller: DestructiveInterferenceController,
) {
  val uiState by controller.uiState.collectAsStateWithLifecycle()
  val lifecycleOwner = LocalLifecycleOwner.current

  LaunchedEffect(controller) {
    controller.onFrameLoopStarted()
    try {
      while (isActive) {
        withFrameNanos { frameTimeNanos ->
          controller.onAnimationFrame(frameTimeNanos)
        }
      }
    } finally {
      controller.onFrameLoopStopped()
    }
  }

  DisposableEffect(lifecycleOwner, controller) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
        controller.onVisibilityLost()
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose {
      lifecycleOwner.lifecycle.removeObserver(observer)
      controller.onFrameLoopStopped()
    }
  }

  Column(
    modifier = Modifier
      .fillMaxSize()
      .testTag("w34_destructive_mode_content"),
  ) {
    Box(
      modifier = Modifier
        .weight(1f)
        .fillMaxWidth(),
      contentAlignment = Alignment.TopCenter,
    ) {
      Column(
        modifier = Modifier
          .widthIn(max = 720.dp)
          .fillMaxWidth()
          .verticalScroll(rememberScrollState())
          .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        DestructiveOppositionCanvasCard(
          controller = controller,
          uiState = uiState,
        )

        DestructiveWavefrontCanvasCard(
          controller = controller,
          uiState = uiState,
        )

        DestructivePatternAndResponseCard(
          controller = controller,
          uiState = uiState,
        )

        DestructiveMeasurementsCard(
          uiState = uiState,
        )

        DestructiveControlsCard(
          uiState = uiState,
          onSelectPreset = { controller.applyPreset(it) },
          onPhaseDeviationChange = { controller.applyParameters(phaseDeviationDeg = it) },
          onOrderChange = { controller.applyParameters(targetOrderM = it) },
          onWavelengthChange = { controller.applyParameters(wavelengthM = it) },
          onSeparationChange = { controller.applyParameters(sourceSeparationM = it) },
          onDistanceChange = { controller.applyParameters(screenDistanceM = it) },
          onAmplitude1Change = { controller.applyParameters(amplitude1M = it) },
          onAmplitude2Change = { controller.applyParameters(amplitude2M = it) },
          onToggleCoherent = { controller.applyParameters(isCoherent = !uiState.isCoherent) },
          onToggleComparison = { controller.setShowEqualComparison(!uiState.showEqualComparison) },
          onPlaybackSpeedChange = { controller.setPlaybackSpeed(it) },
        )

        DestructiveEquationsCard(
          expanded = uiState.isEquationsExpanded,
          onToggleExpanded = { controller.toggleEquationsExpanded() },
        )
      }
    }

    ShmPlaybackBar(
      playbackState = uiState.playbackState,
      onStart = { controller.start() },
      onPause = { controller.pause() },
      onResume = { controller.resume() },
      onReset = { controller.reset() },
    )
  }
}

@Composable
private fun WavePolarizationContent(
  controller: WavePolarizationController,
) {
  val uiState by controller.uiState.collectAsStateWithLifecycle()
  val lifecycleOwner = LocalLifecycleOwner.current

  LaunchedEffect(controller) {
    controller.onFrameLoopStarted()
    try {
      while (isActive) {
        withFrameNanos { frameTimeNanos ->
          controller.onAnimationFrame(frameTimeNanos)
        }
      }
    } finally {
      controller.onFrameLoopStopped()
    }
  }

  DisposableEffect(lifecycleOwner, controller) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
        controller.onVisibilityLost()
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose {
      lifecycleOwner.lifecycle.removeObserver(observer)
      controller.onFrameLoopStopped()
    }
  }

  Column(
    modifier = Modifier
      .fillMaxSize()
      .testTag("w36_wave_polarization_mode_content"),
  ) {
    Box(
      modifier = Modifier
        .weight(1f)
        .fillMaxWidth(),
      contentAlignment = Alignment.TopCenter,
    ) {
      Column(
        modifier = Modifier
          .widthIn(max = 720.dp)
          .fillMaxWidth()
          .verticalScroll(rememberScrollState())
          .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        WavePolarization3DFieldCard(
          controller = controller,
          uiState = uiState,
        )

        WavePolarizationMalusCard(
          controller = controller,
          uiState = uiState,
        )

        WavePolarizationBrewsterCard(
          uiState = uiState,
        )

        WavePolarizationMeasurementsCard(
          uiState = uiState,
        )

        WavePolarizationControlsCard(
          uiState = uiState,
          onSelectPreset = { controller.applyPreset(it) },
          onIncidentKindChange = { controller.applyParameters(incidentKind = it) },
          onAmplitudeXChange = { controller.applyParameters(amplitudeX = it) },
          onAmplitudeYChange = { controller.applyParameters(amplitudeY = it) },
          onPhaseChange = { controller.applyParameters(phaseDiffDeg = it) },
          onPolarizerAxisChange = { controller.applyParameters(polarizerAxisDeg = it) },
          onAnalyzerAxisChange = { controller.applyParameters(analyzerAxisDeg = it) },
          onN1Change = { controller.applyParameters(refractiveIndex1 = it) },
          onN2Change = { controller.applyParameters(refractiveIndex2 = it) },
          onIncidentAngleChange = { controller.applyParameters(incidentAngleDeg = it) },
          onSpeedChange = { controller.setPlaybackSpeed(it) },
        )

        WavePolarizationEquationsCard(
          expanded = uiState.isEquationsExpanded,
          onToggleExpanded = { controller.toggleEquationsExpanded() },
        )
      }
    }

    ShmPlaybackBar(
      playbackState = uiState.playbackState,
      onStart = { controller.start() },
      onPause = { controller.pause() },
      onResume = { controller.resume() },
      onReset = { controller.reset() },
    )
  }
}
