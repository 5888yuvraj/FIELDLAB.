package com.example.ui.magnetism

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import com.example.physics.electromagnetism.EmResult
import com.example.physics.electromagnetism.MagnetismFacade
import com.example.physics.electromagnetism.MagnetismFacade.MagneticSample
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

@Immutable
data class MagnetismUiState(
  val bMt: Double = 50.0,
  val muR: Double = 1.0,
  val areaCm2: Double = 40.0,
  val angleDeg: Double = 35.0,
  val poleStrength: Double = 2.0,
  val sepCm: Double = 5.0,
  val likePoles: Boolean = false,
  val momentAM2: Double = 1.5,
  val barLenCm: Double = 8.0,
  val barRadCm: Double = 1.2,
  val barMKApm: Double = 800.0,
  val barProbeZCm: Double = 10.0,
  val latitudeDeg: Double = 40.0,
  val sample: MagneticSample = MagneticSample.SOFT_IRON,
  val hAPerM: Double = 1500.0,
  val tempK: Double = 300.0,
  val hcAPerM: Double = 900.0,
  val bSatT: Double = 1.4,
  val speedKmps: Double = 500.0,
  val pitchDeg: Double = 60.0,
  val isProton: Boolean = false,
  val accelV: Double = 2000.0,
  val massU: Double = 12.0,
  val cycBT: Double = 1.2,
  val cycDeeKv: Double = 50.0,
  val cycRadiusCm: Double = 40.0,
  val wireI1A: Double = 10.0,
  val wireI2A: Double = 8.0,
  val wireLenM: Double = 0.5,
  val loopTurns: Int = 20,
  val adv: MagnetismAdvState = MagnetismAdvState(),
)

@Immutable
data class MagnetismMetric(
  val label: String,
  val value: String,
  val unit: String = "",
)

class MagnetismViewModel : ViewModel() {
  private val _uiState = MutableStateFlow(MagnetismUiState())
  val uiState: StateFlow<MagnetismUiState> = _uiState.asStateFlow()

  fun update(transform: (MagnetismUiState) -> MagnetismUiState) {
    _uiState.update(transform)
  }

  fun resetMode(mode: MagnetismMode) {
    val d = MagnetismUiState()
    _uiState.update { s ->
      when (mode) {
        MagnetismMode.MAGNETIC_FIELDS, MagnetismMode.MAGNETIC_FIELD_STRENGTH -> s.copy(bMt = d.bMt, muR = d.muR)
        MagnetismMode.MAGNETIC_FLUX -> s.copy(bMt = d.bMt, areaCm2 = d.areaCm2, angleDeg = d.angleDeg)
        MagnetismMode.MAGNETIC_POLES -> s.copy(poleStrength = d.poleStrength, sepCm = d.sepCm, likePoles = d.likePoles)
        MagnetismMode.MAGNETIC_DIPOLES -> s.copy(momentAM2 = d.momentAM2, sepCm = d.sepCm)
        MagnetismMode.BAR_MAGNET_FIELD -> s.copy(barLenCm = d.barLenCm, barRadCm = d.barRadCm, barMKApm = d.barMKApm, barProbeZCm = d.barProbeZCm)
        MagnetismMode.EARTH_MAGNETIC_FIELD -> s.copy(latitudeDeg = d.latitudeDeg)
        MagnetismMode.MAGNETIC_MATERIALS, MagnetismMode.DIAMAGNETISM, MagnetismMode.PARAMAGNETISM, MagnetismMode.FERROMAGNETISM ->
          s.copy(sample = d.sample, hAPerM = d.hAPerM, tempK = d.tempK)
        MagnetismMode.MAGNETIC_DOMAINS -> s.copy(hAPerM = d.hAPerM)
        MagnetismMode.MAGNETIC_HYSTERESIS -> s.copy(hAPerM = d.hAPerM, hcAPerM = d.hcAPerM, bSatT = d.bSatT)
        MagnetismMode.MAGNETIC_FORCE_MOVING_CHARGES, MagnetismMode.MOTION_UNIFORM_B, MagnetismMode.HELICAL_MOTION ->
          s.copy(bMt = d.bMt, speedKmps = d.speedKmps, pitchDeg = d.pitchDeg, isProton = d.isProton)
        MagnetismMode.MASS_SPECTROMETER -> s.copy(bMt = d.bMt, accelV = d.accelV, massU = d.massU)
        MagnetismMode.CYCLOTRON -> s.copy(cycBT = d.cycBT, cycDeeKv = d.cycDeeKv, cycRadiusCm = d.cycRadiusCm)
        MagnetismMode.FORCE_ON_WIRES, MagnetismMode.FORCE_PARALLEL_CURRENTS ->
          s.copy(wireI1A = d.wireI1A, wireI2A = d.wireI2A, wireLenM = d.wireLenM, bMt = d.bMt, sepCm = d.sepCm, angleDeg = d.angleDeg)
        MagnetismMode.MAGNETIC_MOMENT, MagnetismMode.TORQUE_CURRENT_LOOP, MagnetismMode.DIPOLE_IN_FIELD ->
          s.copy(loopTurns = d.loopTurns, wireI1A = d.wireI1A, areaCm2 = d.areaCm2, bMt = d.bMt, angleDeg = d.angleDeg)
        else -> s.copy(adv = resetAdvStateForMode(mode, s.adv))
      }
    }
  }

