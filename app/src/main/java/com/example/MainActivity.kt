package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.curriculum.CurriculumLaunchTarget
import com.example.curriculum.CurriculumSearchFilter
import com.example.ui.SandboxScreen
import com.example.ui.acoustics.AcousticsExperience
import com.example.ui.acoustics.AcousticsScreen
import com.example.ui.circuits.CurrentElectricityScreen
import com.example.ui.circuits.CurrentMode
import com.example.ui.curriculum.CurriculumExplorerScreen
import com.example.ui.designsystem.LabBranchId
import com.example.ui.designsystem.LabTokens
import com.example.ui.electronics.ElectronicsMode
import com.example.ui.electronics.ElectronicsScreen
import com.example.ui.electrostatics.ElectrostaticsMode
import com.example.ui.electrostatics.ElectrostaticsScreen
import com.example.ui.fluids.FluidMode
import com.example.ui.fluids.FluidScreen
import com.example.ui.gravitation.GravitationMode
import com.example.ui.gravitation.GravitationScreen
import com.example.ui.home.HomeDashboardScreen
import com.example.ui.magnetism.MagnetismMode
import com.example.ui.magnetism.MagnetismScreen
import com.example.ui.mechanics.MechanicsMode
import com.example.ui.mechanics.MechanicsScreen
import com.example.ui.mf.MathMode
import com.example.ui.mf.MathScreen
import com.example.ui.navigation.FieldLabBackStack
import com.example.ui.navigation.FieldLabRoute
import com.example.ui.navigation.rememberFieldLabBackStack
import com.example.ui.optics.OpticsMode
import com.example.ui.optics.OpticsScreen
import com.example.ui.thermal.ThermalMode
import com.example.ui.thermal.ThermalScreen
import com.example.ui.theme.FieldLabTheme
import com.example.ui.waves.OscillationsMode
import com.example.ui.waves.OscillationsScreen
import com.example.ui.waves.StringWaveSubMode

/** Top-level physics modules exposed in FieldLab. */
enum class FieldLabModule {
  ELECTROMAGNETISM,
  OSCILLATIONS,
  ACOUSTICS,
  OPTICS,
  MECHANICS,
  GRAVITATION,
}

class MainActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge(
      statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
      navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
    )
    setContent {
      FieldLabTheme {
        FieldLabRoot()
      }
    }
  }
}

