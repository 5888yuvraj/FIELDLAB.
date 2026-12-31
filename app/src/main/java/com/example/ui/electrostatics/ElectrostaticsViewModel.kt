package com.example.ui.electrostatics

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import com.example.physics.electromagnetism.ElectrostaticsAdvancedFacade.BreakdownMaterial
import com.example.physics.electromagnetism.ElectrostaticsAdvancedFacade.DielectricMode
import com.example.physics.electromagnetism.ElectrostaticsAdvancedFacade.EnergyMinScenario
import com.example.physics.electromagnetism.ElectrostaticsAdvancedFacade.FemBenchmark
import com.example.physics.electromagnetism.ElectrostaticsAdvancedFacade.ImageGeometry
import com.example.physics.electromagnetism.ElectrostaticsAdvancedFacade.QuadrupoleLayout
import com.example.physics.electromagnetism.ElectrostaticsChargeFacade
import com.example.physics.electromagnetism.ElectrostaticsChargeFacade.MaterialClass
import com.example.physics.electromagnetism.ElectrostaticsChargeFacade.TriboelectricPair
import com.example.physics.electromagnetism.ElectrostaticsConductorsCapsFacade.DielectricMaterial
import com.example.physics.electromagnetism.ElectrostaticsFieldFacade
import com.example.physics.electromagnetism.ElectrostaticsFieldFacade.DistributionKind
import com.example.physics.electromagnetism.ElectrostaticsFieldFacade.FieldLinePreset
import com.example.physics.electromagnetism.ElectrostaticsGaussPotentialFacade.GaussSymmetry
import com.example.physics.electromagnetism.ElectrostaticsGaussPotentialFacade.PlaneConfig
import com.example.physics.electromagnetism.ElectrostaticsGaussPotentialFacade.PotentialDistKind
import com.example.physics.electromagnetism.ElectrostaticsGaussPotentialFacade.SphereProfile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlin.math.abs