  private fun fix(p: String, v: Double): String = if (v.isFinite()) p.format(v) else "—"
  private fun sci(v: Double): String = if (v.isFinite()) "%.2e".format(v) else "—"

  fun metricsFor(mode: MagnetismMode, s: MagnetismUiState): Pair<List<MagnetismMetric>, String> = when (mode) {
    MagnetismMode.MAGNETIC_FIELDS, MagnetismMode.MAGNETIC_FIELD_STRENGTH -> when (val r = MagnetismFacade.evaluateFieldAndStrength(s.bMt, s.muR)) {
      is EmResult.Err -> listOf(MagnetismMetric("Status", "Invalid")) to "Out of range"
      is EmResult.Ok -> listOf(
        MagnetismMetric("B", fix("%.1f", s.bMt), "mT"),
        MagnetismMetric("H", sci(r.value.hMagnitudeAPerM), "A/m"),
        MagnetismMetric("μ_r", fix("%.1f", s.muR)),
        MagnetismMetric("u_B", sci(r.value.energyDensityJPerM3), "J/m³"),
      ) to "B = μ₀ μ_r H · Energy stored in field volume"
    }
    MagnetismMode.MAGNETIC_FLUX -> when (val r = MagnetismFacade.evaluateFlux(s.bMt, s.areaCm2, s.angleDeg)) {
      is EmResult.Err -> listOf(MagnetismMetric("Status", "Invalid")) to "Out of range"
      is EmResult.Ok -> listOf(
        MagnetismMetric("Φ_B", fix("%.3f", r.value.fluxMwb), "mWb"),
        MagnetismMetric("Angle θ", fix("%.0f", s.angleDeg), "°"),
        MagnetismMetric("A_eff", fix("%.2f", r.value.effectiveAreaM2 * 1e4), "cm²"),
      ) to "Maximum flux at θ = 0°; zero when B is parallel to loop plane"
    }
    MagnetismMode.MAGNETIC_FIELD_LINES -> listOf(
      MagnetismMetric("Topology", "Closed loops"),
      MagnetismMetric("∇·B", "0"),
      MagnetismMetric("Source", "Dipole"),
    ) to "Magnetic field lines always form closed loops (no isolated monopoles)."
    MagnetismMode.MAGNETIC_POLES -> when (val r = MagnetismFacade.evaluatePoleForce(s.poleStrength, s.poleStrength, s.sepCm, s.likePoles)) {
      is EmResult.Err -> listOf(MagnetismMetric("Status", "Invalid")) to "Out of range"
      is EmResult.Ok -> listOf(
        MagnetismMetric("Force", fix("%.2f", kotlin.math.abs(r.value.forceN) * 1e3), "mN"),
        MagnetismMetric("Action", if (r.value.attractive) "Attractive" else "Repulsive"),
        MagnetismMetric("r", fix("%.1f", s.sepCm), "cm"),
      ) to "Educational inverse-square pole analogy; real magnets always come in N–S pairs."
    }
    MagnetismMode.MAGNETIC_DIPOLES -> when (val r = MagnetismFacade.evaluateDipoleField(s.momentAM2, s.sepCm)) {
      is EmResult.Err -> listOf(MagnetismMetric("Status", "Invalid")) to "Out of range"
      is EmResult.Ok -> listOf(
        MagnetismMetric("B_axis", fix("%.1f", r.value.bOnAxisT * 1e6), "μT"),
        MagnetismMetric("B_eq", fix("%.1f", r.value.bEquatorialT * 1e6), "μT"),
        MagnetismMetric("Ratio", "2.00"),
      ) to "Far-field dipole decays as 1/r³ with B_axis = 2 × B_eq."
    }
    MagnetismMode.BAR_MAGNET_FIELD -> when (val r = MagnetismFacade.evaluateBarMagnet(s.barLenCm, s.barRadCm, s.barMKApm, s.barProbeZCm)) {
      is EmResult.Err -> listOf(MagnetismMetric("Status", "Invalid")) to "Move probe outside magnet"
      is EmResult.Ok -> listOf(
        MagnetismMetric("B_exact", fix("%.2f", r.value.bAxisT * 1e3), "mT"),
        MagnetismMetric("B_dipole", fix("%.2f", r.value.bFarDipoleT * 1e3), "mT"),
        MagnetismMetric("Dipole Err", fix("%.1f", r.value.relativeErrorPct), "%"),
      ) to "Exact finite-cylinder magnet vs far-field point dipole approximation"
    }
    MagnetismMode.EARTH_MAGNETIC_FIELD -> when (val r = MagnetismFacade.evaluateEarthField(s.latitudeDeg)) {
      is EmResult.Err -> listOf(MagnetismMetric("Status", "Invalid")) to "Out of range"
      is EmResult.Ok -> listOf(
        MagnetismMetric("B_total", fix("%.1f", r.value.totalFieldUt), "μT"),
        MagnetismMetric("B_H / B_V", "${fix("%.1f", r.value.horizontalUt)} / ${fix("%.1f", r.value.verticalUt)}", "μT"),
        MagnetismMetric("Dip I", fix("%.1f", r.value.inclinationDeg), "°"),
      ) to "Centered geocentric dipole approximation (declination ≈ ${fix("%.0f", r.value.declinationDeg)}°)"
    }
    MagnetismMode.MAGNETIC_MATERIALS, MagnetismMode.DIAMAGNETISM, MagnetismMode.PARAMAGNETISM, MagnetismMode.FERROMAGNETISM -> {
      val smp = when (mode) {
        MagnetismMode.DIAMAGNETISM -> MagneticSample.BISMUTH
        MagnetismMode.PARAMAGNETISM -> MagneticSample.PLATINUM
        MagnetismMode.FERROMAGNETISM -> MagneticSample.SOFT_IRON
        else -> s.sample
      }
      when (val r = MagnetismFacade.evaluateMaterial(smp, s.hAPerM, s.tempK)) {
        is EmResult.Err -> listOf(MagnetismMetric("Status", "Invalid")) to "Out of range"
        is EmResult.Ok -> listOf(
          MagnetismMetric("Class", r.value.response.materialClass.name),
          MagnetismMetric("χ_eff", sci(r.value.effectiveChi)),
          MagnetismMetric("μ_r", fix("%.2f", r.value.response.relativePermeability)),
          MagnetismMetric("B", fix("%.3f", r.value.response.bFieldT.magnitude()), "T"),
        ) to (if (r.value.isAboveCurie) "Above Curie temperature T_C → paramagnetic! " else "") + smp.label
      }
    }
    MagnetismMode.MAGNETIC_DOMAINS -> {
      val r = MagnetismFacade.evaluateDomains(s.hAPerM)
      listOf(
        MagnetismMetric("Aligned", fix("%.1f", r.alignedFraction * 100.0), "%"),
        MagnetismMetric("M / M_s", fix("%.2f", r.magnetizationFraction)),
        MagnetismMetric("H", fix("%.0f", s.hAPerM), "A/m"),
      ) to "Applied field aligns Weiss domains toward saturation M_s."
    }
    MagnetismMode.MAGNETIC_HYSTERESIS -> when (val r = MagnetismFacade.evaluateHysteresis(s.hAPerM.coerceAtLeast(s.hcAPerM * 1.5), s.hcAPerM, s.bSatT)) {
      is EmResult.Err -> listOf(MagnetismMetric("Status", "Invalid")) to "Out of range"
      is EmResult.Ok -> listOf(
        MagnetismMetric("B_r", fix("%.2f", r.value.remanenceBrT), "T"),
        MagnetismMetric("H_c", fix("%.0f", r.value.coercivityHcAPerM), "A/m"),
        MagnetismMetric("Core Loss", fix("%.0f", r.value.coreLossJPerM3Cycle), "J/m³"),
      ) to "Hysteresis loop area ∮ H dB equals energy dissipated per unit volume per cycle."
    }
    MagnetismMode.MAGNETIC_FORCE_MOVING_CHARGES, MagnetismMode.MOTION_UNIFORM_B, MagnetismMode.HELICAL_MOTION ->
      when (val r = MagnetismFacade.evaluateChargedMotion(s.bMt, s.speedKmps, if (mode == MagnetismMode.MOTION_UNIFORM_B) 90.0 else s.pitchDeg, s.isProton)) {
        is EmResult.Err -> listOf(MagnetismMetric("Status", "Invalid")) to "Out of range"
        is EmResult.Ok -> listOf(
          MagnetismMetric("|F_B|", sci(r.value.forceN), "N"),
          MagnetismMetric("r_Larmor", sci(r.value.motion.larmorRadiusM), "m"),
          MagnetismMetric("f_c", sci(r.value.motion.frequencyHz), "Hz"),
          MagnetismMetric("Pitch", sci(r.value.motion.pitchM), "m"),
        ) to "${if (s.isProton) "Proton" else "Electron"} · KE = ${fix("%.1f", r.value.kineticEnergyEv)} eV"
      }
    MagnetismMode.MASS_SPECTROMETER -> when (val r = MagnetismFacade.evaluateMassSpectrometer(s.bMt, s.accelV, s.massU)) {
      is EmResult.Err -> listOf(MagnetismMetric("Status", "Invalid")) to "Out of range"
      is EmResult.Ok -> listOf(
        MagnetismMetric("m / q", sci(r.value.massToChargeKgPerC), "kg/C"),
        MagnetismMetric("r_bend", fix("%.2f", r.value.bendRadiusM * 100.0), "cm"),
        MagnetismMetric("v_entry", sci(r.value.entrySpeedMps), "m/s"),
      ) to "Singly charged ion bend radii compared across ¹²C, ¹⁴N, ¹⁶O, ²³Na"
    }
    MagnetismMode.CYCLOTRON -> when (val r = MagnetismFacade.evaluateCyclotron(s.cycBT, s.cycDeeKv, s.cycRadiusCm)) {
      is EmResult.Err -> listOf(MagnetismMetric("Status", "Invalid")) to "Out of range"
      is EmResult.Ok -> listOf(
        MagnetismMetric("f_cyclotron", fix("%.2f", r.value.freqMhz), "MHz"),
        MagnetismMetric("E_final", fix("%.2f", r.value.finalEnergyMev), "MeV"),
        MagnetismMetric("Orbits", r.value.orbitCount.toString()),
      ) to "Non-relativistic proton cyclotron spiral (E ≪ 938 MeV rest energy)"
    }
    MagnetismMode.FORCE_ON_WIRES, MagnetismMode.FORCE_PARALLEL_CURRENTS ->
      when (val r = MagnetismFacade.evaluateWireForces(s.wireI1A, s.wireI2A, s.wireLenM, s.bMt, s.sepCm, s.angleDeg)) {
        is EmResult.Err -> listOf(MagnetismMetric("Status", "Invalid")) to "Out of range"
        is EmResult.Ok -> listOf(
          MagnetismMetric("|F_wire|", fix("%.3f", r.value.forceMagN), "N"),
          MagnetismMetric("F / L", fix("%.2f", kotlin.math.abs(r.value.parallelForcePerM) * 1e3), "mN/m"),
          MagnetismMetric("Parallel", if (r.value.attractive) "Attract" else "Repel"),
        ) to "Wire force F = I(L×B) and parallel-wire law μ₀I₁I₂/(2πd)"
      }
    MagnetismMode.MAGNETIC_MOMENT, MagnetismMode.TORQUE_CURRENT_LOOP, MagnetismMode.DIPOLE_IN_FIELD ->
      when (val r = MagnetismFacade.evaluateLoopTorque(s.loopTurns, s.wireI1A, s.areaCm2, s.bMt, s.angleDeg)) {
        is EmResult.Err -> listOf(MagnetismMetric("Status", "Invalid")) to "Out of range"
        is EmResult.Ok -> listOf(
          MagnetismMetric("|m|", fix("%.3f", r.value.momentAM2.magnitude()), "A·m²"),
          MagnetismMetric("|τ|", fix("%.4f", r.value.torqueNm.magnitude()), "N·m"),
          MagnetismMetric("U", fix("%.4f", r.value.potentialEnergyJ), "J"),
        ) to "U = −m·B (stable minimum at θ = 0°, unstable max at θ = 180°)"
      }
    else -> metricsForAdv(mode, s)
  }
}
