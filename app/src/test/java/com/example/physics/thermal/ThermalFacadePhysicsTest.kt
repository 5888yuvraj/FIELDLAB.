package com.example.physics.thermal

import com.example.ui.thermal.ThermalMode
import com.example.ui.thermal.ThermalWorkspaceState
import com.example.ui.thermal.evaluate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Direct unit tests exercising all five Thermal Physics facades (`T1–T105`).
 */
class ThermalFacadePhysicsTest {

  @Test
  fun all105ModesEvaluateCleanlyWithoutErrorOrNaN() {
    ThermalMode.entries.forEach { mode ->
      val out = ThermalWorkspaceState(selectedMode = mode, activeGroup = mode.group).evaluate()
      assertNull("Unexpected error in ${mode.curriculumId}: ${out.errorMessage}", out.errorMessage)
      assertTrue("Expected primary metrics for ${mode.curriculumId}", out.primaryMetrics.size == 3)
      assertTrue("Expected equation readout for ${mode.curriculumId}", out.equationReadout.isNotBlank())
      when (val v = out.visual) {
        is ThermalVisualPayload.LineChart -> {
          assertTrue("Empty series in ${mode.curriculumId}", v.series.isNotEmpty())
          v.series.forEach { s ->
            assertTrue("Short curve in ${mode.curriculumId}", s.xs.size >= 2)
            assertTrue("Non-finite x in ${mode.curriculumId}", s.xs.all { it.isFinite() })
            val allowSingularGap = (mode == ThermalMode.T80_JOULE_THOMSON) ||
              ((mode == ThermalMode.T89_BOSE_EINSTEIN || mode == ThermalMode.T90_CLASSICAL_MB) && s.label.contains("Bose"))
            if (allowSingularGap) {
              assertTrue("Expected >= 2 finite y points in ${mode.curriculumId}/${s.label}", s.ys.count { it.isFinite() } >= 2)
            } else {
              assertTrue("Non-finite y in ${mode.curriculumId}/${s.label}", s.ys.all { it.isFinite() })
            }
          }
        }
        is ThermalVisualPayload.BarChart -> {
          assertTrue("Empty bars in ${mode.curriculumId}", v.bars.isNotEmpty())
          assertTrue("Non-finite bar in ${mode.curriculumId}", v.bars.all { it.value.isFinite() })
        }
        is ThermalVisualPayload.SpinLattice2D -> {
          assertEquals(v.size * v.size, v.spins.size)
        }
      }
    }
  }

  @Test
  fun groupTA_temperatureWaterExpansionCalorimetryAndStress() {
    val tScale = ThermalFundamentalsFacade.evalTemperatureAndScales("T4", 273.15, 273.15, 1.0)
    assertEquals("0.00", tScale.primaryMetrics[1].value) // 0.00 °C

    val eqYes = ThermalFundamentalsFacade.evalTemperatureAndScales("T2", 300.0, 300.5, 1.0)
    assertEquals("Yes", eqYes.primaryMetrics[0].value)
    val eqNo = ThermalFundamentalsFacade.evalTemperatureAndScales("T2", 300.0, 310.0, 1.0)
    assertEquals("No", eqNo.primaryMetrics[0].value)

    val waterPeak = ThermalFundamentalsFacade.evalAnomalousWater(3.98)
    assertTrue(waterPeak.primaryMetrics[0].value.startsWith("999.97"))

    val waterErr = ThermalFundamentalsFacade.evalAnomalousWater(150.0)
    assertNotNull(waterErr.errorMessage)

    val stressHeat = ThermalFundamentalsFacade.evalThermalStress(200.0, 12.0, 50.0, 10.0)
    assertTrue("Heating must give compressive negative stress", stressHeat.primaryMetrics[0].value.startsWith("-"))
    val stressCool = ThermalFundamentalsFacade.evalThermalStress(200.0, 12.0, -50.0, 10.0)
    assertTrue("Cooling must give positive tensile stress", !stressCool.primaryMetrics[0].value.startsWith("-"))

    val phase = ThermalFundamentalsFacade.evalLatentAndPhase("T14", 1.0, 2260.0, 373.15)
    assertTrue(phase.primaryMetrics[0].value.contains("MJ"))
  }

