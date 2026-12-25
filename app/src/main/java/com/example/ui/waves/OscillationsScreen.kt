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
