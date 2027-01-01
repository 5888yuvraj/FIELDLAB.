package com.example.physics.thermal

import com.example.physics.foundations.PhysicalConstants
import com.example.physics.statmech.EnergyLevel
import com.example.physics.statmech.GrandCanonicalState
import com.example.physics.statmech.SpatialDimension
import com.example.physics.statmech.StatMechResult
import com.example.physics.statmech.StatisticalMechanicsEngine
import com.example.physics.thermodynamics.ThermoResult
import com.example.physics.thermodynamics.ThermodynamicsEngine
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Pure-Kotlin facade covering Branch T Group T-E (**T81–T105**: Statistical mechanics and advanced
 * thermal physics). Delegates all core calculations directly to [StatisticalMechanicsEngine].
 */
object ThermalStatMechFacade {

  private val KB = PhysicalConstants.BOLTZMANN_CONSTANT_KB
  private val EV = PhysicalConstants.ELECTRON_VOLT_IN_JOULES

  fun evalMicrocanonical(
    conceptId: String,
    oscillatorsN: Int,
    energyQuantaQ: Int,
  ): ThermalEvalOutput {
    if (conceptId == "T81") {
      // Internally consistent two-state spin paramagnet for BOTH metrics and plot
      val nSpin = oscillatorsN
      val kUp = energyQuantaQ
      val lnWRes = StatisticalMechanicsEngine.twoStateSpinLnMultiplicity(nSpin, kUp)
      val lnW = (lnWRes as? StatMechResult.Ok)?.value
        ?: return ThermalFmt.errorOutput(
          "Invalid spin-paramagnet state: spins up k = $kUp must satisfy 0 ≤ k ≤ N ($nSpin). (${(lnWRes as StatMechResult.Err).failure})",
        )
      val xs = FloatArray(nSpin + 1) { k -> k.toFloat() }
      val lnArr = FloatArray(nSpin + 1) { k ->
        ((StatisticalMechanicsEngine.twoStateSpinLnMultiplicity(nSpin, k) as? StatMechResult.Ok)?.value ?: 0.0).toFloat()
      }
      val peakLn = lnArr.maxOrNull() ?: 1f
      val relOmega = FloatArray(nSpin + 1) { k -> exp((lnArr[k] - peakLn).toDouble()).toFloat() }
      val totalStatesLn = nSpin * ln(2.0)
      return ThermalEvalOutput(
        primaryMetrics = listOf(
          ThermalMetric("ln Ω(N,k)", ThermalFmt.fixed(lnW, 2), highlight = true),
          ThermalMetric("Peak macrostate", "${nSpin / 2} / $nSpin"),
          ThermalMetric("ln(2^N) total", ThermalFmt.fixed(totalStatesLn, 2)),
        ),
        detailMetrics = listOf(
          ThermalMetric("Spins N", nSpin.toString()),
          ThermalMetric("Spins up k", kUp.toString()),
          ThermalMetric("Ω(k) / Ω_max", ThermalFmt.fixed(exp((lnW - peakLn).toDouble()), 4)),
          ThermalMetric("Model", "Two-state spin paramagnet"),
        ),
        visual = ThermalVisualPayload.LineChart(
          xLabel = "Spins up k (N = $nSpin)",
          yLabel = "Ω(k) / Ω_max",
          series = listOf(ThermalSeries("Binomial multiplicity", xs, relOmega, ThermalSeriesTone.PRIMARY, fillToBottom = true)),
          verticalMarkers = listOf(
            ThermalVerticalMarker(nSpin / 2f, "Peak", ThermalSeriesTone.SUCCESS),
            ThermalVerticalMarker(kUp.toFloat(), "k", ThermalSeriesTone.WARNING),
          ),
          caption = "Two-state paramagnet multiplicity peaks sharply at macrostate k = N/2 (same model for metrics and curve).",
        ),
        equationReadout = "Ω(N, k) = C(N, k)  ⇒  ln Ω = ${ThermalFmt.fixed(lnW, 2)}",
      )
    }

    // T82 (Statistical entropy) and T86 (Microcanonical ensemble): Einstein solid consistently for BOTH metrics & curve
    val lnWRes = StatisticalMechanicsEngine.einsteinSolidLnMultiplicity(oscillatorsN, energyQuantaQ)
    val lnW = (lnWRes as? StatMechResult.Ok)?.value ?: return ThermalFmt.errorOutput((lnWRes as StatMechResult.Err).failure.toString())
    val sRes = StatisticalMechanicsEngine.boltzmannEntropyFromLnOmega(lnW)
    val sVal = (sRes as? StatMechResult.Ok)?.value ?: return ThermalFmt.errorOutput((sRes as StatMechResult.Err).failure.toString())
    val epsJ = KB * 200.0
    val tMicroRes = StatisticalMechanicsEngine.einsteinSolidMicrocanonicalTempK(oscillatorsN, energyQuantaQ, epsJ)
    val tMicro = (tMicroRes as? StatMechResult.Ok)?.value ?: return ThermalFmt.errorOutput(
      "Microcanonical temperature requires q ≥ 1 (got q = $energyQuantaQ): ${(tMicroRes as StatMechResult.Err).failure}",
    )

    val qMax = max(60, (energyQuantaQ * 1.5).toInt())
    if (conceptId == "T86") {
      val xs = FloatArray(qMax) { i -> (i + 1).toFloat() }
      val ts = FloatArray(qMax) { i ->
        ((StatisticalMechanicsEngine.einsteinSolidMicrocanonicalTempK(oscillatorsN, i + 1, epsJ) as? StatMechResult.Ok)?.value ?: Double.NaN).toFloat()
      }
      return ThermalEvalOutput(
        primaryMetrics = listOf(
          ThermalMetric("T_micro", ThermalFmt.fixed(tMicro, 1), "K", highlight = true),
          ThermalMetric("S = k_B ln Ω", ThermalFmt.sci(sVal, 2), "J/K"),
          ThermalMetric("ln Ω(N,q)", ThermalFmt.fixed(lnW, 2)),
        ),
        detailMetrics = listOf(
          ThermalMetric("Oscillators N", oscillatorsN.toString()),
          ThermalMetric("Quanta q", energyQuantaQ.toString()),
          ThermalMetric("Quantum ħω/k_B", "200 K"),
          ThermalMetric("Ensemble", "Isolated (N, V, E)"),
        ),
        visual = ThermalVisualPayload.LineChart(
          xLabel = "Energy quanta q (N = $oscillatorsN)",
          yLabel = "Temperature T_micro (K)",
          series = listOf(ThermalSeries("T = (∂S/∂E)⁻¹", xs, ts, ThermalSeriesTone.PRIMARY, fillToBottom = true)),
          verticalMarkers = listOf(ThermalVerticalMarker(energyQuantaQ.toFloat(), "q", ThermalSeriesTone.WARNING)),
          caption = "Microcanonical Einstein solid: temperature emerges directly from the entropy slope 1/T = ∂S/∂E.",
        ),
        equationReadout = "1/T = (∂S / ∂E)_{N,V}  ⇒  T_micro = ${ThermalFmt.fixed(tMicro, 1)} K",
      )
    }

    // T82: S(q) = k_B ln Ω(N, q) for the exact Einstein solid
    val xs = FloatArray(qMax + 1) { q -> q.toFloat() }
    val sOverKb = FloatArray(qMax + 1) { q ->
      ((StatisticalMechanicsEngine.einsteinSolidLnMultiplicity(oscillatorsN, q) as? StatMechResult.Ok)?.value ?: Double.NaN).toFloat()
    }
    return ThermalEvalOutput(
      primaryMetrics = listOf(
        ThermalMetric("S = k_B ln Ω", ThermalFmt.sci(sVal, 2), "J/K", highlight = true),
        ThermalMetric("S / k_B = ln Ω", ThermalFmt.fixed(lnW, 2)),
        ThermalMetric("T_micro", ThermalFmt.fixed(tMicro, 1), "K"),
      ),
      detailMetrics = listOf(
        ThermalMetric("Oscillators N", oscillatorsN.toString()),
        ThermalMetric("Quanta q", energyQuantaQ.toString()),
        ThermalMetric("Quantum ħω/k_B", "200 K"),
        ThermalMetric("Model", "Einstein solid (N, q)"),
      ),
      visual = ThermalVisualPayload.LineChart(
        xLabel = "Energy quanta q (N = $oscillatorsN)",
        yLabel = "Dimensionless entropy S / k_B = ln Ω",
        series = listOf(ThermalSeries("ln Ω(N, q)", xs, sOverKb, ThermalSeriesTone.PRIMARY, fillToBottom = true)),
        verticalMarkers = listOf(ThermalVerticalMarker(energyQuantaQ.toFloat(), "q", ThermalSeriesTone.WARNING)),
        caption = "Boltzmann entropy S = k_B ln Ω grows monotonically and concavely with energy quanta q of the Einstein solid.",
      ),
      equationReadout = "S = k_B ln Ω(N, q) = ${ThermalFmt.sci(sVal, 2)} J/K",
    )
  }

