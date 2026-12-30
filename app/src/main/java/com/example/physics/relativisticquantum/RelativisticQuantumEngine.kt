package com.example.physics.relativisticquantum

import com.example.physics.foundations.ComplexMatrix
import com.example.physics.foundations.ComplexMatrixExponential
import com.example.physics.foundations.FourMomentum
import com.example.physics.foundations.FourVector
import com.example.physics.foundations.LorentzBoost
import com.example.physics.foundations.MetricSignature
import com.example.physics.foundations.PhysicalConstants
import com.example.physics.foundations.QuantumOperators
import com.example.physics.math.Complex
import com.example.physics.math.Vec3
import kotlin.math.abs
import kotlin.math.cosh
import kotlin.math.hypot
import kotlin.math.sinh
import kotlin.math.sqrt

/**
 * Pure Kotlin/JVM relativistic wave-mechanics engine (`Q-J`, `Q136–Q138`:
 * "Relativistic quantum mechanics, Klein–Gordon and Dirac equations").
 *
 * **Conventions (fixed across engine):**
 * - Metric signature: `η = diag(+1, -1, -1, -1)` (matching EF-5/EF-13 [MetricSignature.TIMELIKE_PLUS]).
 * - Units: coherent SI (`c`, `ℏ`, `m_e`, `α` from EF-2 [PhysicalConstants]).
 * - Four-momentum: `p^μ = (E/c, p_x, p_y, p_z)`, covariant `p_μ = (E/c, -p_x, -p_y, -p_z)`.
 * - Feynman slash: `p_slash = p_μ γ^μ = (E/c) γ⁰ - p·γ`.
 * - Dirac spinor normalization: `u† u = v† v = 2 E`, `ū u = +2 m c²`, `v̄ v = -2 m c²` (in energy units).
 * - Clearly distinct from full multi-particle QFT: negative-frequency solutions are flagged as
 *   antiparticle / hole branches rather than negative-probability single-particle states.
 */
object RelativisticQuantumEngine {
  private val C = PhysicalConstants.SPEED_OF_LIGHT_C
  private val HBAR = PhysicalConstants.REDUCED_PLANCK_HBAR
  private val EV_J = PhysicalConstants.ELECTRON_VOLT_IN_JOULES
  private val ALPHA = PhysicalConstants.FINE_STRUCTURE_ALPHA

  private val SIGMA_X = QuantumOperators.PAULI_X
  private val SIGMA_Y = QuantumOperators.PAULI_Y
  private val SIGMA_Z = QuantumOperators.PAULI_Z
  private val I2 = ComplexMatrix.identity(2)
  private val Z2 = ComplexMatrix.zeros(2, 2)

  /** Unitary change-of-basis matrix transforming `DIRAC_STANDARD` → `WEYL_CHIRAL` (`γ_W = S γ_D S†`). */
  val DIRAC_TO_WEYL_MATRIX: ComplexMatrix by lazy {
    val s = 1.0 / sqrt(2.0)
    block2x2(I2, I2.scale(-1.0), I2, I2).scale(s)
  }

  private val DIRAC_GAMMAS: GammaMatrixSet by lazy {
    val g0 = block2x2(I2, Z2, Z2, I2.scale(-1.0))
    val g1 = block2x2(Z2, SIGMA_X, SIGMA_X.scale(-1.0), Z2)
    val g2 = block2x2(Z2, SIGMA_Y, SIGMA_Y.scale(-1.0), Z2)
    val g3 = block2x2(Z2, SIGMA_Z, SIGMA_Z.scale(-1.0), Z2)
    val g5 = (g0 * g1 * g2 * g3).scale(Complex.I)
    GammaMatrixSet(GammaRepresentation.DIRAC_STANDARD, MetricSignature.TIMELIKE_PLUS, g0, g1, g2, g3, g5)
  }

