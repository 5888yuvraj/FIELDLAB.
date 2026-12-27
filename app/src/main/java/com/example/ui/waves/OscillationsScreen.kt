package com.example.ui.waves

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.R
import com.example.ui.theme.LabBorderSubtle
import com.example.ui.theme.LabCanvasBg
import com.example.ui.theme.LabCyan
import com.example.ui.theme.LabCyanContainer
import com.example.ui.theme.LabSurface
import com.example.ui.theme.LabSurfaceElevated
import com.example.ui.theme.LabTextSecondary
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
  controller: ShmController = viewModel<ShmViewModel>().controller,
  dampedController: DampedOscillatorController = viewModel<DampedOscillatorViewModel>().controller,
  forcedController: ForcedOscillatorController = viewModel<ForcedOscillatorViewModel>().controller,
  frequencyResponseController: FrequencyResponseController = viewModel<FrequencyResponseViewModel>().controller,
  coupledController: CoupledOscillatorController = viewModel<CoupledOscillatorViewModel>().controller,
  waveController: WaveController = viewModel<WaveViewModel>().controller,
  waveInterferenceController: WaveInterferenceController = viewModel<WaveInterferenceViewModel>().controller,
  waveStandingController: WaveStandingModesController = viewModel<WaveStandingModesViewModel>().controller,
  pendulumController: SimplePendulumController = viewModel<SimplePendulumViewModel>().controller,
  physicalPendulumController: PhysicalPendulumController = viewModel<PhysicalPendulumViewModel>().controller,
  torsionalPendulumController: TorsionalPendulumController = viewModel<TorsionalPendulumViewModel>().controller,
  coupledOscillatorsController: CoupledOscillatorsController = viewModel<CoupledOscillatorsViewModel>().controller,
  coupledPendulumsController: CoupledPendulumsController = viewModel<CoupledPendulumsViewModel>().controller,
  superpositionController: OscillationSuperpositionController = viewModel<OscillationSuperpositionViewModel>().controller,
  beatsController: BeatsController = viewModel<BeatsViewModel>().controller,
  lissajousController: LissajousFiguresController = viewModel<LissajousFiguresViewModel>().controller,
  wavePropagationController: WavePropagationController = viewModel<WavePropagationViewModel>().controller,
  waveTypesController: WaveTypesController = viewModel<WaveTypesViewModel>().controller,
  waveEquationController: WaveEquationController = viewModel<WaveEquationViewModel>().controller,
  wavePhaseController: WaveDisplacementPhaseController = viewModel<WaveDisplacementPhaseViewModel>().controller,
  waveEnergyPowerController: WaveEnergyPowerController = viewModel<WaveEnergyPowerViewModel>().controller,
  waveIntensityController: WaveIntensityController = viewModel<WaveIntensityViewModel>().controller,
  waveSuperpositionController: WaveSuperpositionController = viewModel<WaveSuperpositionViewModel>().controller,
  waveReflectionController: WaveReflectionController = viewModel<WaveReflectionViewModel>().controller,
  waveTransmissionController: WaveTransmissionController = viewModel<WaveTransmissionViewModel>().controller,
  waveDiffractionController: WaveDiffractionController = viewModel<WaveDiffractionViewModel>().controller,
  waveRefractionController: WaveRefractionController = viewModel<WaveRefractionViewModel>().controller,
  waveInterferenceLabController: WaveInterferenceLabController = viewModel<WaveInterferenceLabViewModel>().controller,
  constructiveController: ConstructiveInterferenceController = viewModel<ConstructiveInterferenceViewModel>().controller,
  destructiveController: DestructiveInterferenceController = viewModel<DestructiveInterferenceViewModel>().controller,
  initialMode: OscillationsMode = OscillationsMode.SHM,
  initialWaveSubMode: StringWaveSubMode = StringWaveSubMode.SINGLE_WAVE,
  modifier: Modifier = Modifier,
) {
  var activeMode by rememberSaveable { mutableStateOf(initialMode) }

  Column(
    modifier = modifier
      .fillMaxSize()
      .background(LabCanvasBg)
      .testTag("oscillations_screen"),
  ) {
    MotionModeSelectorBar(
      activeMode = activeMode,
      onSelectMode = { activeMode = it },
    )

    Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
      when (activeMode) {
        OscillationsMode.SHM -> ShmOscillatorContent(controller = controller)
        OscillationsMode.DAMPED -> DampedOscillatorContent(controller = dampedController)
        OscillationsMode.FORCED -> ForcedOscillatorContent(
          controller = forcedController,
          frequencyResponseController = frequencyResponseController,
        )
        OscillationsMode.COUPLED -> CoupledOscillatorContent(controller = coupledController)
        OscillationsMode.STRING_WAVES -> WaveOscillatorContent(
          controller = waveController,
          interferenceController = waveInterferenceController,
          standingController = waveStandingController,
          initialSubMode = initialWaveSubMode,
        )
        OscillationsMode.PENDULUM -> SimplePendulumContent(controller = pendulumController)
        OscillationsMode.PHYSICAL_PENDULUM -> PhysicalPendulumContent(controller = physicalPendulumController)
        OscillationsMode.TORSIONAL_PENDULUM -> TorsionalPendulumContent(controller = torsionalPendulumController)
        OscillationsMode.COUPLED_OSCILLATORS -> CoupledOscillatorsContent(controller = coupledOscillatorsController)
        OscillationsMode.COUPLED_PENDULUMS -> CoupledPendulumsContent(controller = coupledPendulumsController)
        OscillationsMode.SUPERPOSITION -> OscillationSuperpositionContent(controller = superpositionController)
        OscillationsMode.BEATS -> BeatsContent(controller = beatsController)
        OscillationsMode.LISSAJOUS_FIGURES -> LissajousFiguresContent(controller = lissajousController)
        OscillationsMode.WAVE_PROPAGATION -> WavePropagationContent(controller = wavePropagationController)
        OscillationsMode.WAVE_TYPES -> WaveTypesContent(controller = waveTypesController)
        OscillationsMode.WAVE_EQUATION -> WaveEquationContent(controller = waveEquationController)
        OscillationsMode.WAVE_DISPLACEMENT_PHASE -> WaveDisplacementPhaseContent(controller = wavePhaseController)
        OscillationsMode.WAVE_ENERGY_POWER -> WaveEnergyPowerContent(controller = waveEnergyPowerController)
        OscillationsMode.WAVE_INTENSITY -> WaveIntensityContent(controller = waveIntensityController)
        OscillationsMode.WAVE_SUPERPOSITION -> WaveSuperpositionContent(controller = waveSuperpositionController)
        OscillationsMode.WAVE_REFLECTION -> WaveReflectionContent(controller = waveReflectionController)
        OscillationsMode.WAVE_TRANSMISSION -> WaveTransmissionContent(controller = waveTransmissionController)
        OscillationsMode.WAVE_DIFFRACTION -> WaveDiffractionContent(controller = waveDiffractionController)
        OscillationsMode.WAVE_REFRACTION -> WaveRefractionContent(controller = waveRefractionController)
        OscillationsMode.WAVE_INTERFERENCE -> WaveInterferenceLabContent(controller = waveInterferenceLabController)
        OscillationsMode.CONSTRUCTIVE_INTERFERENCE -> ConstructiveInterferenceContent(controller = constructiveController)
        OscillationsMode.DESTRUCTIVE_INTERFERENCE -> DestructiveInterferenceContent(controller = destructiveController)
      }
    }
  }
}