  @Test
  fun groupTB_conductionCompositeConvectionRadiationCoolingHxInsulation() {
    val cond = ThermalHeatTransferFacade.evalConduction("T18", 2.0, 1.0, 0.1, 400.0, 300.0)
    assertEquals("2000.0", cond.primaryMetrics[0].value) // q'' = k*dT/dx = 2000 W/m²
    assertEquals("2.00 kW", cond.primaryMetrics[2].value) // Q̇ = 2.00 kW

    val comp = ThermalHeatTransferFacade.evalCompositeWall(1.0, 0.1, 0.1, 0.1, 1.0, 0.1, 1.0, 400.0, 300.0)
    assertNull(comp.errorMessage)
    assertTrue(comp.detailMetrics.any { it.label.contains("Layer 2") })

    val nat = ThermalHeatTransferFacade.evalConvection("T21", 20.0, 1.0, 350.0, 300.0, 5.0, 0.5)
    assertNull(nat.errorMessage)
    assertTrue(nat.detailMetrics.any { it.label.contains("Rayleigh") })

    val frc = ThermalHeatTransferFacade.evalConvection("T22", 20.0, 1.0, 350.0, 300.0, 10.0, 0.2)
    assertNull(frc.errorMessage)
    assertTrue(frc.detailMetrics.any { it.label.contains("Reynolds") })

    val wien = ThermalHeatTransferFacade.evalRadiation("T25", 5778.0, 300.0, 1.0, 1.0)
    // Sun peak ~0.50 µm
    assertEquals("0.50", wien.primaryMetrics[0].value)

    val hxCounter = ThermalHeatTransferFacade.evalHeatExchanger(200.0, 5.0, 1000.0, 1000.0, 400.0, 300.0, true)
    val hxParallel = ThermalHeatTransferFacade.evalHeatExchanger(200.0, 5.0, 1000.0, 1000.0, 400.0, 300.0, false)
    assertTrue(hxCounter.primaryMetrics[1].value >= hxParallel.primaryMetrics[1].value)

    val insul = ThermalHeatTransferFacade.evalInsulation(0.02, 0.05, 0.08, 10.0, 400.0, 300.0)
    assertEquals("0.80", insul.primaryMetrics[0].value) // r_c = 0.08 / 10 = 0.008 m = 0.80 cm
  }

  @Test
  fun groupTC_kineticSpeedsIdealGasDaltonAndRealGas() {
    val kt = ThermalKineticGasFacade.evalKineticSpeeds("T37", 300.0, 28.0, 101.3, 364.0, 5.0)
    val vrms = kt.primaryMetrics[0].value.toDouble()
    val vmean = kt.primaryMetrics[1].value.toDouble()
    val vp = kt.primaryMetrics[2].value.toDouble()
    assertTrue("Expected v_p < <v> < v_rms", vp < vmean && vmean < vrms)

    val mix = ThermalKineticGasFacade.evalDaltonMixture(0.78, 0.21, 0.01, 22.4, 273.15)
    assertNull(mix.errorMessage)
    assertTrue(mix.primaryMetrics[0].value.contains("kPa"))

    val vdwErr = ThermalKineticGasFacade.evalRealGasVdW("T49", 0.364, 0.0427, 300.0, 0.02)
    assertNotNull("Expected error when V_m <= b", vdwErr.errorMessage)

    val z = ThermalKineticGasFacade.evalRealGasVdW("T50", 0.364, 0.0427, 300.0, 22.4)
    assertNull(z.errorMessage)
    assertTrue(z.visual is ThermalVisualPayload.LineChart)
  }

  @Test
  fun groupTD_processesCyclesCopEntropyMaxwellAndJouleThomson() {
    val isoch = ThermalLawsCyclesFacade.evalProcess("T59", 1.0, 300.0, 10.0, 20.0, 450.0, 1.3, 5.0)
    assertEquals("0 J", isoch.primaryMetrics[2].value) // W = 0

    val carnot = ThermalLawsCyclesFacade.evalCyclesAndMachines("T65", 600.0, 300.0, 10.0, 8.0)
    assertEquals("50.0%", carnot.primaryMetrics[0].value)

    val cop = ThermalLawsCyclesFacade.evalCyclesAndMachines("T68", 300.0, 250.0, 10.0, 8.0)
    assertEquals("6.00", cop.primaryMetrics[1].value) // COP_HP = 300/50
    assertEquals("5.00", cop.primaryMetrics[2].value) // COP_ref = 250/50

    val freeExp = ThermalLawsCyclesFacade.evalProcess("T73", 1.0, 300.0, 10.0, 20.0, 300.0, 1.0, 5.0)
    assertTrue(freeExp.visual is ThermalVisualPayload.BarChart)

    val maxwell = ThermalLawsCyclesFacade.evalMaxwellRelations(1.0, 300.0, 10.0, 5.0)
    assertNull(maxwell.errorMessage)
    assertTrue(maxwell.detailMetrics.size == 4)

    val jtIdeal = ThermalLawsCyclesFacade.evalJouleThomson(0.0, 0.0, 300.0, 25.0)
    assertEquals("0.000", jtIdeal.primaryMetrics[0].value)
  }