  private val WEYL_GAMMAS: GammaMatrixSet by lazy {
    val g0 = block2x2(Z2, I2, I2, Z2)
    val g1 = block2x2(Z2, SIGMA_X, SIGMA_X.scale(-1.0), Z2)
    val g2 = block2x2(Z2, SIGMA_Y, SIGMA_Y.scale(-1.0), Z2)
    val g3 = block2x2(Z2, SIGMA_Z, SIGMA_Z.scale(-1.0), Z2)
    val g5 = (g0 * g1 * g2 * g3).scale(Complex.I)
    GammaMatrixSet(GammaRepresentation.WEYL_CHIRAL, MetricSignature.TIMELIKE_PLUS, g0, g1, g2, g3, g5)
  }

  /** Returns the 4×4 gamma matrix set for [representation]. */
  fun gammaMatrices(representation: GammaRepresentation = GammaRepresentation.DIRAC_STANDARD): GammaMatrixSet =
    when (representation) {
      GammaRepresentation.DIRAC_STANDARD -> DIRAC_GAMMAS
      GammaRepresentation.WEYL_CHIRAL -> WEYL_GAMMAS
    }

  /** Returns the Dirac `α_i = γ⁰ γⁱ` velocity operator matrix (`i in 1..3`). */
  fun alphaMatrix(i: Int, representation: GammaRepresentation = GammaRepresentation.DIRAC_STANDARD): RelativisticResult<ComplexMatrix> {
    if (i !in 1..3) return RelativisticResult.Err(RelativisticFailure.InvalidInput("i must be in 1..3, got $i"))
    val gs = gammaMatrices(representation)
    return RelativisticResult.Ok(gs.gamma0 * gs.gamma(i))
  }

  /** Returns the Lorentz spin generator `σ^{μν} = (i/2)[γ^μ, γ^ν]`. */
  fun spinTensorSigma(
    mu: Int,
    nu: Int,
    representation: GammaRepresentation = GammaRepresentation.DIRAC_STANDARD,
  ): RelativisticResult<ComplexMatrix> {
    if (mu !in 0..3 || nu !in 0..3) return RelativisticResult.Err(RelativisticFailure.InvalidInput("mu, nu must be in 0..3"))
    val gs = gammaMatrices(representation)
    val gMu = gs.gamma(mu)
    val gNu = gs.gamma(nu)
    val comm = (gMu * gNu) - (gNu * gMu)
    return RelativisticResult.Ok(comm.scale(Complex(0.0, 0.5)))
  }

  /** Builds the Feynman slash matrix `p_slash = p_μ γ^μ = p⁰ γ⁰ - p¹ γ¹ - p² γ² - p³ γ³`. */
  fun feynmanSlash(
    fourVector: FourVector,
    representation: GammaRepresentation = GammaRepresentation.DIRAC_STANDARD,
  ): ComplexMatrix {
    val gs = gammaMatrices(representation)
    return gs.gamma0.scale(fourVector.x0) -
      gs.gamma1.scale(fourVector.x1) -
      gs.gamma2.scale(fourVector.x2) -
      gs.gamma3.scale(fourVector.x3)
  }

  /** Verifies Clifford algebra `{γ^μ, γ^ν} = 2 η^{μν} I_4`, Hermiticity, and `γ⁵` identities. */
  fun verifyCliffordAlgebra(
    representation: GammaRepresentation = GammaRepresentation.DIRAC_STANDARD,
    tol: Double = 1e-12,
  ): CliffordAlgebraCheck {
    val gs = gammaMatrices(representation)
    val eta = MetricSignature.TIMELIKE_PLUS.diag
    val i4 = ComplexMatrix.identity(4)
    var maxAntiErr = 0.0
    for (mu in 0..3) {
      for (nu in 0..3) {
        val gMu = gs.gamma(mu)
        val gNu = gs.gamma(nu)
        val anti = (gMu * gNu) + (gNu * gMu)
        val target = if (mu == nu) i4.scale(2.0 * eta[mu]) else ComplexMatrix.zeros(4, 4)
        maxAntiErr = maxOf(maxAntiErr, (anti - target).normFrobenius())
      }
    }
    var maxHermErr = (gs.gamma0.adjoint() - gs.gamma0).normFrobenius()
    for (i in 1..3) {
      maxHermErr = maxOf(maxHermErr, (gs.gamma(i).adjoint() + gs.gamma(i)).normFrobenius())
    }
    val g5SqErr = ((gs.gamma5 * gs.gamma5) - i4).normFrobenius()
    var g5AntiErr = 0.0
    for (mu in 0..3) {
      val gMu = gs.gamma(mu)
      g5AntiErr = maxOf(g5AntiErr, ((gs.gamma5 * gMu) + (gMu * gs.gamma5)).normFrobenius())
    }
    val ok = maxAntiErr <= tol && maxHermErr <= tol && g5SqErr <= tol && g5AntiErr <= tol
    return CliffordAlgebraCheck(
      tier = RelativisticModelTier.COVARIANT_ALGEBRA,
      representation = representation,
      maxAnticommutatorError = maxAntiErr,
      maxHermiticityError = maxHermErr,
      gamma5SquareError = g5SqErr,
      gamma5MaxAnticommutatorError = g5AntiErr,
      isValid = ok,
    )
  }