@Composable
fun FieldLabRoot(
  initialRoute: FieldLabRoute = FieldLabRoute.Home,
  backStack: FieldLabBackStack = rememberFieldLabBackStack(initialRoute),
) {
  val currentRoute = backStack.current
  val activeLaunch = backStack.activeLaunch

  var savedCurriculumBranch by rememberSaveable { mutableStateOf<String?>(null) }
  var savedCurriculumGroup by rememberSaveable { mutableStateOf<String?>(null) }
  var savedCurriculumQuery by rememberSaveable { mutableStateOf("") }
  var savedCurriculumFilterName by rememberSaveable {
    mutableStateOf(CurriculumSearchFilter.ALL.name)
  }
  var hasActiveCurriculumSession by rememberSaveable { mutableStateOf(false) }

  // Clear saved explorer session once Curriculum is no longer in the back stack.
  LaunchedEffect(backStack.size, currentRoute) {
    if (backStack.snapshot().none { it is FieldLabRoute.Curriculum }) {
      hasActiveCurriculumSession = false
      savedCurriculumBranch = null
      savedCurriculumGroup = null
      savedCurriculumQuery = ""
      savedCurriculumFilterName = CurriculumSearchFilter.ALL.name
    }
  }

  BackHandler(enabled = backStack.canPop) {
    backStack.pop()
  }

  Column(
    modifier = Modifier
      .fillMaxSize()
      .background(LabTokens.colors.canvasBg)
      .statusBarsPadding()
      .navigationBarsPadding(),
  ) {
    if (currentRoute != FieldLabRoute.Home) {
      FieldLabShellTopBar(
        route = currentRoute,
        onBack = { backStack.pop() },
        onHome = { backStack.returnHome() },
      )
    }

    Box(modifier = Modifier.weight(1f)) {
      when (currentRoute) {
        FieldLabRoute.Home -> {
          HomeDashboardScreen(
            onOpenRoute = { route -> backStack.navigateTo(route) },
          )
        }

        FieldLabRoute.Electromagnetism -> {
          val emTarget = activeLaunch?.target as? CurriculumLaunchTarget.Electromagnetism
          SandboxScreen(
            applySystemBarsPadding = false,
            initialPreset = emTarget?.preset,
            launchKey = activeLaunch?.launchKey?.takeIf { emTarget != null },
          )
        }

        FieldLabRoute.Oscillations -> {
          val oscTarget = activeLaunch?.target as? CurriculumLaunchTarget.Oscillations
          OscillationsScreen(
            initialMode = oscTarget?.mode ?: OscillationsMode.SHM,
            initialWaveSubMode = oscTarget?.waveSubMode ?: StringWaveSubMode.SINGLE_WAVE,
            launchKey = activeLaunch?.launchKey?.takeIf { oscTarget != null },
          )
        }

        FieldLabRoute.Acoustics -> {
          val acousticsTarget = activeLaunch?.target as? CurriculumLaunchTarget.Acoustics
          AcousticsScreen(
            initialExperience = acousticsTarget?.experience ?: AcousticsExperience.UNIFORM_MEDIUM,
            launchKey = activeLaunch?.launchKey?.takeIf { acousticsTarget != null },
          )
        }

        FieldLabRoute.Optics -> {
          val opticsTarget = activeLaunch?.target as? CurriculumLaunchTarget.Optics
          OpticsScreen(
            initialMode = opticsTarget?.mode ?: OpticsMode.REFLECTION_LAWS,
            launchKey = activeLaunch?.launchKey?.takeIf { opticsTarget != null },
          )
        }

        FieldLabRoute.Mechanics -> {
          val mechTarget = activeLaunch?.target as? CurriculumLaunchTarget.Mechanics
          MechanicsScreen(
            initialMode = mechTarget?.mode ?: MechanicsMode.DISTANCE_DISPLACEMENT,
            launchKey = activeLaunch?.launchKey?.takeIf { mechTarget != null },
          )
        }

        FieldLabRoute.Gravitation -> {
          val gravTarget = activeLaunch?.target as? CurriculumLaunchTarget.Gravitation
          GravitationScreen(
            initialMode = gravTarget?.mode ?: GravitationMode.UNIVERSAL_LAW,
            launchKey = activeLaunch?.launchKey?.takeIf { gravTarget != null },
          )
        }

        FieldLabRoute.Fluids -> {
          val fluidTarget = activeLaunch?.target as? CurriculumLaunchTarget.Fluids
          FluidScreen(
            initialMode = fluidTarget?.mode ?: FluidMode.STATES_OF_MATTER,
            launchKey = activeLaunch?.launchKey?.takeIf { fluidTarget != null },
          )
        }

        FieldLabRoute.Electrostatics -> {
          val electroTarget = activeLaunch?.target as? CurriculumLaunchTarget.Electrostatics
          ElectrostaticsScreen(
            initialMode = electroTarget?.mode ?: ElectrostaticsMode.ELECTRIC_CHARGE,
            launchKey = activeLaunch?.launchKey?.takeIf { electroTarget != null },
          )
        }

        FieldLabRoute.CurrentElectricity -> {
          val currentTarget = activeLaunch?.target as? CurriculumLaunchTarget.CurrentElectricity
          CurrentElectricityScreen(
            initialMode = currentTarget?.mode ?: CurrentMode.ELECTRIC_CURRENT,
            launchKey = activeLaunch?.launchKey?.takeIf { currentTarget != null },
          )
        }

        FieldLabRoute.Electronics -> {
          val elecTarget = activeLaunch?.target as? CurriculumLaunchTarget.Electronics
          ElectronicsScreen(
            initialMode = elecTarget?.mode ?: ElectronicsMode.SEMICONDUCTOR_FUNDAMENTALS,
            launchKey = activeLaunch?.launchKey?.takeIf { elecTarget != null },
          )
        }

        FieldLabRoute.Magnetism -> {
          val magTarget = activeLaunch?.target as? CurriculumLaunchTarget.Magnetism
          MagnetismScreen(
            initialMode = magTarget?.mode ?: MagnetismMode.MAGNETIC_FIELDS,
            launchKey = activeLaunch?.launchKey?.takeIf { magTarget != null },
          )
        }

        FieldLabRoute.Thermal -> {
          val thermalTarget = activeLaunch?.target as? CurriculumLaunchTarget.Thermal
          ThermalScreen(
            initialMode = thermalTarget?.mode ?: ThermalMode.T1_TEMPERATURE,
            launchKey = activeLaunch?.launchKey?.takeIf { thermalTarget != null },
          )
        }

        FieldLabRoute.MathFoundations -> {
          val mfTarget = activeLaunch?.target as? CurriculumLaunchTarget.MathFoundations
          MathScreen(
            initialMode = mfTarget?.mode ?: MathMode.MF1_SCALARS_VECTORS,
            launchKey = activeLaunch?.launchKey?.takeIf { mfTarget != null },
          )
        }

        is FieldLabRoute.Curriculum -> {
          val restoredFilter = runCatching {
            CurriculumSearchFilter.valueOf(savedCurriculumFilterName)
          }.getOrDefault(CurriculumSearchFilter.ALL)

          CurriculumExplorerScreen(
            initialBranchCode = if (hasActiveCurriculumSession) {
              savedCurriculumBranch
            } else {
              currentRoute.branchCode
            },
            initialGroupCode = if (hasActiveCurriculumSession) {
              savedCurriculumGroup
            } else {
              currentRoute.groupCode
            },
            initialSearchQuery = if (hasActiveCurriculumSession) savedCurriculumQuery else "",
            initialFilter = if (hasActiveCurriculumSession) {
              restoredFilter
            } else {
              CurriculumSearchFilter.ALL
            },
            onContextChanged = { branchCode, groupCode, query, filter ->
              hasActiveCurriculumSession = true
              savedCurriculumBranch = branchCode
              savedCurriculumGroup = groupCode
              savedCurriculumQuery = query
              savedCurriculumFilterName = filter.name
            },
            onOpenLaunchTarget = { target -> backStack.navigateToTarget(target) },
          )
        }
      }
    }
  }
}

