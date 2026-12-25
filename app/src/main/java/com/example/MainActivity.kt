package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.SandboxScreen
import com.example.ui.theme.FieldLabTheme
import com.example.ui.theme.LabBorderSubtle
import com.example.ui.theme.LabCanvasBg
import com.example.ui.theme.LabCyan
import com.example.ui.theme.LabCyanContainer
import com.example.ui.theme.LabSurface
import com.example.ui.theme.LabSurfaceElevated
import com.example.ui.theme.LabTextSecondary
import androidx.compose.ui.text.style.TextOverflow
import com.example.ui.acoustics.AcousticsScreen
import com.example.ui.waves.OscillationsScreen

/** Top-level physics modules exposed in FieldLab. */
enum class FieldLabModule {
  ELECTROMAGNETISM,
  OSCILLATIONS,
  ACOUSTICS,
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
  initialModule: FieldLabModule = FieldLabModule.ELECTROMAGNETISM,
) {
  var activeModule by rememberSaveable { mutableStateOf(initialModule) }

  Column(
    modifier = Modifier
      .fillMaxSize()
      .background(LabCanvasBg)
      .statusBarsPadding()
      .navigationBarsPadding(),
  ) {
    ModuleSelectorBar(
      activeModule = activeModule,
      onSelectModule = { activeModule = it },
    )

    Box(modifier = Modifier.weight(1f)) {
      when (activeModule) {
        FieldLabModule.ELECTROMAGNETISM -> {
          SandboxScreen(applySystemBarsPadding = false)
        }

        FieldLabModule.OSCILLATIONS -> {
          BackHandler {
            activeModule = FieldLabModule.ELECTROMAGNETISM
          }
          OscillationsScreen()
        }

        FieldLabModule.ACOUSTICS -> {
          BackHandler {
            activeModule = FieldLabModule.ELECTROMAGNETISM
          }
          AcousticsScreen()
        }
      }
    }
  }
}

@Composable
private fun ModuleSelectorBar(
  activeModule: FieldLabModule,
  onSelectModule: (FieldLabModule) -> Unit,
) {
  Surface(
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = Modifier
      .fillMaxWidth()
      .testTag("module_selector_bar"),
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 10.dp, vertical = 4.dp),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      ModuleTab(
        label = stringResource(R.string.module_electromagnetism),
        selected = activeModule == FieldLabModule.ELECTROMAGNETISM,
        onClick = { onSelectModule(FieldLabModule.ELECTROMAGNETISM) },
        testTag = "module_electromagnetism_tab",
        modifier = Modifier.weight(1f),
      )
      ModuleTab(
        label = stringResource(R.string.module_oscillations),
        selected = activeModule == FieldLabModule.OSCILLATIONS,
        onClick = { onSelectModule(FieldLabModule.OSCILLATIONS) },
        testTag = "module_oscillations_tab",
        modifier = Modifier.weight(1f),
      )
      ModuleTab(
        label = stringResource(R.string.module_acoustics),
        selected = activeModule == FieldLabModule.ACOUSTICS,
        onClick = { onSelectModule(FieldLabModule.ACOUSTICS) },
        testTag = "module_acoustics_tab",
        modifier = Modifier.weight(1f),
      )
    }
  }
}

@Composable
private fun ModuleTab(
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
      modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
      Text(
        text = label,
        style = MaterialTheme.typography.titleSmall.copy(
          fontSize = 11.sp,
          fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
        ),
        color = if (selected) LabCyan else LabTextSecondary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}
