package com.example.curriculum

import com.example.physics.PresetId
import com.example.ui.acoustics.AcousticsExperience
import com.example.ui.optics.OpticsMode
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
  private const val WB_OPTICS = "Optics"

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

    // Branch W — Group W-E: Advanced & nonlinear wave systems (12 exact)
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
    wMode(
      id = "W95",
      mode = OscillationsMode.EM_WAVE_FUNDAMENTALS,
      modeLabel = "EM Waves",
      engine = "EmWaveFundamentalsEngine",
      notes = "Lossless isotropic plane EM wave (E⊥B⊥k), impedance η = √(μ/ε), Poynting flux S, irradiance, and spectrum band.",
    ),
    wMode(
      id = "W97",
      mode = OscillationsMode.SEISMIC_WAVES,
      modeLabel = "Seismic Waves",
      engine = "SeismicWavesEngine",
      notes = "Elastic P/S body waves, exact Rayleigh secular cubic root, travel-time curves, Δt distance lookup, and seismogram.",
    ),
    wMode(
      id = "W98",
      mode = OscillationsMode.SURFACE_WAVES,
      modeLabel = "Surface Waves",
      engine = "SurfaceWavesEngine",
      notes = "Finite-depth capillary–gravity Airy dispersion, exact analytical v_g, and elliptical subsurface particle orbits.",
    ),
    wMode(
      id = "W99",
      mode = OscillationsMode.PERIODIC_MEDIA,
      modeLabel = "Periodic Media",
      engine = "PeriodicMediaEngine",
      notes = "Exact 1D Transfer-Matrix Method for Bragg mirrors, Floquet–Bloch band gaps, and lossless R + T = 1 spectra.",
    ),
    wMode(
      id = "W100",
      mode = OscillationsMode.PHONON_LATTICE,
      modeLabel = "Phonon Lattice",
      engine = "PhononLatticeEngine",
      notes = "1D diatomic crystal acoustic/optical dispersion across the First Brillouin Zone with gap and animated lattice.",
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

    // Branch O — Group O-A: Geometrical optics fundamentals (5 exact)
    oMode(
      id = "O5",
      mode = OpticsMode.REFLECTION_LAWS,
      modeLabel = "Laws of Reflection",
      engine = "ReflectionLawsEngine",
      notes = "Specular reflection θᵣ = θᵢ with vector normal law, adjustable mirror tilt, deviation δ = 180° − 2θᵢ, and animated light pulse.",
    ),
    oMode(
      id = "O6",
      mode = OpticsMode.PLANE_MIRROR,
      modeLabel = "Plane Mirrors",
      engine = "PlaneMirrorEngine",
      notes = "Virtual upright image at dᵢ = −dₒ with exact top/bottom eye-ray mirror intercepts and minimum mirror height H_min.",
    ),
    oMode(
      id = "O10",
      mode = OpticsMode.SPHERICAL_MIRROR,
      modeLabel = "Mirror Formula",
      engine = "SphericalMirrorEngine",
      notes = "Concave and convex paraxial spherical mirror ray tracing with 1/f = 1/dₒ + 1/dᵢ, magnification, and infinity regime handling.",
    ),
    oMode(
      id = "O14",
      mode = OpticsMode.SNELLS_LAW,
      modeLabel = "Snell's Law",
      engine = "SnellsLawEngine",
      notes = "Planar dielectric boundary refraction n₁ sin θ₁ = n₂ sin θ₂ with phase speeds, wavelength shift, and unpolarized Fresnel reflectance.",
    ),
    oMode(
      id = "O15",
      mode = OpticsMode.APPARENT_DEPTH,
      modeLabel = "Apparent Depth",
      engine = "ApparentDepthEngine",
      notes = "Normal and oblique apparent depth ray tracing with paraxial, single-ray, and meridional bundle depth readouts.",
    ),
    oMode(
      id = "O16",
      mode = OpticsMode.TOTAL_INTERNAL_REFLECTION,
      modeLabel = "Total Internal Reflection",
      engine = "TotalInternalReflectionEngine",
      notes = "TIR optical applications covering 90° prism deflector, 180° Porro retroreflector, and multi-bounce slab waveguide vs. metallic mirrors.",
    ),
    oMode(
      id = "O17",
      mode = OpticsMode.CRITICAL_ANGLE,
      modeLabel = "Critical Angle",
      engine = "CriticalAngleEngine",
      notes = "Critical-angle threshold θc = arcsin(n₂/n₁), Fresnel reflectance and refraction sweep curves, TIR detection, and evanescent decay depth.",
    ),
    oMode(
      id = "O18",
      mode = OpticsMode.OPTICAL_FIBRES,
      modeLabel = "Optical Fibres",
      engine = "OpticalFibreEngine",
      notes = "Step-index dielectric waveguide modeling numerical aperture, acceptance cone, V-number, mode count, and intermodal pulse dispersion.",
    ),
    oMode(
      id = "O19",
      mode = OpticsMode.DISPERSION,
      modeLabel = "Dispersion of Light",
      engine = "PrismDispersionEngine",
      notes = "Cauchy prism dispersion tracing 400–700 nm spectral fan with Abbe number V_d, minimum deviation, and live δ(λ) curve.",
    ),
    // Branch O — Group O-B: Thin lenses & combinations (6 exact)
    oMode(
      id = "O21",
      mode = OpticsMode.CONVEX_LENS,
      modeLabel = "Convex Lenses",
      engine = "ThinLensEngine",
      notes = "Converging thin lens ray bench with all five object-position zones (beyond 2F, at 2F, F–2F, at F, inside F).",
    ),
    oMode(
      id = "O22",
      mode = OpticsMode.CONCAVE_LENS,
      modeLabel = "Concave Lenses",
      engine = "ThinLensEngine",
      notes = "Diverging thin lens ray bench showing virtual, upright, diminished image formation between lens and front focus.",
    ),
    oMode(
      id = "O23",
      mode = OpticsMode.LENS_FORMULA,
      modeLabel = "Lens Formula",
      engine = "ThinLensEngine",
      notes = "Unified Gaussian thin-lens equation with live dᵢ(dₒ) hyperbolic curve, focal asymptote, and operating-point tracking.",
    ),
    oMode(
      id = "O24",
      mode = OpticsMode.LENS_MAKERS,
      modeLabel = "Lens Maker's Equation",
      engine = "LensMakersEngine",
      notes = "Spherical-surface profile renderer for six lens geometries with surrounding-medium immersion sign-flip demonstration.",
    ),
    oMode(
      id = "O25",
      mode = OpticsMode.LENS_POWER,
      modeLabel = "Power of a Lens",
      engine = "ThinLensEngine",
      notes = "Optical power in diopters P = 1/f with collimated beam deflection θ = atan(h·P) and prescription presets.",
    ),
    oMode(
      id = "O26",
      mode = OpticsMode.LENS_COMBINATION,
      modeLabel = "Combination of Lenses",
      engine = "LensCombinationEngine",
      notes = "Two-lens coaxial ray trace with Gullstrand equivalent power P_eq = P₁ + P₂ − d·P₁·P₂, contact limit, and afocal telescope mode.",
    ),
    // Branch O — Optical aberrations & optical instruments (10 exact)
    oMode(
      id = "O28",
      mode = OpticsMode.CHROMATIC_ABERRATION,
      modeLabel = "Chromatic Aberration",
      engine = "ChromaticAberrationEngine",
      notes = "Cauchy dispersion longitudinal/transverse chromatic spread comparing singlet glass presets against a cemented Crown/Flint achromatic doublet.",
    ),
    oMode(
      id = "O29",
      mode = OpticsMode.SPHERICAL_ABERRATION,
      modeLabel = "Spherical Aberration",
      engine = "SphericalAberrationEngine",
      notes = "Third-order Seidel spherical aberration caustic, circle of least confusion at 0.75·LSA, and Coddington bending shape-factor comparison.",
    ),
    oMode(
      id = "O30",
      mode = OpticsMode.COMPOUND_MICROSCOPE,
      modeLabel = "Compound Microscopes",
      engine = "CompoundMicroscopeEngine",
      notes = "Two-stage microscope solving objective/eyepiece magnification, relaxed vs. accommodated viewing, Rayleigh resolution, and max useful magnification.",
    ),
    oMode(
      id = "O31",
      mode = OpticsMode.ASTRONOMICAL_TELESCOPE,
      modeLabel = "Astronomical Telescopes",
      engine = "AstronomicalTelescopeEngine",
      notes = "Keplerian refractor angular magnification, tube length, focal ratio, exit pupil vs. 7 mm dark pupil, and Rayleigh arcsecond resolution.",
    ),
    oMode(
      id = "O33",
      mode = OpticsMode.REFLECTING_TELESCOPE,
      modeLabel = "Reflecting Telescopes",
      engine = "ReflectingTelescopeEngine",
      notes = "Newtonian and Cassegrain reflecting telescopes with zero chromatic aberration, effective focal multiplier, and central obstruction loss.",
    ),
    oMode(
      id = "O34",
      mode = OpticsMode.HUMAN_EYE,
      modeLabel = "Human Eye",
      engine = "HumanEyeEngine",
      notes = "17 mm reduced schematic eye with accommodation power demand, near point, pupil Airy spot diameter, and retinal focus indicator.",
    ),
    oMode(
      id = "O35",
      mode = OpticsMode.VISION_DEFECTS,
      modeLabel = "Vision Defects and Correction",
      engine = "VisionDefectEngine",
      notes = "Myopia, hyperopia, and presbyopia retinal blur diagnostics with diverging/converging diopter prescription restoration.",
    ),
    oMode(
      id = "O36",
      mode = OpticsMode.CAMERA_OPTICS,
      modeLabel = "Camera Optics",
      engine = "CameraOpticsEngine",
      notes = "Full-frame 36 mm camera lens hyperfocal distance, near/far depth of field limits, aperture diameter, and horizontal field of view.",
    ),
    oMode(
      id = "O37",
      mode = OpticsMode.PROJECTORS,
      modeLabel = "Projectors",
      engine = "ProjectorEngine",
      notes = "Slide projector distance, throw ratio, 3:2 screen dimensions, magnification, and inverse-square illuminance in lux.",
    ),
    oMode(
      id = "O38",
      mode = OpticsMode.ABCD_RAY_TRACING,
      modeLabel = "Optical Systems and Ray Tracing",
      engine = "AbcdMatrixEngine",
      notes = "Coaxial 2×2 ABCD ray-transfer matrix cascade enforcing det(M) = 1 with effective focal length, BFD/FFD, and primary/parallel ray traces.",
    ),
    // Branch O — Group O-C: Wave optics (9 exact)
    oMode(
      id = "O39",
      mode = OpticsMode.WAVEFRONTS,
      modeLabel = "Wavefronts",
      engine = "WavefrontEngine",
      notes = "Plane, spherical, and cylindrical constant-phase wavefronts with OPL = n·d, medium wavelength scaling, and 1/r² vs 1/r intensity falloff.",
    ),
    oMode(
      id = "O40",
      mode = OpticsMode.HUYGENS_PRINCIPLE,
      modeLabel = "Huygens' Principle",
      engine = "HuygensPrincipleEngine",
      notes = "Secondary wavelet forward-envelope construction covering planar propagation, single-slit wavelet fan, and Snell refraction at a boundary.",
    ),
    oMode(
      id = "O42",
      mode = OpticsMode.YOUNG_DOUBLE_SLIT,
      modeLabel = "Young's Double-Slit Experiment",
      engine = "YoungDoubleSlitEngine",
      notes = "Spectral RGB double-slit fringe bench with I(y) cosine-squared profile and dielectric slab central maximum shift.",
    ),
    oMode(
      id = "O43",
      mode = OpticsMode.COHERENT_SOURCES,
      modeLabel = "Coherent Sources",
      engine = "CoherentSourcesEngine",
      notes = "Temporal coherence length L_c = λ²/Δλ, mutual degree of coherence |γ₁₂|, and fringe visibility V across real light source presets.",
    ),
    oMode(
      id = "O44",
      mode = OpticsMode.FRINGE_WIDTH,
      modeLabel = "Fringe Width",
      engine = "FringeWidthEngine",
      notes = "Immersed-medium fringe spacing β = λL/(n·d) with air reference comparison, angular width, and fringes/cm density.",
    ),
    oMode(
      id = "O45",
      mode = OpticsMode.THIN_FILM_INTERFERENCE,
      modeLabel = "Thin-Film Interference",
      engine = "ThinFilmEngine",
      notes = "Exact two-interface Airy reflectance spectrum R(λ) for soap films, MgF₂ anti-reflection coatings, and oil-on-water films.",
    ),
    oMode(
      id = "O46",
      mode = OpticsMode.NEWTONS_RINGS,
      modeLabel = "Newton's Rings",
      engine = "NewtonsRingsEngine",
      notes = "Concentric plano-convex lens wedge interference rings with dark contact center, air-gap thickness, and D_m² calibration slope.",
    ),
    oMode(
      id = "O47",
      mode = OpticsMode.MICHELSON_INTERFEROMETER,
      modeLabel = "Michelson Interferometer",
      engine = "MichelsonEngine",
      notes = "Balanced split-beam interferometer with Haidinger circular fringes, OPD = 2nΔd, and fringe shift count N.",
    ),
    oMode(
      id = "O53",
      mode = OpticsMode.DIFFRACTION_GRATINGS,
      modeLabel = "Diffraction Gratings",
      engine = "DiffractionGratingEngine",
      notes = "Periodic multi-slit grating intensity profile, groove density, order diffraction angles, and chromatic resolving power R = mN.",
    ),
    oMode(
      id = "O49",
      mode = OpticsMode.FRESNEL_DIFFRACTION,
      modeLabel = "Fresnel diffraction",
      engine = "FresnelDiffractionEngine",
      notes = "Near-field aperture Fresnel number N_F, half-period zone radius, and on-axis oscillation 4 sin²(πN_F/2).",
    ),
    oMode(
      id = "O50",
      mode = OpticsMode.FRAUNHOFER_DIFFRACTION,
      modeLabel = "Fraunhofer diffraction",
      engine = "FraunhoferDiffractionEngine",
      notes = "Far-field single-slit sinc² irradiance profile, central lobe width, and L ≥ 2a²/λ validity check.",
    ),
    oMode(
      id = "O54",
      mode = OpticsMode.RESOLVING_POWER,
      modeLabel = "Resolving power",
      engine = "ResolvingPowerEngine",
      notes = "Comparative diffraction-limited resolving power across telescopes, microscopes, and diffraction gratings.",
    ),
    oMode(
      id = "O55",
      mode = OpticsMode.RAYLEIGH_CRITERION,
      modeLabel = "Rayleigh criterion",
      engine = "RayleighCriterionEngine",
      notes = "Exact J₁(x) Airy-disc pair superposition resolving the Rayleigh 73.5% dip and Sparrow limit.",
    ),
    oMode(
      id = "O59",
      mode = OpticsMode.BIREFRINGENCE,
      modeLabel = "Birefringence",
      engine = "BirefringenceEngine",
      notes = "Uniaxial crystal retardance δ = 2π|Δn|d/λ, quarter/half-wave thickness, and output polarization ellipse.",
    ),
    oMode(
      id = "O60",
      mode = OpticsMode.DOUBLE_REFRACTION,
      modeLabel = "Double refraction",
      engine = "DoubleRefractionEngine",
      notes = "Ordinary/extraordinary ray splitting in uniaxial slabs with index-ellipsoid n_e(ψ) and Poynting walk-off.",
    ),
    oMode(
      id = "O61",
      mode = OpticsMode.OPTICAL_ACTIVITY,
      modeLabel = "Optical activity",
      engine = "OpticalActivityEngine",
      notes = "Biot's law polarimetry with inverse-square optical rotatory dispersion and Malus analyzer transmission.",
    ),
    oMode(
      id = "O73",
      mode = OpticsMode.LASER_RESONATORS,
      modeLabel = "Laser resonators",
      engine = "LaserResonatorEngine",
      notes = "Two-mirror cavity stability diagram (0 ≤ g₁g₂ ≤ 1), waist radius, FSR, finesse, and linewidth.",
    ),
    oMode(
      id = "O75",
      mode = OpticsMode.GAUSSIAN_BEAMS,
      modeLabel = "Gaussian beams",
      engine = "GaussianBeamEngine",
      notes = "TEM₀₀ hyperbolic beam envelope, Rayleigh range z_R, radius w(z), wavefront curvature R(z), and Gouy phase.",
    ),
    oMode(
      id = "O76",
      mode = OpticsMode.BEAM_DIVERGENCE,
      modeLabel = "Beam divergence",
      engine = "BeamDivergenceEngine",
      notes = "M²-scaled far-field beam divergence angle, beam parameter product, and remote spot diameter.",
    ),
    oMode(
      id = "O67",
      mode = OpticsMode.FOURIER_OPTICS,
      modeLabel = "Fourier optics",
      engine = "FourierOpticsEngine",
      notes = "2f lens spatial-frequency Fourier transform spectra for single/double slits, cosine gratings, and Gaussian pinholes.",
    ),
    oMode(
      id = "O68",
      mode = OpticsMode.SPATIAL_FILTERING,
      modeLabel = "Spatial filtering",
      engine = "SpatialFilteringEngine",
      notes = "Coherent 4f Fourier pupil filtering (low-pass, high-pass, band-pass) with pinhole radius and energy/edge metrics.",
    ),
    oMode(
      id = "O69",
      mode = OpticsMode.HOLOGRAPHY,
      modeLabel = "Holography",
      engine = "HolographyEngine",
      notes = "Off-axis hologram interference pitch, Bragg matching, and separated virtual (+1) and real (−1) diffraction orders.",
    ),
    oMode(
      id = "O70",
      mode = OpticsMode.LASER_FUNDAMENTALS,
      modeLabel = "Laser fundamentals",
      engine = "LaserFundamentalsEngine",
      notes = "Laser cavity threshold gain g_th, round-trip loss, slope efficiency, and continuous-wave L–I output curve.",
    ),
    oMode(
      id = "O71",
      mode = OpticsMode.STIMULATED_EMISSION,
      modeLabel = "Stimulated emission",
      engine = "StimulatedEmissionEngine",
      notes = "Einstein A₂₁/B₂₁ coefficient ratio, Boltzmann occupancy, and thermal stimulated-to-spontaneous emission balance.",
    ),
    oMode(
      id = "O72",
      mode = OpticsMode.POPULATION_INVERSION,
      modeLabel = "Population inversion",
      engine = "PopulationInversionEngine",
      notes = "Steady-state 3-level (Ruby) vs. 4-level (Nd:YAG) inversion rate equations and small-signal gain g₀.",
    ),
    oMode(
      id = "O74",
      mode = OpticsMode.LASER_MODES,
      modeLabel = "Laser modes",
      engine = "LaserModesEngine",
      notes = "Longitudinal Fabry–Pérot cavity frequency comb paired with 2D Hermite–Gaussian TEM_mn intensity patterns.",
    ),
    oMode(
      id = "O77",
      mode = OpticsMode.NONLINEAR_OPTICS,
      modeLabel = "Nonlinear optics",
      engine = "NonlinearOpticsEngine",
      notes = "Anharmonic χ⁽²⁾ and χ⁽³⁾ polarization response showing waveform distortion and DC/2ω/3ω harmonic mixing.",
    ),
    oMode(
      id = "O78",
      mode = OpticsMode.SECOND_HARMONIC,
      modeLabel = "Second-harmonic generation",
      engine = "SecondHarmonicEngine",
      notes = "1064→532 nm SHG conversion efficiency vs. crystal length with coherence length L_c and sinc² phase-matching.",
    ),
    oMode(
      id = "O79",
      mode = OpticsMode.OPTICAL_KERR,
      modeLabel = "Optical Kerr effect",
      engine = "OpticalKerrEngine",
      notes = "Intensity-dependent index n₀ + n₂I, B-integral nonlinear phase shift, critical power P_cr, and SPM spectrum.",
    ),
    oMode(
      id = "O80",
      mode = OpticsMode.ULTRAFAST_OPTICS,
      modeLabel = "Ultrafast optics",
      engine = "UltrafastOpticsEngine",
      notes = "Gaussian and sech² femtosecond pulse bandwidth, GDD chirp stretching, and peak power reduction.",
    ),
    oMode(
      id = "O81",
      mode = OpticsMode.QUANTUM_OPTICS,
      modeLabel = "Quantum optics fundamentals",
      engine = "QuantumOpticsEngine",
      notes = "Quantized single-mode ladder E_n = (n+½)hν, photon momentum, flux, shot noise √⟨n⟩, and SNR.",
    ),
    oMode(
      id = "O82",
      mode = OpticsMode.PHOTON_STATISTICS,
      modeLabel = "Photon statistics",
      engine = "PhotonStatisticsEngine",
      notes = "Coherent Poisson, thermal Bose–Einstein, and Fock photon-number distributions with Fano factor and g⁽²⁾(0).",
    ),
    oMode(
      id = "O83",
      mode = OpticsMode.SINGLE_PHOTON_INTERFERENCE,
      modeLabel = "Single-photon interference",
      engine = "SinglePhotonInterferenceEngine",
      notes = "Single-photon Mach–Zehnder interference with tunable which-path distinguishability and V² + D² ≤ 1.",
    ),
    oMode(
      id = "O84",
      mode = OpticsMode.OPTICAL_TRAPPING,
      modeLabel = "Optical trapping",
      engine = "OpticalTrappingEngine",
      notes = "Rayleigh optical tweezers dipole gradient force vs. radiation pressure scattering force and trap stiffness.",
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

  private fun oMode(
    id: String,
    mode: OpticsMode,
    modeLabel: String,
    engine: String,
    notes: String,
  ): CurriculumImplementationMapping = CurriculumImplementationMapping(
    conceptId = id,
    status = CurriculumImplementationStatus.READY,
    launchTarget = CurriculumLaunchTarget.Optics(mode = mode),
    workbenchLabel = WB_OPTICS,
    implementationLabel = modeLabel,
    engineName = engine,
    notes = notes,
  )
}
