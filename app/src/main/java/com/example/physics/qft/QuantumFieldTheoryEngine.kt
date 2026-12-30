package com.example.physics.qft

import com.example.physics.foundations.ComplexMatrix
import com.example.physics.foundations.FourVector
import com.example.physics.foundations.MetricSignature
import com.example.physics.foundations.PhysicalConstants
import com.example.physics.foundations.QuantumOperators
import com.example.physics.foundations.SpecialFunctions
import com.example.physics.math.Complex
import com.example.physics.math.Vec3
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure Kotlin/JVM introductory quantum field theory foundations engine (`Q-J`, `Q139–Q147` bounded).
 *
 * **Conventions (fixed across engine):**
 * - Metric signature: `η = diag(+1, -1, -1, -1)` (matching EF-5/EF-13 [MetricSignature.TIMELIKE_PLUS]).
 * - Units: natural units `ℏ = c = 1` (energy in GeV, length in GeV⁻¹), with explicit SI conversion
 *   helpers using EF-2 [PhysicalConstants].
 * - Fourier convention: `φ(x) ~ e^{-i p·x}` (`p·x = E t - p⃗·x⃗`).
 *
 * **State-space limits (no uncontrolled dense allocations):**
 * - Truncated single-mode bosonic matrix: `MAX_SINGLE_MODE_DIM = 24`.
 * - Multi-mode bosonic Fock basis state: `MAX_BOSONIC_MODES = 4`, `MAX_OCCUPATION_PER_MODE = 8`.
 * - Fermionic Fock matrix & state (Jordan–Wigner): `MAX_FERMIONIC_MODES = 6` (`dim <= 64`).
 *
 * **Explicitly deferred (`Q142–Q150`):**
 * - General Feynman path-integral evaluation, loop renormalization, dimensional regularization,
 *   full EFT matching, non-Abelian `SU(N)` Yang–Mills / QCD, lattice QCD, spontaneous symmetry
 *   breaking solvers, full QED scattering, and quantum gravity.
 */
object QuantumFieldTheoryEngine {
  const val MAX_SINGLE_MODE_DIM: Int = 24
  const val MAX_BOSONIC_MODES: Int = 4
  const val MAX_OCCUPATION_PER_MODE: Int = 8
  const val MAX_FERMIONIC_MODES: Int = 6

  /** Exact `ℏ c` in `GeV·m` derived from EF-2 [PhysicalConstants]. */
  val HBAR_C_GEV_M: Double =
    (PhysicalConstants.REDUCED_PLANCK_HBAR * PhysicalConstants.SPEED_OF_LIGHT_C) /
      (PhysicalConstants.ELECTRON_VOLT_IN_JOULES * 1.0e9)

  /** Exact `ℏ c` in `MeV·fm` (~`197.3269804 MeV·fm`). */
  val HBAR_C_MEV_FM: Double = HBAR_C_GEV_M * 1.0e3 * 1.0e15

  /** Conversion factor from `GeV⁻²` to millibarns (`1 mb = 10⁻³¹ m²`). */
  val INV_GEV2_TO_MB: Double = (HBAR_C_GEV_M * HBAR_C_GEV_M) / 1.0e-31

  // ---- Natural-unit ↔ SI conversions ----

  fun massKgToGeV(massKg: Double): QftResult<Double> {
    if (!massKg.isFinite() || massKg < 0.0) return QftResult.Err(QftFailure.InvalidInput("massKg must be finite and >= 0"))
    val joules = massKg * PhysicalConstants.SPEED_OF_LIGHT_C * PhysicalConstants.SPEED_OF_LIGHT_C
    return QftResult.Ok(joules / (PhysicalConstants.ELECTRON_VOLT_IN_JOULES * 1.0e9))
  }

  fun gevToMassKg(energyGeV: Double): QftResult<Double> {
    if (!energyGeV.isFinite() || energyGeV < 0.0) return QftResult.Err(QftFailure.InvalidInput("energyGeV must be finite and >= 0"))
    val joules = energyGeV * 1.0e9 * PhysicalConstants.ELECTRON_VOLT_IN_JOULES
    return QftResult.Ok(joules / (PhysicalConstants.SPEED_OF_LIGHT_C * PhysicalConstants.SPEED_OF_LIGHT_C))
  }

  fun lengthMeterToInvGeV(lengthM: Double): QftResult<Double> {
    if (!lengthM.isFinite() || lengthM < 0.0) return QftResult.Err(QftFailure.InvalidInput("lengthM must be finite and >= 0"))
    return QftResult.Ok(lengthM / HBAR_C_GEV_M)
  }

  fun invGeVToLengthMeter(invGeV: Double): QftResult<Double> {
    if (!invGeV.isFinite() || invGeV < 0.0) return QftResult.Err(QftFailure.InvalidInput("invGeV must be finite and >= 0"))
    return QftResult.Ok(invGeV * HBAR_C_GEV_M)
  }