  fun evalCanonical(
    conceptId: String,
    temperatureK: Double,
    gapMeV: Double,
    particleCount: Int,
  ): ThermalEvalOutput {
    val gapJ = gapMeV * 1e-3 * EV
    val levels = (0..4).map { n -> EnergyLevel(energyJ = n * gapJ, degeneracy = 1.0) }
    val canonRes = StatisticalMechanicsEngine.canonicalEnsemble(levels, temperatureK)
    val canon = (canonRes as? StatMechResult.Ok)?.value ?: return ThermalFmt.errorOutput((canonRes as StatMechResult.Err).failure.toString())
    val relFluct = if (canon.meanEnergyJ > 0.0) canon.energyStdDevJ / (canon.meanEnergyJ * sqrt(particleCount.toDouble())) else 0.0
    val zStr = if (abs(canon.lnPartitionFunction) < 40.0) ThermalFmt.fixed(exp(canon.lnPartitionFunction), 3) else "e^${ThermalFmt.fixed(canon.lnPartitionFunction, 1)}"

    if (conceptId == "T84") {
      // Partition function ln Z(T) across temperature
      val tXs = FloatArray(55) { i -> (50.0 + 1450.0 * i / 54.0).toFloat() }
      val lnZYs = FloatArray(55) { i ->
        ((StatisticalMechanicsEngine.canonicalEnsemble(levels, tXs[i].toDouble()) as? StatMechResult.Ok)?.value?.lnPartitionFunction ?: Double.NaN).toFloat()
      }
      return ThermalEvalOutput(
        primaryMetrics = listOf(
          ThermalMetric("ln Z", ThermalFmt.fixed(canon.lnPartitionFunction, 3), highlight = true),
          ThermalMetric("Z = exp(ln Z)", zStr),
          ThermalMetric("F = −k_BT ln Z", ThermalFmt.sci(canon.helmholtzFreeEnergyJ, 2), "J"),
        ),
        detailMetrics = listOf(
          ThermalMetric("⟨E⟩ = −∂lnZ/∂β", ThermalFmt.sci(canon.meanEnergyJ, 2), "J"),
          ThermalMetric("Entropy S", ThermalFmt.sci(canon.entropyJPerK, 2), "J/K"),
          ThermalMetric("C_V", ThermalFmt.sci(canon.heatCapacityCvJPerK, 2), "J/K"),
          ThermalMetric("β = 1/(k_B T)", ThermalFmt.sci(canon.betaPerJ, 2), "J⁻¹"),
        ),
        visual = ThermalVisualPayload.LineChart(
          xLabel = "Temperature T (K)",
          yLabel = "ln Z(T)",
          series = listOf(ThermalSeries("ln Z (5-level spectrum)", tXs, lnZYs, ThermalSeriesTone.PRIMARY, fillToBottom = true)),
          horizontalMarkers = listOf(ThermalHorizontalMarker(ln(5.0).toFloat(), "ln 5 (high-T)", ThermalSeriesTone.MUTED)),
          verticalMarkers = listOf(ThermalVerticalMarker(temperatureK.toFloat(), "T", ThermalSeriesTone.WARNING)),
          caption = "Log partition function ln Z(T) approaches 0 at low T (ground state) and ln 5 at high T.",
        ),
        equationReadout = "ln Z = ln Σ g_i e^{−β E_i} = ${ThermalFmt.fixed(canon.lnPartitionFunction, 3)}",
      )
    }

    if (conceptId == "T85") {
      // Canonical ensemble thermal response: Schottky heat capacity C_V(T)
      val tXs = FloatArray(55) { i -> (50.0 + 1450.0 * i / 54.0).toFloat() }
      val cvYs = FloatArray(55) { i ->
        (((StatisticalMechanicsEngine.canonicalEnsemble(levels, tXs[i].toDouble()) as? StatMechResult.Ok)?.value?.heatCapacityCvJPerK ?: Double.NaN) / KB).toFloat()
      }
      return ThermalEvalOutput(
        primaryMetrics = listOf(
          ThermalMetric("C_V / k_B", ThermalFmt.fixed(canon.heatCapacityCvJPerK / KB, 3), highlight = true),
          ThermalMetric("⟨E⟩", ThermalFmt.sci(canon.meanEnergyJ, 2), "J"),
          ThermalMetric("Helmholtz F", ThermalFmt.sci(canon.helmholtzFreeEnergyJ, 2), "J"),
        ),
        detailMetrics = listOf(
          ThermalMetric("ln Z", ThermalFmt.fixed(canon.lnPartitionFunction, 3)),
          ThermalMetric("Entropy S", ThermalFmt.sci(canon.entropyJPerK, 2), "J/K"),
          ThermalMetric("σ_E (single)", ThermalFmt.sci(canon.energyStdDevJ, 2), "J"),
          ThermalMetric("Level gap ΔE", ThermalFmt.fixed(gapMeV, 0), "meV"),
        ),
        visual = ThermalVisualPayload.LineChart(
          xLabel = "Temperature T (K)",
          yLabel = "Heat capacity C_V / k_B",
          series = listOf(ThermalSeries("Schottky C_V(T)", tXs, cvYs, ThermalSeriesTone.PRIMARY, fillToBottom = true)),
          verticalMarkers = listOf(ThermalVerticalMarker(temperatureK.toFloat(), "T", ThermalSeriesTone.WARNING)),
          caption = "Canonical ensemble at fixed (N, V, T) yields the characteristic Schottky heat-capacity peak.",
        ),
        equationReadout = "C_V = Var(E) / (k_B T²)  |  F = −k_B T ln Z",
      )
    }

    if (conceptId == "T92") {
      // Preserved 1/sqrt(N) relative energy fluctuation scaling
      val xs = FloatArray(40) { i -> (10.0 + 990.0 * i / 39.0).toFloat() }
      val baseRel = if (canon.meanEnergyJ > 0.0) canon.energyStdDevJ / canon.meanEnergyJ else 0.0
      val ys = FloatArray(40) { i -> (baseRel / sqrt(xs[i].toDouble()) * 100.0).toFloat() }
      return ThermalEvalOutput(
        primaryMetrics = listOf(
          ThermalMetric("σ_E/⟨E⟩", "${ThermalFmt.fixed(relFluct * 100.0, 2)}%", highlight = true),
          ThermalMetric("⟨E⟩", ThermalFmt.sci(canon.meanEnergyJ, 2), "J"),
          ThermalMetric("C_V", ThermalFmt.sci(canon.heatCapacityCvJPerK, 2), "J/K"),
        ),
        detailMetrics = listOf(
          ThermalMetric("Partition Z", zStr),
          ThermalMetric("Helmholtz F", ThermalFmt.sci(canon.helmholtzFreeEnergyJ, 2), "J"),
          ThermalMetric("Entropy S", ThermalFmt.sci(canon.entropyJPerK, 2), "J/K"),
          ThermalMetric("σ_E (single)", ThermalFmt.sci(canon.energyStdDevJ, 2), "J"),
          ThermalMetric("β = 1/(k_B T)", ThermalFmt.sci(canon.betaPerJ, 2), "J⁻¹"),
        ),
        visual = ThermalVisualPayload.LineChart(
          xLabel = "Subsystem size N",
          yLabel = "σ_E / ⟨E⟩ (%)",
          series = listOf(ThermalSeries("1/√N decay", xs, ys, ThermalSeriesTone.PRIMARY, fillToBottom = true)),
          verticalMarkers = listOf(ThermalVerticalMarker(particleCount.toFloat().coerceAtMost(1000f), "N", ThermalSeriesTone.WARNING)),
          caption = "Thermodynamic fluctuations vanish in the large-N limit as σ_E/⟨E⟩ ∝ 1/√N.",
        ),
        equationReadout = "σ_E² = k_B T² C_V  |  σ_E / ⟨E⟩ ∝ 1/√N",
      )
    }

    // T83 Boltzmann distribution: discrete probabilities p_i and ratio p_1/p_0
    val pRatio = if (canon.probabilities.size > 1 && canon.probabilities[0] > 0.0) canon.probabilities[1] / canon.probabilities[0] else 0.0
    return ThermalEvalOutput(
      primaryMetrics = listOf(
        ThermalMetric("Ground p₀", "${ThermalFmt.fixed(canon.probabilities[0] * 100.0, 1)}%", highlight = true),
        ThermalMetric("p₁ / p₀", ThermalFmt.fixed(pRatio, 3)),
        ThermalMetric("β ΔE", ThermalFmt.fixed(canon.betaPerJ * gapJ, 3)),
      ),
      detailMetrics = listOf(
        ThermalMetric("Partition Z", zStr),
        ThermalMetric("⟨E⟩", ThermalFmt.sci(canon.meanEnergyJ, 2), "J"),
        ThermalMetric("Entropy S", ThermalFmt.sci(canon.entropyJPerK, 2), "J/K"),
        ThermalMetric("β = 1/(k_B T)", ThermalFmt.sci(canon.betaPerJ, 2), "J⁻¹"),
      ),
      visual = ThermalVisualPayload.BarChart(
        yLabel = "Boltzmann Probability p_i",
        bars = canon.probabilities.mapIndexed { i, p ->
          ThermalBarItem("E$i", p.toFloat(), "${ThermalFmt.fixed(p * 100.0, 1)}%", if (i == 0) ThermalSeriesTone.SUCCESS else ThermalSeriesTone.PRIMARY)
        },
        caption = "Canonical Boltzmann weights p_i = exp(−βE_i) / Z across 5 evenly spaced discrete energy levels.",
      ),
      equationReadout = "p_i = e^{−β E_i} / Z  |  p₁ / p₀ = e^{−β ΔE} = ${ThermalFmt.fixed(pRatio, 3)}",
    )
  }