@Immutable
data class ElectrostaticsUiState(
  // E1–E4
  val chargeNc: Double = 6.0,
  val q1Nc: Double = 10.0,
  val q2Nc: Double = -6.0,
  val distanceM: Double = 0.8,
  val transferNc: Double = 4.0,
  val quantMultE: Double = 3.0,
  // E5–E9
  val material: MaterialClass = MaterialClass.COPPER,
  val frictionPair: TriboelectricPair = TriboelectricPair.GLASS_SILK,
  val frictionStrokes: Int = 5,
  val condR1Cm: Double = 4.0,
  val condR2Cm: Double = 8.0,
  val inductionStep: Int = 1,
  val rodChargeNc: Double = -16.0,
  val sphereRadiusCm: Double = 10.0,
  // E10–E12
  val relativePermittivity: Double = 1.0,
  val q3Nc: Double = 8.0,
  val testChargeNc: Double = 2.0,
  val probeXM: Double = 0.0,
  val probeYM: Double = 0.45,
  val lineLengthM: Double = 2.0,
  // E13–E14, E17–E21
  val dipoleChargeNc: Double = 8.0,
  val dipoleSepCm: Double = 12.0,
  val dipoleOrientationDeg: Double = 30.0,
  val dipoleDistanceOverD: Double = 3.0,
  val dipoleIsAxial: Boolean = true,
  val uniformFieldVPerM: Double = 600.0,
  // E22–E26
  val linearDensityNcPerM: Double = 12.0,
  val surfaceSigmaNcPerM2: Double = 20.0,
  val distRadiusM: Double = 0.6,
  val zM: Double = 0.5,
  val activeDistribution: DistributionKind = DistributionKind.RING,
  // E27–E29
  val fieldLinePreset: FieldLinePreset = FieldLinePreset.DIPOLE,
  val fluxAreaM2: Double = 1.2,
  val fluxAngleDeg: Double = 35.0,
  val gaussEncNc: Double = 12.0,
  val gaussOutNc: Double = -18.0,
  val gaussRadiusM: Double = 0.8,
  // E30–E43, E45 (CI-18)
  val gaussSymmetry: GaussSymmetry = GaussSymmetry.SPHERICAL,
  val sphereProfile: SphereProfile = SphereProfile.SOLID_UNIFORM,
  val cylIsHollow: Boolean = false,
  val planeConfig: PlaneConfig = PlaneConfig.OPPOSITE_SHEETS,
  val rOverR: Double = 0.75,
  val refRadiusM: Double = 2.0,
  val rAM: Double = 0.5,
  val rBM: Double = 1.4,
  val potentialDistKind: PotentialDistKind = PotentialDistKind.RING,
  val dipolePotAngleDeg: Double = 35.0,
  val equipotentialIsDipole: Boolean = true,
  val sideM: Double = 0.8,
  // E46–E59 (CI-18)
  val wallPotentialV: Double = 100.0,
  val condApertureFraction: Double = 0.1,
  val dielectricMaterial: DielectricMaterial = DielectricMaterial.GLASS,
  val appliedFieldVPerM: Double = 2000.0,
  val capAreaCm2: Double = 400.0,
  val capSepMm: Double = 2.0,
  val capVoltageV: Double = 24.0,
  val capInnerMm: Double = 4.0,
  val capOuterMm: Double = 14.0,
  val capLengthM: Double = 0.8,
  val capSphereInnerCm: Double = 4.0,
  val capSphereOuterCm: Double = 12.0,
  val c1Uf: Double = 4.0,
  val c2Uf: Double = 6.0,
  val c3Uf: Double = 12.0,
  // E60–E77 (CI-19)
  val dielectricInsertion: Double = 0.6,
  val dielectricMode: DielectricMode = DielectricMode.FIXED_VOLTAGE,
  val breakdownMaterial: BreakdownMaterial = BreakdownMaterial.DRY_AIR,
  val breakdownKv: Double = 4.0,
  val imageGeometry: ImageGeometry = ImageGeometry.GROUNDED_PLANE,
  val boundaryAngleDeg: Double = 35.0,
  val epsR1: Double = 1.0,
  val epsR2: Double = 4.0,
  val sigmaFreeNcPerM2: Double = 0.0,
  val bvpGridN: Int = 11,
  val bvpChargeNcPerM3: Double = 12.0,
  val perturbedDeltaV: Double = 30.0,
  val multipoleROverA: Double = 4.0,
  val quadrupoleLayout: QuadrupoleLayout = QuadrupoleLayout.LINEAR,
  val energyMinScenario: EnergyMinScenario = EnergyMinScenario.FREE_CHARGE_1D,
  val energyMinRatio: Double = 2.0,
  val femNodes: Int = 6,
  val femBenchmark: FemBenchmark = FemBenchmark.SINUSOIDAL,
)

@Immutable
data class ElectrostaticsMetric(
  val label: String,
  val value: String,
  val unit: String = "",
)

class ElectrostaticsViewModel : ViewModel() {
  private val _uiState = MutableStateFlow(ElectrostaticsUiState())
  val uiState: StateFlow<ElectrostaticsUiState> = _uiState.asStateFlow()

  fun update(transform: (ElectrostaticsUiState) -> ElectrostaticsUiState) {
    _uiState.update(transform)
  }