  fun crossSectionInvGeV2ToMb(sigmaInvGeV2: Double): QftResult<Double> {
    if (!sigmaInvGeV2.isFinite() || sigmaInvGeV2 < 0.0) {
      return QftResult.Err(QftFailure.InvalidInput("sigmaInvGeV2 must be finite and >= 0"))
    }
    return QftResult.Ok(sigmaInvGeV2 * INV_GEV2_TO_MB)
  }

  // ---- Classical scalar field: Lagrangian, Hamiltonian, T^{μν}, Euler–Lagrange, Noether ----

  /**
   * Evaluates classical real scalar-field Lagrangian, canonical momentum `π = ∂₀φ`, Hamiltonian
   * density `H = ½π² + ½|∇φ|² + ½m²φ² + (λ/24)φ⁴`, and symmetric stress-energy tensor
   * `T^{μν} = ∂^μ φ ∂^ν φ - η^{μν} L` (natural units, signature `(+,-,-,-)`).
   */
  fun realScalarFieldDiagnostics(
    massGeV: Double,
    phi: Double,
    partialLowerDPhi: FourVector,
    lambdaQuartic: Double = 0.0,
  ): QftResult<ScalarFieldDiagnostics> {
    if (!massGeV.isFinite() || massGeV < 0.0 || !phi.isFinite() || !lambdaQuartic.isFinite()) {
      return QftResult.Err(QftFailure.InvalidInput("mass >= 0, phi, and lambda must be finite"))
    }
    // Lower index d_μ φ = (∂_0 φ, ∂_1 φ, ∂_2 φ, ∂_3 φ); upper index ∂^μ φ = (∂_0 φ, -∂_1 φ, -∂_2 φ, -∂_3 φ)
    val dUpper = partialLowerDPhi.toCovariant()
    val kinetic = 0.5 * partialLowerDPhi.intervalSquared()
    val potential = 0.5 * massGeV * massGeV * phi * phi + (lambdaQuartic / 24.0) * phi * phi * phi * phi
    val lagrangian = kinetic - potential
    val pi = partialLowerDPhi.x0
    val gradSq = partialLowerDPhi.spatial.magnitudeSquared()
    val ham = 0.5 * pi * pi + 0.5 * gradSq + potential
    val eta = MetricSignature.TIMELIKE_PLUS.diag
    val du = dUpper.toDoubleArray()
    val tTensor = Array(4) { mu ->
      DoubleArray(4) { nu ->
        du[mu] * du[nu] - (if (mu == nu) eta[mu] * lagrangian else 0.0)
      }
    }
    var trace = 0.0
    for (mu in 0..3) trace += eta[mu] * tTensor[mu][mu]
    return QftResult.Ok(
      ScalarFieldDiagnostics(
        tier = QftModelTier.CLASSICAL_FREE_FIELD,
        signature = MetricSignature.TIMELIKE_PLUS,
        phi = phi,
        dPhi = partialLowerDPhi,
        lagrangianDensity = lagrangian,
        canonicalMomentumPi = pi,
        hamiltonianDensity = ham,
        stressEnergyTensor = tTensor,
        stressEnergyTrace = trace,
        scopeNote = "Classical real scalar field density in signature (+,-,-,-), natural units ℏ = c = 1",
      ),
    )
  }

  /**
   * Checks the real Klein–Gordon Euler–Lagrange equation `(□ + m²)φ = 0` and on-shell
   * stress-energy conservation `∂_μ T^{μν} = 0` for a real cosine plane wave
   * `φ(x) = A cos(ω t - k⃗·x⃗)`.
   */
  fun checkRealScalarPlaneWaveEulerLagrange(
    massGeV: Double,
    omegaGeV: Double,
    kVecGeV: Vec3,
    amplitude: Double,
    spacetimeX: FourVector,
    tol: Double = 1e-10,
  ): QftResult<EulerLagrangeCheck> {
    if (!massGeV.isFinite() || massGeV < 0.0 || !omegaGeV.isFinite() || !kVecGeV.isFinite() || !amplitude.isFinite()) {
      return QftResult.Err(QftFailure.InvalidInput("All inputs must be finite and mass >= 0"))
    }
    val k4 = FourVector(omegaGeV, kVecGeV.x, kVecGeV.y, kVecGeV.z)
    val phase = k4.minkowskiDot(spacetimeX)
    val phi = amplitude * cos(phase)
    // ∂_μ ∂^μ cos(k·x) = - (k·k) cos(k·x), so (□ + m²) φ = (m² - k²) φ
    val kSq = k4.intervalSquared()
    val scale = maxOf(1.0, abs(amplitude) * (omegaGeV * omegaGeV + kVecGeV.magnitudeSquared() + massGeV * massGeV))
    val elResidual = abs((massGeV * massGeV - kSq) * phi) / scale
    // On-shell divergence identity: ∂_μ T^{μν} = (∂^ν φ)(□φ + m²φ)
    val dUpper = FourVector(
      -amplitude * sin(phase) * omegaGeV,
      -amplitude * sin(phase) * kVecGeV.x,
      -amplitude * sin(phase) * kVecGeV.y,
      -amplitude * sin(phase) * kVecGeV.z,
    )
    val divFactor = (massGeV * massGeV - kSq) * phi
    val divNorm = sqrt(
      (dUpper.x0 * divFactor) * (dUpper.x0 * divFactor) +
        (dUpper.x1 * divFactor) * (dUpper.x1 * divFactor) +
        (dUpper.x2 * divFactor) * (dUpper.x2 * divFactor) +
        (dUpper.x3 * divFactor) * (dUpper.x3 * divFactor),
    ) / (scale * maxOf(1.0, abs(amplitude) * maxOf(abs(omegaGeV), kVecGeV.magnitude())))
    return QftResult.Ok(
      EulerLagrangeCheck(
        tier = QftModelTier.CLASSICAL_FREE_FIELD,
        eulerLagrangeResidual = elResidual,
        isOnShell = elResidual <= tol,
        stressEnergyDivergenceNorm = divNorm,
        scopeNote = "Free real Klein–Gordon plane wave Euler–Lagrange and ∂_μ T^{μν} = 0 check",
      ),
    )
  }