  /**
   * Free Klein–Gordon plane-wave dispersion, PDE residual `(□ + (mc/ℏ)²)φ = 0`, and conserved
   * 4-current density `j^μ = (iℏ / (2m))(φ* ∂^μ φ - φ ∂^μ φ*)` (scaled in units where `|A|²` is density).
   */
  fun kleinGordonPlaneWave(
    massKg: Double,
    momentumKgMps: Vec3,
    positiveFrequencyBranch: Boolean = true,
    amplitudeMagnitude: Double = 1.0,
  ): RelativisticResult<KgPlaneWaveResult> {
    if (!massKg.isFinite() || massKg < 0.0 || !momentumKgMps.isFinite() ||
      !amplitudeMagnitude.isFinite() || amplitudeMagnitude < 0.0
    ) {
      return RelativisticResult.Err(RelativisticFailure.InvalidInput("Require finite mass >= 0, finite momentum, finite amplitude >= 0"))
    }
    val pMag = momentumKgMps.magnitude()
    val mc = massKg * C
    val eAbs = hypot(mc, pMag) * C
    val signedE = if (positiveFrequencyBranch) eAbs else -eAbs
    val omega = signedE / HBAR
    val p4 = FourVector(signedE / C, momentumKgMps.x, momentumKgMps.y, momentumKgMps.z)
    val k0 = omega / C
    val k2 = momentumKgMps.magnitudeSquared() / (HBAR * HBAR)
    // (-k_μ k^μ + (mc/ℏ)²) = (-(k0^2 - k^2) + (mc/ℏ)^2)
    val invScale = maxOf(1.0, k0 * k0 + k2 + (mc / HBAR) * (mc / HBAR))
    val residual = abs(-(k0 * k0 - k2) + (mc / HBAR) * (mc / HBAR)) / invScale
    val vg = if (eAbs == 0.0) 0.0 else (pMag * C * C) / eAbs
    val vp = if (pMag == 0.0) Double.POSITIVE_INFINITY else eAbs / pMag
    // Covariant current density j^μ = (|A|² / (m c²)) · p^μ · c  -> dimensionless charge density sign tracks E/mc²
    val amp2 = amplitudeMagnitude * amplitudeMagnitude
    val jScale = if (massKg > 0.0) amp2 / (massKg * C) else amp2
    val j4 = FourVector(jScale * p4.x0, jScale * p4.x1, jScale * p4.x2, jScale * p4.x3)
    val note = if (positiveFrequencyBranch) {
      "Positive-frequency scalar branch (j^0 > 0). Single-particle KG wave equation cannot serve as a general probability density."
    } else {
      "Negative-frequency scalar branch (j^0 < 0). Reinterpreted as antiparticle / charge-density mode in QFT — NOT negative probability."
    }
    return RelativisticResult.Ok(
      KgPlaneWaveResult(
        tier = RelativisticModelTier.SINGLE_PARTICLE_EXACT,
        signature = MetricSignature.TIMELIKE_PLUS,
        massKg = massKg,
        positiveFrequencyBranch = positiveFrequencyBranch,
        energyJ = signedE,
        angularFrequencyRadPerS = omega,
        fourMomentum = p4,
        groupVelocityMps = vg,
        phaseVelocityMps = vp,
        pdeResidualNorm = residual,
        currentDensityFourVector = j4,
        interpretationNote = note,
      ),
    )
  }