  @Test
  fun groupTE_statMechEnsemblesIsingBrownianInfoAndLandauer() {
    val micro = ThermalStatMechFacade.evalMicrocanonical("T82", 20, 18)
    assertNull(micro.errorMessage)

    val canon = ThermalStatMechFacade.evalCanonical("T85", 300.0, 25.0, 100)
    assertTrue(canon.visual is ThermalVisualPayload.LineChart)

    val landauOrd = ThermalStatMechFacade.evalPhaseAndCritical("T94", 250.0, 350.0)
    val landauDis = ThermalStatMechFacade.evalPhaseAndCritical("T94", 450.0, 350.0)
    assertTrue(landauOrd.primaryMetrics[0].value.toDouble() > 0.0)
    assertEquals("0.000", landauDis.primaryMetrics[0].value)

    val ising = ThermalStatMechFacade.evalIsingAndLatticeGas("T96", 8, 120.0, 200.0, 0.0, 42L)
    assertTrue(ising.visual is ThermalVisualPayload.SpinLattice2D)

    val landauer = ThermalStatMechFacade.evalAdvancedModern("T104", 300.0, 0.5, 1.0, 400.0)
    assertEquals("2.871", landauer.primaryMetrics[1].value) // ~2.871 zJ/bit at 300 K

    val shannon = ThermalStatMechFacade.evalAdvancedModern("T103", 300.0, 0.5, 1.0, 400.0)
    assertEquals("1.000", shannon.primaryMetrics[1].value) // 1.000 bit at p = 0.5
  }

  @Test
  fun remediation_t74DebyeContinuousMonotonicAndT79Log10ErrorBars() {
    // 1. T74 Debye solid entropy continuity across T/Theta_D = 0.25 (T = 75 K for Theta_D = 300 K)
    val s74 = (com.example.physics.thermodynamics.ThermodynamicsEngine.debyeSolidEntropyJPerK(1.0, 74.0, 300.0)
      as com.example.physics.thermodynamics.ThermoResult.Ok).value
    val s75 = (com.example.physics.thermodynamics.ThermodynamicsEngine.debyeSolidEntropyJPerK(1.0, 75.0, 300.0)
      as com.example.physics.thermodynamics.ThermoResult.Ok).value
    val s76 = (com.example.physics.thermodynamics.ThermodynamicsEngine.debyeSolidEntropyJPerK(1.0, 76.0, 300.0)
      as com.example.physics.thermodynamics.ThermoResult.Ok).value
    assertTrue("T74 must be strictly monotonic", s74 < s75 && s75 < s76)
    assertTrue("No jump across 75 K", (s75 - s74) < 0.2 && (s76 - s75) < 0.2)
    val s0 = (com.example.physics.thermodynamics.ThermodynamicsEngine.debyeSolidEntropyJPerK(1.0, 0.0, 300.0)
      as com.example.physics.thermodynamics.ThermoResult.Ok).value
    assertEquals(0.0, s0, 1e-12)

    val t74 = ThermalLawsCyclesFacade.evalEntropyAndThirdLaw("T74", 1.0, 100.0, 300.0, 10.0, 20.0, 5.0, debyeTempK = 300.0)
    val t74Line = t74.visual as ThermalVisualPayload.LineChart
    val ys = t74Line.series.first().ys
    for (i in 1 until ys.size) {
      assertTrue("Debye curve must strictly increase", ys[i] > ys[i - 1])
    }

    // 2. T79 Maxwell relations bars match log10(relative error)
    val t79 = ThermalLawsCyclesFacade.evalMaxwellRelations(1.0, 300.0, 10.0, 5.0)
    val t79Bars = t79.visual as ThermalVisualPayload.BarChart
    assertTrue(t79Bars.yLabel.contains("log₁₀"))
    assertEquals(4, t79Bars.bars.size)
    t79Bars.bars.forEach { b ->
      assertTrue("Expected finite log10 error bar < -6, got ${b.value}", b.value.isFinite() && b.value < -6f)
    }
  }

  @Test
  fun remediation_t50VdWNoZeroSpikesAndT80FiniteVmInversionAndIsolation() {
    // 3. T50 zero (0,0) spikes, positive pressures only, subcritical warning at 300 K vs absent at 450 K
    val t50Sub = ThermalKineticGasFacade.evalRealGasVdW("T50", 0.364, 0.0427, 300.0, 10.0)
    assertNotNull("Expected subcritical warning note at 300 K (CO2 Tc ~ 304 K)", t50Sub.note)
    val subLine = t50Sub.visual as ThermalVisualPayload.LineChart
    subLine.series.forEach { s ->
      assertTrue("All plotted P must be finite and positive", s.ys.all { it.isFinite() && it > 0f })
      assertTrue("All plotted V_m must be finite and positive", s.xs.all { it.isFinite() && it > 0f })
    }
    val t50Sup = ThermalKineticGasFacade.evalRealGasVdW("T50", 0.364, 0.0427, 450.0, 10.0)
    assertNull("No subcritical loop warning expected at 450 K", t50Sup.note)

    // 4. T80 finite-V_m inversion temperature < T_inv,max, isolation from tdMoles, Err for V_m <= b
    val jtLowV = ThermalLawsCyclesFacade.evalJouleThomson(0.364, 0.0427, 300.0, 1.0)
    val tInvVm = jtLowV.primaryMetrics[2].value.toDouble()
    val tInvMax = jtLowV.detailMetrics[0].value.toDouble()
    assertTrue("Expected T_inv(1 L/mol) < T_inv,max (got $tInvVm vs $tInvMax)", tInvVm < tInvMax)
    val jtErr = ThermalLawsCyclesFacade.evalJouleThomson(0.364, 0.0427, 300.0, 0.03)
    assertNotNull("Expected error when V_m <= b", jtErr.errorMessage)

    val s1 = ThermalWorkspaceState(selectedMode = ThermalMode.T80_JOULE_THOMSON, activeGroup = com.example.ui.thermal.ThermalModeGroup.LAWS_CYCLES, tdMoles = 1.0).evaluate()
    val s2 = ThermalWorkspaceState(selectedMode = ThermalMode.T80_JOULE_THOMSON, activeGroup = com.example.ui.thermal.ThermalModeGroup.LAWS_CYCLES, tdMoles = 3.5).evaluate()
    assertEquals("Changing tdMoles must not affect T80", s1.primaryMetrics[0].value, s2.primaryMetrics[0].value)
  }