  /**
   * Evaluates global `U(1)` Noether current `j^μ = i (φ* ∂^μ φ - φ ∂^μ φ*)` and divergence
   * `∂_μ j^μ` for a complex scalar plane wave `φ(x) = A e^{-i k·x}`.
   */
  fun complexScalarNoetherCurrent(
    massGeV: Double,
    omegaGeV: Double,
    kVecGeV: Vec3,
    amplitude: Complex,
    tol: Double = 1e-10,
  ): QftResult<ComplexScalarNoetherResult> {
    if (!massGeV.isFinite() || massGeV < 0.0 || !omegaGeV.isFinite() || !kVecGeV.isFinite() || !amplitude.isFinite) {
      return QftResult.Err(QftFailure.InvalidInput("Inputs must be finite and mass >= 0"))
    }
    val amp2 = amplitude.absSquared()
    val k4 = FourVector(omegaGeV, kVecGeV.x, kVecGeV.y, kVecGeV.z)
    val lagrangian = (k4.intervalSquared() - massGeV * massGeV) * amp2
    // For φ = A e^{-i k·x}: ∂^μ φ = -i k^μ φ -> j^μ = i(φ*(-i k^μ φ) - φ(i k^μ φ*)) = 2 k^μ |A|²
    val j4 = k4 * (2.0 * amp2)
    // ∂_μ j^μ = i(φ* □φ - φ □φ*) = 0 identically for plane wave e^{-i k·x} (exact conservation check for on-shell)
    val scale = maxOf(1.0, amp2 * (omegaGeV * omegaGeV + kVecGeV.magnitudeSquared() + massGeV * massGeV))
    val divRes = abs(2.0 * amp2 * (massGeV * massGeV - k4.intervalSquared())) / scale
    return QftResult.Ok(
      ComplexScalarNoetherResult(
        tier = QftModelTier.SYMMETRY_AND_GAUGE_INTRO,
        signature = MetricSignature.TIMELIKE_PLUS,
        lagrangianDensity = lagrangian,
        noetherCurrent = j4,
        divergenceResidual = divRes,
        isConserved = divRes <= tol,
        scopeNote = "Global U(1) Noether current for complex scalar field φ = A e^{-i k·x}",
      ),
    )
  }

  // ---- Klein–Gordon mode quantization & bounded Fock spaces ----

  /** Computes single-mode Klein–Gordon dispersion, box normalization `1/√(2 ω_k V)`, and zero-point energy `½ ω_k`. */
  fun kleinGordonMode(
    massGeV: Double,
    momentumGeV: Vec3,
    boxVolumeNatural: Double = 1.0,
  ): QftResult<ScalarFieldMode> {
    if (!massGeV.isFinite() || massGeV < 0.0 || !momentumGeV.isFinite() || !boxVolumeNatural.isFinite() || boxVolumeNatural <= 0.0) {
      return QftResult.Err(QftFailure.InvalidInput("Require mass >= 0, finite momentum, and boxVolumeNatural > 0"))
    }
    val pMag = momentumGeV.magnitude()
    val omega = hypot(massGeV, pMag)
    if (omega == 0.0) return QftResult.Err(QftFailure.OutOfValidityDomain("Massless k = 0 zero-mode normalization diverges"))
    return QftResult.Ok(
      ScalarFieldMode(
        tier = QftModelTier.CANONICAL_QUANTIZATION_BOUNDED,
        massGeV = massGeV,
        momentumGeV = pMag,
        omegaGeV = omega,
        boxVolumeNatural = boxVolumeNatural,
        modeNormalization = 1.0 / sqrt(2.0 * omega * boxVolumeNatural),
        zeroPointEnergyGeV = 0.5 * omega,
        scopeNote = "Single free mode in finite quantization box (natural units). Continuum vacuum energy sum diverges without renormalization.",
      ),
    )
  }