  fun evalGrandAndQuantum(
    conceptId: String,
    temperatureK: Double,
    muOverKBT: Double,
    muMeV: Double = muOverKBT * 25.0,
  ): ThermalEvalOutput {
    if (conceptId == "T87") {
      // FIXED physical energy levels (meV) independent of temperature T so observables respond physically to T!
      val states = listOf(
        GrandCanonicalState(0.0, 0.0),
        GrandCanonicalState(20e-3 * EV, 1.0),
        GrandCanonicalState(35e-3 * EV, 1.0),
        GrandCanonicalState(70e-3 * EV, 2.0),
      )
      val muFixedJ = muMeV * 1e-3 * EV
      val gRes = StatisticalMechanicsEngine.grandCanonicalEnsemble(states, temperatureK, muFixedJ)
      val g = (gRes as? StatMechResult.Ok)?.value ?: return ThermalFmt.errorOutput((gRes as StatMechResult.Err).failure.toString())
      return ThermalEvalOutput(
        primaryMetrics = listOf(
          ThermalMetric("⟨N⟩", ThermalFmt.fixed(g.meanParticleNumber, 3), highlight = true),
          ThermalMetric("ln Ξ", ThermalFmt.fixed(g.lnGrandPartitionFunction, 3)),
          ThermalMetric("Var(N)", ThermalFmt.fixed(g.particleVariance, 3)),
        ),
        detailMetrics = listOf(
          ThermalMetric("Grand potential Ω", ThermalFmt.sci(g.grandPotentialJ, 2), "J"),
          ThermalMetric("⟨E⟩", ThermalFmt.sci(g.meanEnergyJ, 2), "J"),
          ThermalMetric("Entropy S", ThermalFmt.sci(g.entropyJPerK, 2), "J/K"),
          ThermalMetric("Chemical pot μ", ThermalFmt.fixed(muMeV, 1), "meV"),
          ThermalMetric("Fixed levels", "0, 20, 35, 70 meV"),
        ),
        visual = ThermalVisualPayload.BarChart(
          yLabel = "Grand Probability",
          bars = g.probabilities.mapIndexed { i, p ->
            ThermalBarItem("N=${states[i].particleCount.toInt()}", p.toFloat(), "${ThermalFmt.fixed(p * 100.0, 1)}%", ThermalSeriesTone.PRIMARY)
          },
          caption = "Grand canonical weights ∝ exp[−β(E_i − μN_i)] with fixed energies (0, 20, 35, 70 meV) responding directly to T.",
        ),
        equationReadout = "Ξ = Σ e^{−β(E_i − μ N_i)}  |  Ω = −k_B T ln Ξ",
      )
    }

    if (conceptId == "T105") {
      // Preserved 3D degenerate Fermi gas (Cu-like electron density n = 8.5e28 m^-3)
      val nVal = 8.5e28
      val fg = (StatisticalMechanicsEngine.degenerateFermiGas3D(nVal, temperatureK = temperatureK) as? StatMechResult.Ok)?.value
        ?: return ThermalFmt.errorOutput("Invalid Fermi gas state")
      val uPhoton = (StatisticalMechanicsEngine.photonGasEnergyDensityJPerM3(temperatureK) as? StatMechResult.Ok)?.value ?: 0.0
      val count = 60
      val xs = FloatArray(count) { i -> (0.05 + 1.95 * i / (count - 1.0)).toFloat() }
      val ysDos = FloatArray(count) { i ->
        val eJ = xs[i] * fg.fermiEnergyJ
        (((StatisticalMechanicsEngine.freeParticleDensityOfStates(eJ, PhysicalConstants.ELECTRON_MASS_KG, 2.0, SpatialDimension.D3) as? StatMechResult.Ok)?.value ?: 0.0) * 1e-46).toFloat()
      }
      val ysOcc = FloatArray(count) { i ->
        val eJ = xs[i] * fg.fermiEnergyJ
        val f = 1.0 / (exp(((eJ - fg.fermiEnergyJ) / (KB * temperatureK)).coerceIn(-60.0, 60.0)) + 1.0)
        (ysDos[i] * f).toFloat()
      }
      return ThermalEvalOutput(
        primaryMetrics = listOf(
          ThermalMetric("E_F", ThermalFmt.fixed(fg.fermiEnergyJ / EV, 2), "eV", highlight = true),
          ThermalMetric("T_F", ThermalFmt.sci(fg.fermiTemperatureK, 2), "K"),
          ThermalMetric("P_deg", ThermalFmt.sci(fg.degeneracyPressurePa, 2), "Pa"),
        ),
        detailMetrics = listOf(
          ThermalMetric("Fermi velocity v_F", ThermalFmt.sci(fg.fermiVelocityMPerS, 2), "m/s"),
          ThermalMetric("u_0 (ground state)", ThermalFmt.sci(fg.groundStateEnergyDensityJPerM3, 2), "J/m³"),
          ThermalMetric("Photon gas u(T)", ThermalFmt.sci(uPhoton, 2), "J/m³"),
          ThermalMetric("Sommerfeld C_V/V", fg.sommerfeldCvPerVolumeAtT?.let { ThermalFmt.sci(it, 2) } ?: "—", "J/m³·K"),
        ),
        visual = ThermalVisualPayload.LineChart(
          xLabel = "Energy E / E_F",
          yLabel = "DOS g(E) (×10⁴⁶ m⁻³J⁻¹)",
          series = listOf(
            ThermalSeries("3D DOS g(E) ∝ √E", xs, ysDos, ThermalSeriesTone.SECONDARY, dashed = true),
            ThermalSeries("Occupied g(E)f_FD", xs, ysOcc, ThermalSeriesTone.PRIMARY, fillToBottom = true),
          ),
          verticalMarkers = listOf(ThermalVerticalMarker(1f, "E_F", ThermalSeriesTone.WARNING)),
          caption = "3D free-electron density of states and Fermi–Dirac occupied states near E_F (Cu-like n = 8.5×10²⁸ m⁻³).",
        ),
        equationReadout = "E_F = (ħ²/2m)(3π²n)^{2/3}  |  g_3D(E) ∝ √E",
      )
    }

    // T88 Fermi-Dirac, T89 Bose-Einstein, T90 MB classical, T91 Chemical potential
    // Domain spans BELOW μ so μ sits cleanly inside the plot and the Fermi step is visible!
    val muJ = muOverKBT * KB * temperatureK
    val count = 81
    val xMin = muOverKBT - 3.0
    val xMax = muOverKBT + 5.0
    val xs = FloatArray(count)
    val yFd = FloatArray(count)
    val yBe = FloatArray(count)
    val yMb = FloatArray(count)
    for (i in 0 until count) {
      val x = xMin + (xMax - xMin) * i / (count - 1.0)
      xs[i] = x.toFloat()
      val occ = (StatisticalMechanicsEngine.compareQuantumOccupancies(x * KB * temperatureK, muJ, temperatureK) as? StatMechResult.Ok)?.value
      yFd[i] = (occ?.fermiDirac ?: Double.NaN).toFloat()
      // NEVER fabricate a fake finite Bose-Einstein value when E <= μ (boseEinstein == null).
      val be = occ?.boseEinstein
      yBe[i] = if (be != null && be.isFinite() && be <= 3.5) be.toFloat() else Float.NaN
      val mb = occ?.boltzmannLimit
      yMb[i] = if (mb != null && mb.isFinite()) mb.coerceAtMost(20.0).toFloat() else Float.NaN
    }
    val sampleOcc = (StatisticalMechanicsEngine.compareQuantumOccupancies((muOverKBT + 1.0) * KB * temperatureK, muJ, temperatureK) as? StatMechResult.Ok)?.value

    return when (conceptId) {
      "T88" -> ThermalEvalOutput(
        primaryMetrics = listOf(
          ThermalMetric("n_FD(μ)", "0.500", highlight = true),
          ThermalMetric("n_FD(μ+kT)", ThermalFmt.fixed(sampleOcc?.fermiDirac ?: 0.0, 3)),
          ThermalMetric("Pauli bound", "0 ≤ n ≤ 1"),
        ),
        detailMetrics = listOf(
          ThermalMetric("μ / (k_B T)", ThermalFmt.fixed(muOverKBT, 2)),
          ThermalMetric("Chemical pot μ", ThermalFmt.sci(muJ, 2), "J"),
          ThermalMetric("n_MB(μ+kT)", ThermalFmt.fixed(sampleOcc?.boltzmannLimit ?: 0.0, 3)),
        ),
        visual = ThermalVisualPayload.LineChart(
          xLabel = "Energy E / (k_B T)",
          yLabel = "Mean occupancy ⟨n(E)⟩",
          series = listOf(
            ThermalSeries("Fermi–Dirac", xs, yFd, ThermalSeriesTone.PRIMARY, fillToBottom = true),
            ThermalSeries("Maxwell–Boltzmann", xs, yMb, ThermalSeriesTone.SUCCESS, dashed = true),
          ),
          verticalMarkers = listOf(ThermalVerticalMarker(muOverKBT.toFloat(), "μ", ThermalSeriesTone.WARNING)),
          yMinOverride = 0f,
          yMaxOverride = 2.0f,
          caption = "Fermi–Dirac step spans E < μ to E > μ, obeying Pauli exclusion (n_FD ≤ 1, n_FD(μ) = 0.5).",
        ),
        equationReadout = "n_FD(E) = 1 / (e^{β(E−μ)} + 1)",
      )
      "T89" -> ThermalEvalOutput(
        primaryMetrics = listOf(
          ThermalMetric("n_BE(μ+kT)", ThermalFmt.fixed(sampleOcc?.boseEinstein ?: 0.0, 3), highlight = true),
          ThermalMetric("Domain", "E > μ only"),
          ThermalMetric("Asymptote", "E → μ⁺ (∞)"),
        ),
        detailMetrics = listOf(
          ThermalMetric("μ / (k_B T)", ThermalFmt.fixed(muOverKBT, 2)),
          ThermalMetric("Chemical pot μ", ThermalFmt.sci(muJ, 2), "J"),
          ThermalMetric("n_MB(μ+kT)", ThermalFmt.fixed(sampleOcc?.boltzmannLimit ?: 0.0, 3)),
        ),
        visual = ThermalVisualPayload.LineChart(
          xLabel = "Energy E / (k_B T)",
          yLabel = "Mean occupancy ⟨n(E)⟩",
          series = listOf(
            ThermalSeries("Bose–Einstein (E > μ)", xs, yBe, ThermalSeriesTone.SECONDARY),
            ThermalSeries("Maxwell–Boltzmann", xs, yMb, ThermalSeriesTone.SUCCESS, dashed = true),
          ),
          verticalMarkers = listOf(ThermalVerticalMarker(muOverKBT.toFloat(), "μ (pole)", ThermalSeriesTone.WARNING)),
          yMinOverride = 0f,
          yMaxOverride = 3.2f,
          caption = "Bose–Einstein occupancy diverges as E → μ⁺; states E ≤ μ are undefined and left blank (never faked).",
        ),
        equationReadout = "n_BE(E) = 1 / (e^{β(E−μ)} − 1)   (E > μ)",
      )
      "T90" -> ThermalEvalOutput(
        primaryMetrics = listOf(
          ThermalMetric("n_MB(μ+kT)", ThermalFmt.fixed(sampleOcc?.boltzmannLimit ?: 0.0, 3), highlight = true),
          ThermalMetric("n_FD(μ+kT)", ThermalFmt.fixed(sampleOcc?.fermiDirac ?: 0.0, 3)),
          ThermalMetric("n_BE(μ+kT)", ThermalFmt.fixed(sampleOcc?.boseEinstein ?: 0.0, 3)),
        ),
        detailMetrics = listOf(
          ThermalMetric("μ / (k_B T)", ThermalFmt.fixed(muOverKBT, 2)),
          ThermalMetric("Classical regime", "E − μ ≫ k_B T"),
          ThermalMetric("FD/BE gap @ μ+kT", ThermalFmt.fixed((sampleOcc?.boseEinstein ?: 0.0) - (sampleOcc?.fermiDirac ?: 0.0), 3)),
        ),
        visual = ThermalVisualPayload.LineChart(
          xLabel = "Energy E / (k_B T)",
          yLabel = "Mean occupancy ⟨n(E)⟩",
          series = listOf(
            ThermalSeries("Maxwell–Boltzmann", xs, yMb, ThermalSeriesTone.SUCCESS, fillToBottom = true),
            ThermalSeries("Fermi–Dirac", xs, yFd, ThermalSeriesTone.PRIMARY, dashed = true),
            ThermalSeries("Bose–Einstein", xs, yBe, ThermalSeriesTone.SECONDARY, dashed = true),
          ),
          verticalMarkers = listOf(ThermalVerticalMarker(muOverKBT.toFloat(), "μ", ThermalSeriesTone.WARNING)),
          yMinOverride = 0f,
          yMaxOverride = 3.2f,
          caption = "Classical MB distribution bridges FD and BE, matching both closely when (E − μ) ≫ k_B T.",
        ),
        equationReadout = "n_MB(E) = e^{−β(E−μ)}  (dilute high-T limit)",
      )
      else -> { // T91 Chemical potential: compare FD step shift at μ vs μ + 1 k_B T
        val muShift = muOverKBT + 1.0
        val yFdShift = FloatArray(count) { i ->
          ((StatisticalMechanicsEngine.compareQuantumOccupancies(xs[i].toDouble() * KB * temperatureK, muShift * KB * temperatureK, temperatureK) as? StatMechResult.Ok)?.value?.fermiDirac ?: Double.NaN).toFloat()
        }
        ThermalEvalOutput(
          primaryMetrics = listOf(
            ThermalMetric("μ / (k_B T)", ThermalFmt.fixed(muOverKBT, 2), highlight = true),
            ThermalMetric("μ (SI)", ThermalFmt.sci(muJ, 2), "J"),
            ThermalMetric("n_FD @ μ", "0.500"),
          ),
          detailMetrics = listOf(
            ThermalMetric("Fugacity z = e^{βμ}", ThermalFmt.sci(exp(muOverKBT), 2)),
            ThermalMetric("FD @ μ+kT", ThermalFmt.fixed(sampleOcc?.fermiDirac ?: 0.0, 3)),
            ThermalMetric("BE valid above", "${ThermalFmt.fixed(muOverKBT, 2)} k_B T"),
          ),
          visual = ThermalVisualPayload.LineChart(
            xLabel = "Energy E / (k_B T)",
            yLabel = "Fermi–Dirac occupancy n_FD(E)",
            series = listOf(
              ThermalSeries("μ = ${ThermalFmt.fixed(muOverKBT, 2)} k_B T", xs, yFd, ThermalSeriesTone.PRIMARY, fillToBottom = true),
              ThermalSeries("μ + 1 k_B T", xs, yFdShift, ThermalSeriesTone.SECONDARY, dashed = true),
            ),
            verticalMarkers = listOf(
              ThermalVerticalMarker(muOverKBT.toFloat(), "μ", ThermalSeriesTone.WARNING),
              ThermalVerticalMarker(muShift.toFloat(), "μ+1", ThermalSeriesTone.SECONDARY),
            ),
            yMinOverride = 0f,
            yMaxOverride = 1.05f,
            caption = "Increasing chemical potential μ shifts the Fermi step (n_FD = 0.5) linearly to higher energies.",
          ),
          equationReadout = "μ = (∂F / ∂N)_{T,V}  |  z = e^{βμ} = ${ThermalFmt.sci(exp(muOverKBT), 2)}",
        )
      }
    }
  }