  @Test
  fun remediation_t87ToT91QuantumStatsAndT94ToT97PhaseIsing() {
    // 5. T87 fixed physical energy levels make observables respond directly to temperature
    val g150 = ThermalStatMechFacade.evalGrandAndQuantum("T87", 150.0, 0.0, muMeV = 25.0)
    val g600 = ThermalStatMechFacade.evalGrandAndQuantum("T87", 600.0, 0.0, muMeV = 25.0)
    assertTrue("T87 <N> must vary with T", g150.primaryMetrics[0].value != g600.primaryMetrics[0].value)
    assertTrue("T87 ln Ξ must vary with T", g150.primaryMetrics[1].value != g600.primaryMetrics[1].value)
    assertTrue("T87 Var(N) must vary with T", g150.primaryMetrics[2].value != g600.primaryMetrics[2].value)

    // 6. T88–T91 μ inside domain, T89 BE has NaN for E <= μ, T88 n_FD(μ) = 0.5
    listOf("T88", "T89", "T90", "T91").forEach { id ->
      val out = ThermalStatMechFacade.evalGrandAndQuantum(id, 300.0, -0.5)
      val lc = out.visual as ThermalVisualPayload.LineChart
      val xs = lc.series.first().xs
      assertTrue("μ must sit strictly inside domain for $id", xs.first() < -0.5f && xs.last() > -0.5f)
    }
    val t88 = ThermalStatMechFacade.evalGrandAndQuantum("T88", 300.0, -0.5)
    assertEquals("0.500", t88.primaryMetrics[0].value)
    val t89 = ThermalStatMechFacade.evalGrandAndQuantum("T89", 300.0, -0.5)
    val beSeries = (t89.visual as ThermalVisualPayload.LineChart).series.first()
    val belowMuCount = beSeries.xs.indices.count { beSeries.xs[it] <= -0.5f && beSeries.ys[it].isNaN() }
    assertTrue("T89 must emit NaN for E <= μ (no fake 3.0f)", belowMuCount > 0)

    // 7. T94 Landau polynomial minimum matches ±m_eq (±5.0 at T=300, Tc=350) inside domain
    val t94 = ThermalStatMechFacade.evalPhaseAndCritical("T94", 300.0, 350.0)
    assertEquals("5.000", t94.primaryMetrics[0].value)
    val l94 = t94.visual as ThermalVisualPayload.LineChart
    val xs94 = l94.series.first().xs
    val ys94 = l94.series.first().ys
    assertTrue("m_eq = 5.0 must be inside x domain", xs94.first() < -5.0f && xs94.last() > 5.0f)
    val minIdx = ys94.indices.minByOrNull { ys94[it] } ?: 0
    assertTrue("Curve minimum should sit at |m| ≈ 5.0", kotlin.math.abs(kotlin.math.abs(xs94[minIdx]) - 5.0f) < 0.35f)

    // 8. T96/T97 actual Metropolis final spins, lattice-gas mapping, invalid L = 2 error
    val mcDirect = (com.example.physics.statmech.StatisticalMechanicsEngine.ising2DMetropolis(
      latticeSizeL = 8,
      couplingJ = 120.0 * com.example.physics.foundations.PhysicalConstants.BOLTZMANN_CONSTANT_KB,
      temperatureK = 200.0,
      fieldH = 0.0,
      equilibrationSweeps = 120,
      measurementSweeps = 150,
      seed = 42L,
    ) as com.example.physics.statmech.StatMechResult.Ok).value
    val t96 = ThermalStatMechFacade.evalIsingAndLatticeGas("T96", 8, 120.0, 200.0, 0.0, 42L)
    val grid96 = t96.visual as ThermalVisualPayload.SpinLattice2D
    assertTrue("T96 must display exact mc.finalSpins", grid96.spins.contentEquals(mcDirect.finalSpins))
    val t97 = ThermalStatMechFacade.evalIsingAndLatticeGas("T97", 8, 120.0, 200.0, 0.0, 42L)
    val grid97 = t97.visual as ThermalVisualPayload.SpinLattice2D
    assertTrue("T97 occupancies must lie in {0, 1}", grid97.spins.all { it == 0 || it == 1 })
    val expectedLg = IntArray(mcDirect.finalSpins.size) { i -> if (mcDirect.finalSpins[i] > 0) 1 else 0 }
    assertTrue("T97 occupancy must map n_i = (s_i+1)/2", grid97.spins.contentEquals(expectedLg))
    val t96Err = ThermalStatMechFacade.evalIsingAndLatticeGas("T96", 2, 120.0, 200.0, 0.0, 42L)
    assertNotNull("Expected error for L = 2", t96Err.errorMessage)
  }

