package com.example.curriculum

import com.example.physics.PresetId
import com.example.ui.acoustics.AcousticsExperience
import com.example.ui.waves.OscillationsMode
import com.example.ui.waves.StringWaveSubMode

/**
 * Authoritative registry of strictly verified `READY` concept implementations and their
 * type-safe [CurriculumLaunchTarget] destinations.
 *
 * Rules enforced here:
 * - Only concepts with an explicit, unambiguous implementation in the current codebase are listed.
 * - Sub-concepts covered only partially inside a broader mode remain `PLANNED` (not listed).
 * - Cross-branch concepts (e.g., Optics `O48–O62` vs. Waves `W53–W54`) are NOT duplicated as
 *   `READY` in `O` because the implemented engines reside in Oscillations & Waves (`W`).
 * - `EM16` and `E15` remain explicitly documented workbench-only `READY` destinations because no
 *   single built-in preset represents them exclusively.
 */
object CurriculumImplementationRegistry {

  private const val WB_OSCILLATIONS = "Oscillations & Waves"
  private const val WB_ELECTROMAGNETISM = "Electromagnetism"
  private const val WB_ACOUSTICS = "Acoustics"

  private val verifiedEntries: List<CurriculumImplementationMapping> = listOf(
    // Branch W — Group W-A: Oscillations and simple harmonic motion (9 exact)
    wMode(
      id = "W5",
      mode = OscillationsMode.SHM,
      modeLabel = "Simple Harmonic Motion",
      engine = "OscillationEngine",
      notes = "Ideal linear Hooke spring SHM simulation with position, velocity, acceleration, and energy readouts.",
    ),
    wMode(
      id = "W13",
      mode = OscillationsMode.PENDULUM,
      modeLabel = "Simple Pendulum",
      engine = "SimplePendulumEngine",
      notes = "Nonlinear large-angle pendulum solver with small-angle period reference.",
    ),
    wMode(
      id = "W14",
      mode = OscillationsMode.PHYSICAL_PENDULUM,
      modeLabel = "Physical Pendulum",
      engine = "PhysicalPendulumEngine",
      notes = "Rigid-body physical pendulum with adjustable moment of inertia and pivot offset.",
    ),
    wMode(
      id = "W15",
      mode = OscillationsMode.TORSIONAL_PENDULUM,
      modeLabel = "Torsional Pendulum",
      engine = "TorsionalPendulumEngine",
      notes = "Linear torsional oscillator with angular restoring torque τ = −κθ.",
    ),
    wMode(
      id = "W16",
      mode = OscillationsMode.COUPLED_OSCILLATORS,
      modeLabel = "Coupled Lab",
      engine = "CoupledOscillatorsEngine",
      notes = "Generalized two-mass coupled oscillator with normal modes and energy exchange analysis. (A simpler equal-mass Coupled Oscillators mode also exists.)",
    ),
    wMode(
      id = "W17",
      mode = OscillationsMode.COUPLED_PENDULUMS,
      modeLabel = "Coupled Pendulums",
      engine = "CoupledPendulumsEngine",
      notes = "Two pendulums coupled by a horizontal spring with symmetric and antisymmetric modes.",
    ),
    wMode(
      id = "W18",
      mode = OscillationsMode.SUPERPOSITION,
      modeLabel = "Superposition",
      engine = "OscillationSuperpositionEngine",
      notes = "Collinear harmonic superposition with adjustable amplitudes, frequencies, and phases.",
    ),
    wMode(
      id = "W19",
      mode = OscillationsMode.BEATS,
      modeLabel = "Beats",
      engine = "BeatsEngine",
      notes = "Close-frequency superposition demonstrating beat frequency and amplitude envelope.",
    ),
    wMode(
      id = "W20",
      mode = OscillationsMode.LISSAJOUS_FIGURES,
      modeLabel = "Lissajous Figures",
      engine = "LissajousFiguresEngine",
      notes = "Orthogonal 2D harmonic oscillations tracing phase-dependent Lissajous curves.",
    ),

    // Branch W — Group W-B: Damped and forced oscillations (3 exact)
    wMode(
      id = "W21",
      mode = OscillationsMode.DAMPED,
      modeLabel = "Damped Oscillation",
      engine = "DampedOscillatorEngine",
      notes = "Viscously damped harmonic oscillator covering under-, critical-, and overdamped behavior.",
    ),
    wMode(
      id = "W27",
      mode = OscillationsMode.FORCED,
      modeLabel = "Forced Oscillation",
      engine = "ForcedOscillatorEngine",
      notes = "Harmonically driven damped oscillator with transient and steady-state response.",
    ),
    wMode(
      id = "W28",
      mode = OscillationsMode.FORCED,
      modeLabel = "Forced Oscillation (Resonance Sweep)",
      engine = "ResonanceAnalysis",
      notes = "Amplitude and phase resonance sweep analysis embedded inside Forced Oscillation mode.",
    ),

    // Branch W — Group W-C: Wave fundamentals (24 exact)
    wMode(
      id = "W36",
      mode = OscillationsMode.WAVE_PROPAGATION,
      modeLabel = "Wave Motion",
      engine = "WavePropagationEngine",
      notes = "Traveling wave propagation linking v = fλ with particle oscillation versus wave travel.",
    ),
    wMode(
      id = "W37",
      mode = OscillationsMode.WAVE_TYPES,
      modeLabel = "Wave Types",
      engine = "WaveTypesEngine",
      notes = "Transverse displacement mode with particle oscillation perpendicular to propagation.",
    ),
    wMode(
      id = "W38",
      mode = OscillationsMode.WAVE_TYPES,
      modeLabel = "Wave Types",
      engine = "WaveTypesEngine",
      notes = "Longitudinal displacement mode with compression/rarefaction parallel to propagation.",
    ),
    wMode(
      id = "W42",
      mode = OscillationsMode.WAVE_EQUATION,
      modeLabel = "Wave Equation",
      engine = "WaveEquationEngine",
      notes = "Harmonic traveling wave equation y(x, t) = A sin(kx ∓ ωt + φ₀) with spatial/temporal plots.",
    ),
    wMode(
      id = "W43",
      mode = OscillationsMode.WAVE_DISPLACEMENT_PHASE,
      modeLabel = "Phase Lab",
      engine = "WaveDisplacementPhaseEngine",
      notes = "Two-point displacement and phase difference Δφ = kΔx explorer.",
    ),
    wMode(
      id = "W44",
      mode = OscillationsMode.WAVE_ENERGY_POWER,
      modeLabel = "Power Lab",
      engine = "WaveEnergyPowerEngine",
      notes = "Sinusoidal string wave energy transport and average power P = ½μvω²A².",
    ),
    wMode(
      id = "W45",
      mode = OscillationsMode.WAVE_INTENSITY,
      modeLabel = "Intensity Lab",
      engine = "WaveIntensityEngine",
      notes = "Wave intensity and isotropic inverse-square law I = P / (4πr²).",
    ),
    wMode(
      id = "W46",
      mode = OscillationsMode.WAVE_SUPERPOSITION,
      modeLabel = "Superpos. Lab",
      engine = "WaveSuperpositionEngine",
      notes = "Linear algebraic superposition y(x, t) = y₁(x, t) + y₂(x, t).",
    ),
    wMode(
      id = "W47",
      mode = OscillationsMode.WAVE_REFLECTION,
      modeLabel = "Reflect Lab",
      engine = "WaveReflectionEngine",
      notes = "Wave reflection at fixed (π flip) and free (0 flip) boundaries.",
    ),
    wMode(
      id = "W48",
      mode = OscillationsMode.WAVE_TRANSMISSION,
      modeLabel = "Transmit Lab",
      engine = "WaveTransmissionEngine",
      notes = "Impedance interface reflection/transmission coefficients with R + T = 1 energy conservation.",
    ),
    wMode(
      id = "W49",
      mode = OscillationsMode.WAVE_REFRACTION,
      modeLabel = "Refract Lab",
      engine = "WaveRefractionEngine",
      notes = "Wavefront refraction across media governed by Snell's law sin(θ₁)/v₁ = sin(θ₂)/v₂.",
    ),
    wMode(
      id = "W50",
      mode = OscillationsMode.WAVE_INTERFERENCE,
      modeLabel = "Interference",
      engine = "WaveInterferenceEngine",
      notes = "Two coherent equal-frequency sources producing spatial and temporal interference patterns.",
    ),
    wMode(
      id = "W51",
      mode = OscillationsMode.CONSTRUCTIVE_INTERFERENCE,
      modeLabel = "Constructive",
      engine = "ConstructiveInterferenceEngine",
      notes = "In-phase interference lab verifying Δφ = 2mπ and resultant amplitude A₁ + A₂.",
    ),
    wMode(
      id = "W52",
      mode = OscillationsMode.DESTRUCTIVE_INTERFERENCE,
      modeLabel = "Destructive",
      engine = "DestructiveInterferenceEngine",
      notes = "Out-of-phase interference lab verifying Δφ = (2m + 1)π and energy redistribution.",
    ),
    wMode(
      id = "W53",
      mode = OscillationsMode.WAVE_DIFFRACTION,
      modeLabel = "Diffract Lab",
      engine = "WaveDiffractionEngine",
      notes = "Single-slit, double-slit envelope, circular Airy disc, and Fresnel regime diffraction.",
    ),
    wMode(
      id = "W54",
      mode = OscillationsMode.WAVE_POLARIZATION,
      modeLabel = "Polarization",
      engine = "WavePolarizationEngine",
      notes = "Transverse polarization states, Malus's law, Brewster's angle, and polarizers.",
    ),
    wMode(
      id = "W55",
      mode = OscillationsMode.STRING_WAVES,
      waveSubMode = StringWaveSubMode.STANDING_WAVES,
      modeLabel = "String Waves · Standing",
      engine = "OscillationEngine / String Waves",
      notes = "1D finite-difference string simulation opened directly to the Standing Waves sub-mode.",
    ),
    wMode(
      id = "W56",
      mode = OscillationsMode.NODES_ANTINODES,
      modeLabel = "Nodes & Antinodes",
      engine = "NodesAntinodesEngine",
      notes = "Standing-wave nodes, antinodes, λ/2 and λ/4 spacing, and live probe phase flips across boundary conditions.",
    ),
    wMode(
      id = "W57",
      mode = OscillationsMode.NORMAL_MODES,
      modeLabel = "Normal Modes",
      engine = "NormalModesEngine",
      notes = "Orthogonal eigenmode superposition y = Σ cₘ φₘ(x) cos(ωₘt) with modal energy partition across modes 1–5.",
    ),
    wMode(
      id = "W58",
      mode = OscillationsMode.HARMONICS,
      modeLabel = "Harmonics",
      engine = "HarmonicsEngine",
      notes = "Harmonic series H1–H8 synthesis, overtone numbering, forbidden even harmonics in fixed–free systems, and THD.",
    ),
    wMode(
      id = "W59",
      mode = OscillationsMode.WAVE_PACKETS,
      modeLabel = "Wave Packets",
      engine = "WavePacketsEngine",
      notes = "Gaussian wave packet uncertainty duality σₓ₀·σₖ = ½ with real-space/k-space spectra and GVD spreading.",
    ),
    wMode(
      id = "W60",
      mode = OscillationsMode.GROUP_VELOCITY,
      modeLabel = "Group Velocity",
      engine = "GroupVelocityEngine",
      notes = "Phase velocity vₚ = ω/k vs. group velocity v_g = dω/dk across five dispersion relations and beat-envelope view.",
    ),
    wMode(
      id = "W61",
      mode = OscillationsMode.PHASE_VELOCITY,
      modeLabel = "Phase Velocity",
      engine = "PhaseVelocityEngine",
      notes = "Constant-phase crest tracking vₚ = ω/k = λ/T across refractive media, deep water, and waveguides.",
    ),
    wMode(
      id = "W62",
      mode = OscillationsMode.DISPERSION,
      modeLabel = "Dispersion",
      engine = "DispersionEngine",
      notes = "Cauchy optical dispersion n(λ), group index n_g, Abbe number V_d, Snell refraction fan, and RGB phase-speed race.",
    ),

    // Branch W — Group W-D: Sound and acoustics (23 exact)
    CurriculumImplementationMapping(
      conceptId = "W63",
      status = CurriculumImplementationStatus.READY,
      launchTarget = CurriculumLaunchTarget.Acoustics(AcousticsExperience.UNIFORM_MEDIUM),
      workbenchLabel = WB_ACOUSTICS,
      implementationLabel = "Uniform Medium",
      engineName = "AcousticWaveEngine",
      notes = "1D staggered-grid pressure-velocity propagation in a uniform acoustic duct.",
    ),
    wMode(
      id = "W64",
      mode = OscillationsMode.SPEED_OF_SOUND,
      modeLabel = "Speed of Sound",
      engine = "SpeedOfSoundEngine",
      notes = "Thermodynamic & elastic sound speeds across gases, liquids, and solids with dry-air 20 °C pulse race.",
    ),
    wMode(
      id = "W65",
      mode = OscillationsMode.SOUND_INTENSITY,
      modeLabel = "Sound Intensity",
      engine = "SoundIntensityEngine",
      notes = "Inverse-square sound intensity I = P/(4πr²), dB level, incoherent source sum, and perceived loudness estimate.",
    ),
    wMode(
      id = "W66",
      mode = OscillationsMode.SOUND_PRESSURE,
      modeLabel = "Sound Pressure",
      engine = "SoundPressureEngine",
      notes = "Acoustic pressure perturbation Δp, impedance Z = ρc, SPL, particle motion, and 90° quadrature with displacement.",
    ),
    wMode(
      id = "W67",
      mode = OscillationsMode.DECIBEL_SCALE,
      modeLabel = "Decibel Scale",
      engine = "DecibelScaleEngine",
      notes = "Logarithmic decibel scale across power (10 log₁₀) and amplitude (20 log₁₀) ratios plus incoherent level addition.",
    ),
    wMode(
      id = "W68",
      mode = OscillationsMode.PITCH_FREQUENCY,
      modeLabel = "Pitch & Frequency",
      engine = "PitchFrequencyEngine",
      notes = "Logarithmic 12-TET pitch mapping, MIDI notes, cents deviation, octaves, and Just Intonation comparison.",
    ),
    wMode(
      id = "W69",
      mode = OscillationsMode.TIMBRE_HARMONICS,
      modeLabel = "Timbre & Harmonics",
      engine = "TimbreHarmonicsEngine",
      notes = "Instrument tone color via six-partial harmonic/inharmonic spectra, spectral centroid, and attack/decay envelopes.",
    ),
    wMode(
      id = "W71",
      mode = OscillationsMode.DOPPLER_EFFECT,
      modeLabel = "Doppler Effect",
      engine = "DopplerEffectEngine",
      notes = "Classical acoustic Doppler shift with moving source/observer velocities, oblique radial angle, and wavefront rings.",
    ),
    wMode(
      id = "W72",
      mode = OscillationsMode.MOVING_SOURCE_DOPPLER,
      modeLabel = "Moving Source",
      engine = "DopplerEffectEngine",
      notes = "Stationary-observer moving-source Doppler shift highlighting λ_front vs λ_back and approach/recede asymmetry.",
    ),
    wMode(
      id = "W73",
      mode = OscillationsMode.MOVING_OBSERVER_DOPPLER,
      modeLabel = "Moving Observer",
      engine = "DopplerEffectEngine",
      notes = "Stationary-source moving-observer Doppler shift demonstrating uniform wavelength and symmetric frequency shifts.",
    ),
    wMode(
      id = "W74",
      mode = OscillationsMode.BOTH_MOVING_DOPPLER,
      modeLabel = "Both Moving",
      engine = "BothMovingDopplerEngine",
      notes = "Two-body collinear Doppler across head-on, separating, and chasing cases with swapped-speed frame asymmetry.",
    ),
    wMode(
      id = "W75",
      mode = OscillationsMode.SONIC_BOOM,
      modeLabel = "Sonic Boom",
      engine = "SonicBoomEngine",
      notes = "Supersonic Mach cone half-angle α = arcsin(1/M), boom ground delay, and N-wave overpressure signature.",
    ),
    wMode(
      id = "W76",
      mode = OscillationsMode.ECHOES,
      modeLabel = "Echoes",
      engine = "RoomAcousticsEngine",
      notes = "Round-trip echo delay t = 2d/c, 0.10 s persistence distance threshold, and decaying multi-bounce pulse train.",
    ),
    wMode(
      id = "W77",
      mode = OscillationsMode.REVERBERATION,
      modeLabel = "Reverberation",
      engine = "RoomAcousticsEngine",
      notes = "Sabine and Eyring RT60 reverberation formulas, room presets, and −60 dB energy decay curves.",
    ),
    wMode(
      id = "W78",
      mode = OscillationsMode.AIR_COLUMN_RESONANCE,
      modeLabel = "Air Column Res.",
      engine = "AirColumnEngine",
      notes = "Closed-bottom water-column resonance sweep with end correction e = 0.6r and ΔL = λ/2 speed determination.",
    ),
    wMode(
      id = "W79",
      mode = OscillationsMode.ORGAN_PIPES,
      modeLabel = "Organ Pipes",
      engine = "AirColumnEngine",
      notes = "Open–open vs closed–open pipe harmonics, displacement/pressure quadrature, and octave shift comparison.",
    ),
    wMode(
      id = "W80",
      mode = OscillationsMode.STRING_WAVES,
      waveSubMode = StringWaveSubMode.SINGLE_WAVE,
      modeLabel = "String Waves",
      engine = "OscillationEngine / String Waves",
      notes = "1D finite-difference vibrating string wave equation ∂²y/∂t² = v² ∂²y/∂x².",
    ),
    wMode(
      id = "W81",
      mode = OscillationsMode.MUSICAL_INSTRUMENTS,
      modeLabel = "Instruments",
      engine = "MusicalInstrumentsEngine",
      notes = "Comparative tuning scaling laws and harmonic vs. inharmonic partial spectra across instrument families.",
    ),
    wMode(
      id = "W82",
      mode = OscillationsMode.ULTRASOUND,
      modeLabel = "Ultrasound",
      engine = "BeyondAudibleAcousticsEngine",
      notes = "Pulse-echo A-scan depth, impedance mismatch reflection, air-gap blocking, axial resolution, and attenuation.",
    ),
    wMode(
      id = "W83",
      mode = OscillationsMode.INFRASOUND,
      modeLabel = "Infrasound",
      engine = "BeyondAudibleAcousticsEngine",
      notes = "Sub-20 Hz kilometer-scale wavelengths, diffraction λ/D around obstacles, and classical f² absorption range.",
    ),
    wMode(
      id = "W85",
      mode = OscillationsMode.SOUND_INSULATION,
      modeLabel = "Sound Insulation",
      engine = "AcousticEngineeringEngine",
      notes = "Random-incidence Mass Law transmission loss and composite wall acoustic weak-link leakage penalty.",
    ),
    wMode(
      id = "W86",
      mode = OscillationsMode.ARCHITECTURAL_ACOUSTICS,
      modeLabel = "Arch. Acoustics",
      engine = "AcousticEngineeringEngine",
      notes = "Rectangular 3D room eigenmodes (axial/tangential/oblique), Schroeder frequency, critical distance, and D/R ratio.",
    ),
    wMode(
      id = "W87",
      mode = OscillationsMode.GAS_SHOCK_WAVES,
      modeLabel = "Gas Shocks",
      engine = "GasShockWaveEngine",
      notes = "Exact Rankine–Hugoniot normal shock jump ratios (M₂, p₂/p₁, ρ₂/ρ₁, T₂/T₁, p₀₂/p₀₁, Δs/R ≥ 0) across ideal gases.",
    ),

    // Branch W — Group W-E: Advanced & nonlinear wave systems (7 exact)
    wMode(
      id = "W88",
      mode = OscillationsMode.FOURIER_ANALYSIS,
      modeLabel = "Fourier Analysis",
      engine = "FourierAnalysisEngine",
      notes = "Exact analytical Fourier series synthesis (N = 1..25), harmonic spectrum, RMS error, and Gibbs overshoot.",
    ),
    wMode(
      id = "W89",
      mode = OscillationsMode.MULTI_D_SUPERPOSITION,
      modeLabel = "2D Superposition",
      engine = "MultiDSuperpositionEngine",
      notes = "Animated 2D scalar wavefield for oblique plane waves, membrane modes, Chladni mixtures, and three point sources.",
    ),
    wMode(
      id = "W90",
      mode = OscillationsMode.NONLINEAR_WAVES,
      modeLabel = "Nonlinear Waves",
      engine = "NonlinearWaveEngine",
      notes = "Implicit method-of-characteristics inviscid Burgers steepening, breaking time t_b, and DFT harmonic growth.",
    ),
    wMode(
      id = "W91",
      mode = OscillationsMode.SOLITONS,
      modeLabel = "Solitons",
      engine = "SolitonKdvEngine",
      notes = "Exact Hirota two-soliton elastic collision showing amplitude-dependent speeds and asymptotic phase shifts.",
    ),
    wMode(
      id = "W92",
      mode = OscillationsMode.KDV_EQUATION,
      modeLabel = "KdV Equation",
      engine = "SolitonKdvEngine",
      notes = "KdV balance comparison (soliton vs. steepening-only vs. dispersion-only), Ursell number, and I₁/I₂ invariants.",
    ),
    wMode(
      id = "W93",
      mode = OscillationsMode.WAVE_TURBULENCE,
      modeLabel = "Wave Turbulence",
      engine = "AdvancedWaveSystemsEngine",
      notes = "Kolmogorov–Zakharov cascade spectra across capillary, gravity, acoustic, and fluid turbulence regimes.",
    ),
    wMode(
      id = "W94",
      mode = OscillationsMode.COUPLED_WAVE_SYSTEMS,
      modeLabel = "Coupled Waves",
      engine = "AdvancedWaveSystemsEngine",
      notes = "Two coupled wave dispersion branches ω±(k) with avoided crossing, hybridization factor, and energy beating.",
    ),

    // Branch EM — Magnetism & Electromagnetism (3 exact, 1 workbench-only)
    emWorkbenchOnly(
      id = "EM16",
      implLabel = "2D Lorentz Force Sandbox",
      notes = "Computes F = q(E + v × B) with Boris particle pusher in SI units.",
      reason = "General Lorentz force spans all sandbox configurations and presets; no single preset represents it exclusively.",
    ),
    emPreset(
      id = "EM19",
      preset = PresetId.CYCLOTRON_ORBIT,
      implLabel = "Cyclotron Orbit",
      notes = "Uniform magnetic field zone producing circular gyroradius orbit r = mv/|qBz|.",
    ),
    emPreset(
      id = "EM21",
      preset = PresetId.VELOCITY_SELECTOR,
      implLabel = "Velocity Selector",
      notes = "Crossed uniform E (+Y) and B (+Z) field region.",
    ),
    emPreset(
      id = "EM22",
      preset = PresetId.VELOCITY_SELECTOR,
      implLabel = "Velocity Selector",
      notes = "Matched straight-line transmission speed v₀ = E / B in crossed E and B fields.",
    ),

    // Branch E — Electrostatics (2 exact, 1 workbench-only)
    emWorkbenchOnly(
      id = "E15",
      implLabel = "Point Charge Field Sandbox",
      notes = "Computes softened 2D electrostatic field contribution from placed point charges.",
      reason = "No built-in preset isolates a single point charge; place a +Q or −Q charge directly in the sandbox.",
    ),
    emPreset(
      id = "E16",
      preset = PresetId.ELECTRIC_DIPOLE_SLINGSHOT,
      implLabel = "Dipole Slingshot",
      notes = "Superposes electric fields from two opposite point charges (+Q and −Q) with field grid enabled.",
    ),
    emPreset(
      id = "E44",
      preset = PresetId.ELECTRIC_DIPOLE_SLINGSHOT,
      implLabel = "Dipole Slingshot",
      notes = "Integrates dynamic charged-particle motion strictly through an electrostatic two-charge field (no magnetic zone).",
    ),
  )