@Composable
private fun MotionModeSelectorBar(
  activeMode: OscillationsMode,
  onSelectMode: (OscillationsMode) -> Unit,
) {
  Surface(
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = Modifier
      .fillMaxWidth()
      .testTag("oscillations_mode_selector"),
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 10.dp, vertical = 4.dp),
      verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        MotionModeTab(
          label = stringResource(R.string.osc_mode_shm),
          selected = activeMode == OscillationsMode.SHM,
          onClick = { onSelectMode(OscillationsMode.SHM) },
          testTag = "oscillations_mode_shm_tab",
          modifier = Modifier.weight(1f),
        )
        MotionModeTab(
          label = stringResource(R.string.osc_mode_damped),
          selected = activeMode == OscillationsMode.DAMPED,
          onClick = { onSelectMode(OscillationsMode.DAMPED) },
          testTag = "oscillations_mode_damped_tab",
          modifier = Modifier.weight(1f),
        )
        MotionModeTab(
          label = stringResource(R.string.osc_mode_forced),
          selected = activeMode == OscillationsMode.FORCED,
          onClick = { onSelectMode(OscillationsMode.FORCED) },
          testTag = "oscillations_mode_forced_tab",
          modifier = Modifier.weight(1f),
        )
      }
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        MotionModeTab(
          label = stringResource(R.string.osc_mode_coupled),
          selected = activeMode == OscillationsMode.COUPLED,
          onClick = { onSelectMode(OscillationsMode.COUPLED) },
          testTag = "oscillations_mode_coupled_tab",
          modifier = Modifier.weight(1f),
        )
        MotionModeTab(
          label = stringResource(R.string.osc_mode_string_waves),
          selected = activeMode == OscillationsMode.STRING_WAVES,
          onClick = { onSelectMode(OscillationsMode.STRING_WAVES) },
          testTag = "oscillations_mode_wave_tab",
          modifier = Modifier.weight(1f),
        )
        MotionModeTab(
          label = stringResource(R.string.osc_mode_coupled_w16),
          selected = activeMode == OscillationsMode.COUPLED_OSCILLATORS,
          onClick = { onSelectMode(OscillationsMode.COUPLED_OSCILLATORS) },
          testTag = "oscillations_mode_coupled_w16_tab",
          modifier = Modifier.weight(1f),
        )
      }
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        MotionModeTab(
          label = stringResource(R.string.osc_mode_pendulum),
          selected = activeMode == OscillationsMode.PENDULUM,
          onClick = { onSelectMode(OscillationsMode.PENDULUM) },
          testTag = "oscillations_mode_pendulum_tab",
          modifier = Modifier.weight(1f),
        )
        MotionModeTab(
          label = stringResource(R.string.osc_mode_physical_pendulum),
          selected = activeMode == OscillationsMode.PHYSICAL_PENDULUM,
          onClick = { onSelectMode(OscillationsMode.PHYSICAL_PENDULUM) },
          testTag = "oscillations_mode_physical_pendulum_tab",
          modifier = Modifier.weight(1f),
        )
        MotionModeTab(
          label = stringResource(R.string.osc_mode_torsional_pendulum),
          selected = activeMode == OscillationsMode.TORSIONAL_PENDULUM,
          onClick = { onSelectMode(OscillationsMode.TORSIONAL_PENDULUM) },
          testTag = "oscillations_mode_torsional_pendulum_tab",
          modifier = Modifier.weight(1f),
        )
      }
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        MotionModeTab(
          label = stringResource(R.string.osc_mode_coupled_pendulums),
          selected = activeMode == OscillationsMode.COUPLED_PENDULUMS,
          onClick = { onSelectMode(OscillationsMode.COUPLED_PENDULUMS) },
          testTag = "oscillations_mode_coupled_pendulums_tab",
          modifier = Modifier.weight(1f),
        )
        MotionModeTab(
          label = stringResource(R.string.osc_mode_superposition),
          selected = activeMode == OscillationsMode.SUPERPOSITION,
          onClick = { onSelectMode(OscillationsMode.SUPERPOSITION) },
          testTag = "oscillations_mode_superposition_tab",
          modifier = Modifier.weight(1f),
        )
        MotionModeTab(
          label = stringResource(R.string.osc_mode_beats),
          selected = activeMode == OscillationsMode.BEATS,
          onClick = { onSelectMode(OscillationsMode.BEATS) },
          testTag = "oscillations_mode_beats_tab",
          modifier = Modifier.weight(1f),
        )
      }
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        MotionModeTab(
          label = stringResource(R.string.osc_mode_lissajous),
          selected = activeMode == OscillationsMode.LISSAJOUS_FIGURES,
          onClick = { onSelectMode(OscillationsMode.LISSAJOUS_FIGURES) },
          testTag = "oscillations_mode_lissajous_tab",
          modifier = Modifier.weight(1f),
        )
        MotionModeTab(
          label = stringResource(R.string.osc_mode_wave_propagation),
          selected = activeMode == OscillationsMode.WAVE_PROPAGATION,
          onClick = { onSelectMode(OscillationsMode.WAVE_PROPAGATION) },
          testTag = "oscillations_mode_wave_propagation_tab",
          modifier = Modifier.weight(1f),
        )
        MotionModeTab(
          label = stringResource(R.string.osc_mode_wave_types),
          selected = activeMode == OscillationsMode.WAVE_TYPES,
          onClick = { onSelectMode(OscillationsMode.WAVE_TYPES) },
          testTag = "oscillations_mode_wave_types_tab",
          modifier = Modifier.weight(1f),
        )
      }
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        MotionModeTab(
          label = stringResource(R.string.osc_mode_wave_equation),
          selected = activeMode == OscillationsMode.WAVE_EQUATION,
          onClick = { onSelectMode(OscillationsMode.WAVE_EQUATION) },
          testTag = "oscillations_mode_wave_equation_tab",
          modifier = Modifier.weight(1f),
        )
        MotionModeTab(
          label = stringResource(R.string.osc_mode_wave_phase),
          selected = activeMode == OscillationsMode.WAVE_DISPLACEMENT_PHASE,
          onClick = { onSelectMode(OscillationsMode.WAVE_DISPLACEMENT_PHASE) },
          testTag = "oscillations_mode_wave_phase_tab",
          modifier = Modifier.weight(1f),
        )
        MotionModeTab(
          label = stringResource(R.string.osc_mode_wave_energy_power),
          selected = activeMode == OscillationsMode.WAVE_ENERGY_POWER,
          onClick = { onSelectMode(OscillationsMode.WAVE_ENERGY_POWER) },
          testTag = "oscillations_mode_wave_energy_power_tab",
          modifier = Modifier.weight(1f),
        )
      }
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        MotionModeTab(
          label = stringResource(R.string.osc_mode_wave_intensity),
          selected = activeMode == OscillationsMode.WAVE_INTENSITY,
          onClick = { onSelectMode(OscillationsMode.WAVE_INTENSITY) },
          testTag = "oscillations_mode_wave_intensity_tab",
          modifier = Modifier.weight(1f),
        )
        MotionModeTab(
          label = stringResource(R.string.osc_mode_wave_superposition),
          selected = activeMode == OscillationsMode.WAVE_SUPERPOSITION,
          onClick = { onSelectMode(OscillationsMode.WAVE_SUPERPOSITION) },
          testTag = "oscillations_mode_wave_superposition_tab",
          modifier = Modifier.weight(1f),
        )
        MotionModeTab(
          label = stringResource(R.string.osc_mode_wave_reflection),
          selected = activeMode == OscillationsMode.WAVE_REFLECTION,
          onClick = { onSelectMode(OscillationsMode.WAVE_REFLECTION) },
          testTag = "oscillations_mode_wave_reflection_tab",
          modifier = Modifier.weight(1f),
        )
      }
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        MotionModeTab(
          label = stringResource(R.string.osc_mode_wave_transmission),
          selected = activeMode == OscillationsMode.WAVE_TRANSMISSION,
          onClick = { onSelectMode(OscillationsMode.WAVE_TRANSMISSION) },
          testTag = "oscillations_mode_wave_transmission_tab",
          modifier = Modifier.weight(1f),
        )
        MotionModeTab(
          label = stringResource(R.string.osc_mode_wave_diffraction),
          selected = activeMode == OscillationsMode.WAVE_DIFFRACTION,
          onClick = { onSelectMode(OscillationsMode.WAVE_DIFFRACTION) },
          testTag = "oscillations_mode_wave_diffraction_tab",
          modifier = Modifier.weight(1f),
        )
        MotionModeTab(
          label = stringResource(R.string.osc_mode_wave_refraction),
          selected = activeMode == OscillationsMode.WAVE_REFRACTION,
          onClick = { onSelectMode(OscillationsMode.WAVE_REFRACTION) },
          testTag = "oscillations_mode_wave_refraction_tab",
          modifier = Modifier.weight(1f),
        )
      }
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        MotionModeTab(
          label = stringResource(R.string.osc_mode_wave_interference),
          selected = activeMode == OscillationsMode.WAVE_INTERFERENCE,
          onClick = { onSelectMode(OscillationsMode.WAVE_INTERFERENCE) },
          testTag = "oscillations_mode_wave_interference_tab",
          modifier = Modifier.weight(1f),
        )
        MotionModeTab(
          label = stringResource(R.string.osc_mode_constructive_interference),
          selected = activeMode == OscillationsMode.CONSTRUCTIVE_INTERFERENCE,
          onClick = { onSelectMode(OscillationsMode.CONSTRUCTIVE_INTERFERENCE) },
          testTag = "oscillations_mode_constructive_interference_tab",
          modifier = Modifier.weight(1f),
        )
        MotionModeTab(
          label = stringResource(R.string.osc_mode_destructive_interference),
          selected = activeMode == OscillationsMode.DESTRUCTIVE_INTERFERENCE,
          onClick = { onSelectMode(OscillationsMode.DESTRUCTIVE_INTERFERENCE) },
          testTag = "oscillations_mode_destructive_interference_tab",
          modifier = Modifier.weight(1f),
        )
      }
    }
  }
}