  /** Builds truncated single-mode bosonic annihilation operator `a` (`dim <= MAX_SINGLE_MODE_DIM`). */
  fun bosonicAnnihilationMatrix(dimension: Int): QftResult<ComplexMatrix> {
    if (dimension < 2 || dimension > MAX_SINGLE_MODE_DIM) {
      return QftResult.Err(QftFailure.ModeLimitExceeded("Single-mode bosonic dimension must be in 2..$MAX_SINGLE_MODE_DIM, got $dimension"))
    }
    val rows = Array(dimension) { r ->
      Array(dimension) { c ->
        if (c == r + 1) Complex(sqrt(c.toDouble()), 0.0) else Complex.ZERO
      }
    }
    return QftResult.Ok(ComplexMatrix.fromRows(rows))
  }

  /** Verifies truncated bosonic commutation relation `[a, a†] = I` on interior states `< dim - 1`. */
  fun verifyBosonicCommutation(dimension: Int, tol: Double = 1e-12): QftResult<AlgebraCheckResult> {
    val aRes = bosonicAnnihilationMatrix(dimension)
    if (aRes is QftResult.Err) return aRes
    val a = (aRes as QftResult.Ok).value
    val aDag = a.adjoint()
    val comm = (a * aDag) - (aDag * a)
    var maxIntErr = 0.0
    for (r in 0 until dimension) {
      for (c in 0 until dimension) {
        if (r == dimension - 1 && c == dimension - 1) continue
        val expected = if (r == c) 1.0 else 0.0
        maxIntErr = maxOf(maxIntErr, (comm[r, c] - expected).abs())
      }
    }
    val boundaryErr = (comm[dimension - 1, dimension - 1] - 1.0).abs()
    return QftResult.Ok(
      AlgebraCheckResult(
        tier = QftModelTier.CANONICAL_QUANTIZATION_BOUNDED,
        isFermionic = false,
        maxInteriorError = maxIntErr,
        truncationBoundaryError = boundaryErr,
        isValid = maxIntErr <= tol,
        scopeNote = "Truncated Fock space artifact: [a, a†]_{d-1,d-1} = -(d-1) at top cutoff state; exact on interior states 0..d-2.",
      ),
    )
  }

  fun bosonicFockState(occupations: IntArray, coefficient: Complex = Complex.ONE): QftResult<BosonicFockState> {
    if (occupations.isEmpty() || occupations.size > MAX_BOSONIC_MODES) {
      return QftResult.Err(QftFailure.ModeLimitExceeded("Bosonic Fock state capped at 1..$MAX_BOSONIC_MODES modes"))
    }
    if (occupations.any { it < 0 || it > MAX_OCCUPATION_PER_MODE }) {
      return QftResult.Err(QftFailure.ModeLimitExceeded("Occupation per mode must be in 0..$MAX_OCCUPATION_PER_MODE"))
    }
    if (!coefficient.isFinite) return QftResult.Err(QftFailure.InvalidInput("Coefficient must be finite"))
    return QftResult.Ok(BosonicFockState(occupations.size, occupations.copyOf(), coefficient))
  }

  /** Applies `a†_m` to a [BosonicFockState]: `a†_m |…, n_m, …⟩ = √(n_m + 1) |…, n_m + 1, …⟩`. */
  fun createBoson(state: BosonicFockState, mode: Int): QftResult<BosonicFockState> {
    if (mode !in 0 until state.numModes) return QftResult.Err(QftFailure.InvalidInput("Mode $mode out of range"))
    val occ = state.copyOccupations()
    if (occ[mode] >= MAX_OCCUPATION_PER_MODE) {
      return QftResult.Err(QftFailure.ModeLimitExceeded("Bosonic occupation cap $MAX_OCCUPATION_PER_MODE reached on mode $mode"))
    }
    val factor = sqrt((occ[mode] + 1).toDouble())
    occ[mode]++
    return QftResult.Ok(BosonicFockState(state.numModes, occ, state.coefficient * factor))
  }

  /** Applies `a_m` to a [BosonicFockState]: `a_m |…, n_m, …⟩ = √n_m |…, n_m - 1, …⟩`. */
  fun annihilateBoson(state: BosonicFockState, mode: Int): QftResult<BosonicFockState> {
    if (mode !in 0 until state.numModes) return QftResult.Err(QftFailure.InvalidInput("Mode $mode out of range"))
    val occ = state.copyOccupations()
    if (occ[mode] == 0) return QftResult.Ok(BosonicFockState(state.numModes, occ, Complex.ZERO))
    val factor = sqrt(occ[mode].toDouble())
    occ[mode]--
    return QftResult.Ok(BosonicFockState(state.numModes, occ, state.coefficient * factor))
  }