  @Test
  fun remediation_t101T102CyclesCopEntropyAndFreeExpansion() {
    // 9. T101 conjugate J_q * X_q = sigma >= 0, sigma == 0 at T_H == T_C
    val neEq = ThermalStatMechFacade.evalAdvancedModern("T101", 300.0, 0.5, 1.0, 300.0, conductanceWPerK = 2.5)
    assertEquals("0", neEq.primaryMetrics[0].value)
    val ne = ThermalStatMechFacade.evalAdvancedModern("T101", 300.0, 0.5, 1.0, 500.0, conductanceWPerK = 2.0)
    val expectedSigma = 2.0 * (500.0 - 300.0) * (500.0 - 300.0) / (300.0 * 500.0)
    assertEquals(ThermalFmt.sci(expectedSigma, 2), ne.primaryMetrics[0].value)

    // 10. T102 invalid T_H <= T_C returns explicit error, ratio changes efficiency
    val ottoErr = ThermalStatMechFacade.evalAdvancedModern("T102", 400.0, 0.5, 1.0, 300.0, ottoFreqRatio = 1.5)
    assertNotNull("T102 must reject T_H <= T_C", ottoErr.errorMessage)
    val otto15 = ThermalStatMechFacade.evalAdvancedModern("T102", 300.0, 0.5, 1.0, 600.0, ottoFreqRatio = 1.5)
    val otto20 = ThermalStatMechFacade.evalAdvancedModern("T102", 300.0, 0.5, 1.0, 900.0, ottoFreqRatio = 2.0)
    assertTrue("T102 efficiency must increase with ω_H/ω_C", otto15.primaryMetrics[0].value != otto20.primaryMetrics[0].value)

    // 11. T62 Carnot closure & T63 invalid Otto/Brayton surfaced
    val t62 = ThermalLawsCyclesFacade.evalCyclesAndMachines("T62", 600.0, 300.0, 10.0, 8.0)
    assertNull(t62.errorMessage)
    assertEquals("0 J", t62.primaryMetrics[0].value) // ∮ dU = 0
    assertTrue(t62.primaryMetrics[1].value.contains("5.00 kJ") && t62.primaryMetrics[2].value.contains("5.00 kJ"))
    val t63LowTh = ThermalLawsCyclesFacade.evalCyclesAndMachines("T63", 400.0, 300.0, 10.0, 12.0)
    assertNotNull("T63 should note invalid Otto/Brayton when T_H <= T_2", t63LowTh.note)

    // 12. T66/T67/T68 exact COP relations & no duplicate tile in T67
    val t66 = ThermalLawsCyclesFacade.evalCyclesAndMachines("T66", 300.0, 250.0, 10.0, 8.0)
    assertEquals("5.00", t66.primaryMetrics[0].value) // COP_ref = 250/50
    val t67 = ThermalLawsCyclesFacade.evalCyclesAndMachines("T67", 300.0, 250.0, 12.0, 8.0)
    assertEquals("6.00", t67.primaryMetrics[0].value) // COP_HP = 300/50
    assertEquals("No duplicate tile labels in T67", 3, t67.primaryMetrics.map { it.label }.toSet().size)
    val t68 = ThermalLawsCyclesFacade.evalCyclesAndMachines("T68", 300.0, 250.0, 10.0, 8.0)
    assertEquals("1.00", t68.primaryMetrics[0].value) // COP_HP - COP_ref = 1
    assertEquals("6.00", t68.primaryMetrics[1].value)
    assertEquals("5.00", t68.primaryMetrics[2].value)

    // 13. T69–T72 Second Law & entropy differentiation
    val t69 = ThermalLawsCyclesFacade.evalEntropyAndThirdLaw("T69", 1.0, 300.0, 300.0, 10.0, 20.0, 5.0)
    val t70 = ThermalLawsCyclesFacade.evalEntropyAndThirdLaw("T70", 1.0, 300.0, 450.0, 10.0, 20.0, 5.0)
    val t71 = ThermalLawsCyclesFacade.evalEntropyAndThirdLaw("T71", 1.0, 300.0, 450.0, 10.0, 20.0, 5.0)
    val t72 = ThermalLawsCyclesFacade.evalEntropyAndThirdLaw("T72", 1.0, 300.0, 300.0, 10.0, 20.0, 5.0)
    assertTrue(t69.primaryMetrics[0].label.contains("Rev ΔS_univ"))
    assertEquals("0.000", t72.primaryMetrics[0].value) // ΔS_univ = 0
    assertEquals("5.76", t72.primaryMetrics[1].value)  // ΔS_sys
    assertEquals("-5.76", t72.primaryMetrics[2].value) // ΔS_surr = -ΔS_sys
    assertEquals(4, setOf(t69.equationReadout, t70.equationReadout, t71.equationReadout, t72.equationReadout).size)

    // 14. T73 rejects V2 <= V1 instead of silently clamping
    val t73Err = ThermalLawsCyclesFacade.evalProcess("T73", 1.0, 300.0, 20.0, 10.0, 300.0, 1.0, 5.0)
    assertNotNull("T73 must reject V2 <= V1", t73Err.errorMessage)
  }