  fun evalPhaseAndCritical(
    conceptId: String,
    temperatureK: Double,
    criticalTempK: Double,
  ): ThermalEvalOutput {
    if (conceptId == "T93") {
      // Water-like Clausius-Clapeyron diagram with both sublimation (solid-vapor) and vaporization (liquid-vapor) curves
      val pTriple = 611.657
      val tTriple = 273.16
      val dHSub = 51_060.0
      val dHVap = 40_650.0
      val xsSub = FloatArray(25) { i -> (190.0 + (tTriple - 190.0) * i / 24.0).toFloat() }
      val ysSub = FloatArray(25) { i ->
        val p = (ThermodynamicsEngine.clausiusClapeyronPressurePa(pTriple, tTriple, xsSub[i].toDouble(), dHSub) as? ThermoResult.Ok)?.value ?: Double.NaN
        (p * 1e-5).toFloat()
      }
      val xsVap = FloatArray(55) { i -> (tTriple + (500.0 - tTriple) * i / 54.0).toFloat() }
      val ysVap = FloatArray(55) { i ->
        val p = (ThermodynamicsEngine.clausiusClapeyronPressurePa(pTriple, tTriple, xsVap[i].toDouble(), dHVap) as? ThermoResult.Ok)?.value ?: Double.NaN
        (p * 1e-5).toFloat()
      }
      val isSolidSide = temperatureK < tTriple
      val pNow = if (isSolidSide) {
        (ThermodynamicsEngine.clausiusClapeyronPressurePa(pTriple, tTriple, temperatureK, dHSub) as? ThermoResult.Ok)?.value ?: 0.0
      } else {
        (ThermodynamicsEngine.clausiusClapeyronPressurePa(pTriple, tTriple, temperatureK, dHVap) as? ThermoResult.Ok)?.value ?: 0.0
      }
      return ThermalEvalOutput(
        primaryMetrics = listOf(
          ThermalMetric(if (isSolidSide) "P_sub(T)" else "P_vap(T)", if (pNow < 1e3) ThermalFmt.fixed(pNow, 1) else ThermalFmt.fixed(pNow * 1e-5, 2), if (pNow < 1e3) "Pa" else "bar", highlight = true),
          ThermalMetric("Triple pt", "273.16", "K"),
          ThermalMetric("Phase (1 atm)", if (temperatureK < 273.15) "Solid" else if (temperatureK < 373.15) "Liquid" else "Vapor"),
        ),
        detailMetrics = listOf(
          ThermalMetric("Triple pressure", "611.7", "Pa"),
          ThermalMetric("ΔH_sub / ΔH_vap", "51.06 / 40.65", "kJ/mol"),
          ThermalMetric("Critical T_c (H₂O)", "647.1", "K"),
          ThermalMetric("Branch shown", if (isSolidSide) "Solid–vapor" else "Liquid–vapor"),
        ),
        visual = ThermalVisualPayload.LineChart(
          xLabel = "Temperature T (K)",
          yLabel = "Coexistence Pressure (bar)",
          series = listOf(
            ThermalSeries("Sublimation (S–V)", xsSub, ysSub, ThermalSeriesTone.SECONDARY, dashed = true),
            ThermalSeries("Vaporization (L–V)", xsVap, ysVap, ThermalSeriesTone.PRIMARY, fillToBottom = true),
          ),
          verticalMarkers = listOf(
            ThermalVerticalMarker(tTriple.toFloat(), "T_tp", ThermalSeriesTone.SUCCESS),
            ThermalVerticalMarker(temperatureK.toFloat(), "T", ThermalSeriesTone.WARNING),
          ),
          caption = "Clausius–Clapeyron coexistence boundaries (sublimation below triple point, vaporization above).",
        ),
        equationReadout = "P₂ = P₁ exp[−(ΔH/R)(1/T₂ − 1/T₁)]",
      )
    }

    val a0 = 1.0
    val b = 1.0
    val lfRes = StatisticalMechanicsEngine.landauMeanField(temperatureK, criticalTempK, a0 = a0, b = b)
    val lf = (lfRes as? StatMechResult.Ok)?.value ?: return ThermalFmt.errorOutput((lfRes as StatMechResult.Err).failure.toString())

    if (conceptId == "T95") {
      // Critical exponents: reduced temperature |t| = |T - T_c| / T_c scaling of order parameter m ∝ |t|^β and χ ∝ |t|^(-γ)
      val count = 50
      val ts = FloatArray(count)
      val mNorm = FloatArray(count)
      val chiNorm = FloatArray(count)
      for (i in 0 until count) {
        val redT = 0.02 + 0.48 * i / (count - 1.0)
        ts[i] = redT.toFloat()
        mNorm[i] = sqrt(redT).toFloat() // β = 1/2
        chiNorm[i] = (0.04 / redT).coerceAtMost(2.0).toFloat() // γ = 1 (scaled for shared plot)
      }
      val redNow = (abs(temperatureK - criticalTempK) / criticalTempK).coerceIn(0.0, 0.5)
      return ThermalEvalOutput(
        primaryMetrics = listOf(
          ThermalMetric("β (order param)", ThermalFmt.fixed(lf.exponentBeta, 2), highlight = true),
          ThermalMetric("γ (suscept.)", ThermalFmt.fixed(lf.exponentGamma, 1)),
          ThermalMetric("α / δ", "${ThermalFmt.fixed(lf.exponentAlpha, 0)} / ${ThermalFmt.fixed(lf.exponentDelta, 0)}"),
        ),
        detailMetrics = listOf(
          ThermalMetric("Reduced |t|", ThermalFmt.fixed(redNow, 3)),
          ThermalMetric("Order m_eq", ThermalFmt.fixed(lf.equilibriumOrderParameter, 3)),
          ThermalMetric("Susceptibility χ", ThermalFmt.sci(lf.susceptibility, 2)),
          ThermalMetric("Scaling check", "α + 2β + γ = 2 (Rushbrooke)"),
        ),
        visual = ThermalVisualPayload.LineChart(
          xLabel = "Reduced temperature |t| = |T − T_c| / T_c",
          yLabel = "Normalized scaling (m_norm, χ_scaled)",
          series = listOf(
            ThermalSeries("Order m ∝ |t|^{1/2}", ts, mNorm, ThermalSeriesTone.PRIMARY),
            ThermalSeries("Suscept. χ ∝ |t|^{-1} (scaled)", ts, chiNorm, ThermalSeriesTone.WARNING, dashed = true),
          ),
          verticalMarkers = listOf(ThermalVerticalMarker(redNow.toFloat(), "|t|", ThermalSeriesTone.SUCCESS)),
          caption = "Universal mean-field power laws: m vanishes as |t|^β (β=½) while χ diverges as |t|^{-γ} (γ=1).",
        ),
        equationReadout = "(α, β, γ, δ) = (0, ½, 1, 3)  |  α + 2β + γ = 2",
      )
    }

    // T94 Critical phenomena: EXACT same polynomial F(m) = a0*(T - Tc)*m^2 + b*m^4 as engine, auto-scaled to ±m_eq!
    val a = a0 * (temperatureK - criticalTempK)
    val mEq = lf.equilibriumOrderParameter
    val xSpan = max(2.0, mEq * 1.45)
    val xs = FloatArray(81) { i -> (-xSpan + 2.0 * xSpan * i / 80.0).toFloat() }
    val ys = FloatArray(81) { i ->
      val m = xs[i].toDouble()
      (a * m * m + b * m * m * m * m).toFloat()
    }
    return ThermalEvalOutput(
      primaryMetrics = listOf(
        ThermalMetric("Order m_eq", ThermalFmt.fixed(mEq, 3), highlight = true),
        ThermalMetric("χ (suscept.)", ThermalFmt.sci(lf.susceptibility, 2)),
        ThermalMetric("T / T_c", ThermalFmt.fixed(temperatureK / criticalTempK, 2)),
      ),
      detailMetrics = listOf(
        ThermalMetric("F(m_eq)", ThermalFmt.sci(lf.freeEnergyAtMinimumJ, 3)),
        ThermalMetric("Coefficient a", ThermalFmt.fixed(a, 1)),
        ThermalMetric("Phase", if (temperatureK < criticalTempK) "Ordered (broken Z₂)" else "Disordered"),
        ThermalMetric("Exact minima", if (mEq > 0.0) "±√(−a/2b) = ±${ThermalFmt.fixed(mEq, 3)}" else "0"),
      ),
      visual = ThermalVisualPayload.LineChart(
        xLabel = "Order parameter m",
        yLabel = "Landau free energy ΔF(m)",
        series = listOf(ThermalSeries("F(m) = a₀(T−T_c)m² + bm⁴", xs, ys, ThermalSeriesTone.PRIMARY)),
        horizontalMarkers = listOf(ThermalHorizontalMarker(0f, "F₀", ThermalSeriesTone.MUTED)),
        verticalMarkers = listOf(
          ThermalVerticalMarker(mEq.toFloat(), "m_eq", ThermalSeriesTone.WARNING),
          ThermalVerticalMarker((-mEq).toFloat(), "−m_eq", ThermalSeriesTone.WARNING),
        ),
        caption = "Below T_c, exact Landau double wells develop minima precisely at ±m_eq = ±√(−a₀(T−T_c)/(2b)).",
      ),
      equationReadout = "F(m) = a₀(T−T_c)m² + b m⁴  ⇒  m_eq = ±${ThermalFmt.fixed(mEq, 3)}",
    )
  }

