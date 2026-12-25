package com.example

import android.content.Context
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import com.example.physics.IntegratorType
import com.example.physics.InteractionTool
import com.example.physics.PresetId
import com.example.ui.SandboxViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SandboxRobolectricTest {

  @Test
  fun `app name matches FieldLab and has no internet permission`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    assertEquals("FieldLab", context.getString(R.string.app_name))

    val pkgInfo = context.packageManager.getPackageInfo(
      context.packageName,
      PackageManager.GET_PERMISSIONS,
    )
    val perms = pkgInfo.requestedPermissions?.toList().orEmpty()
    assertFalse("App must remain 100% offline with zero INTERNET permission", perms.contains("android.permission.INTERNET"))
  }

  @Test
  fun `view model switches presets, steps deterministically, and tracks telemetry`() {
    val vm = SandboxViewModel()
    assertEquals(PresetId.CYCLOTRON_ORBIT, vm.uiState.value.activePreset)
    assertEquals(1, vm.uiState.value.snapshot.activeParticleCount)
    assertNotNull(vm.uiState.value.snapshot.selectedParticleKE)

    vm.selectPreset(PresetId.VELOCITY_SELECTOR)
    assertEquals(3, vm.uiState.value.snapshot.activeParticleCount)
    assertTrue(vm.uiState.value.showEFieldGrid)

    vm.selectTool(InteractionTool.LAUNCH_PARTICLE)
    assertEquals(InteractionTool.LAUNCH_PARTICLE, vm.uiState.value.activeTool)

    vm.setIntegrator(IntegratorType.RK4)
    assertEquals(IntegratorType.RK4, vm.uiState.value.snapshot.integrator)

    val beforeSteps = vm.uiState.value.snapshot.stepCount
    vm.singleStep()
    assertEquals(beforeSteps + 1L, vm.uiState.value.snapshot.stepCount)
    assertFalse(vm.uiState.value.isRunning)

    vm.selectPreset(PresetId.ELECTRIC_DIPOLE_SLINGSHOT)
    assertEquals(2, vm.engine.pointCharges.size)
    assertEquals(1, vm.engine.particles.size)
  }
}