  @Test
  fun remediation_sharedPathDifferentiationAcrossAllCollapsedGroups() {
    fun sig(mode: ThermalMode): String {
      val out = ThermalWorkspaceState(selectedMode = mode, activeGroup = mode.group).evaluate()
      val vTag = when (val v = out.visual) {
        is ThermalVisualPayload.LineChart -> "L:${v.yLabel}:${v.series.firstOrNull()?.label}"
        is ThermalVisualPayload.BarChart -> "B:${v.yLabel}:${v.bars.joinToString(",") { it.label }}"
        is ThermalVisualPayload.SpinLattice2D -> "S:${v.isLatticeGas}:${v.size}"
      }
      return "${out.primaryMetrics.map { it.label }}|$vTag"
    }

    val groups = listOf(
      listOf(ThermalMode.T1_TEMPERATURE, ThermalMode.T4_TEMPERATURE_SCALES),
      listOf(ThermalMode.T2_THERMAL_EQUILIBRIUM, ThermalMode.T3_ZEROTH_LAW),
      listOf(ThermalMode.T5_THERMAL_EXPANSION, ThermalMode.T6_LINEAR_EXPANSION),
      listOf(ThermalMode.T10_SPECIFIC_HEAT, ThermalMode.T11_HEAT_CAPACITY),
      listOf(ThermalMode.T13_LATENT_HEAT, ThermalMode.T14_PHASE_TRANSITIONS),
      listOf(ThermalMode.T16_HEAT_CONDUCTION, ThermalMode.T17_THERMAL_CONDUCTIVITY, ThermalMode.T18_FOURIERS_LAW),
      listOf(ThermalMode.T23_THERMAL_RADIATION, ThermalMode.T24_STEFAN_BOLTZMANN, ThermalMode.T26_KIRCHHOFFS_LAW),
      listOf(ThermalMode.T25_WIENS_LAW, ThermalMode.T27_BLACKBODY),
      listOf(
        ThermalMode.T31_KINETIC_THEORY,
        ThermalMode.T33_GAS_PRESSURE,
        ThermalMode.T37_MAXWELL_BOLTZMANN,
        ThermalMode.T38_RMS_SPEED,
        ThermalMode.T39_MEAN_SPEED,
        ThermalMode.T40_MOST_PROBABLE_SPEED,
      ),
      listOf(ThermalMode.T32_IDEAL_GAS_EQ, ThermalMode.T44_BOYLES_LAW),
      listOf(ThermalMode.T35_DEGREES_OF_FREEDOM, ThermalMode.T36_EQUIPARTITION),
      listOf(ThermalMode.T48_REAL_GASES, ThermalMode.T49_VAN_DER_WAALS),
      listOf(
        ThermalMode.T51_SYSTEMS,
        ThermalMode.T52_STATE_VARIABLES,
        ThermalMode.T53_INTERNAL_ENERGY,
        ThermalMode.T54_HEAT_AND_WORK,
        ThermalMode.T55_FIRST_LAW,
        ThermalMode.T56_ISOTHERMAL,
      ),
      listOf(ThermalMode.T62_CYCLIC_PROCESSES, ThermalMode.T63_HEAT_ENGINES),
      listOf(ThermalMode.T64_CARNOT_CYCLE, ThermalMode.T65_CARNOT_EFFICIENCY),
      listOf(ThermalMode.T66_REFRIGERATORS, ThermalMode.T67_HEAT_PUMPS, ThermalMode.T68_COP),
      listOf(ThermalMode.T69_SECOND_LAW, ThermalMode.T70_ENTROPY, ThermalMode.T71_ENTROPY_CHANGES, ThermalMode.T72_REVERSIBLE),
      listOf(ThermalMode.T75_POTENTIALS, ThermalMode.T76_ENTHALPY, ThermalMode.T77_HELMHOLTZ, ThermalMode.T78_GIBBS),
      listOf(ThermalMode.T81_MICROSTATES, ThermalMode.T82_STAT_ENTROPY, ThermalMode.T86_MICROCANONICAL),
      listOf(ThermalMode.T83_BOLTZMANN_DIST, ThermalMode.T84_PARTITION_FN, ThermalMode.T85_CANONICAL),
      listOf(ThermalMode.T88_FERMI_DIRAC, ThermalMode.T89_BOSE_EINSTEIN, ThermalMode.T90_CLASSICAL_MB, ThermalMode.T91_CHEMICAL_POTENTIAL),
      listOf(ThermalMode.T94_CRITICAL_PHENOMENA, ThermalMode.T95_CRITICAL_EXPONENTS),
      listOf(ThermalMode.T98_BROWNIAN, ThermalMode.T100_FDT),
    )

    groups.forEach { group ->
      val sigs = group.map { sig(it) }
      assertEquals(
        "Collapsed signatures detected in ${group.map { it.curriculumId }}: $sigs",
        group.size,
        sigs.toSet().size,
      )
    }
  }

