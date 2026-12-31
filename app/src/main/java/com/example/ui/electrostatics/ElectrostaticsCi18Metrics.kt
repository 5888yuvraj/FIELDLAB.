package com.example.ui.electrostatics

import com.example.physics.electromagnetism.ElectrostaticsChargeFacade
import com.example.physics.electromagnetism.ElectrostaticsConductorsCapsFacade
import com.example.physics.electromagnetism.ElectrostaticsGaussPotentialFacade
import kotlin.math.abs

internal object ElectrostaticsCi18Metrics {

  fun resetMode(mode: ElectrostaticsMode, s: ElectrostaticsUiState, d: ElectrostaticsUiState): ElectrostaticsUiState? =
    when (mode) {
      ElectrostaticsMode.GAUSS_APPLICATIONS -> s.copy(gaussSymmetry = d.gaussSymmetry, chargeNc = d.chargeNc, distanceM = d.distanceM, relativePermittivity = d.relativePermittivity)
      ElectrostaticsMode.SPHERICAL_DISTRIBUTIONS -> s.copy(sphereProfile = d.sphereProfile, chargeNc = d.chargeNc, distRadiusM = d.distRadiusM, rOverR = d.rOverR)
      ElectrostaticsMode.CYLINDRICAL_DISTRIBUTIONS -> s.copy(cylIsHollow = d.cylIsHollow, linearDensityNcPerM = d.linearDensityNcPerM, distRadiusM = d.distRadiusM, rOverR = d.rOverR)
      ElectrostaticsMode.INFINITE_PLANE_DISTRIBUTIONS -> s.copy(planeConfig = d.planeConfig, surfaceSigmaNcPerM2 = d.surfaceSigmaNcPerM2, zM = d.zM)
      ElectrostaticsMode.ELECTRIC_POTENTIAL,
      ElectrostaticsMode.POINT_CHARGE_POTENTIAL -> s.copy(chargeNc = d.chargeNc, distanceM = d.distanceM, refRadiusM = d.refRadiusM)
      ElectrostaticsMode.POTENTIAL_DIFFERENCE,
      ElectrostaticsMode.ELECTRIC_POTENTIAL_ENERGY,
      ElectrostaticsMode.WORK_BY_ELECTRIC_FIELD -> s.copy(chargeNc = d.chargeNc, testChargeNc = d.testChargeNc, rAM = d.rAM, rBM = d.rBM)
      ElectrostaticsMode.MULTIPLE_CHARGES_POTENTIAL -> s.copy(q1Nc = d.q1Nc, q2Nc = d.q2Nc, q3Nc = d.q3Nc, probeXM = d.probeXM)
      ElectrostaticsMode.CONTINUOUS_POTENTIAL -> s.copy(potentialDistKind = d.potentialDistKind, chargeNc = d.chargeNc, distRadiusM = d.distRadiusM, zM = d.zM)
      ElectrostaticsMode.DIPOLE_POTENTIAL -> s.copy(dipoleChargeNc = d.dipoleChargeNc, dipoleSepCm = d.dipoleSepCm, dipoleDistanceOverD = d.dipoleDistanceOverD, dipolePotAngleDeg = d.dipolePotAngleDeg)
      ElectrostaticsMode.EQUIPOTENTIAL_SURFACES -> s.copy(equipotentialIsDipole = d.equipotentialIsDipole, chargeNc = d.chargeNc)
      ElectrostaticsMode.FIELD_POTENTIAL_RELATION -> s.copy(chargeNc = d.chargeNc, probeXM = d.probeXM)
      ElectrostaticsMode.SYSTEM_POTENTIAL_ENERGY -> s.copy(q1Nc = d.q1Nc, q2Nc = d.q2Nc, q3Nc = d.q3Nc, sideM = d.sideM)
      ElectrostaticsMode.CONDUCTORS_EQUILIBRIUM_PROPS,
      ElectrostaticsMode.CONDUCTOR_CHARGE_DIST -> s.copy(chargeNc = d.chargeNc, condR1Cm = d.condR1Cm, condR2Cm = d.condR2Cm)
      ElectrostaticsMode.ELECTROSTATIC_SHIELDING,
      ElectrostaticsMode.FARADAY_CAGE -> s.copy(wallPotentialV = d.wallPotentialV, condApertureFraction = d.condApertureFraction)
      ElectrostaticsMode.ELECTROSTATIC_INDUCTION -> s.copy(chargeNc = d.chargeNc, distanceM = d.distanceM)
      ElectrostaticsMode.DIELECTRIC_MATERIALS,
      ElectrostaticsMode.DIELECTRIC_POLARIZATION,
      ElectrostaticsMode.ELECTRIC_SUSCEPTIBILITY,
      ElectrostaticsMode.PERMITTIVITY -> s.copy(dielectricMaterial = d.dielectricMaterial, appliedFieldVPerM = d.appliedFieldVPerM)
      ElectrostaticsMode.CAPACITANCE,
      ElectrostaticsMode.PARALLEL_PLATE_CAP -> s.copy(capAreaCm2 = d.capAreaCm2, capSepMm = d.capSepMm, relativePermittivity = d.relativePermittivity, capVoltageV = d.capVoltageV)
      ElectrostaticsMode.CYLINDRICAL_CAP -> s.copy(capInnerMm = d.capInnerMm, capOuterMm = d.capOuterMm, capLengthM = d.capLengthM, relativePermittivity = d.relativePermittivity, capVoltageV = d.capVoltageV)
      ElectrostaticsMode.SPHERICAL_CAP -> s.copy(capSphereInnerCm = d.capSphereInnerCm, capSphereOuterCm = d.capSphereOuterCm, relativePermittivity = d.relativePermittivity, capVoltageV = d.capVoltageV)
      ElectrostaticsMode.CAPACITORS_SERIES -> s.copy(c1Uf = d.c1Uf, c2Uf = d.c2Uf, c3Uf = d.c3Uf, capVoltageV = d.capVoltageV)
      else -> ElectrostaticsCi19Metrics.resetMode(mode, s, d)
    }