  fun evalIsingAndLatticeGas(
    conceptId: String,
    latticeSize: Int,
    couplingOverKB: Double,
    temperatureK: Double,
    fieldOverKB: Double,
    seed: Long,
  ): ThermalEvalOutput {
    if (latticeSize !in 4..24) {
      return ThermalFmt.errorOutput("Invalid lattice size L = $latticeSize (supported range: 4–24).")
    }
    val jVal = couplingOverKB * KB
    val hVal = fieldOverKB * KB
    val res2d = StatisticalMechanicsEngine.ising2DMetropolis(
      latticeSizeL = latticeSize,
      couplingJ = jVal,
      temperatureK = temperatureK,
      fieldH = hVal,
      equilibrationSweeps = 120,
      measurementSweeps = 150,
      seed = seed,
    )
    val mc = (res2d as? StatMechResult.Ok)?.value ?: return ThermalFmt.errorOutput((res2d as StatMechResult.Err).failure.toString())
    val i1d = (StatisticalMechanicsEngine.ising1DExact(jVal, hVal, temperatureK) as? StatMechResult.Ok)?.value
    val tOnsager = 2.269_185 * couplingOverKB
    val isLg = conceptId == "T97"

    // Actual final Metropolis lattice configuration from the engine (zero i.i.d. fake snapshot!)
    val actualSpins = mc.finalSpins
    val displayValues = if (isLg) {
      // Exact site occupancy mapping n_i = (s_i + 1) / 2 in {0, 1}
      IntArray(actualSpins.size) { i -> if (actualSpins[i] > 0) 1 else 0 }
    } else {
      actualSpins
    }
    val finalOcc = if (displayValues.isNotEmpty()) displayValues.count { it > 0 }.toDouble() / displayValues.size else mc.equivalentLatticeGasDensity
    val finalSignedM = if (actualSpins.isNotEmpty()) actualSpins.sum().toDouble() / actualSpins.size else mc.meanMagnetizationPerSpin

    return ThermalEvalOutput(
      primaryMetrics = listOf(
        ThermalMetric(if (isLg) "Density ρ" else "⟨|m|⟩ / spin", ThermalFmt.fixed(if (isLg) mc.equivalentLatticeGasDensity else mc.meanAbsMagnetizationPerSpin, 3), highlight = true),
        ThermalMetric(if (isLg) "Final ρ_snap" else "Final m_snap", ThermalFmt.fixed(if (isLg) finalOcc else finalSignedM, 3)),
        ThermalMetric("T_c (Onsager)", ThermalFmt.fixed(tOnsager, 1), "K"),
      ),
      detailMetrics = listOf(
        ThermalMetric("⟨E⟩ / spin", ThermalFmt.fixed(mc.meanEnergyPerSpinJ / KB, 2), "k_B·K"),
        ThermalMetric("Signed ⟨m⟩ / spin", ThermalFmt.fixed(mc.meanMagnetizationPerSpin, 3)),
        ThermalMetric("Specific heat c", ThermalFmt.sci(mc.specificHeatPerSpinJPerK, 2), "J/K"),
        ThermalMetric("Susceptibility χ", ThermalFmt.sci(mc.susceptibilityPerSpinPerJ, 2), "J⁻¹"),
        ThermalMetric("1D exact ξ", i1d?.let { ThermalFmt.fixed(it.correlationLengthSites, 2) } ?: "—", "sites"),
      ),
      visual = ThermalVisualPayload.SpinLattice2D(
        size = latticeSize,
        spins = displayValues,
        isLatticeGas = isLg,
        headline = if (isLg) "ρ = ${ThermalFmt.fixed(mc.equivalentLatticeGasDensity, 2)} (n_i = (s_i+1)/2, final MC)" else "m = ${ThermalFmt.fixed(finalSignedM, 2)}, T_c ≈ ${ThermalFmt.fixed(tOnsager, 0)} K (final MC)",
        caption = "Actual final Metropolis Monte Carlo lattice configuration (seed $seed, ${latticeSize}×${latticeSize} periodic BCs).",
      ),
      equationReadout = if (isLg) "ρ = (⟨m⟩ + 1) / 2 = ${ThermalFmt.fixed(mc.equivalentLatticeGasDensity, 3)}" else "H = −J Σ s_i s_j − h Σ s_i",
    )
  }