  /**
   * Computes exact free-particle Dirac spinor `u^(s)(p)` (`(p_slash - m c)u = 0`) or antiparticle
   * spinor `v^(s)(p)` (`(p_slash + m c)v = 0`) in [representation].
   *
   * Normalization: `u†u = v†v = 2 E`, `ū u = +2 m c²`, `v̄ v = -2 m c²`.
   */
  fun diracFreeSpinor(
    massKg: Double,
    momentumKgMps: Vec3,
    spinUp: Boolean = true,
    antiparticle: Boolean = false,
    representation: GammaRepresentation = GammaRepresentation.DIRAC_STANDARD,
  ): RelativisticResult<DiracSpinorResult> {
    if (!massKg.isFinite() || massKg < 0.0 || !momentumKgMps.isFinite()) {
      return RelativisticResult.Err(RelativisticFailure.InvalidInput("Require finite mass >= 0 and finite 3-momentum"))
    }
    val p4 = FourMomentum.fromMassAndMomentum(massKg, momentumKgMps)
    val eJ = FourMomentum.totalEnergyJ(p4)
    if (eJ == 0.0) {
      return RelativisticResult.Err(RelativisticFailure.OutOfValidityDomain("Degenerate zero-energy massless state (p = 0, m = 0) not supported"))
    }
    val mc2 = massKg * C * C
    val denom = eJ + mc2
    val normFactor = sqrt(denom)
    val chi = if (spinUp) arrayOf(Complex.ONE, Complex.ZERO) else arrayOf(Complex.ZERO, Complex.ONE)
    val sigmaDotP = SIGMA_X.scale(momentumKgMps.x) + SIGMA_Y.scale(momentumKgMps.y) + SIGMA_Z.scale(momentumKgMps.z)
    val ratioMat = sigmaDotP.scale(C / denom)
    val lower = Array(2) { r -> ratioMat[r, 0] * chi[0] + ratioMat[r, 1] * chi[1] }

    val diracSpinor = if (!antiparticle) {
      arrayOf(
        chi[0] * normFactor,
        chi[1] * normFactor,
        lower[0] * normFactor,
        lower[1] * normFactor,
      )
    } else {
      arrayOf(
        lower[0] * normFactor,
        lower[1] * normFactor,
        chi[0] * normFactor,
        chi[1] * normFactor,
      )
    }

    val spinor = if (representation == GammaRepresentation.DIRAC_STANDARD) {
      diracSpinor
    } else {
      applyMatrix4(DIRAC_TO_WEYL_MATRIX, diracSpinor)
    }

    val gs = gammaMatrices(representation)
    val pSlash = feynmanSlash(p4, representation)
    val massTerm = ComplexMatrix.identity(4).scale(massKg * C)
    val op = if (!antiparticle) pSlash - massTerm else pSlash + massTerm
    val resVec = applyMatrix4(op, spinor)
    val residual = vecNorm4(resVec) / (p4.x0 * vecNorm4(spinor))

    val psiBar = diracAdjoint(spinor, gs.gamma0)
    val barPsiPsi = innerProduct4(psiBar, spinor).re
    val normSq = spinor.sumOf { it.absSquared() }
    val j4 = diracCurrentFourVector(spinor, gs)
    val note = if (!antiparticle) {
      "Positive-energy particle spinor u^(s)(p) with j^0 = u†u = 2E > 0."
    } else {
      "Antiparticle spinor v^(s)(p) (negative-frequency solution): j^0 = v†v = 2E > 0, ūv = 0, v̄v = -2mc². Reinterpreted as positron/antiparticle in QFT."
    }
    return RelativisticResult.Ok(
      DiracSpinorResult(
        tier = RelativisticModelTier.SINGLE_PARTICLE_EXACT,
        representation = representation,
        signature = MetricSignature.TIMELIKE_PLUS,
        isAntiparticle = antiparticle,
        spinIndex = if (spinUp) 0 else 1,
        energyJ = eJ,
        fourMomentum = p4,
        spinorComponents = spinor,
        equationResidualNorm = residual,
        scalarBarPsiPsi = barPsiPsi,
        hermitianNormSquared = normSq,
        probabilityCurrentFourVector = j4,
        normalizationConvention = "Covariant energy normalization: u†u = v†v = 2E, ūu = +2mc², v̄v = -2mc²",
        interpretationNote = note,
      ),
    )
  }