  /** Computes normal-ordered free bosonic energy `⟨:H:⟩ = Σ_m n_m ω_m`. */
  fun bosonicNormalOrderedEnergy(state: BosonicFockState, modeEnergiesGeV: DoubleArray): QftResult<Double> {
    if (modeEnergiesGeV.size != state.numModes || modeEnergiesGeV.any { !it.isFinite() || it < 0.0 }) {
      return QftResult.Err(QftFailure.InvalidInput("modeEnergiesGeV length must match numModes with finite non-negative entries"))
    }
    var sum = 0.0
    for (m in 0 until state.numModes) sum += state.occupationOf(m) * modeEnergiesGeV[m]
    return QftResult.Ok(sum)
  }

  // ---- Fermionic Jordan–Wigner CAR algebra & bounded Fock states ----

  /** Builds exact Jordan–Wigner fermionic annihilation matrix `c_mode` on `numModes <= MAX_FERMIONIC_MODES`. */
  fun fermionicAnnihilationMatrix(mode: Int, numModes: Int): QftResult<ComplexMatrix> {
    if (numModes < 1 || numModes > MAX_FERMIONIC_MODES) {
      return QftResult.Err(QftFailure.ModeLimitExceeded("Fermionic modes capped at 1..$MAX_FERMIONIC_MODES, got $numModes"))
    }
    if (mode !in 0 until numModes) return QftResult.Err(QftFailure.InvalidInput("Mode $mode out of range 0..${numModes - 1}"))
    val sigmaMinus = ComplexMatrix.fromRows(
      arrayOf(arrayOf(Complex.ZERO, Complex.ONE), arrayOf(Complex.ZERO, Complex.ZERO)),
    )
    var acc = if (mode == 0) sigmaMinus else QuantumOperators.PAULI_Z
    for (k in 1 until numModes) {
      val op = when {
        k < mode -> QuantumOperators.PAULI_Z
        k == mode -> sigmaMinus
        else -> QuantumOperators.PAULI_I
      }
      acc = acc.kronecker(op)
    }
    return QftResult.Ok(acc)
  }

  /** Verifies exact canonical anticommutation relations `{c_i, c_j†} = δ_{ij} I` and `{c_i, c_j} = 0`. */
  fun verifyFermionicCar(numModes: Int, tol: Double = 1e-12): QftResult<AlgebraCheckResult> {
    if (numModes < 1 || numModes > MAX_FERMIONIC_MODES) {
      return QftResult.Err(QftFailure.ModeLimitExceeded("Fermionic modes capped at 1..$MAX_FERMIONIC_MODES"))
    }
    val dim = 1 shl numModes
    val iDim = ComplexMatrix.identity(dim)
    val cOps = Array(numModes) { m -> fermionicAnnihilationMatrix(m, numModes).getOrThrow() }
    val cdOps = Array(numModes) { m -> cOps[m].adjoint() }
    var maxErr = 0.0
    for (i in 0 until numModes) {
      for (j in 0 until numModes) {
        val anti1 = (cOps[i] * cdOps[j]) + (cdOps[j] * cOps[i])
        val target = if (i == j) iDim else ComplexMatrix.zeros(dim, dim)
        maxErr = maxOf(maxErr, (anti1 - target).normFrobenius())
        val anti2 = (cOps[i] * cOps[j]) + (cOps[j] * cOps[i])
        maxErr = maxOf(maxErr, anti2.normFrobenius())
      }
    }
    return QftResult.Ok(
      AlgebraCheckResult(
        tier = QftModelTier.CANONICAL_QUANTIZATION_BOUNDED,
        isFermionic = true,
        maxInteriorError = maxErr,
        truncationBoundaryError = 0.0,
        isValid = maxErr <= tol,
        scopeNote = "Exact Jordan–Wigner CAR algebra on finite ${dim}-dimensional Fock space (no truncation artifact).",
      ),
    )
  }

  fun fermionicFockState(occupations: IntArray, coefficient: Complex = Complex.ONE): QftResult<FermionicFockState> {
    if (occupations.isEmpty() || occupations.size > MAX_FERMIONIC_MODES) {
      return QftResult.Err(QftFailure.ModeLimitExceeded("Fermionic Fock state capped at 1..$MAX_FERMIONIC_MODES modes"))
    }
    if (occupations.any { it != 0 && it != 1 }) {
      return QftResult.Err(QftFailure.PauliExclusionViolation("Fermionic occupations must be 0 or 1"))
    }
    if (!coefficient.isFinite) return QftResult.Err(QftFailure.InvalidInput("Coefficient must be finite"))
    return QftResult.Ok(FermionicFockState(occupations.size, occupations.copyOf(), coefficient))
  }

