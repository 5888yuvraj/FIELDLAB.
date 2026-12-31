package com.example.ui.mechanics

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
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
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Replay
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import com.example.ui.designsystem.LabPresetChip
import com.example.ui.designsystem.LabStatusBadge
import com.example.ui.designsystem.LabStatusKind
import com.example.ui.designsystem.LabSurface
import com.example.ui.designsystem.LabSurfaceTone
import com.example.ui.designsystem.LabTokens
import kotlinx.coroutines.isActive
import java.util.Locale

/**
 * Dedicated Precision Bench workspace for **Branch M — Mechanics (`M-A` Kinematics & `M-B` Newtonian Dynamics)**.
 *
 * Mirrors the established `OpticsScreen` architecture:
 * - Grouped filter chips and toggleable inline search.
 * - Canvas-first dark instrument stage with Play/Pause/Reset and time scrubber.
 * - Docked inspector panel on expanded windows (`>= 720.dp`) and modal bottom sheet on compact.
 * - Lifecycle-aware `withFrameNanos` playback paused automatically on `ON_PAUSE`/`ON_STOP`.
 * - Guarded one-shot `launchKey` consumption so manual mode switches never revert.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MechanicsScreen(
  initialMode: MechanicsMode = MechanicsMode.DISTANCE_DISPLACEMENT,
  launchKey: String? = null,
  modifier: Modifier = Modifier,
  workspaceViewModel: MechanicsWorkspaceViewModel = viewModel(),
) {
  var activeMode by rememberSaveable { mutableStateOf(initialMode) }
  var appliedLaunchKey by rememberSaveable { mutableStateOf<String?>(null) }
  var selectedGroup by rememberSaveable { mutableStateOf(MechanicsModeGroup.ALL) }
  var searchQuery by rememberSaveable { mutableStateOf("") }
  var showSearch by rememberSaveable { mutableStateOf(false) }
  var activeInspectorTab by rememberSaveable { mutableStateOf(MechanicsInspectorTab.CONTROLS) }
  var showInspectorSheet by rememberSaveable { mutableStateOf(false) }
  var isPlaying by rememberSaveable { mutableStateOf(false) }
  var isLifecycleResumed by remember { mutableStateOf(true) }
  var playbackProbeFrac by remember { mutableStateOf<Float?>(null) }

  LaunchedEffect(launchKey, initialMode) {
    if (launchKey != null && launchKey != appliedLaunchKey) {
      appliedLaunchKey = launchKey
      activeMode = initialMode
      isPlaying = false
      playbackProbeFrac = null
    }
  }

  val lifecycleOwner = LocalLifecycleOwner.current
  DisposableEffect(lifecycleOwner, activeMode) {
    val observer = LifecycleEventObserver { _, event ->
      when (event) {
        Lifecycle.Event.ON_RESUME -> isLifecycleResumed = true
        Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> {
          isLifecycleResumed = false
          isPlaying = false
          playbackProbeFrac?.let { frac ->
            workspaceViewModel.setProbeFraction(activeMode, frac)
            playbackProbeFrac = null
          }
        }
        else -> Unit
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
  }

  val uiState by workspaceViewModel.uiState.collectAsStateWithLifecycle()
  val snapshot = remember(activeMode, uiState) { workspaceViewModel.evaluate(activeMode, uiState) }
  val filteredModes = remember(selectedGroup, searchQuery) {
    MechanicsMode.filterModes(group = selectedGroup, query = searchQuery)
  }

  val canAnimate = activeMode.supportsPlayback && snapshot.tMaxS > 0.0 && snapshot.errorMessage == null
  val probeFraction = if (snapshot.tMaxS > 1e-9) {
    (snapshot.tProbeS / snapshot.tMaxS).toFloat().coerceIn(0f, 1f)
  } else {
    0f
  }
  val usesDeferredPlayback =
    activeMode.isDynamicsMode ||
      activeMode.isWorkEnergyMode ||
      activeMode.isAdvancedMechanicsMode ||
      activeMode.isExtendedMechanicsMode
  val displayProbeFraction = if (usesDeferredPlayback && playbackProbeFrac != null) {
    playbackProbeFrac!!
  } else {
    probeFraction
  }

  LaunchedEffect(isPlaying, isLifecycleResumed, activeMode, snapshot.tMaxS) {
    if (!isPlaying || !isLifecycleResumed || !canAnimate) return@LaunchedEffect
    var lastNanos = 0L
    var currentFrac = displayProbeFraction
    while (isActive) {
      withFrameNanos { frameNanos ->
        if (lastNanos != 0L) {
          val dtSec = ((frameNanos - lastNanos) / 1_000_000_000.0).coerceIn(0.0, 0.05)
          val speed = 1.0 / snapshot.tMaxS.coerceIn(2.0, 12.0)
          currentFrac = ((currentFrac + dtSec * speed) % 1.0).toFloat()
          if (usesDeferredPlayback) {
            playbackProbeFrac = currentFrac
          } else {
            workspaceViewModel.setProbeFraction(activeMode, currentFrac)
          }
        }
        lastNanos = frameNanos
      }
    }
  }

  val colors = LabTokens.colors
  val spacing = LabTokens.spacing
  val mechAccent = colors.branches.accentFor(LabBranchId.MECHANICS)

  BoxWithConstraints(
    modifier = modifier
      .fillMaxSize()
      .background(colors.canvasBg)
      .testTag("mechanics_screen"),
  ) {
    val isWide = maxWidth >= 720.dp
    val inspectorWidth = (maxWidth * 0.34f).coerceIn(296.dp, 344.dp)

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
              color = mechAccent,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }

          LabStatusBadge(
            label = snapshot.regimeLabel,
            kind = if (snapshot.errorMessage != null) LabStatusKind.ERROR else LabStatusKind.READY,
            accentOverride = if (snapshot.errorMessage == null) mechAccent else null,
            testTag = "mechanics_status_badge",
          )

          IconButton(
            onClick = { showSearch = !showSearch },
            modifier = Modifier.testTag("mechanics_search_toggle_button"),
          ) {
            Icon(
              imageVector = if (showSearch) Icons.Outlined.Close else Icons.Outlined.Search,
              contentDescription = stringResource(R.string.cd_mech_toggle_search),
              tint = colors.textSecondary,
            )
          }

          if (!isWide) {
            IconButton(
              onClick = { showInspectorSheet = true },
              modifier = Modifier.testTag("mechanics_inspector_open_button"),
            ) {
              Icon(
                imageVector = Icons.Outlined.Tune,
                contentDescription = stringResource(R.string.cd_mech_open_inspector),
                tint = mechAccent,
              )
            }
          }
        }
        HorizontalDivider(color = colors.divider)

        if (showSearch) {
          OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            singleLine = true,
            placeholder = { Text(stringResource(R.string.mech_search_hint)) },
            trailingIcon = {
              if (searchQuery.isNotEmpty()) {
                IconButton(
                  onClick = { searchQuery = "" },
                  modifier = Modifier.testTag("mechanics_search_clear_button"),
                ) {
                  Icon(
                    imageVector = Icons.Outlined.Close,
                    contentDescription = stringResource(R.string.cd_mech_clear_search),
                  )
                }
              }
            },
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = spacing.sm, vertical = spacing.xs)
              .testTag("mechanics_search_input"),
          )
        }

        // Grouped filter chips + mode strip.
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
            MechanicsModeGroup.entries.forEach { group ->
              LabPresetChip(
                label = stringResource(group.labelRes),
                selected = selectedGroup == group,
                onClick = { selectedGroup = group },
                accentColor = mechAccent,
                testTag = "mechanics_group_${group.name.lowercase()}",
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
                  onClick = {
                    activeMode = mode
                    isPlaying = false
                    playbackProbeFrac = null
                  },
                  accentColor = mechAccent,
                  testTag = "mechanics_mode_chip_${mode.curriculumId.lowercase()}",
                )
              }
            }
          } else {
            Text(
              text = stringResource(R.string.mech_empty_search),
              style = LabTokens.typography.bodySecondary,
              color = colors.textMuted,
              modifier = Modifier.padding(vertical = spacing.xs),
            )
          }
        }
        HorizontalDivider(color = colors.divider)

        // Scrollable canvas-first simulation stage.
        Column(
          modifier = Modifier
            .weight(1f)
            .widthIn(max = 760.dp)
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(spacing.sm)
            .testTag("mechanics_mode_content_${activeMode.curriculumId.lowercase()}"),
          verticalArrangement = Arrangement.spacedBy(spacing.sm),
        ) {
          LabSurface(
            tone = LabSurfaceTone.BASE,
            contentPadding = PaddingValues(spacing.xs),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Box(
              modifier = Modifier
                .fillMaxWidth()
                .height(296.dp),
            ) {
              MechanicsStageCanvas(
                mode = activeMode,
                snapshot = snapshot,
                accentColor = mechAccent,
                contentDescription = stringResource(activeMode.summaryRes),
                playbackProbeFrac = if (usesDeferredPlayback) playbackProbeFrac else null,
              )
            }
          }

          if (canAnimate) {
            LabSurface(
              tone = LabSurfaceTone.CONTAINER,
              contentPadding = PaddingValues(horizontal = spacing.xs, vertical = spacing.xxs),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.xs),
              ) {
                IconButton(
                  onClick = {
                    if (isPlaying && usesDeferredPlayback) {
                      playbackProbeFrac?.let { frac ->
                        workspaceViewModel.setProbeFraction(activeMode, frac)
                      }
                      playbackProbeFrac = null
                    }
                    isPlaying = !isPlaying
                  },
                  modifier = Modifier.testTag("mechanics_play_pause_button"),
                ) {
                  Icon(
                    imageVector = if (isPlaying) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                    contentDescription = stringResource(
                      if (isPlaying) R.string.cd_mech_pause else R.string.cd_mech_play,
                    ),
                    tint = mechAccent,
                  )
                }
                IconButton(
                  onClick = {
                    isPlaying = false
                    playbackProbeFrac = null
                    workspaceViewModel.setProbeFraction(activeMode, 0f)
                  },
                  modifier = Modifier.testTag("mechanics_replay_button"),
                ) {
                  Icon(
                    imageVector = Icons.Outlined.Replay,
                    contentDescription = stringResource(R.string.cd_mech_replay),
                    tint = colors.textSecondary,
                  )
                }
                Slider(
                  value = displayProbeFraction,
                  onValueChange = {
                    isPlaying = false
                    playbackProbeFrac = null
                    workspaceViewModel.setProbeFraction(activeMode, it)
                  },
                  colors = SliderDefaults.colors(
                    thumbColor = mechAccent,
                    activeTrackColor = mechAccent,
                    inactiveTrackColor = colors.surface,
                  ),
                  modifier = Modifier
                    .weight(1f)
                    .heightIn(min = spacing.minTouchTarget)
                    .testTag("mechanics_time_scrubber"),
                )
                Text(
                  text = "${String.format(Locale.US, "%.2f", displayProbeFraction * snapshot.tMaxS)} s",
                  style = LabTokens.typography.telemetryValue,
                  color = mechAccent,
                )
              }
            }
          }

          MechanicsMeasurementsPanel(
            metrics = snapshot.metrics,
            accentColor = mechAccent,
          )

          if (!isWide) {
            MechanicsTheoryPanel(
              mode = activeMode,
              snapshot = snapshot,
              accentColor = mechAccent,
            )
          }
        }
      }

      if (isWide) {
        VerticalDivider(color = colors.divider)
        Column(
          modifier = Modifier
            .width(inspectorWidth)
            .fillMaxHeight()
            .background(colors.surface)
            .padding(spacing.sm)
            .verticalScroll(rememberScrollState()),
          verticalArrangement = Arrangement.spacedBy(spacing.sm),
        ) {
          InspectorTabRow(
            activeTab = activeInspectorTab,
            accentColor = mechAccent,
            onSelect = { activeInspectorTab = it },
          )
          when (activeInspectorTab) {
            MechanicsInspectorTab.CONTROLS ->
              MechanicsControlsPanel(activeMode, uiState, mechAccent, workspaceViewModel)
            MechanicsInspectorTab.MEASUREMENTS ->
              MechanicsMeasurementsPanel(snapshot.metrics, mechAccent)
            MechanicsInspectorTab.THEORY ->
              MechanicsTheoryPanel(activeMode, snapshot, mechAccent)
          }
        }
      }
    }

    if (showInspectorSheet && !isWide) {
      val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
      ModalBottomSheet(
        onDismissRequest = { showInspectorSheet = false },
        sheetState = sheetState,
        containerColor = colors.surface,
      ) {
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.sm, vertical = spacing.xs)
            .verticalScroll(rememberScrollState()),
          verticalArrangement = Arrangement.spacedBy(spacing.sm),
        ) {
          InspectorTabRow(
            activeTab = activeInspectorTab,
            accentColor = mechAccent,
            onSelect = { activeInspectorTab = it },
          )
          when (activeInspectorTab) {
            MechanicsInspectorTab.CONTROLS ->
              MechanicsControlsPanel(activeMode, uiState, mechAccent, workspaceViewModel)
            MechanicsInspectorTab.MEASUREMENTS ->
              MechanicsMeasurementsPanel(snapshot.metrics, mechAccent)
            MechanicsInspectorTab.THEORY ->
              MechanicsTheoryPanel(activeMode, snapshot, mechAccent)
          }
        }
      }
    }
  }
}

@Composable
private fun InspectorTabRow(
  activeTab: MechanicsInspectorTab,
  accentColor: androidx.compose.ui.graphics.Color,
  onSelect: (MechanicsInspectorTab) -> Unit,
) {
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .horizontalScroll(rememberScrollState()),
    horizontalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs),
  ) {
    MechanicsInspectorTab.entries.forEach { tab ->
      LabPresetChip(
        label = stringResource(tab.labelRes),
        selected = activeTab == tab,
        onClick = { onSelect(tab) },
        accentColor = accentColor,
        testTag = "mechanics_tab_${tab.name.lowercase()}",
      )
    }
  }
}