  /** Contrasts scalar Klein–Gordon `j^0` sign behavior against strictly non-negative Dirac `j^0 = ψ†ψ`. */
  fun compareScalarAndDiracCurrents(
    massKg: Double,
    momentumKgMps: Vec3,
  ): RelativisticResult<CurrentDensityComparison> {
    if (!massKg.isFinite() || massKg <= 0.0) {
      return RelativisticResult.Err(RelativisticFailure.InvalidInput("massKg must be finite and > 0"))
    }
    val kgPos = kleinGordonPlaneWave(massKg, momentumKgMps, positiveFrequencyBranch = true)
    if (kgPos is RelativisticResult.Err) return kgPos
    val kgNeg = kleinGordonPlaneWave(massKg, momentumKgMps, positiveFrequencyBranch = false)
    if (kgNeg is RelativisticResult.Err) return kgNeg
    val dPos = diracFreeSpinor(massKg, momentumKgMps, spinUp = true, antiparticle = false)
    if (dPos is RelativisticResult.Err) return dPos
    val dNeg = diracFreeSpinor(massKg, momentumKgMps, spinUp = true, antiparticle = true)
    if (dNeg is RelativisticResult.Err) return dNeg
    return RelativisticResult.Ok(
      CurrentDensityComparison(
        kgPositiveBranchRho = (kgPos as RelativisticResult.Ok).value.currentDensityFourVector.x0,
        kgNegativeBranchRho = (kgNeg as RelativisticResult.Ok).value.currentDensityFourVector.x0,
        diracPositiveBranchRho = (dPos as RelativisticResult.Ok).value.probabilityCurrentFourVector.x0,
        diracNegativeBranchRho = (dNeg as RelativisticResult.Ok).value.probabilityCurrentFourVector.x0,
        explanation = "Klein–Gordon j^0 is indefinite (flips sign on negative-frequency branch → charge density in QFT). Dirac j^0 = ψ†ψ >= 0 is positive definite for both u and v spinors.",
      ),
    )
  }

  /**
   * Computes the 4×4 spinor Lorentz boost matrix `S(Λ)` compatible with EF-13 [LorentzBoost]
   * satisfying `S(Λ)^{-1} γ^μ S(Λ) = Λ^μ_ν γ^ν`.
   *
   * Uses the closed-form hyperbolic identity `S(Λ) = cosh(φ/2) I₄ - sinh(φ/2) n̂·α`
   * (with `β = v/c`, `φ = artanh(|β|)`, matching `x'^μ = Λ^μ_ν x^ν` sign convention).
   */
  fun diracSpinorBoostMatrix(
    boost: LorentzBoost,
    representation: GammaRepresentation = GammaRepresentation.DIRAC_STANDARD,
  ): RelativisticResult<ComplexMatrix> {
    val betaVec = boost.betaVector
    val b = betaVec.magnitude()
    if (b == 0.0) return RelativisticResult.Ok(ComplexMatrix.identity(4))
    val unit = betaVec.normalizedOrNull()
      ?: return RelativisticResult.Err(RelativisticFailure.InvalidInput("Invalid boost direction"))
    val phi = boost.rapidity
    val gs = gammaMatrices(representation)
    val a1 = gs.gamma0 * gs.gamma1
    val a2 = gs.gamma0 * gs.gamma2
    val a3 = gs.gamma0 * gs.gamma3
    val nDotAlpha = a1.scale(unit.x) + a2.scale(unit.y) + a3.scale(unit.z)
    val sMat = ComplexMatrix.identity(4).scale(cosh(0.5 * phi)) - nDotAlpha.scale(sinh(0.5 * phi))
    return RelativisticResult.Ok(sMat)
  }