  @Test
  fun finalFive_t14HeatingCurveNoClampAndExplicitValidation() {
    // Below former 293.15 K clamp (280 K = 6.85 °C)
    val t14Low = ThermalFundamentalsFacade.evalLatentAndPhase("T14", 1.0, 2260.0, 280.0)
    assertNull(t14Low.errorMessage)
    val lcLow = t14Low.visual as ThermalVisualPayload.LineChart
    val ysLow = lcLow.series.first().ys
    val xsLow = lcLow.series.first().xs
    assertEquals(6.85f, ysLow[3], 1e-2f)
    assertEquals(6.85f, ysLow[4], 1e-2f)
    assertEquals(26.85f, ysLow[5], 1e-2f)
    assertTrue("Heating curve Q must strictly increase", (1 until xsLow.size).all { xsLow[it] > xsLow[it - 1] })
    assertEquals("280.00", t14Low.detailMetrics.first { it.label == "Transition T" }.value)
    assertEquals(ThermalFmt.fixed(2_260_000.0 / 280.0, 1), t14Low.primaryMetrics[1].value)
    assertTrue("H2O boil reference marker should remain distinct at 100 °C", lcLow.horizontalMarkers.any { it.label.contains("100°C") })

    // Above former 293.15 K clamp (320 K = 46.85 °C)
    val t14High = ThermalFundamentalsFacade.evalLatentAndPhase("T14", 1.0, 2260.0, 320.0)
    assertNull(t14High.errorMessage)
    val ysHigh = (t14High.visual as ThermalVisualPayload.LineChart).series.first().ys
    assertEquals(46.85f, ysHigh[3], 1e-2f)
    assertEquals(46.85f, ysHigh[4], 1e-2f)
    assertEquals(66.85f, ysHigh[5], 1e-2f)

    // At or below H2O melting reference (273.15 K) must return explicit error
    assertNotNull(ThermalFundamentalsFacade.evalLatentAndPhase("T14", 1.0, 2260.0, 273.15).errorMessage)
    assertNotNull(ThermalFundamentalsFacade.evalLatentAndPhase("T14", 1.0, 2260.0, 260.0).errorMessage)

    // T13 remains a separate latent-energy bar chart comparison
    val t13 = ThermalFundamentalsFacade.evalLatentAndPhase("T13", 1.0, 2260.0, 260.0)
    assertNull(t13.errorMessage)
    assertTrue(t13.visual is ThermalVisualPayload.BarChart)
  }

  @Test
  fun finalFive_t28CoolingAreaAndDensityAndT29InletValidation() {
    // T28: area changes τ, Bi, and T(t); aluminum density explicitly disclosed; invalid density rejected
    val c1 = ThermalHeatTransferFacade.evalNewtonCooling(400.0, 300.0, 25.0, 1.0, 1.0, 900.0, 200.0, 60.0)
    val c2 = ThermalHeatTransferFacade.evalNewtonCooling(400.0, 300.0, 25.0, 4.0, 1.0, 900.0, 200.0, 60.0)
    assertNull(c1.errorMessage)
    assertNull(c2.errorMessage)
    assertTrue("Larger area must reduce τ", c2.primaryMetrics[1].value.toDouble() < c1.primaryMetrics[1].value.toDouble())
    assertTrue("Larger area must reduce T(t) toward ambient", c2.primaryMetrics[0].value.toDouble() < c1.primaryMetrics[0].value.toDouble())
    assertTrue("Area must appear in T28 detailMetrics", c2.detailMetrics.any { it.label.contains("area", ignoreCase = true) && it.value == "4.00" })
    assertTrue("Al density assumption must be disclosed", c1.detailMetrics.any { it.label.contains("Al") && it.value == "2700" })
    assertNotNull(ThermalHeatTransferFacade.evalNewtonCooling(400.0, 300.0, 25.0, 1.0, 1.0, 900.0, 200.0, 60.0, densityKgPerM3 = 0.0).errorMessage)

    // T29: valid inlet ordering matches Q = U*A*LMTD, equal/reversed inlets return explicit error
    val hxValid = ThermalHeatTransferFacade.evalHeatExchanger(180.0, 2.0, 900.0, 600.0, 420.0, 300.0, true)
    assertNull(hxValid.errorMessage)
    val lmtdVal = hxValid.detailMetrics.first { it.label.contains("LMTD") }.value.toDouble()
    assertTrue("LMTD must be positive", lmtdVal > 0.0)
    val hxWarmer = ThermalHeatTransferFacade.evalHeatExchanger(180.0, 2.0, 900.0, 600.0, 500.0, 300.0, true)
    assertTrue("Increasing T_h,in must change heat rate", hxValid.primaryMetrics[0].value != hxWarmer.primaryMetrics[0].value)
    assertNotNull("T_h,in == T_c,in must error explicitly", ThermalHeatTransferFacade.evalHeatExchanger(180.0, 2.0, 900.0, 600.0, 300.0, 300.0, true).errorMessage)
    assertNotNull("T_h,in < T_c,in must error explicitly", ThermalHeatTransferFacade.evalHeatExchanger(180.0, 2.0, 900.0, 600.0, 280.0, 320.0, true).errorMessage)
  }