  fun metricsFor(mode: ElectrostaticsMode, s: ElectrostaticsUiState): Pair<List<ElectrostaticsMetric>, String>? {
    val f: (Double) -> String = { ElectrostaticsChargeFacade.formatSci(it) }
    return when (mode) {
      ElectrostaticsMode.GAUSS_APPLICATIONS -> {
        val r = ElectrostaticsGaussPotentialFacade.evaluateGaussApplication(s.gaussSymmetry, s.chargeNc, s.distanceM, s.relativePermittivity)
        listOf(
          ElectrostaticsMetric("Flux Φ_E", f(r.totalFluxNm2PerC), "N·m²/C"),
          ElectrostaticsMetric("Area A", f(r.gaussianAreaM2), "m²"),
          ElectrostaticsMetric("|E|", f(abs(r.fieldMagnitudeVPerM)), "N/C"),
          ElectrostaticsMetric("ε_r", "%.1f".format(r.relativePermittivity), ""),
        ) to r.symmetry.gaussianSurface
      }
      ElectrostaticsMode.SPHERICAL_DISTRIBUTIONS -> {
        val r = ElectrostaticsGaussPotentialFacade.evaluateSphericalDistribution(s.sphereProfile, s.chargeNc, s.distRadiusM, s.rOverR)
        listOf(
          ElectrostaticsMetric("E(r)", f(r.fieldVPerM), "N/C"),
          ElectrostaticsMetric("V(r)", f(r.potentialV), "V"),
          ElectrostaticsMetric("E(R)", f(r.surfaceFieldVPerM), "N/C"),
          ElectrostaticsMetric("r / R", "%.2f".format(s.rOverR), ""),
        ) to "${r.profile.label} sphere — ${if (s.rOverR < 1.0) "interior region" else "exterior Coulomb tail"}"
      }
      ElectrostaticsMode.CYLINDRICAL_DISTRIBUTIONS -> {
        val r = ElectrostaticsGaussPotentialFacade.evaluateCylindricalDistribution(s.cylIsHollow, s.linearDensityNcPerM, s.distRadiusM, s.rOverR)
        listOf(
          ElectrostaticsMetric("E(r)", f(r.fieldVPerM), "N/C"),
          ElectrostaticsMetric("E(R)", f(r.surfaceFieldVPerM), "N/C"),
          ElectrostaticsMetric("V(r)−V(R)", f(r.deltaVFromSurfaceV), "V"),
          ElectrostaticsMetric("r / R", "%.2f".format(s.rOverR), ""),
        ) to if (r.isHollowConductor) "Hollow shell: E = 0 inside, 1/r outside" else "Solid uniform cylinder: E∝r inside, 1/r outside"
      }
      ElectrostaticsMode.INFINITE_PLANE_DISTRIBUTIONS -> {
        val r = ElectrostaticsGaussPotentialFacade.evaluatePlaneDistribution(s.planeConfig, s.surfaceSigmaNcPerM2, 0.55, s.zM)
        listOf(
          ElectrostaticsMetric("E_z(z)", f(r.ezAtProbeVPerM), "N/C"),
          ElectrostaticsMetric("E_left", f(r.eLeftVPerM), "N/C"),
          ElectrostaticsMetric("E_mid", f(r.eMidVPerM), "N/C"),
          ElectrostaticsMetric("E_right", f(r.eRightVPerM), "N/C"),
        ) to "${r.config.label} — piecewise uniform field"
      }
      ElectrostaticsMode.ELECTRIC_POTENTIAL,
      ElectrostaticsMode.POINT_CHARGE_POTENTIAL -> {
        val ref = if (mode == ElectrostaticsMode.POINT_CHARGE_POTENTIAL) s.refRadiusM else null
        val r = ElectrostaticsGaussPotentialFacade.evaluatePointPotential(s.chargeNc, s.distanceM, ref)
        listOf(
          ElectrostaticsMetric("V(r)", f(r.potentialV), "V"),
          ElectrostaticsMetric("E_x(r)", f(r.fieldVPerM), "N/C"),
          ElectrostaticsMetric("r", "%.2f".format(r.distanceM), "m"),
          ElectrostaticsMetric("Ref", if (ref == null) "∞" else "%.1f m".format(ref), ""),
        ) to "Potential decays as 1/r; field magnitude decays as 1/r²"
      }
      ElectrostaticsMode.POTENTIAL_DIFFERENCE,
      ElectrostaticsMode.ELECTRIC_POTENTIAL_ENERGY,
      ElectrostaticsMode.WORK_BY_ELECTRIC_FIELD -> {
        val r = ElectrostaticsGaussPotentialFacade.evaluatePotentialDiffAndWork(s.chargeNc, s.testChargeNc, s.rAM, s.rBM)
        listOf(
          ElectrostaticsMetric("ΔV (B−A)", f(r.deltaVV), "V"),
          ElectrostaticsMetric("U_A / U_B", "${f(r.uAJ * 1e6)} / ${f(r.uBJ * 1e6)}", "μJ"),
          ElectrostaticsMetric("W_field", f(r.workByFieldJ * 1e6), "μJ"),
          ElectrostaticsMetric("W_ext", f(r.workByExternalAgentJ * 1e6), "μJ"),
        ) to "W_field = −ΔU = q₀(V_A − V_B) = −W_ext"
      }
      ElectrostaticsMode.MULTIPLE_CHARGES_POTENTIAL -> {
        val r = ElectrostaticsGaussPotentialFacade.evaluateMultiChargePotential(s.q1Nc, s.q2Nc, s.q3Nc, s.probeXM)
        listOf(
          ElectrostaticsMetric("V(probe)", f(r.potentialV), "V"),
          ElectrostaticsMetric("|E(probe)|", f(r.electricFieldVPerM.magnitude()), "N/C"),
          ElectrostaticsMetric("Probe x", "%.2f".format(s.probeXM), "m"),
        ) to "Scalar sum V = Σ k_e qᵢ/rᵢ (no vector components needed)"
      }
      ElectrostaticsMode.CONTINUOUS_POTENTIAL -> {
        val r = ElectrostaticsGaussPotentialFacade.evaluateContinuousPotential(s.potentialDistKind, s.chargeNc, s.distRadiusM, abs(s.zM).coerceAtLeast(0.15))
        listOf(
          ElectrostaticsMetric("V(z)", f(r.potentialV), "V"),
          ElectrostaticsMetric("Point k_eQ/z", f(r.pointChargeLimitV), "V"),
          ElectrostaticsMetric("E_z(z)", f(r.ezFromAnalyticOrQuadVPerM), "N/C"),
        ) to "${r.kind.label} potential merges into k_e Q/z for z ≫ scale"
      }
      ElectrostaticsMode.DIPOLE_POTENTIAL -> {
        val r = ElectrostaticsGaussPotentialFacade.evaluateDipolePotential(s.dipoleChargeNc, s.dipoleSepCm, s.dipoleDistanceOverD, s.dipolePotAngleDeg)
        listOf(
          ElectrostaticsMetric("V_exact", f(r.exactPotentialV), "V"),
          ElectrostaticsMetric("V_far", f(r.farFieldPotentialV), "V"),
          ElectrostaticsMetric("Error", "%.2f".format(r.relativeErrorPercent), "%"),
          ElectrostaticsMetric("θ", "%.0f".format(r.angleDeg), "°"),
        ) to "Zero along equatorial plane (θ = 90°); decays as 1/r² at large r/d"
      }
      ElectrostaticsMode.EQUIPOTENTIAL_SURFACES -> {
        val r = ElectrostaticsGaussPotentialFacade.evaluateEquipotentialGrid(s.equipotentialIsDipole, abs(s.chargeNc).coerceAtLeast(1.0))
        listOf(
          ElectrostaticsMetric("Slice", if (s.equipotentialIsDipole) "Dipole" else "Monopole", ""),
          ElectrostaticsMetric("V_min", f(r.vMinClamped), "V"),
          ElectrostaticsMetric("V_max", f(r.vMaxClamped), "V"),
          ElectrostaticsMetric("Grid", "${r.nx}×${r.ny}", ""),
        ) to "Electric field lines cross constant-potential contours at right angles"
      }
      ElectrostaticsMode.FIELD_POTENTIAL_RELATION -> {
        val xProbe = abs(s.probeXM).coerceAtLeast(0.25)
        val r = ElectrostaticsGaussPotentialFacade.evaluateFieldPotentialRelation(s.chargeNc, xProbe)
        listOf(
          ElectrostaticsMetric("E_x analytic", f(r.analyticEVPerM.x), "N/C"),
          ElectrostaticsMetric("−∂V/∂x", f(r.numericGradEVPerM.x), "N/C"),
          ElectrostaticsMetric("Rel. err", f(r.relativeErrorPercent), "%"),
          ElectrostaticsMetric("x", "%.2f".format(xProbe), "m"),
        ) to "Central finite-difference gradient −∇V reproduces analytic E(r)"
      }
      ElectrostaticsMode.SYSTEM_POTENTIAL_ENERGY -> {
        val r = ElectrostaticsGaussPotentialFacade.evaluateSystemEnergy(s.q1Nc, s.q2Nc, s.q3Nc, s.sideM)
        listOf(
          ElectrostaticsMetric("U_total", f(r.totalEnergyJ * 1e6), "μJ"),
          ElectrostaticsMetric("Pairs", "${r.pairCount}", ""),
          ElectrostaticsMetric("State", if (r.isBoundSystem) "Bound (U < 0)" else "Unbound (U ≥ 0)", ""),
        ) to "Summed over unique pairs i < j (U₁₂ + U₁₃ + U₂₃)"
      }
      ElectrostaticsMode.CONDUCTORS_EQUILIBRIUM_PROPS,
      ElectrostaticsMode.CONDUCTOR_CHARGE_DIST -> {
        val r = ElectrostaticsConductorsCapsFacade.evaluateConductorDistribution(s.chargeNc, s.condR1Cm, s.condR2Cm)
        listOf(
          ElectrostaticsMetric("σ₁ / σ₂", "%.2f".format(r.sigmaRatio), ""),
          ElectrostaticsMetric("q₁ / q₂", "${f(r.q1C * 1e9)} / ${f(r.q2C * 1e9)}", "nC"),
          ElectrostaticsMetric("E₁ / E₂", "${f(r.e1SurfaceVPerM)} / ${f(r.e2SurfaceVPerM)}", "N/C"),
          ElectrostaticsMetric("Common V", f(r.commonPotentialV), "V"),
        ) to "Smaller radius concentrates surface density: σ₁/σ₂ = r₂/r₁"
      }
      ElectrostaticsMode.ELECTROSTATIC_SHIELDING,
      ElectrostaticsMode.FARADAY_CAGE -> {
        val ap = if (mode == ElectrostaticsMode.FARADAY_CAGE) s.condApertureFraction else 0.0
        val r = ElectrostaticsConductorsCapsFacade.evaluateShieldingCavity(s.wallPotentialV, ap)
        listOf(
          ElectrostaticsMetric("V_center", "%.2f".format(r.centerPotentialV), "V"),
          ElectrostaticsMetric("Max |ΔV|", f(r.maxInteriorDeviationV), "V"),
          ElectrostaticsMetric("Max |E_in|", f(r.maxInteriorFieldVPerM), "N/C"),
          ElectrostaticsMetric("Leakage*", "%.1f".format(r.leakageFractionEstimate * 100.0), "%"),
        ) to "Laplace solve (${r.iterations} iters): closed shell enforces V_in = V_wall (*heuristic aperture leak)"
      }
      ElectrostaticsMode.ELECTROSTATIC_INDUCTION -> {
        val r = ElectrostaticsConductorsCapsFacade.evaluateGroundedPlaneInduction(s.chargeNc, s.distanceM)
        listOf(
          ElectrostaticsMetric("q_image", f(r.imageChargeResult.imageChargeC * 1e9), "nC"),
          ElectrostaticsMetric("y_image", "%.2f".format(r.imageChargeResult.imagePositionM.y), "m"),
          ElectrostaticsMetric("Peak |σ|", f(r.sigmaInducedCPerM2.maxOfOrNull { abs(it) }?.times(1e9) ?: 0.0), "nC/m²"),
        ) to "Grounded plane V = 0 reproduces −q mirror charge beneath y = 0"
      }
      ElectrostaticsMode.DIELECTRIC_MATERIALS,
      ElectrostaticsMode.DIELECTRIC_POLARIZATION,
      ElectrostaticsMode.ELECTRIC_SUSCEPTIBILITY,
      ElectrostaticsMode.PERMITTIVITY -> {
        val r = ElectrostaticsConductorsCapsFacade.evaluateDielectric(s.dielectricMaterial, s.appliedFieldVPerM)
        listOf(
          ElectrostaticsMetric("ε_r", "%.4g".format(r.material.epsR), ""),
          ElectrostaticsMetric("χ_e = ε_r−1", "%.4g".format(r.response.susceptibility), ""),
          ElectrostaticsMetric("E_slab", f(r.reducedFieldInSlabVPerM), "N/C"),
          ElectrostaticsMetric("P / D", "${f(r.response.polarizationCPerM2.x * 1e9)} / ${f(r.response.displacementCPerM2.x * 1e9)}", "nC/m²"),
        ) to "${r.material.label}: ${r.material.note}"
      }
      ElectrostaticsMode.CAPACITANCE,
      ElectrostaticsMode.PARALLEL_PLATE_CAP -> {
        val r = ElectrostaticsConductorsCapsFacade.evaluateParallelPlate(s.capAreaCm2, s.capSepMm, s.relativePermittivity, s.capVoltageV)
        listOf(
          ElectrostaticsMetric("C", f(r.capacitanceF * 1e12), "pF"),
          ElectrostaticsMetric("Q = CV", f(r.chargeC * 1e9), "nC"),
          ElectrostaticsMetric("U = ½CV²", f(r.energyJ * 1e6), "μJ"),
          ElectrostaticsMetric("ε_r", "%.1f".format(r.relativePermittivity), ""),
        ) to "C = ε₀ε_r A/d scales linearly with area A and permittivity ε_r"
      }
      ElectrostaticsMode.CYLINDRICAL_CAP -> {
        val r = ElectrostaticsConductorsCapsFacade.evaluateCylindricalCap(s.capInnerMm, s.capOuterMm, s.capLengthM, s.relativePermittivity, s.capVoltageV)
        listOf(
          ElectrostaticsMetric("C", f(r.result.capacitanceF * 1e12), "pF"),
          ElectrostaticsMetric("Q", f((r.result.chargeC ?: 0.0) * 1e9), "nC"),
          ElectrostaticsMetric("U", f((r.result.energyJ ?: 0.0) * 1e6), "μJ"),
          ElectrostaticsMetric("E_max(a)", f(r.profileE.firstOrNull() ?: 0.0), "N/C"),
        ) to "Peak radial field occurs at the inner conductor surface r = a"
      }
      ElectrostaticsMode.SPHERICAL_CAP -> {
        val r = ElectrostaticsConductorsCapsFacade.evaluateSphericalCap(s.capSphereInnerCm, s.capSphereOuterCm, s.relativePermittivity, s.capVoltageV)
        listOf(
          ElectrostaticsMetric("C", f(r.result.capacitanceF * 1e12), "pF"),
          ElectrostaticsMetric("C_iso(b→∞)", f(r.isolatedInnerSphereF * 1e12), "pF"),
          ElectrostaticsMetric("Q", f((r.result.chargeC ?: 0.0) * 1e9), "nC"),
          ElectrostaticsMetric("U", f((r.result.energyJ ?: 0.0) * 1e6), "μJ"),
        ) to "Approaches isolated-sphere capacitance 4πε₀ε_r a as b ≫ a"
      }
      ElectrostaticsMode.CAPACITORS_SERIES -> {
        val r = ElectrostaticsConductorsCapsFacade.evaluateSeriesCapacitors(s.c1Uf, s.c2Uf, s.c3Uf, s.capVoltageV)
        listOf(
          ElectrostaticsMetric("C_eq", "%.2f".format(r.equivalentF * 1e6), "μF"),
          ElectrostaticsMetric("Common Q", "%.1f".format(r.commonChargeC * 1e6), "μC"),
          ElectrostaticsMetric("V₁/V₂/V₃", r.voltagesV.joinToString("/") { "%.1f".format(it) }, "V"),
          ElectrostaticsMetric("U_sum / U_eq", "${f(r.totalEnergyJ * 1e3)} / ${f(r.energyFromEqJ * 1e3)}", "mJ"),
        ) to "C_eq is smaller than the smallest branch capacitor; ΣVᵢ = V_total"
      }
      else -> ElectrostaticsCi19Metrics.metricsFor(mode, s)
    }
  }
}