  /**
   * Verifies `S(Λ)^{-1} γ^μ S(Λ) = Λ^μ_ν γ^ν` for a [LorentzBoost] using the exact inverse
   * boost matrix `S(Λ^{-1})` (`S(-β)`).
   */
  fun verifySpinorLorentzCovariance(
    boost: LorentzBoost,
    representation: GammaRepresentation = GammaRepresentation.DIRAC_STANDARD,
    tol: Double = 1e-10,
  ): RelativisticResult<Double> {
    val sRes = diracSpinorBoostMatrix(boost, representation)
    if (sRes is RelativisticResult.Err) return sRes
    val sInvRes = diracSpinorBoostMatrix(boost.inverse(), representation)
    if (sInvRes is RelativisticResult.Err) return sInvRes
    val sMat = (sRes as RelativisticResult.Ok).value
    val sInv = (sInvRes as RelativisticResult.Ok).value
    val gs = gammaMatrices(representation)
    val lam = boost.matrix
    var maxErr = 0.0
    for (mu in 0..3) {
      val lhs = sInv * gs.gamma(mu) * sMat
      var rhs = ComplexMatrix.zeros(4, 4)
      for (nu in 0..3) {
        rhs = rhs + gs.gamma(nu).scale(lam[mu, nu])
      }
      maxErr = maxOf(maxErr, (lhs - rhs).normFrobenius())
    }
    return RelativisticResult.Ok(maxErr)
  }

  /**
   * Computes a spatial spinor rotation `S(R) = exp(-i (θ/2) n̂·Σ)` where `Σ_k = (i/2) ε_{ijk} γ^i γ^j`.
   */
  fun diracSpinorRotationMatrix(
    axis: Vec3,
    angleRad: Double,
    representation: GammaRepresentation = GammaRepresentation.DIRAC_STANDARD,
  ): RelativisticResult<ComplexMatrix> {
    if (!angleRad.isFinite() || !axis.isFinite()) {
      return RelativisticResult.Err(RelativisticFailure.InvalidInput("Axis and angle must be finite"))
    }
    val unit = axis.normalizedOrNull()
      ?: return RelativisticResult.Err(RelativisticFailure.InvalidInput("Rotation axis must be non-zero"))
    val gs = gammaMatrices(representation)
    val s1 = (gs.gamma2 * gs.gamma3).scale(Complex(0.0, 1.0))
    val s2 = (gs.gamma3 * gs.gamma1).scale(Complex(0.0, 1.0))
    val s3 = (gs.gamma1 * gs.gamma2).scale(Complex(0.0, 1.0))
    val gen = (s1.scale(unit.x) + s2.scale(unit.y) + s3.scale(unit.z)).scale(Complex(0.0, -0.5 * angleRad))
    return when (val expRes = ComplexMatrixExponential.exp(gen)) {
      is com.example.physics.foundations.ComplexLaResult.Ok -> RelativisticResult.Ok(expRes.value)
      is com.example.physics.foundations.ComplexLaResult.Err ->
        RelativisticResult.Err(RelativisticFailure.OutOfValidityDomain("Matrix exponential failed: ${expRes.failure}"))
    }
  }