  fun evalBrownianLangevinFdt(
    conceptId: String,
    temperatureK: Double,
    frictionPow: Double, // log10(γ) around -9..-7
    timeS: Double,
    seed: Long,
  ): ThermalEvalOutput {
    val gamma = 10.0.pow(frictionPow)
    val massKg = 1e-18
    val brRes = StatisticalMechanicsEngine.brownianSummary(temperatureK, gamma, timeS, dimensions = 3, particleMassKg = massKg)
    val br = (brRes as? StatMechResult.Ok)?.value ?: return ThermalFmt.errorOutput((brRes as StatMechResult.Err).failure.toString())
    val dt = (br.momentumRelaxationTimeS ?: 1e-9).coerceIn(1e-12, 1e-7) * 0.2
    val langRes = StatisticalMechanicsEngine.simulateLangevin1D(massKg, gamma, temperatureK, dt, dtCount(conceptId), seed = seed)
    val lang = (langRes as? StatMechResult.Ok)?.value

    if (conceptId == "T99" && lang != null) {
      val xs = FloatArray(lang.velocitiesMPerS.size) { i -> (i * dt * 1e9).toFloat() }
      val ys = FloatArray(lang.velocitiesMPerS.size) { i -> lang.velocitiesMPerS[i].toFloat() }
      return ThermalEvalOutput(
        primaryMetrics = listOf(
          ThermalMetric("Diffusivity D", ThermalFmt.sci(br.diffusionCoeffM2PerS, 2), "m²/s", highlight = true),
          ThermalMetric("MSD @ t", ThermalFmt.sci(br.meanSquareDisplacementAtTM2, 2), "m²"),
          ThermalMetric("v_rms", br.thermalVelocityRmsMPerS?.let { ThermalFmt.fixed(it, 2) } ?: "—", "m/s"),
        ),
        detailMetrics = listOf(
          ThermalMetric("Friction γ", ThermalFmt.sci(gamma, 2), "kg/s"),
          ThermalMetric("Relaxation τ_v", br.momentumRelaxationTimeS?.let { ThermalFmt.sci(it, 2) } ?: "—", "s"),
          ThermalMetric("Sample Var(v)", ThermalFmt.sci(lang.sampleVelocityVarianceM2PerS2, 2), "m²/s²"),
          ThermalMetric("Theory k_B T/m", ThermalFmt.sci(lang.theoreticalVelocityVarianceM2PerS2, 2), "m²/s²"),
        ),
        visual = ThermalVisualPayload.LineChart(
          xLabel = "Time t (ns)",
          yLabel = "Velocity v(t) (m/s)",
          series = listOf(ThermalSeries("Langevin v(t)", xs, ys, ThermalSeriesTone.PRIMARY)),
          horizontalMarkers = listOf(ThermalHorizontalMarker(0f, "⟨v⟩ = 0", ThermalSeriesTone.MUTED)),
          caption = "Seeded 1D Ornstein–Uhlenbeck velocity trace relaxing with τ_v = m/γ.",
        ),
        equationReadout = "m v̇ = −γ v + η(t)  |  D = k_B T / γ",
      )
    }

    if (conceptId == "T100") {
      // Fluctuation-Dissipation Theorem: D = μ · k_B T vs drag γ, linking dissipation (γ) to thermal fluctuations (k_B T)
      val logXs = FloatArray(45) { i -> (-9.5 + 2.5 * i / 44.0).toFloat() }
      val dYs = FloatArray(45) { i -> (KB * temperatureK / 10.0.pow(logXs[i].toDouble()) * 1e12).toFloat() } // µm²/s
      val mobility = 1.0 / gamma
      val varRatio = lang?.let { it.sampleVelocityVarianceM2PerS2 / max(1e-30, it.theoreticalVelocityVarianceM2PerS2) }
      return ThermalEvalOutput(
        primaryMetrics = listOf(
          ThermalMetric("D = k_B T / γ", ThermalFmt.sci(br.diffusionCoeffM2PerS, 2), "m²/s", highlight = true),
          ThermalMetric("Mobility μ=1/γ", ThermalFmt.sci(mobility, 2), "s/kg"),
          ThermalMetric("D / μ = k_B T", ThermalFmt.sci(br.diffusionCoeffM2PerS / mobility, 2), "J"),
        ),
        detailMetrics = listOf(
          ThermalMetric("Noise var 2γk_BT", ThermalFmt.sci(2.0 * gamma * KB * temperatureK, 2), "N²·s"),
          ThermalMetric("Theory Var(v)", lang?.let { ThermalFmt.sci(it.theoreticalVelocityVarianceM2PerS2, 2) } ?: "—", "m²/s²"),
          ThermalMetric("Sample/Theory", varRatio?.let { ThermalFmt.fixed(it, 2) } ?: "—"),
          ThermalMetric("Friction γ", ThermalFmt.sci(gamma, 2), "kg/s"),
        ),
        visual = ThermalVisualPayload.LineChart(
          xLabel = "log₁₀(γ / kg·s⁻¹)",
          yLabel = "Diffusivity D (µm²/s)",
          series = listOf(ThermalSeries("D(γ) = k_B T / γ", logXs, dYs, ThermalSeriesTone.SECONDARY, fillToBottom = true)),
          verticalMarkers = listOf(ThermalVerticalMarker(frictionPow.toFloat(), "γ", ThermalSeriesTone.WARNING)),
          caption = "Einstein–FDT relation: thermal fluctuations (D) and viscous dissipation (γ) satisfy D·γ = k_B T.",
        ),
        equationReadout = "D = μ k_B T = k_B T / γ  |  ⟨η(t)η(t')⟩ = 2γ k_B T δ(t−t')",
      )
    }

    // T98 Brownian motion (preserved 3D MSD = 6Dt)
    val xs = FloatArray(45) { i -> (timeS * i / 44.0).toFloat() }
    val ys = FloatArray(45) { i -> (6.0 * br.diffusionCoeffM2PerS * xs[i] * 1e12).toFloat() }
    return ThermalEvalOutput(
      primaryMetrics = listOf(
        ThermalMetric("Diffusivity D", ThermalFmt.sci(br.diffusionCoeffM2PerS, 2), "m²/s", highlight = true),
        ThermalMetric("MSD @ t", ThermalFmt.sci(br.meanSquareDisplacementAtTM2, 2), "m²"),
        ThermalMetric("v_rms", br.thermalVelocityRmsMPerS?.let { ThermalFmt.fixed(it, 2) } ?: "—", "m/s"),
      ),
      detailMetrics = listOf(
        ThermalMetric("Friction γ", ThermalFmt.sci(gamma, 2), "kg/s"),
        ThermalMetric("Relaxation τ_v", br.momentumRelaxationTimeS?.let { ThermalFmt.sci(it, 2) } ?: "—", "s"),
        ThermalMetric("Sample Var(v)", lang?.let { ThermalFmt.sci(it.sampleVelocityVarianceM2PerS2, 2) } ?: "—", "m²/s²"),
        ThermalMetric("Theory k_B T/m", lang?.let { ThermalFmt.sci(it.theoreticalVelocityVarianceM2PerS2, 2) } ?: "—", "m²/s²"),
      ),
      visual = ThermalVisualPayload.LineChart(
        xLabel = "Time t (s)",
        yLabel = "MSD ⟨r²⟩ (µm²)",
        series = listOf(ThermalSeries("3D MSD = 6Dt", xs, ys, ThermalSeriesTone.PRIMARY, fillToBottom = true)),
        caption = "Einstein–Smoluchowski diffusion: D = k_B T / γ links thermal fluctuations to dissipation.",
      ),
      equationReadout = "⟨r²⟩ = 6 D t,  D = k_B T / γ = ${ThermalFmt.sci(br.diffusionCoeffM2PerS, 2)} m²/s",
    )
  }