  fun resetMode(mode: ElectrostaticsMode) {
    val d = ElectrostaticsUiState()
    _uiState.update { s ->
      when (mode) {
        ElectrostaticsMode.ELECTRIC_CHARGE -> s.copy(chargeNc = d.chargeNc)
        ElectrostaticsMode.POSITIVE_NEGATIVE -> s.copy(q1Nc = d.q1Nc, q2Nc = d.q2Nc, distanceM = d.distanceM)
        ElectrostaticsMode.CHARGE_CONSERVATION -> s.copy(q1Nc = d.q1Nc, q2Nc = d.q2Nc, transferNc = d.transferNc)
        ElectrostaticsMode.CHARGE_QUANTIZATION -> s.copy(quantMultE = d.quantMultE)
        ElectrostaticsMode.CONDUCTORS_INSULATORS -> s.copy(material = d.material)
        ElectrostaticsMode.CHARGING_FRICTION -> s.copy(frictionPair = d.frictionPair, frictionStrokes = d.frictionStrokes)
        ElectrostaticsMode.CHARGING_CONDUCTION -> s.copy(q1Nc = d.q1Nc, q2Nc = d.q2Nc, condR1Cm = d.condR1Cm, condR2Cm = d.condR2Cm)
        ElectrostaticsMode.CHARGING_INDUCTION -> s.copy(inductionStep = d.inductionStep, rodChargeNc = d.rodChargeNc)
        ElectrostaticsMode.ELECTROSTATIC_EQUILIBRIUM -> s.copy(chargeNc = d.chargeNc, sphereRadiusCm = d.sphereRadiusCm)
        ElectrostaticsMode.COULOMBS_LAW -> s.copy(q1Nc = d.q1Nc, q2Nc = d.q2Nc, distanceM = d.distanceM, relativePermittivity = d.relativePermittivity)
        ElectrostaticsMode.SUPERPOSITION_FORCES -> s.copy(q1Nc = d.q1Nc, q2Nc = d.q2Nc, q3Nc = d.q3Nc, testChargeNc = d.testChargeNc, probeXM = d.probeXM, probeYM = 0.0)
        ElectrostaticsMode.CONTINUOUS_CHARGE_DIST -> s.copy(lineLengthM = d.lineLengthM, chargeNc = d.chargeNc, testChargeNc = d.testChargeNc, probeYM = d.probeYM)
        ElectrostaticsMode.ELECTRIC_FIELD -> s.copy(chargeNc = d.chargeNc, testChargeNc = d.testChargeNc, distanceM = d.distanceM)
        ElectrostaticsMode.ELECTRIC_FIELD_STRENGTH -> s.copy(chargeNc = d.chargeNc, distanceM = d.distanceM, relativePermittivity = d.relativePermittivity)
        ElectrostaticsMode.ELECTRIC_DIPOLES,
        ElectrostaticsMode.DIPOLE_MOMENT -> s.copy(dipoleChargeNc = d.dipoleChargeNc, dipoleSepCm = d.dipoleSepCm, dipoleOrientationDeg = d.dipoleOrientationDeg)
        ElectrostaticsMode.DIPOLE_FIELD -> s.copy(dipoleChargeNc = d.dipoleChargeNc, dipoleSepCm = d.dipoleSepCm, dipoleDistanceOverD = d.dipoleDistanceOverD, dipoleIsAxial = d.dipoleIsAxial)
        ElectrostaticsMode.DIPOLE_UNIFORM_FIELD,
        ElectrostaticsMode.DIPOLE_TORQUE -> s.copy(dipoleChargeNc = d.dipoleChargeNc, uniformFieldVPerM = d.uniformFieldVPerM, dipoleOrientationDeg = d.dipoleOrientationDeg)
        ElectrostaticsMode.LINE_CHARGE_FIELD -> s.copy(lineLengthM = d.lineLengthM, linearDensityNcPerM = d.linearDensityNcPerM, distanceM = d.distanceM)
        ElectrostaticsMode.CHARGED_RING_FIELD -> s.copy(chargeNc = d.chargeNc, distRadiusM = d.distRadiusM, zM = d.zM)
        ElectrostaticsMode.CHARGED_DISC_FIELD -> s.copy(surfaceSigmaNcPerM2 = d.surfaceSigmaNcPerM2, distRadiusM = d.distRadiusM, zM = d.zM)
        ElectrostaticsMode.PLANE_SHEET_FIELD -> s.copy(surfaceSigmaNcPerM2 = d.surfaceSigmaNcPerM2, zM = d.zM, relativePermittivity = d.relativePermittivity)
        ElectrostaticsMode.CONTINUOUS_DISTRIBUTIONS_FIELD -> s.copy(activeDistribution = d.activeDistribution, chargeNc = d.chargeNc, distRadiusM = d.distRadiusM, zM = d.zM)
        ElectrostaticsMode.ELECTRIC_FIELD_LINES -> s.copy(fieldLinePreset = d.fieldLinePreset, chargeNc = d.chargeNc, probeXM = 0.0, probeYM = 0.35)
        ElectrostaticsMode.ELECTRIC_FLUX -> s.copy(uniformFieldVPerM = d.uniformFieldVPerM, fluxAreaM2 = d.fluxAreaM2, fluxAngleDeg = d.fluxAngleDeg)
        ElectrostaticsMode.GAUSS_LAW -> s.copy(gaussEncNc = d.gaussEncNc, gaussOutNc = d.gaussOutNc, gaussRadiusM = d.gaussRadiusM, relativePermittivity = d.relativePermittivity)
        else -> ElectrostaticsCi18Metrics.resetMode(mode, s, d) ?: s
      }
    }
  }