  /**
   * Exact Sommerfeld–Dirac energy eigenvalues for a Dirac fermion in a point-nucleus Coulomb field:
   * `E_{n,j} = m c² [1 + (Zα / (n - κ + √(κ² - (Zα)²)))²]^{-1/2}`, `κ = j + 1/2`.
   *
   * Valid for `Z α < j + 1/2` (beyond `Z ≈ 137` for `j = 1/2`, finite nuclear size is required).
   */
  fun diracCoulombEnergyLevel(
    principalN: Int,
    totalJ: Double,
    nuclearChargeZ: Int,
    particleMassKg: Double = PhysicalConstants.ELECTRON_MASS_KG,
  ): RelativisticResult<DiracCoulombEnergyResult> {
    if (principalN < 1 || nuclearChargeZ < 1 || !particleMassKg.isFinite() || particleMassKg <= 0.0) {
      return RelativisticResult.Err(RelativisticFailure.InvalidInput("Require n >= 1, Z >= 1, and particleMassKg > 0"))
    }
    val kInt = totalJ + 0.5
    if (abs(kInt - Math.round(kInt)) > 1e-9 || kInt < 1.0 || kInt > principalN.toDouble()) {
      return RelativisticResult.Err(RelativisticFailure.InvalidInput("totalJ must be half-integer in [1/2, n - 1/2]"))
    }
    val zAlpha = nuclearChargeZ * ALPHA
    if (zAlpha >= kInt) {
      return RelativisticResult.Err(
        RelativisticFailure.OutOfValidityDomain("Point-nucleus Dirac equation breaks down for Zα ($zAlpha) >= j+1/2 ($kInt)"),
      )
    }
    val mc2 = particleMassKg * C * C
    val radialTerm = principalN - kInt + sqrt(kInt * kInt - zAlpha * zAlpha)
    val ratio = zAlpha / radialTerm
    val totalE = mc2 / sqrt(1.0 + ratio * ratio)
    val bindingJ = mc2 - totalE
    // Non-relativistic Bohr energy magnitude: (1/2) m c² (Zα/n)²
    val nonRelBindingJ = 0.5 * mc2 * (zAlpha / principalN) * (zAlpha / principalN)
    return RelativisticResult.Ok(
      DiracCoulombEnergyResult(
        tier = RelativisticModelTier.EXACT_BOUND_STATE_COULOMB,
        principalN = principalN,
        totalJ = totalJ,
        nuclearChargeZ = nuclearChargeZ,
        particleMassKg = particleMassKg,
        totalEnergyJ = totalE,
        bindingEnergyJ = bindingJ,
        bindingEnergyEv = bindingJ / EV_J,
        restEnergyJ = mc2,
        nonRelativisticBindingEv = nonRelBindingJ / EV_J,
        relativisticShiftEv = (bindingJ - nonRelBindingJ) / EV_J,
        scopeNote = "Exact point-nucleus Sommerfeld–Dirac spectrum (fixed infinite-mass nucleus; excludes reduced mass, hyperfine, and QED Lamb shift)",
      ),
    )
  }