  private fun dtCount(conceptId: String): Int = if (conceptId == "T100") 200 else 120

  fun evalAdvancedModern(
    conceptId: String,
    temperatureK: Double,
    probP: Double,
    bitsErased: Double,
    tHotK: Double,
    conductanceWPerK: Double = 2.0,
    ottoFreqRatio: Double = 1.5,
  ): ThermalEvalOutput {
    return when (conceptId) {
      "T101" -> {
        // Physically conjugate Fourier heat-transport pair: J_q = κ(T_H − T_C), X_q = 1/T_C − 1/T_H, σ = J_q·X_q ≥ 0
        if (temperatureK <= 0.0 || tHotK <= 0.0 || conductanceWPerK <= 0.0) {
          return ThermalFmt.errorOutput("Require T_C > 0, T_H > 0, and conductance κ > 0.")
        }
        val jQ = conductanceWPerK * (tHotK - temperatureK)
        val xQ = (1.0 / temperatureK) - (1.0 / tHotK)
        val sigmaRes = StatisticalMechanicsEngine.entropyProductionRate(doubleArrayOf(jQ), doubleArrayOf(xQ))
        val sigma = (sigmaRes as? StatMechResult.Ok)?.value ?: return ThermalFmt.errorOutput((sigmaRes as StatMechResult.Err).failure.toString())
        val tMin = max(50.0, temperatureK * 0.6)
        val tMax = max(1000.0, tHotK * 1.3)
        val xs = FloatArray(55) { i -> (tMin + (tMax - tMin) * i / 54.0).toFloat() }
        val ys = FloatArray(55) { i ->
          val th = xs[i].toDouble()
          val j = conductanceWPerK * (th - temperatureK)
          val x = (1.0 / temperatureK) - (1.0 / th)
          (j * x).toFloat()
        }
        ThermalEvalOutput(
          primaryMetrics = listOf(
            ThermalMetric("σ = J_q·X_q", ThermalFmt.sci(sigma, 2), "W/K", highlight = true),
            ThermalMetric("Heat flux J_q", ThermalFmt.siPower(jQ)),
            ThermalMetric("Affinity X_q", ThermalFmt.sci(xQ, 2), "K⁻¹"),
          ),
          detailMetrics = listOf(
            ThermalMetric("Conductance κ", ThermalFmt.fixed(conductanceWPerK, 2), "W/K"),
            ThermalMetric("Cold T_C / Hot T_H", "${ThermalFmt.fixed(temperatureK, 0)} / ${ThermalFmt.fixed(tHotK, 0)}", "K"),
            ThermalMetric("Equilibrium check", if (abs(tHotK - temperatureK) < 1e-6) "σ = 0 (equilibrium)" else "σ > 0 (irreversible)"),
          ),
          visual = ThermalVisualPayload.LineChart(
            xLabel = "Hot bath T_H (K)",
            yLabel = "Entropy production σ (W/K)",
            series = listOf(ThermalSeries("σ = κ(T_H−T_C)²/(T_C T_H)", xs, ys, ThermalSeriesTone.PRIMARY, fillToBottom = true)),
            verticalMarkers = listOf(
              ThermalVerticalMarker(temperatureK.toFloat(), "T_C (σ=0)", ThermalSeriesTone.SUCCESS),
              ThermalVerticalMarker(tHotK.toFloat(), "T_H", ThermalSeriesTone.WARNING),
            ),
            caption = "Conjugate heat flux J_q = κ(T_H−T_C) and affinity X_q = 1/T_C − 1/T_H yield σ = J_q X_q ≥ 0 everywhere.",
          ),
          equationReadout = "σ = J_q · Δ(1/T) = κ (T_H − T_C)² / (T_C T_H) = ${ThermalFmt.sci(sigma, 2)} W/K",
        )
      }
      "T102" -> {
        // No silent clamping! Pass actual tHotK and user-controllable frequency ratio ω_H/ω_C directly.
        if (ottoFreqRatio <= 1.0) {
          return ThermalFmt.errorOutput("Require compression ratio ω_H / ω_C > 1.0 (got ${ThermalFmt.fixed(ottoFreqRatio, 2)}).")
        }
        val omegaCold = 1e12
        val omegaHot = omegaCold * ottoFreqRatio
        val res = StatisticalMechanicsEngine.twoLevelQuantumOtto(omegaCold, omegaHot, temperatureK, tHotK)
        val qo = (res as? StatMechResult.Ok)?.value ?: return ThermalFmt.errorOutput(
          "Quantum Otto invalid (T_C=${ThermalFmt.fixed(temperatureK, 0)} K, T_H=${ThermalFmt.fixed(tHotK, 0)} K, ω_H/ω_C=${ThermalFmt.fixed(ottoFreqRatio, 2)}): ${(res as StatMechResult.Err).failure}",
        )
        ThermalEvalOutput(
          primaryMetrics = listOf(
            ThermalMetric("Otto η", "${ThermalFmt.fixed(qo.efficiency * 100.0, 1)}%", highlight = true),
            ThermalMetric("Carnot bound", "${ThermalFmt.fixed(qo.carnotUpperBound * 100.0, 1)}%"),
            ThermalMetric("Net work W", ThermalFmt.sci(qo.netWorkBySystemJ, 2), "J"),
          ),
          detailMetrics = listOf(
            ThermalMetric("Heat in Q_H", ThermalFmt.sci(qo.heatInJ, 2), "J"),
            ThermalMetric("Heat out Q_C", ThermalFmt.sci(qo.heatOutJ, 2), "J"),
            ThermalMetric("Compression ω_H/ω_C", ThermalFmt.fixed(ottoFreqRatio, 2)),
          ),
          visual = ThermalVisualPayload.BarChart(
            yLabel = "Efficiency (%)",
            bars = listOf(
              ThermalBarItem("Quantum Otto", (qo.efficiency * 100.0).toFloat(), "${ThermalFmt.fixed(qo.efficiency * 100.0, 1)}%", ThermalSeriesTone.PRIMARY),
              ThermalBarItem("Carnot limit", (qo.carnotUpperBound * 100.0).toFloat(), "${ThermalFmt.fixed(qo.carnotUpperBound * 100.0, 1)}%", ThermalSeriesTone.SUCCESS),
            ),
            caption = "Two-level quantum Otto engine with η = 1 − ω_C/ω_H ≤ η_Carnot (requires ω_H/T_H < ω_C/T_C).",
          ),
          equationReadout = "η_QOtto = 1 − ω_C/ω_H = ${ThermalFmt.fixed(qo.efficiency * 100.0, 1)}%",
        )
      }
      "T103" -> {
        val p = probP.coerceIn(0.01, 0.99)
        val probs = doubleArrayOf(p, 1.0 - p)
        val hNats = (StatisticalMechanicsEngine.shannonEntropyNats(probs) as? StatMechResult.Ok)?.value ?: 0.0
        val sGibbs = (StatisticalMechanicsEngine.gibbsEntropyJPerK(probs) as? StatMechResult.Ok)?.value ?: 0.0
        val kl = (StatisticalMechanicsEngine.klDivergenceNats(probs, doubleArrayOf(0.5, 0.5)) as? StatMechResult.Ok)?.value ?: 0.0
        val xs = FloatArray(51) { i -> (0.01 + 0.98 * i / 50.0).toFloat() }
        val ys = FloatArray(51) { i -> (-xs[i] * ln(xs[i]) - (1 - xs[i]) * ln(1 - xs[i])).toFloat() }
        ThermalEvalOutput(
          primaryMetrics = listOf(
            ThermalMetric("H (nats)", ThermalFmt.fixed(hNats, 3), highlight = true),
            ThermalMetric("H (bits)", ThermalFmt.fixed(hNats / ln(2.0), 3)),
            ThermalMetric("D_KL vs ½,½", ThermalFmt.fixed(kl, 3), "nats"),
          ),
          detailMetrics = listOf(
            ThermalMetric("Gibbs S = k_B H", ThermalFmt.sci(sGibbs, 2), "J/K"),
            ThermalMetric("Max H (p=0.5)", "0.693 nats / 1 bit"),
          ),
          visual = ThermalVisualPayload.LineChart(
            xLabel = "Probability p",
            yLabel = "Shannon entropy H(p) (nats)",
            series = listOf(ThermalSeries("H(p, 1−p)", xs, ys, ThermalSeriesTone.PRIMARY, fillToBottom = true)),
            verticalMarkers = listOf(ThermalVerticalMarker(p.toFloat(), "p", ThermalSeriesTone.WARNING)),
            caption = "Binary Shannon entropy peaks at p = 0.5; Gibbs thermodynamic entropy scales by k_B.",
          ),
          equationReadout = "S_G = k_B H = −k_B Σ p_i ln p_i",
        )
      }
      else -> { // T104 Landauer's principle (preserved)
        val qMin = (StatisticalMechanicsEngine.landauerMinimumHeatJ(temperatureK, bitsErased) as? StatMechResult.Ok)?.value ?: 0.0
        val xs = FloatArray(41) { i -> (50.0 + 950.0 * i / 40.0).toFloat() }
        val ys = FloatArray(41) { i ->
          (((StatisticalMechanicsEngine.landauerMinimumHeatJ(xs[i].toDouble(), bitsErased) as? StatMechResult.Ok)?.value ?: 0.0) * 1e21).toFloat()
        }
        ThermalEvalOutput(
          primaryMetrics = listOf(
            ThermalMetric("Q_min", ThermalFmt.sci(qMin, 3), "J", highlight = true),
            ThermalMetric("Q_min / bit", ThermalFmt.fixed((qMin / bitsErased) * 1e21, 3), "zJ"),
            ThermalMetric("Bits erased", ThermalFmt.fixed(bitsErased, 1)),
          ),
          detailMetrics = listOf(
            ThermalMetric("In eV", ThermalFmt.fixed(qMin / EV, 4), "eV"),
            ThermalMetric("At 300 K (1 bit)", "2.871 zJ (17.92 meV)"),
          ),
          visual = ThermalVisualPayload.LineChart(
            xLabel = "Reservoir temperature T (K)",
            yLabel = "Landauer limit Q_min (zJ)",
            series = listOf(ThermalSeries("Q_min = N k_B T ln 2", xs, ys, ThermalSeriesTone.PRIMARY, fillToBottom = true)),
            verticalMarkers = listOf(ThermalVerticalMarker(temperatureK.toFloat(), "T", ThermalSeriesTone.WARNING)),
            caption = "Fundamental thermodynamic cost of erasing 1 bit of information into a bath at temperature T.",
          ),
          equationReadout = "Q_min = N_bits · k_B T ln 2 = ${ThermalFmt.sci(qMin, 2)} J",
        )
      }
    }
  }
}
