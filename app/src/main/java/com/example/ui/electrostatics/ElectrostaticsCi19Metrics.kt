package com.example.ui.electrostatics

import com.example.physics.electromagnetism.ElectrostaticsAdvancedFacade
import kotlin.math.abs

internal object ElectrostaticsCi19Metrics {

  fun resetMode(mode: ElectrostaticsMode, s: ElectrostaticsUiState, d: ElectrostaticsUiState): ElectrostaticsUiState? =
    when (mode) {
      ElectrostaticsMode.CAPACITORS_PARALLEL -> s.copy(c1Uf = d.c1Uf, c2Uf = d.c2Uf, c3Uf = d.c3Uf, capVoltageV = d.capVoltageV)
      ElectrostaticsMode.CAPACITORS_DIELECTRICS -> s.copy(
        capAreaCm2 = d.capAreaCm2,
        capSepMm = d.capSepMm,
        relativePermittivity = d.relativePermittivity,
        capVoltageV = d.capVoltageV,
        dielectricInsertion = d.dielectricInsertion,
        dielectricMode = d.dielectricMode,
      )
      ElectrostaticsMode.CAPACITOR_ENERGY -> s.copy(c1Uf = d.c1Uf, capVoltageV = d.capVoltageV)
      ElectrostaticsMode.FIELD_ENERGY_DENSITY,
      ElectrostaticsMode.CONDUCTOR_FORCES,
      ElectrostaticsMode.ELECTROSTATIC_PRESSURE -> s.copy(
        capAreaCm2 = d.capAreaCm2,
        capSepMm = d.capSepMm,
        capVoltageV = d.capVoltageV,
        relativePermittivity = d.relativePermittivity,
      )
      ElectrostaticsMode.ELECTROSTATIC_BREAKDOWN -> s.copy(
        breakdownMaterial = d.breakdownMaterial,
        capSepMm = d.capSepMm,
        breakdownKv = d.breakdownKv,
      )
      ElectrostaticsMode.METHOD_OF_IMAGES -> s.copy(
        imageGeometry = d.imageGeometry,
        chargeNc = d.chargeNc,
        distanceM = d.distanceM,
        sphereRadiusCm = d.sphereRadiusCm,
      )
      ElectrostaticsMode.BOUNDARY_CONDITIONS -> s.copy(
        appliedFieldVPerM = d.appliedFieldVPerM,
        boundaryAngleDeg = d.boundaryAngleDeg,
        epsR1 = d.epsR1,
        epsR2 = d.epsR2,
        sigmaFreeNcPerM2 = d.sigmaFreeNcPerM2,
      )
      ElectrostaticsMode.POISSONS_EQUATION -> s.copy(
        bvpGridN = d.bvpGridN,
        wallPotentialV = d.wallPotentialV,
        bvpChargeNcPerM3 = d.bvpChargeNcPerM3,
        relativePermittivity = d.relativePermittivity,
      )
      ElectrostaticsMode.LAPLACES_EQUATION -> s.copy(
        bvpGridN = d.bvpGridN,
        wallPotentialV = d.wallPotentialV,
      )
      ElectrostaticsMode.UNIQUENESS_THEOREM -> s.copy(
        wallPotentialV = d.wallPotentialV,
        perturbedDeltaV = d.perturbedDeltaV,
      )
      ElectrostaticsMode.MULTIPOLE_EXPANSION -> s.copy(
        chargeNc = d.chargeNc,
        dipoleSepCm = d.dipoleSepCm,
        multipoleROverA = d.multipoleROverA,
        dipolePotAngleDeg = d.dipolePotAngleDeg,
      )
      ElectrostaticsMode.ELECTRIC_QUADRUPOLES -> s.copy(
        quadrupoleLayout = d.quadrupoleLayout,
        chargeNc = d.chargeNc,
        dipoleSepCm = d.dipoleSepCm,
        distanceM = d.distanceM,
        dipolePotAngleDeg = d.dipolePotAngleDeg,
      )
      ElectrostaticsMode.ENERGY_MINIMIZATION -> s.copy(
        energyMinScenario = d.energyMinScenario,
        energyMinRatio = d.energyMinRatio,
        chargeNc = d.chargeNc,
      )
      ElectrostaticsMode.NUMERICAL_SOLUTIONS,
      ElectrostaticsMode.FD_ELECTROSTATICS -> s.copy(bvpGridN = d.bvpGridN)
      ElectrostaticsMode.FEM_ELECTROSTATICS -> s.copy(
        femNodes = d.femNodes,
        femBenchmark = d.femBenchmark,
        wallPotentialV = d.wallPotentialV,
      )
      else -> null
    }