  /** Applies `c†_m` with Jordan–Wigner phase `(-1)^{Σ_{k<m} n_k}`; returns zero-coefficient state on Pauli exclusion. */
  fun createFermion(state: FermionicFockState, mode: Int): QftResult<FermionicFockState> {
    if (mode !in 0 until state.numModes) return QftResult.Err(QftFailure.InvalidInput("Mode $mode out of range"))
    val occ = state.copyOccupations()
    if (occ[mode] == 1) return QftResult.Ok(FermionicFockState(state.numModes, occ, Complex.ZERO))
    var parity = 0
    for (k in 0 until mode) parity += occ[k]
    val sign = if ((parity and 1) == 0) 1.0 else -1.0
    occ[mode] = 1
    return QftResult.Ok(FermionicFockState(state.numModes, occ, state.coefficient * sign))
  }

  /** Applies `c_m` with Jordan–Wigner phase `(-1)^{Σ_{k<m} n_k}`. */
  fun annihilateFermion(state: FermionicFockState, mode: Int): QftResult<FermionicFockState> {
    if (mode !in 0 until state.numModes) return QftResult.Err(QftFailure.InvalidInput("Mode $mode out of range"))
    val occ = state.copyOccupations()
    if (occ[mode] == 0) return QftResult.Ok(FermionicFockState(state.numModes, occ, Complex.ZERO))
    var parity = 0
    for (k in 0 until mode) parity += occ[k]
    val sign = if ((parity and 1) == 0) 1.0 else -1.0
    occ[mode] = 0
    return QftResult.Ok(FermionicFockState(state.numModes, occ, state.coefficient * sign))
  }

  // ---- Free scalar propagators & Green functions ----

  /** Momentum-space Feynman propagator `D_F(p) = i / (p² - m² + i ε)` in signature `(+,-,-,-)`. */
  fun scalarFeynmanPropagator(
    fourMomentumGeV: FourVector,
    massGeV: Double,
    epsilonGeV2: Double = 1e-9,
  ): QftResult<PropagatorResult> {
    if (!massGeV.isFinite() || massGeV < 0.0 || !epsilonGeV2.isFinite() || epsilonGeV2 <= 0.0) {
      return QftResult.Err(QftFailure.InvalidInput("Require mass >= 0 and epsilon > 0"))
    }
    val denom = Complex(fourMomentumGeV.intervalSquared() - massGeV * massGeV, epsilonGeV2)
    return QftResult.Ok(
      PropagatorResult(
        tier = QftModelTier.FREE_PROPAGATOR,
        kind = "Feynman D_F(p)",
        signature = MetricSignature.TIMELIKE_PLUS,
        value = Complex.I / denom,
        conventionNote = "D_F(p) = i / (p² - m² + iε), signature (+,-,-,-), natural units (GeV⁻²)",
      ),
    )
  }

  /** Momentum-space retarded/advanced scalar Green function `1 / ((p₀ ± iε)² - |p⃗|² - m²)`. */
  fun scalarRetardedAdvancedPropagator(
    fourMomentumGeV: FourVector,
    massGeV: Double,
    retarded: Boolean = true,
    epsilonGeV: Double = 1e-9,
  ): QftResult<PropagatorResult> {
    if (!massGeV.isFinite() || massGeV < 0.0 || !epsilonGeV.isFinite() || epsilonGeV <= 0.0) {
      return QftResult.Err(QftFailure.InvalidInput("Require mass >= 0 and epsilon > 0"))
    }
    val p0Shift = Complex(fourMomentumGeV.x0, if (retarded) epsilonGeV else -epsilonGeV)
    val denom = (p0Shift * p0Shift) - (fourMomentumGeV.spatial.magnitudeSquared() + massGeV * massGeV)
    return QftResult.Ok(
      PropagatorResult(
        tier = QftModelTier.FREE_PROPAGATOR,
        kind = if (retarded) "Retarded D_R(p)" else "Advanced D_A(p)",
        signature = MetricSignature.TIMELIKE_PLUS,
        value = Complex.ONE / denom,
        conventionNote = "D_{R/A}(p) = 1 / ((p₀ ± iε)² - |p⃗|² - m²), natural units (GeV⁻²)",
      ),
    )
  }

  /** Static 3D Yukawa Green function `G_3D(r) = e^{-m r} / (4π r)` satisfying `(-∇² + m²) G = δ³(r)`. */
  fun scalarYukawaGreen3D(massGeV: Double, radiusInvGeV: Double): QftResult<PropagatorResult> {
    if (!massGeV.isFinite() || massGeV < 0.0 || !radiusInvGeV.isFinite() || radiusInvGeV <= 0.0) {
      return QftResult.Err(QftFailure.InvalidInput("Require mass >= 0 and radius > 0"))
    }
    val g = exp(-massGeV * radiusInvGeV) / (4.0 * PI * radiusInvGeV)
    return QftResult.Ok(
      PropagatorResult(
        tier = QftModelTier.FREE_PROPAGATOR,
        kind = "Static 3D Yukawa G_3D(r)",
        signature = MetricSignature.TIMELIKE_PLUS,
        value = Complex(g, 0.0),
        conventionNote = "G_3D(r) = exp(-mr)/(4πr) in natural units (GeV); Coulomb limit 1/(4πr) as m -> 0",
      ),
    )
  }