@Composable
private fun MotionModeTab(
  label: String,
  selected: Boolean,
  onClick: () -> Unit,
  testTag: String,
  modifier: Modifier = Modifier,
) {
  Surface(
    onClick = onClick,
    shape = RoundedCornerShape(10.dp),
    color = if (selected) LabCyanContainer else LabSurfaceElevated,
    border = BorderStroke(1.dp, if (selected) LabCyan else LabBorderSubtle),
    modifier = modifier
      .heightIn(min = 48.dp)
      .testTag(testTag),
  ) {
    Box(
      contentAlignment = Alignment.Center,
      modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
    ) {
      Text(
        text = label,
        style = MaterialTheme.typography.titleSmall.copy(
          fontSize = 10.sp,
          lineHeight = 12.sp,
          fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
        ),
        color = if (selected) LabCyan else LabTextSecondary,
        textAlign = TextAlign.Center,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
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
  initialSubMode: StringWaveSubMode = StringWaveSubMode.SINGLE_WAVE,
) {
  var subMode by rememberSaveable { mutableStateOf(initialSubMode) }

  Column(
    modifier = Modifier
      .fillMaxSize()
      .testTag("wave_mode_content"),
  ) {
    // Internal sub-mode selector: Single Wave (default), Superposition & Interference, Standing Waves
    Surface(
      color = LabSurface,
      border = BorderStroke(1.dp, LabBorderSubtle),
      modifier = Modifier
        .fillMaxWidth()
        .testTag("wave_submode_selector"),
    ) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 10.dp, vertical = 5.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        MotionModeTab(
          label = stringResource(R.string.wave_submode_single),
          selected = subMode == StringWaveSubMode.SINGLE_WAVE,
          onClick = { subMode = StringWaveSubMode.SINGLE_WAVE },
          testTag = "wave_submode_single_tab",
          modifier = Modifier.weight(1f),
        )
        MotionModeTab(
          label = stringResource(R.string.wave_submode_interference),
          selected = subMode == StringWaveSubMode.INTERFERENCE,
          onClick = { subMode = StringWaveSubMode.INTERFERENCE },
          testTag = "wave_submode_interference_tab",
          modifier = Modifier.weight(1f),
        )
        MotionModeTab(
          label = stringResource(R.string.wave_submode_standing),
          selected = subMode == StringWaveSubMode.STANDING_WAVES,
          onClick = { subMode = StringWaveSubMode.STANDING_WAVES },
          testTag = "wave_submode_standing_tab",
          modifier = Modifier.weight(1f),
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