  fun metricsFor(mode: ElectrostaticsMode, s: ElectrostaticsUiState): Pair<List<ElectrostaticsMetric>, String>? {
    val f: (Double) -> String = { ElectrostaticsAdvancedFacade.formatSci(it) }
    return when (mode) {
      ElectrostaticsMode.CAPACITORS_PARALLEL -> {
        val r = ElectrostaticsAdvancedFacade.evaluateParallelCapacitors(s.c1Uf, s.c2Uf, s.c3Uf, s.capVoltageV)
        listOf(
          ElectrostaticsMetric("C_eq", "%.2f".format(r.cEqF * 1e6), "μF"),
          ElectrostaticsMetric("Common V", "%.1f".format(r.voltageV), "V"),
          ElectrostaticsMetric("Q₁/Q₂/Q₃", "${f(r.q1C * 1e6)}/${f(r.q2C * 1e6)}/${f(r.q3C * 1e6)}", "μC"),
          ElectrostaticsMetric("U_sum / U_eq", "${f(r.uSumJ * 1e3)} / ${f(r.uEqJ * 1e3)}", "mJ"),
        ) to "All branches share V; charges and stored energies add linearly"
      }
      ElectrostaticsMode.CAPACITORS_DIELECTRICS -> {
        val r = ElectrostaticsAdvancedFacade.evaluateDielectricCapacitor(
          s.capAreaCm2, s.capSepMm, s.relativePermittivity, s.capVoltageV, s.dielectricInsertion, s.dielectricMode,
        )
        listOf(
          ElectrostaticsMetric("C_vac / C(f)", "${f(r.cVacF * 1e12)} / ${f(r.cPartialF * 1e12)}", "pF"),
          ElectrostaticsMetric("C_series (½/½)", f(r.cSeriesTwoLayerF * 1e12), "pF"),
          ElectrostaticsMetric("V₀ → V", "${f(r.voltageBeforeV)} → ${f(r.voltageAfterV)}", "V"),
          ElectrostaticsMetric("U₀ → U", "${f(r.energyBeforeJ * 1e9)} → ${f(r.energyAfterJ * 1e9)}", "nJ"),
        ) to if (s.dielectricMode == ElectrostaticsAdvancedFacade.DielectricMode.FIXED_VOLTAGE) {
          "Fixed V: Q↑, E constant, U↑ as dielectric inserts"
        } else {
          "Isolated fixed Q: V↓, E↓, U↓ as dielectric inserts"
        }
      }
      ElectrostaticsMode.CAPACITOR_ENERGY -> {
        val r = ElectrostaticsAdvancedFacade.evaluateCapEnergy(s.c1Uf, s.capVoltageV)
        listOf(
          ElectrostaticsMetric("½ C V²", f(r.uFromCV2J * 1e3), "mJ"),
          ElectrostaticsMetric("Q² / (2C)", f(r.uFromQ2Over2CJ * 1e3), "mJ"),
          ElectrostaticsMetric("½ Q V", f(r.uFromQVOver2J * 1e3), "mJ"),
          ElectrostaticsMetric("Max diff", f(r.maxDiscrepancyJ), "J"),
        ) to "All three energy expressions agree to floating-point precision"
      }
      ElectrostaticsMode.FIELD_ENERGY_DENSITY -> {
        val r = ElectrostaticsAdvancedFacade.evaluateEnergyDensity(s.capAreaCm2, s.capSepMm, s.capVoltageV, s.relativePermittivity)
        listOf(
          ElectrostaticsMetric("Field |E|", f(r.electricFieldVPerM), "V/m"),
          ElectrostaticsMetric("u_e = ½εE²", f(r.energyDensityJPerM3), "J/m³"),
          ElectrostaticsMetric("Volume A·d", f(r.volumeM3), "m³"),
          ElectrostaticsMetric("U = u_e·Vol", f(r.totalEnergyJ * 1e9), "nJ"),
        ) to "Uniform ideal parallel-plate region neglecting fringing fields"
      }
      ElectrostaticsMode.ELECTROSTATIC_BREAKDOWN -> {
        val r = ElectrostaticsAdvancedFacade.evaluateBreakdown(s.breakdownMaterial, s.capSepMm, s.breakdownKv)
        listOf(
          ElectrostaticsMetric("E = V / d", f(r.electricFieldVPerM * 1e-6), "MV/m"),
          ElectrostaticsMetric("E_max (nom.)", f(r.material.nominalStrengthVPerM * 1e-6), "MV/m"),
          ElectrostaticsMetric("V_breakdown", f(r.breakdownVoltageV * 1e-3), "kV"),
          ElectrostaticsMetric("Safety factor", if (r.safetyFactor.isFinite()) "%.2f".format(r.safetyFactor) else "∞", "×"),
        ) to if (r.breakdownExceeded) {
          "Breakdown exceeded (idealized handbook threshold)"
        } else {
          "Below nominal threshold — real defects/humidity lower limits"
        }
      }
      ElectrostaticsMode.METHOD_OF_IMAGES -> {
        val r = ElectrostaticsAdvancedFacade.evaluateMethodOfImages(
          s.imageGeometry, s.chargeNc, s.distanceM, s.sphereRadiusCm * 0.01,
        )
        listOf(
          ElectrostaticsMetric("q_image", f(r.imageChargeC * 1e9), "nC"),
          ElectrostaticsMetric("x_image", "%.3f".format(r.imagePosX), "m"),
          ElectrostaticsMetric("Force F_x", f(r.forceOnRealN * 1e6), "μN"),
          ElectrostaticsMetric("Max |V_surf|", f(r.maxSurfacePotentialErrorV), "V"),
        ) to "Exact zero potential on the grounded conducting surface"
      }
      ElectrostaticsMode.BOUNDARY_CONDITIONS -> {
        val r = ElectrostaticsAdvancedFacade.evaluateBoundaryConditions(
          s.appliedFieldVPerM, s.boundaryAngleDeg, s.epsR1, s.epsR2, s.sigmaFreeNcPerM2,
        )
        listOf(
          ElectrostaticsMetric("θ₁ → θ₂", "%.1f° → %.1f°".format(r.theta1Deg, r.theta2Deg), ""),
          ElectrostaticsMetric("E_t residual", f(r.result.tangentialResidualVPerM), "V/m"),
          ElectrostaticsMetric("D_n residual", f(r.result.normalDisplacementResidualCPerM2), "C/m²"),
          ElectrostaticsMetric("Bound σ_b", f(r.result.polarizationSurfaceChargeCPerM2 * 1e9), "nC/m²"),
        ) to if (r.result.satisfied) "E_1t = E_2t and D_2n − D_1n = σ_free satisfied" else "Residual outside tolerance"
      }
      ElectrostaticsMode.POISSONS_EQUATION -> {
        val r = ElectrostaticsAdvancedFacade.solveFiniteDifferenceBvp(
          s.bvpGridN, s.wallPotentialV, s.bvpChargeNcPerM3, s.relativePermittivity, isLaplace = false,
        )
        listOf(
          ElectrostaticsMetric("Grid", "${r.nx}×${r.ny}", "nodes"),
          ElectrostaticsMetric("Center V", "%.2f".format(r.centerPotentialV), "V"),
          ElectrostaticsMetric("Max residual", f(r.maxResidual), ""),
          ElectrostaticsMetric("Iterations", "${r.iterations}", ""),
        ) to "∇²V = −ρ/ε solved via EF-5 sparse Poisson2DSolver"
      }
      ElectrostaticsMode.LAPLACES_EQUATION -> {
        val r = ElectrostaticsAdvancedFacade.solveFiniteDifferenceBvp(
          s.bvpGridN, s.wallPotentialV, 0.0, 1.0, isLaplace = true,
        )
        listOf(
          ElectrostaticsMetric("Grid", "${r.nx}×${r.ny}", "nodes"),
          ElectrostaticsMetric("Center V", "%.2f".format(r.centerPotentialV), "V"),
          ElectrostaticsMetric("Min / Max V", "%.1f / %.1f".format(r.minPotentialV, r.maxPotentialV), "V"),
          ElectrostaticsMetric("Max residual", f(r.maxResidual), ""),
        ) to "Charge-free ∇²V = 0 obeys max/min principle on boundary"
      }
      ElectrostaticsMode.UNIQUENESS_THEOREM -> {
        val r = ElectrostaticsAdvancedFacade.verifyUniqueness(s.wallPotentialV, s.perturbedDeltaV)
        listOf(
          ElectrostaticsMetric("Same BC |ΔV|", f(r.sameBoundaryMaxDiffV), "V"),
          ElectrostaticsMetric("New BC |ΔV|", "%.2f".format(r.differentBoundaryMaxDiffV), "V"),
          ElectrostaticsMetric("Zero-BC |V|", f(r.harmonicDiffMaxV), "V"),
          ElectrostaticsMetric("Center V₁/V₂", "%.1f / %.1f".format(r.centerV1, r.centerV2), "V"),
        ) to "Identical BCs yield a unique potential; changing BCs shifts interior V"
      }
      ElectrostaticsMode.MULTIPOLE_EXPANSION -> {
        val r = ElectrostaticsAdvancedFacade.evaluateMultipoleDemo(
          abs(s.chargeNc).coerceAtLeast(1.0), s.dipoleSepCm, s.multipoleROverA, s.dipolePotAngleDeg,
        )
        listOf(
          ElectrostaticsMetric("V_exact", f(r.exactPotentialV), "V"),
          ElectrostaticsMetric("V₀ / V₁ / V₂", "${f(r.monopoleV)} / ${f(r.dipoleV)} / ${f(r.quadrupoleV)}", "V"),
          ElectrostaticsMetric("Err (l≤1)", f(r.monoDipErrorV), "V"),
          ElectrostaticsMetric("Err (l≤2)", f(r.quadErrorV), "V"),
        ) to "Adding quadrupole term cuts far-field truncation error sharply"
      }
      ElectrostaticsMode.ELECTRIC_QUADRUPOLES -> {
        val r = ElectrostaticsAdvancedFacade.evaluateQuadrupole(
          s.quadrupoleLayout, abs(s.chargeNc).coerceAtLeast(1.0), s.dipoleSepCm, s.distanceM, s.dipolePotAngleDeg,
        )
        listOf(
          ElectrostaticsMetric("Monopole Q", f(r.totalChargeC), "C"),
          ElectrostaticsMetric("Dipole |p|", f(r.dipoleMagnitudeCm), "C·m"),
          ElectrostaticsMetric("V(r) / V(2r)", "%.2f".format(r.decayRatio), "× (≈8)"),
          ElectrostaticsMetric("V_quad(r)", f(r.potentialAtRV), "V"),
        ) to "Zero Q and zero p yield pure 1/r³ quadrupole decay"
      }
      ElectrostaticsMode.CONDUCTOR_FORCES -> {
        val r = ElectrostaticsAdvancedFacade.evaluateConductorForceAndPressure(
          s.capAreaCm2, s.capSepMm, s.capVoltageV, s.relativePermittivity,
        )
        listOf(
          ElectrostaticsMetric("Force F", f(r.forceOnPlateN * 1e6), "μN"),
          ElectrostaticsMetric("Surface σ", f(r.sigmaCPerM2 * 1e9), "nC/m²"),
          ElectrostaticsMetric("Field |E|", f(r.electricFieldVPerM), "V/m"),
          ElectrostaticsMetric("Energy U", f(r.energyJ * 1e9), "nJ"),
        ) to "Attractive force magnitude F = ½ ε A E² = P·A"
      }
      ElectrostaticsMode.ELECTROSTATIC_PRESSURE -> {
        val r = ElectrostaticsAdvancedFacade.evaluateConductorForceAndPressure(
          s.capAreaCm2, s.capSepMm, s.capVoltageV, s.relativePermittivity,
        )
        listOf(
          ElectrostaticsMetric("P = σ²/(2ε)", f(r.pressurePa), "Pa"),
          ElectrostaticsMetric("P = ½εE²", f(r.pressureFromFieldPa), "Pa"),
          ElectrostaticsMetric("Surface σ", f(r.sigmaCPerM2 * 1e9), "nC/m²"),
          ElectrostaticsMetric("Area Force", f(r.forceOnPlateN * 1e6), "μN"),
        ) to "Outward electrostatic pressure equals local field energy density"
      }
      ElectrostaticsMode.ENERGY_MINIMIZATION -> {
        val r = ElectrostaticsAdvancedFacade.evaluateEnergyMinimization(
          s.energyMinScenario, s.energyMinRatio, abs(s.chargeNc).coerceAtLeast(2.0),
        )
        val unit = if (s.energyMinScenario == ElectrostaticsAdvancedFacade.EnergyMinScenario.FREE_CHARGE_1D) "m" else "nC"
        val scale = if (s.energyMinScenario == ElectrostaticsAdvancedFacade.EnergyMinScenario.FREE_CHARGE_1D) 1.0 else 1e9
        listOf(
          ElectrostaticsMetric("Optimum", "%.4f".format(r.optimalParam * scale), unit),
          ElectrostaticsMetric("Analytic", "%.4f".format(r.exactParam * scale), unit),
          ElectrostaticsMetric("Min U", f(r.minEnergyJ * 1e9), "nJ"),
          ElectrostaticsMetric("Iters / |∇U|", "${r.iterations} / ${f(r.gradientResidual)}", ""),
        ) to "Golden-section search converges to zero-gradient equilibrium"
      }
      ElectrostaticsMode.NUMERICAL_SOLUTIONS,
      ElectrostaticsMode.FD_ELECTROSTATICS -> {
        val r = ElectrostaticsAdvancedFacade.solveFdManufacturedSinusoidal(s.bvpGridN)
        listOf(
          ElectrostaticsMetric("Grid", "${r.nx}×${r.ny}", "nodes"),
          ElectrostaticsMetric("Max err vs exact", f(r.analyticErrorMaxV ?: 0.0), "V"),
          ElectrostaticsMetric("Max residual", f(r.maxResidual), ""),
          ElectrostaticsMetric("Iterations", "${r.iterations}", ""),
        ) to "5-point FD Poisson solver vs sin(πx)sin(πy); h refinement cuts error"
      }
      ElectrostaticsMode.FEM_ELECTROSTATICS -> {
        val r = ElectrostaticsAdvancedFacade.solveP1Fem2D(s.femNodes, s.femBenchmark, s.wallPotentialV)
        listOf(
          ElectrostaticsMetric("Mesh", "${r.totalNodes} n / ${r.triangleCount} △", ""),
          ElectrostaticsMetric("Max err", f(r.maxErrorVsExactV), "V"),
          ElectrostaticsMetric("L2 err", f(r.l2ErrorVsExactV), "V"),
          ElectrostaticsMetric("Energy U/L", f(r.energyPerMeterJPerM), "J/m"),
        ) to "Genuine P1 linear triangular FEM assembled & solved via LU"
      }
      else -> null
    }
  }
}