  /**
   * 4D Euclidean massive scalar propagator `G_E(r) = m K₁(m r) / (4π² r)` reusing EF-2
   * [SpecialFunctions.besselK1]. Approaches `1 / (4π² r²)` in the massless limit `m r -> 0⁺`.
   */
  fun scalarEuclideanPropagator4D(massGeV: Double, euclideanRadiusInvGeV: Double): QftResult<PropagatorResult> {
    if (!massGeV.isFinite() || massGeV < 0.0 || !euclideanRadiusInvGeV.isFinite() || euclideanRadiusInvGeV <= 0.0) {
      return QftResult.Err(QftFailure.InvalidInput("Require mass >= 0 and euclideanRadius > 0"))
    }
    val r = euclideanRadiusInvGeV
    val valReal = if (massGeV == 0.0) {
      1.0 / (4.0 * PI * PI * r * r)
    } else {
      val mr = massGeV * r
      (massGeV * SpecialFunctions.besselK1(mr)) / (4.0 * PI * PI * r)
    }
    return QftResult.Ok(
      PropagatorResult(
        tier = QftModelTier.FREE_PROPAGATOR,
        kind = "4D Euclidean G_E(r)",
        signature = MetricSignature.TIMELIKE_PLUS,
        value = Complex(valReal, 0.0),
        conventionNote = "G_E(r) = m K₁(mr)/(4π²r) via SpecialFunctions.besselK1; natural units (GeV²)",
      ),
    )
  }

  // ---- Tree-level φ⁴ amplitude, dimensional analysis & introductory 1-loop beta benchmarks ----

  /** Tree-level 2→2 scalar `φ⁴` scattering amplitude `M = -λ` and identical-particle CM cross section. */
  fun phi4TreeLevelScattering(
    couplingLambda: Double,
    mandelstamSGeV2: Double,
    scalarMassGeV: Double = 0.0,
  ): QftResult<Phi4ScatteringResult> {
    if (!couplingLambda.isFinite() || !mandelstamSGeV2.isFinite() || !scalarMassGeV.isFinite() || scalarMassGeV < 0.0) {
      return QftResult.Err(QftFailure.InvalidInput("Coupling, s, and mass >= 0 must be finite"))
    }
    val threshold = 4.0 * scalarMassGeV * scalarMassGeV
    if (mandelstamSGeV2 <= threshold) {
      return QftResult.Err(QftFailure.OutOfValidityDomain("Require s > 4m² ($threshold GeV²) for elastic 2->2 scattering"))
    }
    val mAmp = Complex(-couplingLambda, 0.0)
    val dSigma = (couplingLambda * couplingLambda) / (64.0 * PI * PI * mandelstamSGeV2)
    // Identical final-state bosons -> symmetry factor 1/2 over 4π sr -> λ² / (32π s)
    val totalSigma = (couplingLambda * couplingLambda) / (32.0 * PI * mandelstamSGeV2)
    return QftResult.Ok(
      Phi4ScatteringResult(
        tier = QftModelTier.TREE_LEVEL_INTRO,
        couplingLambda = couplingLambda,
        mandelstamSGeV2 = mandelstamSGeV2,
        invariantAmplitudeM = mAmp,
        differentialCrossSectionInvGeV2 = dSigma,
        totalCrossSectionInvGeV2 = totalSigma,
        totalCrossSectionMb = totalSigma * INV_GEV2_TO_MB,
        scopeNote = "Lowest-order (tree-level) φ⁴ scattering for identical real scalars; no loop corrections or running coupling",
      ),
    )
  }

  /** Introductory mass-dimension power counting in `d` spacetime dimensions (`[φ]=(d-2)/2`, `[ψ]=(d-1)/2`, `[A]=(d-2)/2`). */
  fun operatorMassDimension(
    spacetimeDimensionD: Int,
    numScalars: Int,
    numFermions: Int,
    numGaugeFields: Int,
    numDerivatives: Int = 0,
  ): QftResult<DimensionalAnalysisResult> {
    if (spacetimeDimensionD < 2 || numScalars < 0 || numFermions < 0 || numGaugeFields < 0 || numDerivatives < 0) {
      return QftResult.Err(QftFailure.InvalidInput("Require d >= 2 and non-negative field/derivative counts"))
    }
    val d = spacetimeDimensionD.toDouble()
    val dPhi = 0.5 * (d - 2.0)
    val dPsi = 0.5 * (d - 1.0)
    val dA = 0.5 * (d - 2.0)
    val opDim = numScalars * dPhi + numFermions * dPsi + numGaugeFields * dA + numDerivatives.toDouble()
    val couplingDim = d - opDim
    val cls = when {
      couplingDim > 1e-12 -> "Super-renormalizable ([g] > 0)"
      abs(couplingDim) <= 1e-12 -> "Marginal / renormalizable by power counting ([g] = 0)"
      else -> "Non-renormalizable / EFT irrelevant operator ([g] < 0)"
    }
    val label = "φ^$numScalars ψ^$numFermions A^$numGaugeFields ∂^$numDerivatives"
    return QftResult.Ok(
      DimensionalAnalysisResult(
        tier = QftModelTier.DIMENSIONAL_ANALYSIS_INTRO,
        spacetimeDimensionD = spacetimeDimensionD,
        scalarFieldDimension = dPhi,
        fermionFieldDimension = dPsi,
        gaugeFieldDimension = dA,
        interactionLabel = label,
        couplingMassDimension = couplingDim,
        renormalizabilityClass = cls,
        scopeNote = "Introductory power counting only; does NOT prove all-order renormalizability or perform loop renormalization",
      ),
    )
  }