  fun metricsFor(mode: ElectrostaticsMode, s: ElectrostaticsUiState): Pair<List<ElectrostaticsMetric>, String> {
    val f: (Double) -> String = { ElectrostaticsChargeFacade.formatSci(it) }
    return when (mode) {
      ElectrostaticsMode.ELECTRIC_CHARGE -> {
        val r = ElectrostaticsChargeFacade.evaluateCharge(s.chargeNc)
        listOf(
          ElectrostaticsMetric("Charge Q", f(r.chargeC * 1e9), "nC"),
          ElectrostaticsMetric("Electrons eq.", f(r.electronEquivalentCount), "e"),
          ElectrostaticsMetric("E at 1.0 m", f(r.eFieldAt1mNPerC), "N/C"),
          ElectrostaticsMetric("Mass shift", f(r.massShiftKg), "kg"),
        ) to r.polarityLabel
      }
      ElectrostaticsMode.POSITIVE_NEGATIVE -> {
        val r = ElectrostaticsChargeFacade.evaluatePolarityInteraction(s.q1Nc, s.q2Nc, s.distanceM)
        listOf(
          ElectrostaticsMetric("Force |F|", f(r.forceMagnitudeN * 1e6), "μN"),
          ElectrostaticsMetric("Signed F_x", f(r.signedForceOn2N * 1e6), "μN"),
          ElectrostaticsMetric("q₁·q₂", f(r.q1C * r.q2C * 1e18), "nC²"),
        ) to r.interactionLabel
      }
      ElectrostaticsMode.CHARGE_CONSERVATION -> {
        val r = ElectrostaticsChargeFacade.evaluateConservation(s.q1Nc, s.q2Nc, s.transferNc)
        listOf(
          ElectrostaticsMetric("Q_before", f(r.totalBeforeC * 1e9), "nC"),
          ElectrostaticsMetric("Q_after", f(r.totalAfterC * 1e9), "nC"),
          ElectrostaticsMetric("q₁′ / q₂′", "${f(r.q1AfterC * 1e9)} / ${f(r.q2AfterC * 1e9)}", "nC"),
          ElectrostaticsMetric("Residual", f(r.residualC), "C"),
        ) to if (r.conserved) "Total charge strictly conserved" else "Balance mismatch"
      }
      ElectrostaticsMode.CHARGE_QUANTIZATION -> {
        val r = ElectrostaticsChargeFacade.evaluateQuantization(s.quantMultE)
        listOf(
          ElectrostaticsMetric("n = q / e", "%.2f".format(r.result.elementaryCountExact), ""),
          ElectrostaticsMetric("Nearest int", "${r.result.nearestIntegerCount}", "e"),
          ElectrostaticsMetric("Charge q", f(r.requestedChargeC), "C"),
          ElectrostaticsMetric("Residual", f(r.result.residualC), "C"),
        ) to if (r.result.isQuantized) "Allowed integer multiple of e" else "Fractional — forbidden for isolated net charge"
      }
      ElectrostaticsMode.CONDUCTORS_INSULATORS -> {
        val r = ElectrostaticsChargeFacade.evaluateMaterial(s.material)
        listOf(
          ElectrostaticsMetric("σ", f(r.conductivitySPerM), "S/m"),
          ElectrostaticsMetric("ρ", f(r.resistivityOhmM), "Ω·m"),
          ElectrostaticsMetric("τ ≈ ε/σ", f(r.chargeRelaxationEstimateS), "s"),
        ) to r.classification
      }
      ElectrostaticsMode.CHARGING_FRICTION -> {
        val r = ElectrostaticsChargeFacade.evaluateFriction(s.frictionPair, s.frictionStrokes)
        listOf(
          ElectrostaticsMetric(s.frictionPair.materialA, "+${f(r.chargeAC * 1e9)}", "nC"),
          ElectrostaticsMetric(s.frictionPair.materialB, f(r.chargeBC * 1e9), "nC"),
          ElectrostaticsMetric("Electrons", f(r.electronsTransferred.toDouble()), ""),
          ElectrostaticsMetric("Net Q", f(r.netChargeC), "C"),
        ) to "Illustrative triboelectric transfer (equal & opposite)"
      }
      ElectrostaticsMode.CHARGING_CONDUCTION -> {
        val r = ElectrostaticsChargeFacade.evaluateConduction(s.q1Nc, s.q2Nc, s.condR1Cm, s.condR2Cm)
        listOf(
          ElectrostaticsMetric("q₁′ / q₂′", "${f(r.q1AfterC * 1e9)} / ${f(r.q2AfterC * 1e9)}", "nC"),
          ElectrostaticsMetric("Common V", f(r.commonPotentialV), "V"),
          ElectrostaticsMetric("σ₁′ / σ₂′", "${f(r.sigma1AfterCPerM2 * 1e9)} / ${f(r.sigma2AfterCPerM2 * 1e9)}", "nC/m²"),
        ) to "Smaller radius holds higher surface charge density σ"
      }
      ElectrostaticsMode.CHARGING_INDUCTION -> {
        val r = ElectrostaticsChargeFacade.evaluateInduction(s.inductionStep, s.rodChargeNc)
        listOf(
          ElectrostaticsMetric("Near face", f(r.nearSideInducedC * 1e9), "nC"),
          ElectrostaticsMetric("Far face", f(r.farSideInducedC * 1e9), "nC"),
          ElectrostaticsMetric("Net sphere", f(r.netSphereChargeC * 1e9), "nC"),
        ) to r.stepTitle
      }
      ElectrostaticsMode.ELECTROSTATIC_EQUILIBRIUM -> {
        val r = ElectrostaticsChargeFacade.evaluateEquilibrium(s.chargeNc, s.sphereRadiusCm)
        listOf(
          ElectrostaticsMetric("E_inside", "0", "N/C"),
          ElectrostaticsMetric("σ", f(r.surfaceChargeDensityCPerM2 * 1e9), "nC/m²"),
          ElectrostaticsMetric("E_surface", f(r.surfaceFieldVPerM), "N/C"),
          ElectrostaticsMetric("Pressure P", f(r.electrostaticPressurePa), "Pa"),
        ) to "Zero interior field; all excess charge resides on the outer surface"
      }
      ElectrostaticsMode.COULOMBS_LAW -> {
        val r = ElectrostaticsChargeFacade.evaluateCoulombLaw(s.q1Nc, s.q2Nc, s.distanceM, s.relativePermittivity)
        listOf(
          ElectrostaticsMetric("|F| at r", f(r.forceMagnitudeN * 1e6), "μN"),
          ElectrostaticsMetric("At r / 2", f(r.forceAtHalfR * 1e6), "μN"),
          ElectrostaticsMetric("At 2r", f(r.forceAtDoubleR * 1e6), "μN"),
          ElectrostaticsMetric("ε_r", "%.1f".format(r.relativePermittivity), ""),
        ) to "Doubling distance reduces |F| by a factor of 4"
      }
      ElectrostaticsMode.SUPERPOSITION_FORCES -> {
        val r = ElectrostaticsChargeFacade.evaluateSuperposition(s.q1Nc, s.q2Nc, s.q3Nc, s.testChargeNc, s.probeXM, s.probeYM.coerceAtMost(0.4))
        listOf(
          ElectrostaticsMetric("|F_net|", f(r.netMagnitudeN * 1e6), "μN"),
          ElectrostaticsMetric("F_x / F_y", "${f(r.netForceN.x * 1e6)} / ${f(r.netForceN.y * 1e6)}", "μN"),
          ElectrostaticsMetric("Angle", "%.1f".format(r.netAngleDeg), "°"),
        ) to "Vector sum of three independent pairwise Coulomb forces"
      }
      ElectrostaticsMode.CONTINUOUS_CHARGE_DIST -> {
        val r = ElectrostaticsChargeFacade.evaluateContinuousForce(s.lineLengthM, s.chargeNc, s.testChargeNc, s.probeXM, s.probeYM)
        listOf(
          ElectrostaticsMetric("λ = Q/L", f(r.linearDensityCPerM * 1e9), "nC/m"),
          ElectrostaticsMetric("|F| exact", f(r.forceMagnitudeN * 1e6), "μN"),
          ElectrostaticsMetric("|F| ∞-line", f(r.infiniteLineApproxForceN * 1e6), "μN"),
          ElectrostaticsMetric("Δ vs ∞", "%.1f".format(r.relativeDiffPercent), "%"),
        ) to "Finite-segment force integrated via adaptive Simpson quadrature"
      }
      ElectrostaticsMode.ELECTRIC_FIELD -> {
        val r = ElectrostaticsFieldFacade.evaluateFieldDefinition(s.chargeNc, s.testChargeNc, s.distanceM)
        listOf(
          ElectrostaticsMetric("Force |F|", f(r.forceN.magnitude() * 1e6), "μN"),
          ElectrostaticsMetric("F / q₀", f(r.forceOverQ0RatioVPerM), "N/C"),
          ElectrostaticsMetric("Direct |E|", f(r.fieldMagnitudeVPerM), "N/C"),
          ElectrostaticsMetric("Diff", f(r.consistencyErrorPercent), "%"),
        ) to "Changing test charge q₀ scales F proportionally while E stays constant"
      }
      ElectrostaticsMode.ELECTRIC_FIELD_STRENGTH -> {
        val r = ElectrostaticsFieldFacade.evaluateFieldStrength(s.chargeNc, s.distanceM, s.relativePermittivity)
        listOf(
          ElectrostaticsMetric("|E| at r", f(r.fieldMagnitudeVPerM), "N/C"),
          ElectrostaticsMetric("At r / 2", f(r.fieldAtHalfR), "N/C"),
          ElectrostaticsMetric("At 2r", f(r.fieldAtDoubleR), "N/C"),
        ) to "Inverse-square decay scaled by medium permittivity ε_r"
      }
      ElectrostaticsMode.ELECTRIC_DIPOLES,
      ElectrostaticsMode.DIPOLE_MOMENT -> {
        val r = ElectrostaticsFieldFacade.evaluateDipoleGeometry(s.dipoleChargeNc, s.dipoleSepCm, s.dipoleOrientationDeg)
        listOf(
          ElectrostaticsMetric("|p| = qd", f(r.momentMagnitudeCm * 1e9), "nC·m"),
          ElectrostaticsMetric("p_x", f(r.momentVecCm.x * 1e9), "nC·m"),
          ElectrostaticsMetric("p_y", f(r.momentVecCm.y * 1e9), "nC·m"),
          ElectrostaticsMetric("θ", "%.0f".format(r.orientationDeg), "°"),
        ) to "Dipole moment vector points from −q to +q"
      }
      ElectrostaticsMode.DIPOLE_FIELD -> {
        val r = ElectrostaticsFieldFacade.evaluateDipoleField(s.dipoleChargeNc, s.dipoleSepCm, s.dipoleDistanceOverD, s.dipoleIsAxial)
        listOf(
          ElectrostaticsMetric("Exact |E|", f(r.exactFieldVPerM), "N/C"),
          ElectrostaticsMetric("Far |E|", f(r.farFieldApproxVPerM), "N/C"),
          ElectrostaticsMetric("Error", "%.2f".format(r.relativeErrorPercent), "%"),
          ElectrostaticsMetric("r / d", "%.1f".format(s.dipoleDistanceOverD), ""),
        ) to if (s.dipoleIsAxial) "Axial far-field decays as 2k_e p / r³" else "Equatorial far-field decays as k_e p / r³"
      }
      ElectrostaticsMode.DIPOLE_UNIFORM_FIELD,
      ElectrostaticsMode.DIPOLE_TORQUE -> {
        val r = ElectrostaticsFieldFacade.evaluateDipoleUniformField(s.dipoleChargeNc * 0.5, s.uniformFieldVPerM, s.dipoleOrientationDeg)
        listOf(
          ElectrostaticsMetric("Torque τ_z", f(r.torqueNm.z * 1e6), "μN·m"),
          ElectrostaticsMetric("Energy U", f(r.potentialEnergyJ * 1e6), "μJ"),
          ElectrostaticsMetric("Net F", "0", "N"),
        ) to r.equilibriumState
      }
      ElectrostaticsMode.LINE_CHARGE_FIELD -> {
        val r = ElectrostaticsFieldFacade.evaluateLineChargeField(s.lineLengthM, s.linearDensityNcPerM, s.distanceM)
        listOf(
          ElectrostaticsMetric("E_finite", f(r.finiteFieldVPerM), "N/C"),
          ElectrostaticsMetric("E_infinite", f(r.infiniteFieldVPerM), "N/C"),
          ElectrostaticsMetric("Δ vs ∞", "%.1f".format(r.relativeDiffPercent), "%"),
        ) to "Approaches λ/(2πε₀r) when radial distance r ≪ L"
      }
      ElectrostaticsMode.CHARGED_RING_FIELD -> {
        val r = ElectrostaticsFieldFacade.evaluateRingField(s.chargeNc, s.distRadiusM, s.zM)
        listOf(
          ElectrostaticsMetric("E_z(z)", f(r.ezVPerM), "N/C"),
          ElectrostaticsMetric("Peak at z", "±%.2f".format(r.peakZM), "m"),
          ElectrostaticsMetric("E_peak", f(abs(r.peakFieldVPerM)), "N/C"),
        ) to "Zero at ring center; peaks at z = ±R/√2"
      }
      ElectrostaticsMode.CHARGED_DISC_FIELD -> {
        val r = ElectrostaticsFieldFacade.evaluateDiscField(s.surfaceSigmaNcPerM2, s.distRadiusM, s.zM)
        listOf(
          ElectrostaticsMetric("E_z(z)", f(r.ezVPerM), "N/C"),
          ElectrostaticsMetric("Sheet σ/2ε₀", f(r.infiniteSheetLimitVPerM), "N/C"),
          ElectrostaticsMetric("Ratio", "%.1f".format(r.ratioToSheet * 100.0), "%"),
        ) to "Approaches uniform infinite-sheet field as |z| → 0"
      }
      ElectrostaticsMode.PLANE_SHEET_FIELD -> {
        val r = ElectrostaticsFieldFacade.evaluatePlaneSheetField(s.surfaceSigmaNcPerM2, s.zM, s.relativePermittivity)
        listOf(
          ElectrostaticsMetric("E_z", f(r.ezVPerM), "N/C"),
          ElectrostaticsMetric("|E| = σ/2ε", f(r.fieldMagnitudeVPerM), "N/C"),
          ElectrostaticsMetric("ε_r", "%.1f".format(r.relativePermittivity), ""),
        ) to "Uniform magnitude on either side; reverses sign across z = 0"
      }
      ElectrostaticsMode.CONTINUOUS_DISTRIBUTIONS_FIELD -> {
        val r = ElectrostaticsFieldFacade.evaluateContinuousComparison(s.activeDistribution, abs(s.chargeNc).coerceAtLeast(1.0), s.distRadiusM, abs(s.zM).coerceAtLeast(0.15))
        listOf(
          ElectrostaticsMetric("Line", f(r.finiteLineE), "N/C"),
          ElectrostaticsMetric("Ring", f(r.ringE), "N/C"),
          ElectrostaticsMetric("Disc", f(r.discE), "N/C"),
          ElectrostaticsMetric("Sheet", f(r.sheetE), "N/C"),
        ) to "Equal total charge Q = ${f(abs(s.chargeNc).coerceAtLeast(1.0))} nC and scale R"
      }
      ElectrostaticsMode.ELECTRIC_FIELD_LINES -> {
        val r = ElectrostaticsFieldFacade.evaluateFieldLines(s.fieldLinePreset, abs(s.chargeNc).coerceAtLeast(1.0), s.probeXM, s.probeYM)
        listOf(
          ElectrostaticsMetric("Preset", s.fieldLinePreset.label, ""),
          ElectrostaticsMetric("Lines", "${r.streamlines.size}", ""),
          ElectrostaticsMetric("Probe |E|", f(r.probeFieldVPerM.magnitude()), "N/C"),
        ) to "Field lines originate on +q and terminate on −q or exit domain"
      }
      ElectrostaticsMode.ELECTRIC_FLUX -> {
        val r = ElectrostaticsFieldFacade.evaluateElectricFlux(s.uniformFieldVPerM, s.fluxAreaM2, s.fluxAngleDeg)
        listOf(
          ElectrostaticsMetric("Φ_E = EAcosθ", f(r.analyticFluxNm2PerC), "N·m²/C"),
          ElectrostaticsMetric("Patch sum", f(r.patchSumFluxNm2PerC), "N·m²/C"),
          ElectrostaticsMetric("Angle θ", "%.0f".format(r.angleDeg), "°"),
        ) to if (abs(r.angleDeg - 90.0) < 2.0) "Field parallel to surface — zero flux" else "Maximum flux at θ = 0°; negative for θ > 90°"
      }
      ElectrostaticsMode.GAUSS_LAW -> {
        val r = ElectrostaticsFieldFacade.evaluateGaussLaw(s.gaussEncNc, s.gaussOutNc, s.gaussRadiusM, s.relativePermittivity)
        listOf(
          ElectrostaticsMetric("Q_enc / ε", f(r.analyticFluxNm2PerC), "N·m²/C"),
          ElectrostaticsMetric("∮ E·dA", f(r.numericalIntegralFluxNm2PerC), "N·m²/C"),
          ElectrostaticsMetric("Err", "%.2f".format(r.relativeErrorPercent), "%"),
          ElectrostaticsMetric("E(R)", f(r.fieldOnSphereVPerM), "N/C"),
        ) to "Outside charge Q_out contributes zero net closed-surface flux"
      }
      else -> ElectrostaticsCi18Metrics.metricsFor(mode, s) ?: (emptyList<ElectrostaticsMetric>() to "")
    }
  }
}
