package com.example.ui.mf

import com.example.curriculum.CurriculumImplementationRegistry
import com.example.curriculum.CurriculumImplementationStatus
import com.example.curriculum.CurriculumLaunchTarget
import com.example.ui.navigation.FieldLabRoute
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MathWorkspaceTest {

  @Test
  fun catalogMatchesAuthoritativeManifestVerbatim() {
    val candidates = listOf(
      File("curriculum/fieldlab-curriculum-v1.json"),
      File("../curriculum/fieldlab-curriculum-v1.json"),
    )
    val manifestFile = candidates.firstOrNull { it.exists() }
      ?: error("Cannot locate curriculum/fieldlab-curriculum-v1.json from ${File(".").absolutePath}")
    val root = JSONObject(manifestFile.readText())
    val branches = root.getJSONArray("branches")
    val manifestPairs = mutableListOf<Triple<String, String, String>>()
    for (i in 0 until branches.length()) {
      val b = branches.getJSONObject(i)
      if (b.getString("code") == "MF") {
        val groups = b.getJSONArray("groups")
        for (g in 0 until groups.length()) {
          val grp = groups.getJSONObject(g)
          val gCode = grp.getString("code")
          val concepts = grp.getJSONArray("concepts")
          for (c in 0 until concepts.length()) {
            val con = concepts.getJSONObject(c)
            manifestPairs.add(Triple(gCode, con.getString("id"), con.getString("name")))
          }
        }
      }
    }

    assertEquals(55, manifestPairs.size)
    assertEquals(55, MathMode.entries.size)
    manifestPairs.forEachIndexed { idx, (gCode, id, name) ->
      val mode = MathMode.entries[idx]
      assertEquals("ID mismatch at $idx", id, mode.conceptId)
      assertEquals("Title mismatch for $id", name, mode.title)
      assertEquals("Group mismatch for $id", gCode, mode.group.code)
    }
  }

  @Test
  fun launchTargetAndRegistryRoundTripAll55Concepts() {
    MathMode.entries.forEach { mode ->
      val mapping = CurriculumImplementationRegistry.mappingFor(mode.conceptId)
      assertNotNull("Missing registry mapping for ${mode.conceptId}", mapping)
      assertEquals(CurriculumImplementationStatus.READY, mapping!!.status)
      assertTrue(mapping.launchTarget.isExactTarget)
      assertEquals(FieldLabRoute.MathFoundations, mapping.targetRoute)

      val key = mapping.launchTarget.key
      val decoded = CurriculumLaunchTarget.fromKey(key)
      assertEquals(mapping.launchTarget, decoded)
    }
    assertNull(CurriculumLaunchTarget.fromKey("mf:DOES_NOT_EXIST"))
    assertNull(CurriculumLaunchTarget.fromKey("mf:"))
    assertEquals(FieldLabRoute.MathFoundations, FieldLabRoute.fromKey("math_foundations"))
  }

  @Test
  fun viewModelSwitchesGroupsModesSearchAndResetsIsolatedState() {
    val vm = MathWorkspaceViewModel()
    vm.updateFoundations { it.copy(ax = 4.5) }
    vm.selectGroup(MathModeGroup.MF_D)
    assertEquals(MathModeGroup.MF_D, vm.state.value.activeGroup)
    assertEquals(MathMode.MF41_COMPLEX_NUMBERS, vm.state.value.activeMode)

    vm.updateAdvanced { it.copy(fourierHarmonics = 11) }
    vm.resetActiveGroup()
    // MF-D reset restores default harmonics while MF-A stays isolated
    assertEquals(5, vm.state.value.advanced.fourierHarmonics)
    assertEquals(4.5, vm.state.value.foundations.ax, 1e-9)

    vm.updateSearch("curl")
    val matches = vm.state.value.filteredModes()
    assertTrue(matches.any { it == MathMode.MF34_CURL })
    vm.updateSearch("")
    vm.applyLaunch(MathMode.MF55_STABILITY_CONVERGENCE, "launch-1")
    assertEquals(MathMode.MF55_STABILITY_CONVERGENCE, vm.state.value.activeMode)
    assertEquals(MathModeGroup.MF_D, vm.state.value.activeGroup)
  }
}