  /** Textbook 1-loop QED beta-function benchmark `β(e) = e³ / (12π²)` (single Dirac fermion of charge 1). */
  fun qedOneLoopBetaBenchmark(couplingE: Double): QftResult<Double> {
    if (!couplingE.isFinite() || couplingE < 0.0) {
      return QftResult.Err(QftFailure.InvalidInput("couplingE must be finite and >= 0"))
    }
    return QftResult.Ok((couplingE * couplingE * couplingE) / (12.0 * PI * PI))
  }

  /** Textbook 1-loop `φ⁴` beta-function benchmark `β(λ) = 3 λ² / (16π²)`. */
  fun phi4OneLoopBetaBenchmark(couplingLambda: Double): QftResult<Double> {
    if (!couplingLambda.isFinite() || couplingLambda < 0.0) {
      return QftResult.Err(QftFailure.InvalidInput("couplingLambda must be finite and >= 0"))
    }
    return QftResult.Ok((3.0 * couplingLambda * couplingLambda) / (16.0 * PI * PI))
  }

  // ---- Local abelian U(1) gauge symmetry covariance check ----

  /**
   * Verifies local abelian `U(1)` gauge covariance `D'_μ φ' = e^{i q α} D_μ φ` and kinetic
   * invariance `|D'_μ φ'|² = |D_μ φ|²` under:
   * `φ' = e^{i q α} φ`, `A'_μ = A_μ - ∂_μ α`, `D_μ = ∂_μ + i q A_μ`.
   */
  fun verifyAbelianU1GaugeCovariance(
    chargeQ: Double,
    phi: Complex,
    partialPhi: Array<Complex>,
    gaugePotentialA: FourVector,
    gaugePhaseAlpha: Double,
    partialAlpha: FourVector,
    tol: Double = 1e-12,
  ): QftResult<GaugeSymmetryCheckResult> {
    if (partialPhi.size != 4 || !chargeQ.isFinite() || !phi.isFinite || !gaugePhaseAlpha.isFinite() ||
      partialPhi.any { !it.isFinite }
    ) {
      return QftResult.Err(QftFailure.InvalidInput("Require finite parameters and 4-component partialPhi"))
    }
    val phase = Complex(cos(chargeQ * gaugePhaseAlpha), sin(chargeQ * gaugePhaseAlpha))
    val aArr = gaugePotentialA.toDoubleArray()
    val daArr = partialAlpha.toDoubleArray()
    val phiPrime = phase * phi
    val dOriginal = Array(4) { mu -> partialPhi[mu] + Complex(0.0, chargeQ * aArr[mu]) * phi }
    val dTransformed = Array(4) { mu ->
      // ∂_μ (e^{i q α} φ) = e^{i q α} (∂_μ φ + i q (∂_μ α) φ)
      val dPhiPrime = phase * (partialPhi[mu] + Complex(0.0, chargeQ * daArr[mu]) * phi)
      val aPrime = aArr[mu] - daArr[mu]
      dPhiPrime + Complex(0.0, chargeQ * aPrime) * phiPrime
    }
    var errSq = 0.0
    var kinOrig = 0.0
    var kinTrans = 0.0
    val eta = MetricSignature.TIMELIKE_PLUS.diag
    for (mu in 0..3) {
      errSq += (dTransformed[mu] - (phase * dOriginal[mu])).absSquared()
      kinOrig += eta[mu] * dOriginal[mu].absSquared()
      kinTrans += eta[mu] * dTransformed[mu].absSquared()
    }
    val covErr = sqrt(errSq)
    val lagErr = abs(kinTrans - kinOrig)
    return QftResult.Ok(
      GaugeSymmetryCheckResult(
        tier = QftModelTier.SYMMETRY_AND_GAUGE_INTRO,
        originalCovariantDerivative = dOriginal,
        transformedCovariantDerivative = dTransformed,
        covarianceErrorNorm = covErr,
        lagrangianInvarianceError = lagErr,
        isGaugeCovariant = covErr <= tol && lagErr <= tol,
        scopeNote = "Abelian U(1) local gauge covariance demo; non-Abelian SU(N) Yang–Mills and QCD are deferred",
      ),
    )
  }
}