  private val mappingById: Map<String, CurriculumImplementationMapping> =
    verifiedEntries.associateBy { it.conceptId }

  val allVerifiedMappings: List<CurriculumImplementationMapping>
    get() = verifiedEntries

  val totalVerifiedCount: Int
    get() = mappingById.size

  val exactTargetCount: Int
    get() = verifiedEntries.count { it.isExactTarget }

  val workbenchOnlyCount: Int
    get() = verifiedEntries.count { !it.isExactTarget }

  fun mappingFor(conceptId: String): CurriculumImplementationMapping? = mappingById[conceptId]

  fun statusFor(conceptId: String): CurriculumImplementationStatus =
    mappingById[conceptId]?.status ?: CurriculumImplementationStatus.PLANNED

  private fun wMode(
    id: String,
    mode: OscillationsMode,
    modeLabel: String,
    engine: String,
    notes: String,
    waveSubMode: StringWaveSubMode = StringWaveSubMode.SINGLE_WAVE,
  ): CurriculumImplementationMapping = CurriculumImplementationMapping(
    conceptId = id,
    status = CurriculumImplementationStatus.READY,
    launchTarget = CurriculumLaunchTarget.Oscillations(mode = mode, waveSubMode = waveSubMode),
    workbenchLabel = WB_OSCILLATIONS,
    implementationLabel = modeLabel,
    engineName = engine,
    notes = notes,
  )

  private fun emPreset(
    id: String,
    preset: PresetId,
    implLabel: String,
    notes: String,
  ): CurriculumImplementationMapping = CurriculumImplementationMapping(
    conceptId = id,
    status = CurriculumImplementationStatus.READY,
    launchTarget = CurriculumLaunchTarget.Electromagnetism(preset = preset),
    workbenchLabel = WB_ELECTROMAGNETISM,
    implementationLabel = implLabel,
    engineName = "PhysicsEngine",
    notes = notes,
  )

  private fun emWorkbenchOnly(
    id: String,
    implLabel: String,
    notes: String,
    reason: String,
  ): CurriculumImplementationMapping = CurriculumImplementationMapping(
    conceptId = id,
    status = CurriculumImplementationStatus.READY,
    launchTarget = CurriculumLaunchTarget.Electromagnetism(preset = null),
    workbenchLabel = WB_ELECTROMAGNETISM,
    implementationLabel = implLabel,
    engineName = "PhysicsEngine",
    notes = notes,
    workbenchOnlyReason = reason,
  )
}
