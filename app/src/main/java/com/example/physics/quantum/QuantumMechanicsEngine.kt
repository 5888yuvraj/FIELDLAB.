package com.example.physics.quantum

import com.example.physics.foundations.ComplexBiCgStab
import com.example.physics.foundations.ComplexCsrMatrix
import com.example.physics.foundations.ComplexLaResult
import com.example.physics.foundations.ComplexMatrix
import com.example.physics.foundations.ComplexMatrixOps
import com.example.physics.foundations.ComplexSparseTriplet
import com.example.physics.foundations.Grid2D
import com.example.physics.foundations.HermitianEigenSolver
import com.example.physics.foundations.IterativeSolverConfig
import com.example.physics.foundations.PhysicalConstants
import com.example.physics.foundations.QuantumOperators
import com.example.physics.foundations.Schrodinger2DSolution
import com.example.physics.foundations.Schrodinger2DSolver
import com.example.physics.foundations.SparseResult
import com.example.physics.foundations.SparseTriplet
import com.example.physics.foundations.SpecialFunctions
import com.example.physics.foundations.Subsystem
import com.example.physics.math.Complex
import com.example.physics.math.DenseMatrix
import com.example.physics.math.EigenResult
import com.example.physics.math.LinearAlgebraResult
import com.example.physics.math.ScalarRootConfig
import com.example.physics.math.ScalarRootFinder
import com.example.physics.math.ScalarRootResult
import com.example.physics.math.SymmetricEigenConfig
import com.example.physics.math.SymmetricEigenSolver
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.cosh
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sinh
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * Pure Kotlin/JVM quantum mechanics engine grounded in authoritative Branch Q groups:
 * - **`Q-C`** (`Q26–Q40`, partial bridge: de Broglie, photoelectric, uncertainty, Born rule)
 * - **`Q-D`** (`Q41–Q60`: wavefunctions, 1D Schrödinger, wells/barriers/tunnelling, harmonic
 *   oscillator, angular momentum/spin, addition, perturbation theory)
 * - **`Q-E`** (`Q61–Q75`, partial: identical particles, entanglement, density matrices, 1D
 *   scattering, Fermi's golden rule, Rabi oscillations, phenomenological `T1/T2` decoherence).
 *
 * **Reuse & boundaries:**
 * - Reuses EF-2 [SymmetricEigenSolver], [SpecialFunctions.normalizedHermiteFunction],
 *   [PhysicalConstants], [ScalarRootFinder.brent], EF-4 [ComplexMatrix], [ComplexMatrixOps],
 *   [HermitianEigenSolver], [QuantumOperators], and EF-5 [ComplexCsrMatrix], [ComplexBiCgStab],
 *   [Schrodinger2DSolver].
 * - Stationary 1D finite-difference eigenproblems are explicitly bounded to
 *   `maxOrder <= 256` (default) / `512` (hard cap of [SymmetricEigenSolver]); no general large
 *   sparse eigensolver is claimed.
 * - Hydrogen atom central-potential solutions remain in EF-13 `AtomicPhysicsEngine` (`Q-B`).
 */
object QuantumMechanicsEngine {
  /** Default practical order cap for 1D stationary finite-difference eigensolves. */
  const val DEFAULT_MAX_STATIONARY_ORDER: Int = SymmetricEigenSolver.DEFAULT_MAX_MATRIX_ORDER

  /** Hard order cap matching audited EF-2 [SymmetricEigenSolver.HARD_MAX_MATRIX_ORDER]. */
  const val HARD_MAX_STATIONARY_ORDER: Int = SymmetricEigenSolver.HARD_MAX_MATRIX_ORDER

  private const val INV_LN2 = 1.4426950408889634

  // -------------------------------------------------------------------------
  // Q-C Bridge: Matter Waves & Photoelectric Effect
  // -------------------------------------------------------------------------

  /** De Broglie wavelength `λ = h / p` for positive momentum magnitude `p`. */
  fun deBroglieWavelengthM(momentumKgMps: Double): QuantumResult<Double> {
    if (!momentumKgMps.isFinite() || momentumKgMps <= 0.0) {
      return QuantumResult.Err(QuantumFailure.InvalidInput("momentumKgMps must be finite and > 0"))
    }
    return QuantumResult.Ok(PhysicalConstants.PLANCK_CONSTANT_H / momentumKgMps)
  }

  /** Photoelectric maximum kinetic energy `K_max = h ν - φ` (0 if below threshold). */
  fun photoelectricMaxKineticEnergyJ(frequencyHz: Double, workFunctionJ: Double): QuantumResult<Double> {
    if (!frequencyHz.isFinite() || frequencyHz <= 0.0 || !workFunctionJ.isFinite() || workFunctionJ < 0.0) {
      return QuantumResult.Err(QuantumFailure.InvalidInput("Require frequencyHz > 0 and workFunctionJ >= 0"))
    }
    val k = PhysicalConstants.PLANCK_CONSTANT_H * frequencyHz - workFunctionJ
    return QuantumResult.Ok(max(0.0, k))
  }

  // -------------------------------------------------------------------------
  // Q-D Analytical 1D Benchmarks: Infinite Well, Harmonic Oscillator, Finite Well, Barriers
  // -------------------------------------------------------------------------

  /** Exact 1D infinite square-well eigenvalue `E_n = n² π² ℏ² / (2 m L²)` (`n >= 1`). */
  fun infiniteWellLevel(
    n: Int,
    widthM: Double,
    massKg: Double = PhysicalConstants.ELECTRON_MASS_KG,
    hbar: Double = PhysicalConstants.REDUCED_PLANCK_HBAR,
  ): QuantumResult<BoundEnergyLevelResult> {
    if (n < 1 || !widthM.isFinite() || widthM <= 0.0 || !massKg.isFinite() || massKg <= 0.0 || !hbar.isFinite() || hbar <= 0.0) {
      return QuantumResult.Err(QuantumFailure.InvalidInput("Require n >= 1 and finite positive widthM, massKg, hbar"))
    }
    val eJ = (n.toDouble() * n.toDouble() * PI * PI * hbar * hbar) / (2.0 * massKg * widthM * widthM)
    return QuantumResult.Ok(
      BoundEnergyLevelResult(
        modelTier = QuantumModelTier.ANALYTICAL_EXACT,
        quantumNumber = n,
        energyJ = eJ,
        energyEv = eJ / PhysicalConstants.ELECTRON_VOLT_IN_JOULES,
        scopeNote = "Exact 1D infinite square well on [0, L] with ψ(0)=ψ(L)=0",
      ),
    )
  }

  /** Normalized infinite-well eigenfunction `ψ_n(x) = √(2/L) sin(n π x / L)` on `[0, L]`. */
  fun infiniteWellWavefunction(n: Int, xM: Double, widthM: Double): QuantumResult<Double> {
    if (n < 1 || !xM.isFinite() || !widthM.isFinite() || widthM <= 0.0) {
      return QuantumResult.Err(QuantumFailure.InvalidInput("Require n >= 1, finite xM, and widthM > 0"))
    }
    if (xM <= 0.0 || xM >= widthM) return QuantumResult.Ok(0.0)
    return QuantumResult.Ok(sqrt(2.0 / widthM) * sin(n.toDouble() * PI * xM / widthM))
  }

  /** Exact 1D quantum harmonic oscillator energy `E_n = ℏ ω (n + 1/2)` (`n >= 0`). */
  fun harmonicOscillatorLevel(
    n: Int,
    omegaRadPerS: Double,
    hbar: Double = PhysicalConstants.REDUCED_PLANCK_HBAR,
  ): QuantumResult<BoundEnergyLevelResult> {
    if (n < 0 || !omegaRadPerS.isFinite() || omegaRadPerS <= 0.0 || !hbar.isFinite() || hbar <= 0.0) {
      return QuantumResult.Err(QuantumFailure.InvalidInput("Require n >= 0 and finite positive omegaRadPerS, hbar"))
    }
    val eJ = hbar * omegaRadPerS * (n.toDouble() + 0.5)
    return QuantumResult.Ok(
      BoundEnergyLevelResult(
        modelTier = QuantumModelTier.ANALYTICAL_EXACT,
        quantumNumber = n,
        energyJ = eJ,
        energyEv = eJ / PhysicalConstants.ELECTRON_VOLT_IN_JOULES,
        scopeNote = "Exact 1D quantum harmonic oscillator V(x) = ½ m ω² x²",
      ),
    )
  }

  /**
   * Normalized 1D harmonic-oscillator eigenfunction `ψ_n(x)` reusing overflow-safe EF-2
   * [SpecialFunctions.normalizedHermiteFunction].
   */
  fun harmonicOscillatorWavefunction(
    n: Int,
    xM: Double,
    omegaRadPerS: Double,
    massKg: Double = PhysicalConstants.ELECTRON_MASS_KG,
    hbar: Double = PhysicalConstants.REDUCED_PLANCK_HBAR,
  ): QuantumResult<Double> {
    if (n < 0 || !xM.isFinite() || !omegaRadPerS.isFinite() || omegaRadPerS <= 0.0 ||
      !massKg.isFinite() || massKg <= 0.0 || !hbar.isFinite() || hbar <= 0.0
    ) {
      return QuantumResult.Err(QuantumFailure.InvalidInput("Require n >= 0, finite xM, and positive omega, mass, hbar"))
    }
    val x0 = sqrt(hbar / (massKg * omegaRadPerS))
    val xi = xM / x0
    return QuantumResult.Ok(SpecialFunctions.normalizedHermiteFunction(n, xi) / sqrt(x0))
  }

  /**
   * Solves exact bound-state energies (`-V0 < E < 0`) of a symmetric 1D finite square well of
   * width [widthM] and depth [depthJ] via [ScalarRootFinder.brent].
   */
  fun solveFiniteWellBoundStates(
    widthM: Double,
    depthJ: Double,
    massKg: Double = PhysicalConstants.ELECTRON_MASS_KG,
    hbar: Double = PhysicalConstants.REDUCED_PLANCK_HBAR,
  ): QuantumResult<FiniteWellSpectrumResult> {
    if (!widthM.isFinite() || widthM <= 0.0 || !depthJ.isFinite() || depthJ <= 0.0 ||
      !massKg.isFinite() || massKg <= 0.0 || !hbar.isFinite() || hbar <= 0.0
    ) {
      return QuantumResult.Err(QuantumFailure.InvalidInput("Require finite positive widthM, depthJ, massKg, hbar"))
    }
    val a = 0.5 * widthM
    val z0 = a * sqrt(2.0 * massKg * depthJ) / hbar
    val energies = mutableListOf<Double>()
    val parities = mutableListOf<Boolean>()
    val eps = 1e-12
    val cfg = ScalarRootConfig(xAbsTol = 1e-13, xRelTol = 1e-12)

    val numBranches = (z0 / (0.5 * PI)).toInt() + 1
    for (b in 0 until numBranches) {
      val lo = (b * 0.5 * PI) + eps
      val hi = minOf(z0 - eps, (b + 1) * 0.5 * PI - eps)
      if (lo >= hi) continue
      val isEven = (b % 2 == 0)
      val f: (Double) -> Double = if (isEven) {
        { z -> z * tan(z) - sqrt(max(0.0, z0 * z0 - z * z)) }
      } else {
        { z -> -z / tan(z) - sqrt(max(0.0, z0 * z0 - z * z)) }
      }
      val res = ScalarRootFinder.brent(f, lo, hi, cfg)
      if (res is ScalarRootResult.Ok) {
        val z = res.value.candidate.x
        val eBindAboveBottom = (hbar * hbar * z * z) / (2.0 * massKg * a * a)
        energies.add(eBindAboveBottom - depthJ)
        parities.add(isEven)
      }
    }
    return QuantumResult.Ok(
      FiniteWellSpectrumResult(
        modelTier = QuantumModelTier.ANALYTICAL_EXACT,
        dimensionlessStrengthZ0 = z0,
        energiesJ = energies.toDoubleArray(),
        parities = parities.toBooleanArray(),
        scopeNote = "Exact symmetric 1D finite well (-V0 < E < 0) via transcendental Brent root-finding",
      ),
    )
  }

  /**
   * Exact 1D rectangular potential barrier scattering & tunnelling (`V = V0` on `[0, widthM]`).
   * Handles `E < V0` (tunnelling), `E == V0` (exact limit), and `E > V0` (above-barrier transmission).
   */
  fun barrier1DScattering(
    energyJ: Double,
    barrierHeightJ: Double,
    barrierWidthM: Double,
    massKg: Double = PhysicalConstants.ELECTRON_MASS_KG,
    hbar: Double = PhysicalConstants.REDUCED_PLANCK_HBAR,
  ): QuantumResult<Scattering1DResult> {
    if (!energyJ.isFinite() || energyJ <= 0.0 || !barrierHeightJ.isFinite() || barrierHeightJ < 0.0 ||
      !barrierWidthM.isFinite() || barrierWidthM < 0.0 || !massKg.isFinite() || massKg <= 0.0 ||
      !hbar.isFinite() || hbar <= 0.0
    ) {
      return QuantumResult.Err(QuantumFailure.InvalidInput("Require E > 0, V0 >= 0, width >= 0, mass > 0, hbar > 0"))
    }
    if (barrierHeightJ == 0.0 || barrierWidthM == 0.0) {
      return QuantumResult.Ok(
        Scattering1DResult(QuantumModelTier.ANALYTICAL_EXACT, energyJ, barrierHeightJ, 1.0, 0.0, 0.0, false, null, "Free propagation limit"),
      )
    }
    val diff = abs(energyJ - barrierHeightJ)
    val tCoeff: Double
    val kappa: Double?
    val isTunneling: Boolean
    if (diff <= 1e-12 * barrierHeightJ) {
      isTunneling = false
      kappa = null
      val k = sqrt(2.0 * massKg * barrierHeightJ) / hbar
      val ka = k * barrierWidthM
      tCoeff = 1.0 / (1.0 + 0.25 * ka * ka)
    } else if (energyJ < barrierHeightJ) {
      isTunneling = true
      val k2 = sqrt(2.0 * massKg * (barrierHeightJ - energyJ)) / hbar
      kappa = k2
      val ka = k2 * barrierWidthM
      val pre = (barrierHeightJ * barrierHeightJ) / (4.0 * energyJ * (barrierHeightJ - energyJ))
      tCoeff = if (ka > 350.0) {
        // Asymptotic overflow-safe form: 1 / (pre * (e^ka / 2)^2) = 4 e^(-2ka) / pre
        (4.0 / pre) * exp(-2.0 * ka)
      } else {
        val sh = sinh(ka)
        1.0 / (1.0 + pre * sh * sh)
      }
    } else {
      isTunneling = false
      kappa = null
      val k2 = sqrt(2.0 * massKg * (energyJ - barrierHeightJ)) / hbar
      val s = sin(k2 * barrierWidthM)
      val pre = (barrierHeightJ * barrierHeightJ) / (4.0 * energyJ * (energyJ - barrierHeightJ))
      tCoeff = 1.0 / (1.0 + pre * s * s)
    }
    val tClamped = tCoeff.coerceIn(0.0, 1.0)
    val rClamped = (1.0 - tClamped).coerceIn(0.0, 1.0)
    return QuantumResult.Ok(
      Scattering1DResult(
        modelTier = QuantumModelTier.ANALYTICAL_EXACT,
        energyJ = energyJ,
        barrierHeightJ = barrierHeightJ,
        transmissionCoefficient = tClamped,
        reflectionCoefficient = rClamped,
        conservationError = abs((tClamped + rClamped) - 1.0),
        isTunnelingRegime = isTunneling,
        evanescentDecayPerM = kappa,
        scopeNote = "Exact 1D rectangular potential barrier scattering",
      ),
    )
  }

  /** Exact 1D potential step scattering (`V = 0` for `x < 0`, `V = V0` for `x >= 0`). */
  fun stepPotential1DScattering(
    energyJ: Double,
    stepHeightJ: Double,
  ): QuantumResult<Scattering1DResult> {
    if (!energyJ.isFinite() || energyJ <= 0.0 || !stepHeightJ.isFinite() || stepHeightJ < 0.0) {
      return QuantumResult.Err(QuantumFailure.InvalidInput("Require finite E > 0 and V0 >= 0"))
    }
    if (energyJ <= stepHeightJ) {
      return QuantumResult.Ok(
        Scattering1DResult(QuantumModelTier.ANALYTICAL_EXACT, energyJ, stepHeightJ, 0.0, 1.0, 0.0, true, null, "Total reflection at potential step (E <= V0)"),
      )
    }
    val ratio = sqrt((energyJ - stepHeightJ) / energyJ)
    val t = (4.0 * ratio) / ((1.0 + ratio) * (1.0 + ratio))
    val r = 1.0 - t
    return QuantumResult.Ok(
      Scattering1DResult(QuantumModelTier.ANALYTICAL_EXACT, energyJ, stepHeightJ, t, r, abs((t + r) - 1.0), false, null, "Exact 1D potential step transmission (E > V0)"),
    )
  }

  // -------------------------------------------------------------------------
  // Q-D Numerical 1D Stationary Schrödinger Solver (Dense SymmetricEigenSolver)
  // -------------------------------------------------------------------------

  /**
   * Solves the 1D time-independent Schrödinger equation `[-ℏ²/(2m) d²/dx² + V(x)] ψ = E ψ`
   * using second-order central finite differences and EF-2 [SymmetricEigenSolver].
   *
   * **Complexity & bounds:** `O(N³)` dense Jacobi eigensolve where `N` is the number of active
   * interior nodes (`numGridPoints - 2` for Dirichlet, `numGridPoints` for periodic). Explicitly
   * bounded to `N <= maxOrder` (default 256, hard cap 512).
   */
  fun solveStationary1D(
    xMinM: Double,
    xMaxM: Double,
    numGridPoints: Int,
    massKg: Double,
    potential: (xM: Double) -> Double,
    boundaryCondition: QuantumBoundaryCondition1D = QuantumBoundaryCondition1D.DIRICHLET_ZERO,
    numStates: Int = 5,
    hbar: Double = PhysicalConstants.REDUCED_PLANCK_HBAR,
    maxOrder: Int = DEFAULT_MAX_STATIONARY_ORDER,
  ): QuantumResult<StationarySchrodinger1DResult> {
    if (!xMinM.isFinite() || !xMaxM.isFinite() || xMaxM <= xMinM) {
      return QuantumResult.Err(QuantumFailure.InvalidInput("Require finite xMinM < xMaxM"))
    }
    if (!massKg.isFinite() || massKg <= 0.0 || !hbar.isFinite() || hbar <= 0.0) {
      return QuantumResult.Err(QuantumFailure.InvalidInput("Require finite positive massKg and hbar"))
    }
    if (numGridPoints < 5 || numStates < 1) {
      return QuantumResult.Err(QuantumFailure.InvalidInput("Require numGridPoints >= 5 and numStates >= 1"))
    }
    if (maxOrder !in 1..HARD_MAX_STATIONARY_ORDER) {
      return QuantumResult.Err(QuantumFailure.LimitExceeded("maxOrder must be in 1..$HARD_MAX_STATIONARY_ORDER"))
    }
    val n = when (boundaryCondition) {
      QuantumBoundaryCondition1D.DIRICHLET_ZERO -> numGridPoints - 2
      QuantumBoundaryCondition1D.PERIODIC -> numGridPoints
    }
    if (n > maxOrder) {
      return QuantumResult.Err(
        QuantumFailure.LimitExceeded("Active FD matrix order $n exceeds maxOrder=$maxOrder (dense SymmetricEigenSolver bound)"),
      )
    }
    val dx = when (boundaryCondition) {
      QuantumBoundaryCondition1D.DIRICHLET_ZERO -> (xMaxM - xMinM) / (numGridPoints - 1).toDouble()
      QuantumBoundaryCondition1D.PERIODIC -> (xMaxM - xMinM) / numGridPoints.toDouble()
    }
    val xActive = DoubleArray(n) { i ->
      if (boundaryCondition == QuantumBoundaryCondition1D.DIRICHLET_ZERO) xMinM + (i + 1) * dx else xMinM + i * dx
    }
    val vActive = DoubleArray(n) { i ->
      val v = potential(xActive[i])
      if (!v.isFinite()) return QuantumResult.Err(QuantumFailure.InvalidInput("Non-finite potential at x=${xActive[i]}"))
      v
    }
    val kin = (hbar * hbar) / (2.0 * massKg * dx * dx)
    val rowMajor = DoubleArray(n * n)
    for (i in 0 until n) {
      rowMajor[i * n + i] = 2.0 * kin + vActive[i]
      if (i > 0) {
        rowMajor[i * n + (i - 1)] = -kin
        rowMajor[(i - 1) * n + i] = -kin
      }
    }
    if (boundaryCondition == QuantumBoundaryCondition1D.PERIODIC) {
      rowMajor[0 * n + (n - 1)] = -kin
      rowMajor[(n - 1) * n + 0] = -kin
    }
    val hMat = when (val mRes = DenseMatrix.fromRowMajor(n, n, rowMajor)) {
      is LinearAlgebraResult.Ok -> mRes.value
      is LinearAlgebraResult.Err -> return QuantumResult.Err(QuantumFailure.SolverFailure("Hamiltonian matrix build failed: ${mRes.failure}"))
    }
    val cfg = SymmetricEigenConfig(maxMatrixOrder = maxOrder)
    val eig = when (val r = SymmetricEigenSolver.solve(hMat, cfg)) {
      is EigenResult.Ok -> r.value
      is EigenResult.Err -> return QuantumResult.Err(QuantumFailure.SolverFailure("SymmetricEigenSolver failed: ${r.failure}"))
    }
    val allVals = eig.copyEigenvalues()
    val kCount = minOf(numStates, n)
    val selVals = allVals.copyOf(kCount)
    val invSqrtDx = 1.0 / sqrt(dx)

    // Compute residual, normalization, and orthogonality diagnostics
    var frobH2 = 0.0
    for (v in rowMajor) frobH2 += v * v
    val frobH = max(1e-300, sqrt(frobH2))
    val eigFuncs = Array(kCount) { k ->
      val vec = eig.copyEigenvector(k)
      DoubleArray(n) { i -> vec[i] * invSqrtDx }
    }
    var maxResRel = 0.0
    var maxNormErr = 0.0
    for (k in 0 until kCount) {
      val v = eig.copyEigenvector(k)
      val lam = selVals[k]
      var res2 = 0.0
      var normInt = 0.0
      for (i in 0 until n) {
        var hv = rowMajor[i * n + i] * v[i]
        if (i > 0) hv += rowMajor[i * n + (i - 1)] * v[i - 1]
        if (i < n - 1) hv += rowMajor[i * n + (i + 1)] * v[i + 1]
        if (boundaryCondition == QuantumBoundaryCondition1D.PERIODIC) {
          if (i == 0) hv += rowMajor[0 * n + (n - 1)] * v[n - 1]
          if (i == n - 1) hv += rowMajor[(n - 1) * n + 0] * v[0]
        }
        val d = hv - lam * v[i]
        res2 += d * d
        normInt += eigFuncs[k][i] * eigFuncs[k][i] * dx
      }
      maxResRel = max(maxResRel, sqrt(res2) / frobH)
      maxNormErr = max(maxNormErr, abs(normInt - 1.0))
    }
    var maxOrthoErr = 0.0
    for (j in 0 until kCount) {
      for (k in j + 1 until kCount) {
        var overlap = 0.0
        for (i in 0 until n) overlap += eigFuncs[j][i] * eigFuncs[k][i] * dx
        maxOrthoErr = max(maxOrthoErr, abs(overlap))
      }
    }
    return QuantumResult.Ok(
      StationarySchrodinger1DResult(
        modelTier = QuantumModelTier.NUMERICAL_FD_1D,
        boundaryCondition = boundaryCondition,
        xMinM = xMinM,
        xMaxM = xMaxM,
        dxM = dx,
        matrixOrder = n,
        xGrid = xActive,
        potentialGrid = vActive,
        eigenvaluesJ = selVals,
        eigenfunctions = eigFuncs,
        maxResidualRelative = maxResRel,
        maxNormError = maxNormErr,
        maxOrthogonalityError = maxOrthoErr,
        scopeNote = "2nd-order central FD (O(dx^2)) with dense SymmetricEigenSolver; bounded to N <= $maxOrder",
      ),
    )
  }

  // -------------------------------------------------------------------------
  // Q-D Wave Packets, Probability Current & Unitary Time Evolution
  // -------------------------------------------------------------------------

  /** Normalized 1D Gaussian wave packet `ψ(x) = (2π σ²)^{-1/4} exp(-(x-x0)²/(4σ²) + i k0 x)`. */
  fun gaussianWavePacket1D(xM: Double, x0M: Double, sigmaXM: Double, k0PerM: Double): Complex {
    val norm = (2.0 * PI * sigmaXM * sigmaXM).pow(-0.25)
    val dx = xM - x0M
    val env = norm * exp(-(dx * dx) / (4.0 * sigmaXM * sigmaXM))
    val phase = k0PerM * xM
    return Complex(env * cos(phase), env * sin(phase))
  }

  /**
   * Computes normalization, `<x>`, `Δx`, `<p>`, `Δp`, Heisenberg product `Δx Δp >= ℏ/2`, and
   * probability current `J(x) = (ℏ/m) Im(ψ* ∂ψ/∂x)` on a uniform 1D grid.
   */
  fun wavePacketDiagnostics1D(
    dxM: Double,
    psi: Array<Complex>,
    massKg: Double,
    hbar: Double = PhysicalConstants.REDUCED_PLANCK_HBAR,
    xMinM: Double = 0.0,
    periodic: Boolean = false,
  ): QuantumResult<WavePacketDiagnostics1D> {
    val n = psi.size
    if (n < 3 || !dxM.isFinite() || dxM <= 0.0 || !massKg.isFinite() || massKg <= 0.0 || !hbar.isFinite() || hbar <= 0.0) {
      return QuantumResult.Err(QuantumFailure.InvalidInput("Require psi.size >= 3 and positive finite dxM, massKg, hbar"))
    }
    var norm2 = 0.0
    var xMeanSum = 0.0
    var x2Sum = 0.0
    var pMeanSum = 0.0
    var p2Sum = 0.0
    val jArr = DoubleArray(n)
    val inv2Dx = 1.0 / (2.0 * dxM)
    val invDx2 = 1.0 / (dxM * dxM)
    for (i in 0 until n) {
      val x = xMinM + i * dxM
      val p = psi[i]
      val prob = p.re * p.re + p.im * p.im
      norm2 += prob * dxM
      xMeanSum += x * prob * dxM
      x2Sum += x * x * prob * dxM

      val pPrev = when {
        i > 0 -> psi[i - 1]
        periodic -> psi[n - 1]
        else -> Complex.ZERO
      }
      val pNext = when {
        i < n - 1 -> psi[i + 1]
        periodic -> psi[0]
        else -> Complex.ZERO
      }
      val dRe = (pNext.re - pPrev.re) * inv2Dx
      val dIm = (pNext.im - pPrev.im) * inv2Dx
      // Im(psi* dpsi/dx) = re * dIm - im * dRe
      val imCurr = p.re * dIm - p.im * dRe
      jArr[i] = (hbar / massKg) * imCurr
      pMeanSum += hbar * imCurr * dxM

      val d2Re = (pNext.re - 2.0 * p.re + pPrev.re) * invDx2
      val d2Im = (pNext.im - 2.0 * p.im + pPrev.im) * invDx2
      // <p^2> = -hbar^2 Re(psi* d2psi/dx2)
      p2Sum += -hbar * hbar * (p.re * d2Re + p.im * d2Im) * dxM
    }
    val invN = if (norm2 > 0.0) 1.0 / norm2 else 0.0
    val xMean = xMeanSum * invN
    val xVar = max(0.0, x2Sum * invN - xMean * xMean)
    val pMean = pMeanSum * invN
    val pVar = max(0.0, p2Sum * invN - pMean * pMean)
    val dxUnc = sqrt(xVar)
    val dpUnc = sqrt(pVar)
    val prod = dxUnc * dpUnc
    val bound = 0.5 * hbar
    return QuantumResult.Ok(
      WavePacketDiagnostics1D(
        normSquared = norm2,
        expectedPositionM = xMean,
        positionUncertaintyM = dxUnc,
        expectedMomentumKgMps = pMean,
        momentumUncertaintyKgMps = dpUnc,
        heisenbergProductJSec = prod,
        heisenbergBoundJSec = bound,
        satisfiesHeisenberg = prod >= bound * (1.0 - 0.02),
        probabilityCurrentData = jArr,
      ),
    )
  }

  /**
   * 1D time-dependent Schrödinger evolution using algebraically unitary Crank–Nicolson,
   * reusing EF-5 [ComplexCsrMatrix] and [ComplexBiCgStab].
   */
  fun evolveWavePacket1DCrankNicolson(
    xMinM: Double,
    xMaxM: Double,
    numGridPoints: Int,
    massKg: Double,
    potential: (xM: Double) -> Double,
    initialPsi: (xM: Double) -> Complex,
    dtS: Double,
    steps: Int,
    boundaryCondition: QuantumBoundaryCondition1D = QuantumBoundaryCondition1D.DIRICHLET_ZERO,
    splitXM: Double? = null,
    hbar: Double = PhysicalConstants.REDUCED_PLANCK_HBAR,
    solverConfig: IterativeSolverConfig = IterativeSolverConfig(absTol = 1e-12, relTol = 1e-11, maxIterations = 2_000),
    unitarityNormTol: Double = 1e-6,
  ): QuantumResult<WavePacketEvolution1DResult> {
    if (!xMinM.isFinite() || !xMaxM.isFinite() || xMaxM <= xMinM || !dtS.isFinite() || dtS <= 0.0 || steps < 1 || numGridPoints < 5) {
      return QuantumResult.Err(QuantumFailure.InvalidInput("Invalid grid, dtS, or steps for 1D Crank–Nicolson"))
    }
    if (!massKg.isFinite() || massKg <= 0.0 || !hbar.isFinite() || hbar <= 0.0) {
      return QuantumResult.Err(QuantumFailure.InvalidInput("massKg and hbar must be finite and > 0"))
    }
    val periodic = boundaryCondition == QuantumBoundaryCondition1D.PERIODIC
    val m = if (periodic) numGridPoints else numGridPoints - 2
    val dx = if (periodic) (xMaxM - xMinM) / numGridPoints.toDouble() else (xMaxM - xMinM) / (numGridPoints - 1).toDouble()
    val kx = (hbar * dtS) / (4.0 * massKg * dx * dx)
    val potScale = dtS / (2.0 * hbar)
    val hkx = (hbar * hbar) / (2.0 * massKg * dx * dx)

    val lhsTriplets = ArrayList<ComplexSparseTriplet>(m * 3)
    val rhsTriplets = ArrayList<ComplexSparseTriplet>(m * 3)
    val xGrid = DoubleArray(m)
    val vGrid = DoubleArray(m)
    val curRe = DoubleArray(m)
    val curIm = DoubleArray(m)
    for (i in 0 until m) {
      val x = if (periodic) xMinM + i * dx else xMinM + (i + 1) * dx
      xGrid[i] = x
      val v = potential(x)
      val psi0 = initialPsi(x)
      if (!v.isFinite() || !psi0.isFinite) {
        return QuantumResult.Err(QuantumFailure.InvalidInput("Non-finite potential or initialPsi at x=$x"))
      }
      vGrid[i] = v
      curRe[i] = psi0.re
      curIm[i] = psi0.im
      val tauDiag = 2.0 * kx + potScale * v
      lhsTriplets.add(ComplexSparseTriplet(i, i, 1.0, tauDiag))
      rhsTriplets.add(ComplexSparseTriplet(i, i, 1.0, -tauDiag))
      if (i > 0) {
        lhsTriplets.add(ComplexSparseTriplet(i, i - 1, 0.0, -kx))
        rhsTriplets.add(ComplexSparseTriplet(i, i - 1, 0.0, kx))
      }
      if (i < m - 1) {
        lhsTriplets.add(ComplexSparseTriplet(i, i + 1, 0.0, -kx))
        rhsTriplets.add(ComplexSparseTriplet(i, i + 1, 0.0, kx))
      }
    }
    if (periodic) {
      lhsTriplets.add(ComplexSparseTriplet(0, m - 1, 0.0, -kx))
      lhsTriplets.add(ComplexSparseTriplet(m - 1, 0, 0.0, -kx))
      rhsTriplets.add(ComplexSparseTriplet(0, m - 1, 0.0, kx))
      rhsTriplets.add(ComplexSparseTriplet(m - 1, 0, 0.0, kx))
    }
    val lhs = when (val r = ComplexCsrMatrix.fromTriplets(m, m, lhsTriplets)) {
      is SparseResult.Ok -> r.value
      is SparseResult.Err -> return QuantumResult.Err(QuantumFailure.SolverFailure("LHS build failed: ${r.failure}"))
    }
    val rhs = when (val r = ComplexCsrMatrix.fromTriplets(m, m, rhsTriplets)) {
      is SparseResult.Ok -> r.value
      is SparseResult.Err -> return QuantumResult.Err(QuantumFailure.SolverFailure("RHS build failed: ${r.failure}"))
    }
    fun normSq(re: DoubleArray, im: DoubleArray): Double {
      var s = 0.0
      for (i in 0 until m) s += re[i] * re[i] + im[i] * im[i]
      return s * dx
    }
    fun expectedEnergy(re: DoubleArray, im: DoubleArray): Double {
      var num = 0.0
      var den = 0.0
      for (i in 0 until m) {
        val prevRe = if (i > 0) re[i - 1] else if (periodic) re[m - 1] else 0.0
        val prevIm = if (i > 0) im[i - 1] else if (periodic) im[m - 1] else 0.0
        val nextRe = if (i < m - 1) re[i + 1] else if (periodic) re[0] else 0.0
        val nextIm = if (i < m - 1) im[i + 1] else if (periodic) im[0] else 0.0
        val hDiag = 2.0 * hkx + vGrid[i]
        val hr = hDiag * re[i] - hkx * (prevRe + nextRe)
        val hi = hDiag * im[i] - hkx * (prevIm + nextIm)
        num += re[i] * hr + im[i] * hi
        den += re[i] * re[i] + im[i] * im[i]
      }
      return if (den == 0.0) 0.0 else num / den
    }
    val initDiag = wavePacketDiagnostics1D(dx, Array(m) { i -> Complex(curRe[i], curIm[i]) }, massKg, hbar, xGrid[0], periodic)
    if (initDiag is QuantumResult.Err) return initDiag
    val n0 = normSq(curRe, curIm)
    val e0 = expectedEnergy(curRe, curIm)
    var rRe = curRe
    var rIm = curIm
    val bRe = DoubleArray(m)
    val bIm = DoubleArray(m)
    var maxDrift = 0.0
    var maxRes = 0.0
    var maxIters = 0
    for (step in 1..steps) {
      rhs.multiplyInto(rRe, rIm, bRe, bIm)
      val res = ComplexBiCgStab.solve(lhs, bRe, bIm, rRe, rIm, solverConfig)
      if (!res.converged) {
        return QuantumResult.Err(QuantumFailure.SolverFailure("Step $step did not converge: ${res.diagnostic}"))
      }
      rRe = res.copySolutionRe()
      rIm = res.copySolutionIm()
      val nCur = normSq(rRe, rIm)
      if (n0 > 0.0) maxDrift = max(maxDrift, abs(nCur - n0) / n0)
      maxRes = max(maxRes, res.relativeResidual)
      maxIters = max(maxIters, res.iterations)
    }
    val finalDiag = wavePacketDiagnostics1D(dx, Array(m) { i -> Complex(rRe[i], rIm[i]) }, massKg, hbar, xGrid[0], periodic)
    if (finalDiag is QuantumResult.Err) return finalDiag
    val nFinal = normSq(rRe, rIm)
    var refl: Double? = null
    var trans: Double? = null
    if (splitXM != null && splitXM.isFinite()) {
      var pL = 0.0
      var pR = 0.0
      for (i in 0 until m) {
        val d = (rRe[i] * rRe[i] + rIm[i] * rIm[i]) * dx
        if (xGrid[i] < splitXM) pL += d else pR += d
      }
      if (nFinal > 0.0) {
        refl = pL / nFinal
        trans = pR / nFinal
      }
    }
    return QuantumResult.Ok(
      WavePacketEvolution1DResult(
        modelTier = QuantumModelTier.NUMERICAL_CRANK_NICOLSON_1D,
        boundaryCondition = boundaryCondition,
        xMinM = xMinM,
        xMaxM = xMaxM,
        dxM = dx,
        dtS = dtS,
        stepsCompleted = steps,
        finalTimeS = steps * dtS,
        xGrid = xGrid,
        finalPsiRe = rRe,
        finalPsiIm = rIm,
        initialNormSquared = n0,
        finalNormSquared = nFinal,
        maxNormDrift = maxDrift,
        initialExpectedEnergyJ = e0,
        finalExpectedEnergyJ = expectedEnergy(rRe, rIm),
        maxSolverResidual = maxRes,
        maxIterationsPerStep = maxIters,
        isUnitaryWithinTolerance = maxDrift <= unitarityNormTol,
        reflectedProbability = refl,
        transmittedProbability = trans,
        initialDiagnostics = (initDiag as QuantumResult.Ok).value,
        finalDiagnostics = (finalDiag as QuantumResult.Ok).value,
        scopeNote = "1D Crank–Nicolson reusing EF-5 ComplexCsrMatrix + ComplexBiCgStab (Dirichlet or Periodic)",
      ),
    )
  }

  /** Thin delegator reusing EF-5 [Schrodinger2DSolver] for 2D wave-packet evolution. */
  fun evolveWavePacket2D(
    grid: Grid2D,
    massKg: Double,
    potential: (x: Double, y: Double) -> Double,
    initialPsi: (x: Double, y: Double) -> Complex,
    dtS: Double,
    steps: Int,
    hbar: Double = PhysicalConstants.REDUCED_PLANCK_HBAR,
  ): SparseResult<Schrodinger2DSolution> = Schrodinger2DSolver.solve(grid, massKg, potential, initialPsi, dtS, steps, hbar)

  // -------------------------------------------------------------------------
  // Q-D Angular Momentum, Spin, Operators & Uncertainty Relations
  // -------------------------------------------------------------------------

  /**
   * Builds exact angular-momentum / spin matrices `(J_x, J_y, J_z, J_+, J_-, J²)` in the `|j, m⟩`
   * basis (`m = +j, j-1, ..., -j`). Set `hbar = 1.0` for dimensionless spin operators.
   */
  fun angularMomentumOperators(j: Double, hbar: Double = 1.0): QuantumResult<AngularMomentumOperators> {
    if (!j.isFinite() || j < 0.0 || !hbar.isFinite() || hbar <= 0.0) {
      return QuantumResult.Err(QuantumFailure.InvalidInput("Require finite j >= 0 and hbar > 0"))
    }
    val twoJ = kotlin.math.round(2.0 * j).toInt()
    if (abs(2.0 * j - twoJ) > 1e-9) {
      return QuantumResult.Err(QuantumFailure.InvalidInput("j must be an integer or half-integer, got $j"))
    }
    val dim = twoJ + 1
    if (dim > 128) {
      return QuantumResult.Err(QuantumFailure.LimitExceeded("Dimension $dim exceeds practical limit 128"))
    }
    val jzArr = Array(dim) { Array(dim) { Complex.ZERO } }
    val jpArr = Array(dim) { Array(dim) { Complex.ZERO } }
    val jmArr = Array(dim) { Array(dim) { Complex.ZERO } }
    for (r in 0 until dim) {
      val m = j - r.toDouble()
      jzArr[r][r] = Complex(hbar * m, 0.0)
      if (r > 0) {
        val mLow = j - r.toDouble()
        val coeff = hbar * sqrt(max(0.0, j * (j + 1.0) - mLow * (mLow + 1.0)))
        jpArr[r - 1][r] = Complex(coeff, 0.0)
        jmArr[r][r - 1] = Complex(coeff, 0.0)
      }
    }
    val jz = ComplexMatrix.fromRows(jzArr)
    val jp = ComplexMatrix.fromRows(jpArr)
    val jm = ComplexMatrix.fromRows(jmArr)
    val jx = (jp + jm).scale(0.5)
    val jy = (jp - jm).scale(Complex(0.0, -0.5))
    val j2 = jx * jx + jy * jy + jz * jz
    return QuantumResult.Ok(AngularMomentumOperators(j, dim, jx, jy, jz, jp, jm, j2))
  }

  /** Coupled singlet/triplet basis for two spin-1/2 particles (`|↑↑⟩, |↑↓⟩, |↓↑⟩, |↓↓⟩`). */
  fun twoSpinHalfCoupledBasis(): TwoSpinHalfCoupledBasis {
    val invSqrt2 = 1.0 / sqrt(2.0)
    val s1x = QuantumOperators.tensorProduct(listOf(QuantumOperators.PAULI_X.scale(0.5), QuantumOperators.PAULI_I))
    val s2x = QuantumOperators.tensorProduct(listOf(QuantumOperators.PAULI_I, QuantumOperators.PAULI_X.scale(0.5)))
    val s1y = QuantumOperators.tensorProduct(listOf(QuantumOperators.PAULI_Y.scale(0.5), QuantumOperators.PAULI_I))
    val s2y = QuantumOperators.tensorProduct(listOf(QuantumOperators.PAULI_I, QuantumOperators.PAULI_Y.scale(0.5)))
    val s1z = QuantumOperators.tensorProduct(listOf(QuantumOperators.PAULI_Z.scale(0.5), QuantumOperators.PAULI_I))
    val s2z = QuantumOperators.tensorProduct(listOf(QuantumOperators.PAULI_I, QuantumOperators.PAULI_Z.scale(0.5)))
    val sx = s1x + s2x
    val sy = s1y + s2y
    val sz = s1z + s2z
    val s2 = sx * sx + sy * sy + sz * sz
    return TwoSpinHalfCoupledBasis(
      singletVec = arrayOf(Complex.ZERO, Complex(invSqrt2, 0.0), Complex(-invSqrt2, 0.0), Complex.ZERO),
      tripletPlusVec = arrayOf(Complex.ONE, Complex.ZERO, Complex.ZERO, Complex.ZERO),
      tripletZeroVec = arrayOf(Complex.ZERO, Complex(invSqrt2, 0.0), Complex(invSqrt2, 0.0), Complex.ZERO),
      tripletMinusVec = arrayOf(Complex.ZERO, Complex.ZERO, Complex.ZERO, Complex.ONE),
      totalSpinSquared = s2,
    )
  }

  /** Computes `⟨O⟩`, `σ_O`, and Born-rule measurement outcome probabilities for Hermitian [operator]. */
  fun measureObservable(state: Array<Complex>, operator: ComplexMatrix): QuantumResult<ObservableMeasurementResult> {
    if (!operator.isSquare || operator.rows != state.size) {
      return QuantumResult.Err(QuantumFailure.InvalidInput("Operator size must match state dimension"))
    }
    if (!operator.isHermitian()) {
      return QuantumResult.Err(QuantumFailure.NotHermitian("Observable must be Hermitian"))
    }
    val psi = try {
      ComplexMatrixOps.normalizeState(state)
    } catch (e: IllegalArgumentException) {
      return QuantumResult.Err(QuantumFailure.InvalidInput(e.message ?: "Invalid state"))
    }
    val expVal = ComplexMatrixOps.expectationValue(psi, operator).re
    val expSq = ComplexMatrixOps.expectationValue(psi, operator * operator).re
    val variance = max(0.0, expSq - expVal * expVal)
    val eig = when (val r = HermitianEigenSolver.solve(operator)) {
      is ComplexLaResult.Ok -> r.value
      is ComplexLaResult.Err -> return QuantumResult.Err(QuantumFailure.SolverFailure("Eigensolve failed: ${r.failure}"))
    }
    val outcomes = ArrayList<MeasurementOutcome>(eig.size)
    for (k in 0 until eig.size) {
      val v = eig.copyEigenvector(k)
      val amp = ComplexMatrixOps.innerProduct(v, psi)
      outcomes.add(MeasurementOutcome(eig.eigenvalueAt(k), amp.re * amp.re + amp.im * amp.im))
    }
    return QuantumResult.Ok(ObservableMeasurementResult(expVal, variance, sqrt(variance), outcomes))
  }

  /** Verifies generalized Robertson uncertainty inequality `σ_A σ_B >= ½ |⟨[A, B]⟩|`. */
  fun robertsonUncertainty(
    state: Array<Complex>,
    opA: ComplexMatrix,
    opB: ComplexMatrix,
  ): QuantumResult<RobertsonUncertaintyResult> {
    val mA = measureObservable(state, opA)
    val mB = measureObservable(state, opB)
    if (mA is QuantumResult.Err) return mA
    if (mB is QuantumResult.Err) return mB
    val psi = ComplexMatrixOps.normalizeState(state)
    val comm = ComplexMatrixOps.commutator(opA, opB)
    val bound = 0.5 * ComplexMatrixOps.expectationValue(psi, comm).abs()
    val sA = (mA as QuantumResult.Ok).value.uncertainty
    val sB = (mB as QuantumResult.Ok).value.uncertainty
    val prod = sA * sB
    return QuantumResult.Ok(RobertsonUncertaintyResult(sA, sB, prod, bound, prod >= bound - 1e-12 * max(1.0, bound)))
  }

  // -------------------------------------------------------------------------
  // Q-E Composite Systems, Density Matrices, Entanglement & Identical Particles
  // -------------------------------------------------------------------------

  /** Builds pure-state density matrix `ρ = |ψ⟩⟨ψ|` for normalized [psi]. */
  fun densityMatrixFromPureState(psi: Array<Complex>): QuantumResult<ComplexMatrix> {
    val norm = try {
      ComplexMatrixOps.normalizeState(psi)
    } catch (e: IllegalArgumentException) {
      return QuantumResult.Err(QuantumFailure.InvalidInput(e.message ?: "Invalid state"))
    }
    val n = norm.size
    val rows = Array(n) { r -> Array(n) { c -> norm[r] * norm[c].conj() } }
    return QuantumResult.Ok(ComplexMatrix.fromRows(rows))
  }

  /** Validates density matrix and computes von Neumann entropy `S(ρ) = -Tr(ρ ln ρ)`. */
  fun analyzeDensityMatrix(rho: ComplexMatrix, tol: Double = 1e-9): QuantumResult<DensityMatrixAnalysisResult> {
    val chk = QuantumOperators.checkDensityMatrix(rho, tol)
    if (!chk.isValid) {
      return QuantumResult.Err(QuantumFailure.InvalidInput("Invalid density matrix: ${chk.reason}"))
    }
    val eig = when (val r = HermitianEigenSolver.solve(rho, hermAbsTol = tol, hermRelTol = tol)) {
      is ComplexLaResult.Ok -> r.value
      is ComplexLaResult.Err -> return QuantumResult.Err(QuantumFailure.SolverFailure("Eigensolve failed: ${r.failure}"))
    }
    var sNats = 0.0
    for (i in 0 until eig.size) {
      val lam = eig.eigenvalueAt(i)
      if (lam > 1e-15) sNats -= lam * ln(lam)
    }
    return QuantumResult.Ok(
      DensityMatrixAnalysisResult(
        check = chk,
        vonNeumannEntropyNats = sNats,
        vonNeumannEntropyBits = sNats * INV_LN2,
        isPure = abs(chk.purity - 1.0) <= max(1e-8, tol * 10.0),
      ),
    )
  }

  /**
   * Computes partial traces, reduced purities, entanglement entropy, and exact Wootters
   * concurrence (for 2-qubit `dimA = dimB = 2`) for a bipartite density matrix `ρ_AB`.
   */
  fun bipartiteEntanglementDiagnostics(
    rhoAB: ComplexMatrix,
    dimA: Int,
    dimB: Int,
    tol: Double = 1e-9,
  ): QuantumResult<BipartiteEntanglementResult> {
    if (dimA < 2 || dimB < 2 || !rhoAB.isSquare || rhoAB.rows != dimA * dimB) {
      return QuantumResult.Err(QuantumFailure.InvalidInput("Require dimA, dimB >= 2 and square rhoAB of order dimA*dimB"))
    }
    val abCheck = QuantumOperators.checkDensityMatrix(rhoAB, tol)
    if (!abCheck.isValid) {
      return QuantumResult.Err(QuantumFailure.InvalidInput("Invalid bipartite density matrix: ${abCheck.reason}"))
    }
    val rhoA = rhoAB.partialTrace(dimA, dimB, Subsystem.B)
    val rhoB = rhoAB.partialTrace(dimA, dimB, Subsystem.A)
    val aAn = analyzeDensityMatrix(rhoA, tol)
    if (aAn is QuantumResult.Err) return aAn
    val aRes = (aAn as QuantumResult.Ok).value
    val pA = aRes.check.purity
    val pB = QuantumOperators.purity(rhoB)
    val concurrence = if (dimA == 2 && dimB == 2) computeTwoQubitConcurrence(rhoAB) else null
    val maxEntropy = ln(minOf(dimA, dimB).toDouble())
    val maxEnt = abs(aRes.vonNeumannEntropyNats - maxEntropy) <= 1e-4 && abs(abCheck.purity - 1.0) <= 1e-4
    return QuantumResult.Ok(
      BipartiteEntanglementResult(
        dimA = dimA,
        dimB = dimB,
        rhoA = rhoA,
        rhoB = rhoB,
        purityA = pA,
        purityB = pB,
        entanglementEntropyNats = aRes.vonNeumannEntropyNats,
        entanglementEntropyBits = aRes.vonNeumannEntropyBits,
        concurrenceTwoQubit = concurrence,
        isMaximallyEntangledEstimate = maxEnt,
        scopeNote = if (concurrence != null) {
          "Exact Wootters concurrence for 2-qubit state; entanglement entropy exact for pure bipartite states"
        } else {
          "Reduced von Neumann entropy (exact entanglement measure for pure bipartite states only)"
        },
      ),
    )
  }

  private fun computeTwoQubitConcurrence(rho: ComplexMatrix): Double? {
    val sySy = QuantumOperators.tensorProduct(listOf(QuantumOperators.PAULI_Y, QuantumOperators.PAULI_Y))
    val rhoTilde = sySy * rho.conjugate() * sySy
    val prod = rho * rhoTilde
    // Build Hermitian square-root proxy for PSD rho: R = sqrt(sqrt(rho) rhoTilde sqrt(rho))
    val eigRho = when (val r = HermitianEigenSolver.solve(rho)) {
      is ComplexLaResult.Ok -> r.value
      is ComplexLaResult.Err -> return null
    }
    val sqrtDiag = Array(4) { i -> Complex(sqrt(max(0.0, eigRho.eigenvalueAt(i))), 0.0) }
    val v = eigRho.copyEigenvectors()
    val sqrtRho = v * ComplexMatrix.diagonal(sqrtDiag) * v.adjoint()
    val mMat = sqrtRho * rhoTilde * sqrtRho
    val eigM = when (val r = HermitianEigenSolver.solve(mMat, hermAbsTol = 1e-8, hermRelTol = 1e-8)) {
      is ComplexLaResult.Ok -> r.value
      is ComplexLaResult.Err -> return null
    }
    // Eigenvalues sorted ascending -> sqrt in descending order
    val l1 = sqrt(max(0.0, eigM.eigenvalueAt(3)))
    val l2 = sqrt(max(0.0, eigM.eigenvalueAt(2)))
    val l3 = sqrt(max(0.0, eigM.eigenvalueAt(1)))
    val l4 = sqrt(max(0.0, eigM.eigenvalueAt(0)))
    return max(0.0, l1 - l2 - l3 - l4).coerceIn(0.0, 1.0)
  }

  /**
   * Builds normalized symmetric (boson) or antisymmetric (fermion) two-particle state from
   * single-particle states `|a⟩` and `|b⟩`. Returns error for identical fermions (Pauli exclusion).
   */
  fun symmetrizeTwoParticleState(
    psiA: Array<Complex>,
    psiB: Array<Complex>,
    isBoson: Boolean,
  ): QuantumResult<Array<Complex>> {
    if (psiA.isEmpty() || psiA.size != psiB.size) {
      return QuantumResult.Err(QuantumFailure.InvalidInput("Single-particle states must be non-empty and equal length"))
    }
    val d = psiA.size
    val sign = if (isBoson) 1.0 else -1.0
    val out = Array(d * d) { idx ->
      val i = idx / d
      val j = idx % d
      psiA[i] * psiB[j] + (psiB[i] * psiA[j]).times(sign)
    }
    val nrm = ComplexMatrixOps.stateNorm(out)
    if (nrm < 1e-12) {
      return QuantumResult.Err(
        QuantumFailure.OutOfValidityDomain("Pauli exclusion: antisymmetric state vanishes for identical fermion states"),
      )
    }
    return QuantumResult.Ok(Array(out.size) { k -> Complex(out[k].re / nrm, out[k].im / nrm) })
  }

  // -------------------------------------------------------------------------
  // Q-D / Q-E Perturbation Theory, Transitions, Rabi & Decoherence
  // -------------------------------------------------------------------------

  /** Non-degenerate 1st- and 2nd-order time-independent perturbation theory for eigenstate [targetIndex]. */
  fun nonDegeneratePerturbation(
    unperturbedEnergiesJ: DoubleArray,
    unperturbedBasis: ComplexMatrix,
    perturbationV: ComplexMatrix,
    targetIndex: Int,
  ): QuantumResult<NonDegeneratePerturbationResult> {
    val n = unperturbedEnergiesJ.size
    if (n < 2 || !unperturbedBasis.isSquare || unperturbedBasis.rows != n || !perturbationV.isSquare || perturbationV.rows != n) {
      return QuantumResult.Err(QuantumFailure.InvalidInput("Require matching square matrices of order >= 2"))
    }
    if (targetIndex !in 0 until n) {
      return QuantumResult.Err(QuantumFailure.InvalidInput("targetIndex out of bounds"))
    }
    if (!perturbationV.isHermitian()) {
      return QuantumResult.Err(QuantumFailure.NotHermitian("Perturbation V must be Hermitian"))
    }
    val e0 = unperturbedEnergiesJ[targetIndex]
    val psi0 = unperturbedBasis.copyColumn(targetIndex)
    val e1 = ComplexMatrixOps.expectationValue(psi0, perturbationV).re
    var e2 = 0.0
    var minDenom = Double.POSITIVE_INFINITY
    var maxRatio = 0.0
    val psi1 = psi0.copyOf()
    for (k in 0 until n) {
      if (k == targetIndex) continue
      val denom = e0 - unperturbedEnergiesJ[k]
      minDenom = minOf(minDenom, abs(denom))
      if (abs(denom) <= 1e-14 * max(1.0, abs(e0))) {
        return QuantumResult.Err(QuantumFailure.OutOfValidityDomain("Degenerate/near-degenerate level $k with target $targetIndex"))
      }
      val psiK = unperturbedBasis.copyColumn(k)
      val vK0 = ComplexMatrixOps.innerProduct(psiK, perturbationV.multiplyVector(psi0))
      val absSq = vK0.re * vK0.re + vK0.im * vK0.im
      e2 += absSq / denom
      val ratio = vK0.abs() / abs(denom)
      maxRatio = max(maxRatio, ratio)
      val coeff = vK0 / Complex(denom, 0.0)
      for (i in 0 until n) psi1[i] = psi1[i] + coeff * psiK[i]
    }
    val normPsi1 = ComplexMatrixOps.normalizeState(psi1)
    val valid = maxRatio < 0.2
    return QuantumResult.Ok(
      NonDegeneratePerturbationResult(
        modelTier = QuantumModelTier.PERTURBATION_APPROX,
        targetIndex = targetIndex,
        unperturbedEnergyJ = e0,
        firstOrderShiftJ = e1,
        secondOrderShiftJ = e2,
        perturbedEnergyJ = e0 + e1 + e2,
        firstOrderState = normPsi1,
        minEnergyDenominatorJ = minDenom,
        perturbationValid = valid,
        scopeNote = if (valid) "Non-degenerate Rayleigh–Schrödinger 1st/2nd-order perturbation" else "Warning: |V_k0 / ΔE| >= 0.2; perturbation series may not converge",
      ),
    )
  }

  /** First-order degenerate perturbation theory: diagonalizes `V` within the degenerate subspace. */
  fun degenerateFirstOrderPerturbation(subspaceV: ComplexMatrix): QuantumResult<Pair<DoubleArray, ComplexMatrix>> {
    if (!subspaceV.isSquare || !subspaceV.isHermitian()) {
      return QuantumResult.Err(QuantumFailure.NotHermitian("Subspace perturbation matrix must be square and Hermitian"))
    }
    return when (val r = HermitianEigenSolver.solve(subspaceV)) {
      is ComplexLaResult.Ok -> QuantumResult.Ok(r.value.copyEigenvalues() to r.value.copyEigenvectors())
      is ComplexLaResult.Err -> QuantumResult.Err(QuantumFailure.SolverFailure("Eigensolve failed: ${r.failure}"))
    }
  }

  /** Fermi's golden rule transition rate `Γ = (2π / ℏ) |V_{fi}|² ρ(E_f)`. */
  fun fermiGoldenRuleRate(
    matrixElementMagnitudeJ: Double,
    densityOfFinalStatesPerJ: Double,
    hbar: Double = PhysicalConstants.REDUCED_PLANCK_HBAR,
  ): QuantumResult<Double> {
    if (!matrixElementMagnitudeJ.isFinite() || matrixElementMagnitudeJ < 0.0 ||
      !densityOfFinalStatesPerJ.isFinite() || densityOfFinalStatesPerJ < 0.0 || !hbar.isFinite() || hbar <= 0.0
    ) {
      return QuantumResult.Err(QuantumFailure.InvalidInput("Require non-negative matrix element/DOS and hbar > 0"))
    }
    return QuantumResult.Ok((2.0 * PI / hbar) * matrixElementMagnitudeJ * matrixElementMagnitudeJ * densityOfFinalStatesPerJ)
  }

  /** Exact two-level Rabi oscillation population under constant detuning `Δ` and Rabi frequency `Ω`. */
  fun rabiOscillationTwoLevel(
    detuningRadPerS: Double,
    rabiFreqRadPerS: Double,
    timeS: Double,
  ): QuantumResult<RabiOscillationResult> {
    if (!detuningRadPerS.isFinite() || !rabiFreqRadPerS.isFinite() || !timeS.isFinite()) {
      return QuantumResult.Err(QuantumFailure.InvalidInput("Inputs must be finite"))
    }
    val omegaEff = sqrt(rabiFreqRadPerS * rabiFreqRadPerS + detuningRadPerS * detuningRadPerS)
    val p2 = if (omegaEff == 0.0) {
      0.0
    } else {
      val s = sin(0.5 * omegaEff * timeS)
      val ratio = rabiFreqRadPerS / omegaEff
      (ratio * ratio * s * s).coerceIn(0.0, 1.0)
    }
    return QuantumResult.Ok(
      RabiOscillationResult(
        modelTier = QuantumModelTier.ANALYTICAL_EXACT,
        generalizedRabiFreqRadPerS = omegaEff,
        excitedPopulation = p2,
        groundPopulation = 1.0 - p2,
        scopeNote = "Exact two-level Rabi formula in rotating-wave approximation (zero decay)",
      ),
    )
  }

  /**
   * Phenomenological Markovian `T1/T2` relaxation channel for a single qubit (`2×2` density matrix)
   * decaying toward ground state `|0⟩⟨0|`. Enforces physical positivity condition `T2 <= 2 T1`.
   */
  fun applyQubitDecoherenceT1T2(
    rho2x2: ComplexMatrix,
    timeS: Double,
    t1S: Double,
    t2S: Double,
  ): QuantumResult<ComplexMatrix> {
    if (rho2x2.rows != 2 || rho2x2.cols != 2 || !timeS.isFinite() || timeS < 0.0 ||
      !t1S.isFinite() || t1S <= 0.0 || !t2S.isFinite() || t2S <= 0.0
    ) {
      return QuantumResult.Err(QuantumFailure.InvalidInput("Require 2x2 density matrix, timeS >= 0, and T1, T2 > 0"))
    }
    if (t2S > 2.0 * t1S + 1e-12 * t1S) {
      return QuantumResult.Err(QuantumFailure.OutOfValidityDomain("Complete positivity requires T2 <= 2*T1"))
    }
    val chk = QuantumOperators.checkDensityMatrix(rho2x2, 1e-8)
    if (!chk.isValid) return QuantumResult.Err(QuantumFailure.InvalidInput("Invalid density matrix: ${chk.reason}"))
    val e1 = exp(-timeS / t1S)
    val e2 = exp(-timeS / t2S)
    val r11 = rho2x2[1, 1].re * e1
    val r00 = 1.0 - r11
    val r01 = rho2x2[0, 1].times(e2)
    val r10 = rho2x2[1, 0].times(e2)
    return QuantumResult.Ok(
      ComplexMatrix.fromRows(arrayOf(arrayOf(Complex(r00, 0.0), r01), arrayOf(r10, Complex(r11, 0.0)))),
    )
  }
}