@Composable
private fun FieldLabShellTopBar(
  route: FieldLabRoute,
  onBack: () -> Unit,
  onHome: () -> Unit,
) {
  val colors = LabTokens.colors
  val spacing = LabTokens.spacing
  val (titleRes, branchId) = when (route) {
    FieldLabRoute.Electromagnetism -> R.string.module_electromagnetism to LabBranchId.ELECTROMAGNETISM
    FieldLabRoute.Oscillations -> R.string.home_mod_osc_title to LabBranchId.OSCILLATIONS_WAVES
    FieldLabRoute.Acoustics -> R.string.module_acoustics to LabBranchId.ACOUSTICS
    FieldLabRoute.Optics -> R.string.module_optics to LabBranchId.OPTICS
    FieldLabRoute.Mechanics -> R.string.module_mechanics to LabBranchId.MECHANICS
    FieldLabRoute.Gravitation -> R.string.module_gravitation to LabBranchId.GRAVITATION
    FieldLabRoute.Fluids -> R.string.module_fluids to LabBranchId.FLUIDS
    FieldLabRoute.Electrostatics -> R.string.module_electrostatics to LabBranchId.ELECTROMAGNETISM
    FieldLabRoute.CurrentElectricity -> R.string.module_current to LabBranchId.CIRCUITS
    FieldLabRoute.Electronics -> R.string.module_electronics to LabBranchId.CIRCUITS
    FieldLabRoute.Magnetism -> R.string.module_magnetism to LabBranchId.ELECTROMAGNETISM
    FieldLabRoute.Thermal -> R.string.module_thermal to LabBranchId.THERMODYNAMICS
    FieldLabRoute.MathFoundations -> R.string.module_mf to LabBranchId.MATH_FOUNDATIONS
    is FieldLabRoute.Curriculum -> R.string.module_curriculum to LabBranchId.MATH_FOUNDATIONS
    FieldLabRoute.Home -> R.string.app_name to LabBranchId.ELECTROMAGNETISM
  }
  val accent = colors.branches.accentFor(branchId)

  Surface(
    color = colors.surface,
    modifier = Modifier
      .fillMaxWidth()
      .testTag("app_shell_top_bar"),
  ) {
    Column(modifier = Modifier.fillMaxWidth()) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .heightIn(min = spacing.minTouchTarget)
          .padding(horizontal = spacing.xxs),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        IconButton(
          onClick = onBack,
          modifier = Modifier.testTag("app_shell_back_button"),
        ) {
          Icon(
            imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
            contentDescription = stringResource(R.string.nav_back),
            tint = colors.textPrimary,
          )
        }

        Spacer(modifier = Modifier.width(spacing.xxs))

        Row(
          modifier = Modifier.weight(1f),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(spacing.xs),
        ) {
          Box(
            modifier = Modifier
              .size(8.dp)
              .clip(CircleShape)
              .background(accent),
          )
          Text(
            text = stringResource(titleRes),
            style = LabTokens.typography.cardTitle,
            color = colors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.semantics { heading() },
          )
        }

        IconButton(
          onClick = onHome,
          modifier = Modifier.testTag("app_shell_home_button"),
        ) {
          Icon(
            imageVector = Icons.Outlined.Home,
            contentDescription = stringResource(R.string.nav_home),
            tint = colors.textSecondary,
          )
        }
      }

      HorizontalDivider(
        thickness = LabTokens.shapes.dividerThickness,
        color = colors.divider,
      )
    }
  }
}