  /**
   * 1D Dirac potential-step scattering (`V(x) = 0` for `x < 0`, `V(x) = V₀` for `x >= 0`).
   * Distinguishes ordinary over-barrier (`E > V₀ + mc²`), evanescent gap (`|E - V₀| < mc²`),
   * and the **Klein-paradox regime** (`V₀ > E + mc²`).
   */
  fun kleinStepScattering(
    massKg: Double,
    energyJ: Double,
    stepHeightV0J: Double,
  ): RelativisticResult<KleinStepResult> {
    if (!massKg.isFinite() || massKg <= 0.0 || !energyJ.isFinite() || !stepHeightV0J.isFinite() || stepHeightV0J < 0.0) {
      return RelativisticResult.Err(RelativisticFailure.InvalidInput("Require finite mass > 0, finite energy, and V0 >= 0"))
    }
    val mc2 = massKg * C * C
    if (energyJ <= mc2) {
      return RelativisticResult.Err(RelativisticFailure.OutOfValidityDomain("Incident propagating wave requires E > mc²"))
    }
    val eShift = energyJ - stepHeightV0J
    val k1 = sqrt(energyJ * energyJ - mc2 * mc2)
    return if (abs(eShift) <= mc2) {
      // Evanescent gap: total reflection R = 1, T = 0
      RelativisticResult.Ok(
        KleinStepResult(
          tier = RelativisticModelTier.EXACT_ONE_D_POTENTIAL,
          regime = "Evanescent mass gap (|E - V₀| <= mc²)",
          energyJ = energyJ,
          stepHeightV0J = stepHeightV0J,
          restEnergyJ = mc2,
          reflectionCoefficient = 1.0,
          transmissionCoefficient = 0.0,
          unitaritySumRPlusT = 1.0,
          interpretationNote = "Exponentially decaying wave inside step; total reflection R = 1.",
        ),
      )
    } else {
      val k2 = sqrt(eShift * eShift - mc2 * mc2)
      val rParam = (k2 / k1) * ((energyJ + mc2) / (eShift + mc2))
      val refl = ((1.0 - rParam) / (1.0 + rParam)) * ((1.0 - rParam) / (1.0 + rParam))
      val trans = (4.0 * rParam) / ((1.0 + rParam) * (1.0 + rParam))
      val isKlein = eShift < -mc2
      val regime = if (isKlein) "Klein-paradox regime (V₀ > E + mc²)" else "Ordinary over-barrier (E > V₀ + mc²)"
      val note = if (isKlein) {
        "r < 0 yields super-radiant single-particle reflection R > 1 and negative transmitted flux T < 0 with R + T = 1; resolved by particle–antiparticle pair creation in QFT."
      } else {
        "Standard relativistic step scattering with 0 <= R, T <= 1 and R + T = 1."
      }
      RelativisticResult.Ok(
        KleinStepResult(
          tier = RelativisticModelTier.EXACT_ONE_D_POTENTIAL,
          regime = regime,
          energyJ = energyJ,
          stepHeightV0J = stepHeightV0J,
          restEnergyJ = mc2,
          reflectionCoefficient = refl,
          transmissionCoefficient = trans,
          unitaritySumRPlusT = refl + trans,
          interpretationNote = note,
        ),
      )
    }
  }

  private fun block2x2(a: ComplexMatrix, b: ComplexMatrix, c: ComplexMatrix, d: ComplexMatrix): ComplexMatrix {
    val rows = Array(4) { r ->
      Array(4) { col ->
        when {
          r < 2 && col < 2 -> a[r, col]
          r < 2 && col >= 2 -> b[r, col - 2]
          r >= 2 && col < 2 -> c[r - 2, col]
          else -> d[r - 2, col - 2]
        }
      }
    }
    return ComplexMatrix.fromRows(rows)
  }

  internal fun applyMatrix4(m: ComplexMatrix, v: Array<Complex>): Array<Complex> =
    Array(4) { r -> m[r, 0] * v[0] + m[r, 1] * v[1] + m[r, 2] * v[2] + m[r, 3] * v[3] }

  private fun diracAdjoint(psi: Array<Complex>, gamma0: ComplexMatrix): Array<Complex> {
    val dagger = Array(4) { i -> psi[i].conj() }
    // ψ̄_j = Σ_i ψ†_i (γ⁰)_{ij}
    return Array(4) { j ->
      dagger[0] * gamma0[0, j] + dagger[1] * gamma0[1, j] + dagger[2] * gamma0[2, j] + dagger[3] * gamma0[3, j]
    }
  }

  private fun innerProduct4(bra: Array<Complex>, ket: Array<Complex>): Complex {
    var acc = Complex.ZERO
    for (i in 0..3) acc += bra[i] * ket[i]
    return acc
  }

  private fun vecNorm4(v: Array<Complex>): Double = sqrt(v.sumOf { it.absSquared() })

  private fun diracCurrentFourVector(psi: Array<Complex>, gs: GammaMatrixSet): FourVector {
    val bar = diracAdjoint(psi, gs.gamma0)
    val j0 = innerProduct4(bar, applyMatrix4(gs.gamma0, psi)).re
    val j1 = innerProduct4(bar, applyMatrix4(gs.gamma1, psi)).re
    val j2 = innerProduct4(bar, applyMatrix4(gs.gamma2, psi)).re
    val j3 = innerProduct4(bar, applyMatrix4(gs.gamma3, psi)).re
    return FourVector(j0, j1, j2, j3)
  }
}