  @Test
  fun finalFive_t68CopCurvesUnclippedAndPreservePlusOneIdentity() {
    // Ordinary temperature difference
    val ord = ThermalLawsCyclesFacade.evalCyclesAndMachines("T68", 300.0, 250.0, 10.0, 8.0)
    assertNull(ord.errorMessage)
    val ordChart = ord.visual as ThermalVisualPayload.LineChart
    val ordHp = ordChart.series[0].ys
    val ordRef = ordChart.series[1].ys
    for (i in ordHp.indices) {
      assertEquals("COP_HP - COP_ref must equal 1 at point $i (ordinary)", 1.0f, ordHp[i] - ordRef[i], 1e-3f)
    }

    // Small temperature difference near T_C = 550 K, T_H = 565 K (previously clipped at 20.0!)
    val small = ThermalLawsCyclesFacade.evalCyclesAndMachines("T68", 565.0, 550.0, 10.0, 8.0)
    assertNull(small.errorMessage)
    assertEquals("37.67", small.primaryMetrics[1].value)
    assertEquals("36.67", small.primaryMetrics[2].value)
    val smallChart = small.visual as ThermalVisualPayload.LineChart
    val smallHp = smallChart.series[0].ys
    val smallRef = smallChart.series[1].ys
    assertTrue("COP_HP curve must NOT be clipped to 20.0 (got ${smallHp[0]})", smallHp[0] > 37.5f)
    assertTrue("COP_ref curve must NOT be clipped to 20.0 (got ${smallRef[0]})", smallRef[0] > 36.5f)
    for (i in smallHp.indices) {
      assertTrue(smallHp[i].isFinite() && smallRef[i].isFinite())
      assertEquals("COP_HP - COP_ref must equal 1 at point $i (T_C=550,T_H=565)", 1.0f, smallHp[i] - smallRef[i], 1e-3f)
    }

    // Very small ΔT = 5 K stays finite with marker inside domain
    val tiny = ThermalLawsCyclesFacade.evalCyclesAndMachines("T68", 555.0, 550.0, 10.0, 8.0)
    assertNull(tiny.errorMessage)
    val tinyChart = tiny.visual as ThermalVisualPayload.LineChart
    assertEquals(111.0f, tinyChart.series[0].ys[0], 1e-2f)
    assertEquals(110.0f, tinyChart.series[1].ys[0], 1e-2f)
    assertEquals(1.0f, tinyChart.series[0].ys[0] - tinyChart.series[1].ys[0], 1e-2f)

    // Invalid T_H <= T_C returns explicit error
    assertNotNull(ThermalLawsCyclesFacade.evalCyclesAndMachines("T68", 300.0, 300.0, 10.0, 8.0).errorMessage)
    assertNotNull(ThermalLawsCyclesFacade.evalCyclesAndMachines("T68", 280.0, 300.0, 10.0, 8.0).errorMessage)
  }

  @Test
  fun finalFive_t81SpinParamagnetNoSilentClampingAndExactBounds() {
    // k = 0 and k = N both give Ω = 1 => ln Ω = 0
    val minK = ThermalStatMechFacade.evalMicrocanonical("T81", 12, 0)
    assertNull(minK.errorMessage)
    assertEquals("0.00", minK.primaryMetrics[0].value)

    val maxK = ThermalStatMechFacade.evalMicrocanonical("T81", 12, 12)
    assertNull(maxK.errorMessage)
    assertEquals("0.00", maxK.primaryMetrics[0].value)
    assertEquals("12", maxK.detailMetrics.first { it.label == "Spins up k" }.value)

    // Attempted k > N and k < 0 must return explicit validation error instead of silently clamping
    val overK = ThermalStatMechFacade.evalMicrocanonical("T81", 10, 15)
    assertNotNull("Expected explicit error when k > N", overK.errorMessage)
    val negK = ThermalStatMechFacade.evalMicrocanonical("T81", 10, -1)
    assertNotNull("Expected explicit error when k < 0", negK.errorMessage)

    // Peak state at k = N/2 matches C(10, 5) = 252
    val peak = ThermalStatMechFacade.evalMicrocanonical("T81", 10, 5)
    assertNull(peak.errorMessage)
    assertEquals(ThermalFmt.fixed(kotlin.math.ln(252.0), 2), peak.primaryMetrics[0].value)
  }
}
