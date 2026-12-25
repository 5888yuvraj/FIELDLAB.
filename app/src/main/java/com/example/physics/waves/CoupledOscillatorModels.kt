package com.example.physics.waves

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sqrt

/** Relative tolerance used to classify repeated/degenerate eigenvalues (`|λ₂ - λ₁| ≤ tol · max(λ₁, λ₂)`). */
const val COUPLED_DEGENERACY_TOLERANCE = 1e-12

/** Threshold for canonical eigenvector sign selection (first component magnitude). */
private const val EIGENVECTOR_SIGN_THRESHOLD = 1e-12

/**
 * Validated SI parameters and initial conditions for a 1D system of two undamped coupled oscillators.
 *
 * System layout:
 * - Fixed wall — spring [springConstant1] (`k₁`) — mass [mass1] (`m₁`) — coupling spring
 *   [couplingConstant] (`k_c`) — mass [mass2] (`m₂`) — spring [springConstant2] (`k₂`) — fixed wall.
 *
 * Governing equations:
 * - `m₁ · d²x₁/dt² = -(k₁ + k_c) x₁ + k_c x₂`
 * - `m₂ · d²x₂/dt² =  k_c x₁ - (k₂ + k_c) x₂`
 *
 * All quantities use SI units:
 * - [mass1], [mass2]: strictly positive masses (`kg > 0`).
 * - [springConstant1], [springConstant2]: strictly positive wall spring constants (`N/m > 0`).
 * - [couplingConstant]: nonnegative coupling spring constant (`N/m >= 0`); `0.0` is the
 *   independent-oscillator limit.
 * - [initialDisplacement1], [initialDisplacement2]: initial displacements from equilibrium (`m`).
 * - [initialVelocity1], [initialVelocity2]: initial velocities (`m/s`).
 */
data class CoupledOscillatorParameters(
  val mass1: Double,
  val mass2: Double,
  val springConstant1: Double,
  val springConstant2: Double,
  val couplingConstant: Double,
  val initialDisplacement1: Double,
  val initialDisplacement2: Double,
  val initialVelocity1: Double,
  val initialVelocity2: Double,
) {
  init {
    require(mass1.isFinite() && mass1 > 0.0) {
      "mass1 must be finite and > 0 kg, got $mass1"
    }
    require(mass2.isFinite() && mass2 > 0.0) {
      "mass2 must be finite and > 0 kg, got $mass2"
    }
    require(springConstant1.isFinite() && springConstant1 > 0.0) {
      "springConstant1 must be finite and > 0 N/m, got $springConstant1"
    }
    require(springConstant2.isFinite() && springConstant2 > 0.0) {
      "springConstant2 must be finite and > 0 N/m, got $springConstant2"
    }
    require(couplingConstant.isFinite() && couplingConstant >= 0.0) {
      "couplingConstant must be finite and >= 0 N/m, got $couplingConstant"
    }
    require(initialDisplacement1.isFinite()) {
      "initialDisplacement1 must be finite (m), got $initialDisplacement1"
    }
    require(initialDisplacement2.isFinite()) {
      "initialDisplacement2 must be finite (m), got $initialDisplacement2"
    }
    require(initialVelocity1.isFinite()) {
      "initialVelocity1 must be finite (m/s), got $initialVelocity1"
    }
    require(initialVelocity2.isFinite()) {
      "initialVelocity2 must be finite (m/s), got $initialVelocity2"
    }

    val k1Eff = springConstant1 + couplingConstant
    val k2Eff = springConstant2 + couplingConstant
    require(k1Eff.isFinite() && k1Eff > 0.0) {
      "effective stiffness k1 + kc must be finite and > 0, got $k1Eff"
    }
    require(k2Eff.isFinite() && k2Eff > 0.0) {
      "effective stiffness k2 + kc must be finite and > 0, got $k2Eff"
    }

    val sqrtM1 = sqrt(mass1)
    val sqrtM2 = sqrt(mass2)
    require(sqrtM1.isFinite() && sqrtM1 > 0.0 && sqrtM2.isFinite() && sqrtM2 > 0.0) {
      "sqrt(mass1) and sqrt(mass2) must be finite and > 0"
    }

    val a11 = k1Eff / mass1
    val a22 = k2Eff / mass2
    val a12 = if (couplingConstant == 0.0) 0.0 else (-couplingConstant / sqrtM1) / sqrtM2
    require(a11.isFinite() && a11 > 0.0 && a22.isFinite() && a22 > 0.0 && a12.isFinite()) {
      "mass-normalized stiffness matrix entries must be finite (a11=$a11, a22=$a22, a12=$a12)"
    }

    // Validate initial accelerations do not overflow.
    val f1Wall = -k1Eff * initialDisplacement1
    val f1Coupling = couplingConstant * initialDisplacement2
    val a1Init = (f1Wall + f1Coupling) / mass1
    val f2Coupling = couplingConstant * initialDisplacement1
    val f2Wall = -k2Eff * initialDisplacement2
    val a2Init = (f2Coupling + f2Wall) / mass2
    require(a1Init.isFinite() && a2Init.isFinite()) {
      "initial accelerations must be finite (a1=$a1Init, a2=$a2Init)"
    }

    // Validate initial energy breakdown does not overflow.
    val dx = initialDisplacement1 - initialDisplacement2
    require(dx.isFinite()) {
      "initial relative displacement (x1 - x2) must be finite, got $dx"
    }
    val ke1 = 0.5 * mass1 * initialVelocity1 * initialVelocity1
    val ke2 = 0.5 * mass2 * initialVelocity2 * initialVelocity2
    val pe1 = 0.5 * springConstant1 * initialDisplacement1 * initialDisplacement1
    val pe2 = 0.5 * springConstant2 * initialDisplacement2 * initialDisplacement2
    val pec = 0.5 * couplingConstant * dx * dx
    val ke = ke1 + ke2
    val peWall = pe1 + pe2
    val pe = peWall + pec
    val total = ke + pe
    require(
      ke1.isFinite() && ke2.isFinite() && ke.isFinite() &&
        pe1.isFinite() && pe2.isFinite() && pec.isFinite() &&
        peWall.isFinite() && pe.isFinite() && total.isFinite(),
    ) {
      "initial mechanical energy must be finite"
    }

    // Validate generalized eigensystem solution is strictly positive and finite.
    solveNormalModes(
      mass1 = mass1,
      mass2 = mass2,
      springConstant1 = springConstant1,
      springConstant2 = springConstant2,
      couplingConstant = couplingConstant,
    )
  }

  /** Effective stiffness acting on mass 1: `k₁ + k_c` (`N/m`). */
  val effectiveStiffness1: Double get() = springConstant1 + couplingConstant

  /** Effective stiffness acting on mass 2: `k₂ + k_c` (`N/m`). */
  val effectiveStiffness2: Double get() = springConstant2 + couplingConstant

  /** Initial mechanical energy breakdown in joules (`J`). */
  val initialEnergy: CoupledEnergy
    get() = computeEnergy(
      mass1 = mass1,
      mass2 = mass2,
      springConstant1 = springConstant1,
      springConstant2 = springConstant2,
      couplingConstant = couplingConstant,
      x1 = initialDisplacement1,
      x2 = initialDisplacement2,
      v1 = initialVelocity1,
      v2 = initialVelocity2,
    )

  /** Initial total mechanical energy `E₀ = E_K(0) + E_P(0)` in joules (`J`). */
  val initialTotalEnergy: Double get() = initialEnergy.totalEnergy

  /** Analytically solved normal modes sorted from lower to higher frequency. */
  val normalModes: NormalModeAnalysis
    get() = solveNormalModes(
      mass1 = mass1,
      mass2 = mass2,
      springConstant1 = springConstant1,
      springConstant2 = springConstant2,
      couplingConstant = couplingConstant,
    )
}

/**
 * Structured representation of a single normal mode of the coupled oscillator system.
 *
 * - [index]: `0` for the lower-frequency mode (`ω₁`), `1` for the higher-frequency mode (`ω₂`).
 * - [eigenvalue]: `ω²` in `(rad/s)²`.
 * - [angularFrequency]: `ω = sqrt(ω²)` in `rad/s`.
 * - [frequencyHz]: `f = ω / (2π)` in hertz (`Hz`).
 * - [periodSeconds]: `T = 2π / ω` in seconds (`s`).
 * - [massNormalizedVector1], [massNormalizedVector2]: unit eigenvector `u` of `A = M⁻¹/² K M⁻¹/²`
 *   satisfying `uᵢᵀ uⱼ = δᵢⱼ`.
 * - [eigenvector1], [eigenvector2]: physical mass-normalized eigenvector `φ = M⁻¹/² u`
 *   satisfying `φᵢᵀ M φⱼ = δᵢⱼ` and `K φᵢ = ωᵢ² M φᵢ`.
 */
data class NormalMode(
  val index: Int,
  val eigenvalue: Double,
  val angularFrequency: Double,
  val frequencyHz: Double,
  val periodSeconds: Double,
  val massNormalizedVector1: Double,
  val massNormalizedVector2: Double,
  val eigenvector1: Double,
  val eigenvector2: Double,
)

/**
 * Complete analytical eigensolution for the generalized problem `K φ = ω² M φ`.
 *
 * Modes are always sorted so that `mode1.angularFrequency <= mode2.angularFrequency`.
 */
data class NormalModeAnalysis(
  val a11: Double,
  val a22: Double,
  val a12: Double,
  val mode1: NormalMode,
  val mode2: NormalMode,
  val isDegenerate: Boolean,
) {
  /** Highest normal-mode angular frequency `ω_max = ω₂` (`rad/s`), used for stability substepping. */
  val maxAngularFrequency: Double get() = mode2.angularFrequency

  /** Both normal modes ordered `[mode1, mode2]`. */
  val modes: List<NormalMode> get() = listOf(mode1, mode2)
}

/** Modal displacements `(q₁, q₂)` and velocities `(q̇₁, q̇₂)` for mass-normalized eigenvectors. */
data class ModalCoordinates(
  val q1: Double,
  val q2: Double,
  val qDot1: Double,
  val qDot2: Double,
)

/** Instantaneous coupled physical and modal phase state at [timeSeconds] (`s`). */
data class CoupledPhaseState(
  val timeSeconds: Double,
  val displacement1: Double,
  val displacement2: Double,
  val velocity1: Double,
  val velocity2: Double,
  val modalCoordinates: ModalCoordinates,
)

/** Instantaneous mechanical energy breakdown of the two-mass coupled system in joules (`J`). */
data class CoupledEnergy(
  val kineticEnergy1: Double,
  val kineticEnergy2: Double,
  val kineticEnergy: Double,
  val potentialEnergy1: Double,
  val potentialEnergy2: Double,
  val couplingPotentialEnergy: Double,
  val potentialEnergy: Double,
  val totalEnergy: Double,
) {
  /** Returns `true` when every individual and summed energy term is finite. */
  fun isFinite(): Boolean =
    kineticEnergy1.isFinite() &&
      kineticEnergy2.isFinite() &&
      kineticEnergy.isFinite() &&
      potentialEnergy1.isFinite() &&
      potentialEnergy2.isFinite() &&
      couplingPotentialEnergy.isFinite() &&
      potentialEnergy.isFinite() &&
      totalEnergy.isFinite()
}

/**
 * Immutable telemetry snapshot of [CoupledOscillatorEngine] state in SI units.
 */
data class CoupledOscillatorSnapshot(
  val timeSeconds: Double,
  val stepCount: Long,
  val displacement1: Double,
  val displacement2: Double,
  val velocity1: Double,
  val velocity2: Double,
  val acceleration1: Double,
  val acceleration2: Double,
  val energy: CoupledEnergy,
  val initialTotalEnergy: Double,
  val energyDrift: Double,
  val relativeEnergyDrift: Double,
  val modalCoordinates: ModalCoordinates,
  val mode1: NormalMode,
  val mode2: NormalMode,
  val maxAngularFrequency: Double,
  val lastSubsteps: Int,
)

/**
 * Computes the complete mechanical energy breakdown for the coupled oscillator system in joules.
 */
internal fun computeEnergy(
  mass1: Double,
  mass2: Double,
  springConstant1: Double,
  springConstant2: Double,
  couplingConstant: Double,
  x1: Double,
  x2: Double,
  v1: Double,
  v2: Double,
): CoupledEnergy {
  val ke1 = 0.5 * mass1 * v1 * v1
  val ke2 = 0.5 * mass2 * v2 * v2
  val ke = ke1 + ke2
  val pe1 = 0.5 * springConstant1 * x1 * x1
  val pe2 = 0.5 * springConstant2 * x2 * x2
  val dx = x1 - x2
  val pec = 0.5 * couplingConstant * dx * dx
  val pe = (pe1 + pe2) + pec
  val total = ke + pe
  return CoupledEnergy(
    kineticEnergy1 = ke1,
    kineticEnergy2 = ke2,
    kineticEnergy = ke,
    potentialEnergy1 = pe1,
    potentialEnergy2 = pe2,
    couplingPotentialEnergy = pec,
    potentialEnergy = pe,
    totalEnergy = total,
  )
}

/**
 * Numerically stable analytical eigensolver for the symmetric 2×2 mass-normalized matrix
 * `A = M⁻¹/² K M⁻¹/²`.
 *
 * Guarantees:
 * - Sorted eigenvalues `0 < λ₁ ≤ λ₂` (`ω₁ ≤ ω₂`).
 * - Cancellation-free smaller eigenvalue via the positive-sum determinant identity
 *   `det(A) = (k₁k₂ + k_c(k₁ + k₂)) / (m₁m₂)` when finite and non-subnormal.
 * - Exact canonical basis `(1, 0)`, `(0, 1)` when `k_c = 0`, including repeated eigenvalues.
 * - Cancellation-free eigenvector construction for `k_c > 0` with deterministic sign convention.
 * - Strict finiteness and positivity checks for eigenvalues, frequencies, and eigenvectors.
 */
internal fun solveNormalModes(
  mass1: Double,
  mass2: Double,
  springConstant1: Double,
  springConstant2: Double,
  couplingConstant: Double,
): NormalModeAnalysis {
  val k1Eff = springConstant1 + couplingConstant
  val k2Eff = springConstant2 + couplingConstant
  val sqrtM1 = sqrt(mass1)
  val sqrtM2 = sqrt(mass2)
  val a11 = k1Eff / mass1
  val a22 = k2Eff / mass2
  val a12 = if (couplingConstant == 0.0) 0.0 else (-couplingConstant / sqrtM1) / sqrtM2

  require(a11.isFinite() && a11 > 0.0 && a22.isFinite() && a22 > 0.0 && a12.isFinite()) {
    "Mass-normalized matrix A must contain finite positive diagonal entries"
  }

  val lambdaLow: Double
  val lambdaHigh: Double
  var u1x: Double
  var u1y: Double
  var u2x: Double
  var u2y: Double

  if (a12 == 0.0) {
    // Independent-oscillator limit (k_c = 0): exact diagonal matrix, deterministic basis order.
    if (a11 <= a22) {
      lambdaLow = a11
      lambdaHigh = a22
      u1x = 1.0
      u1y = 0.0
      u2x = 0.0
      u2y = 1.0
    } else {
      lambdaLow = a22
      lambdaHigh = a11
      u1x = 0.0
      u1y = 1.0
      u2x = 1.0
      u2y = 0.0
    }
  } else {
    // Overflow-safe half-trace and half-difference.
    val halfTrace = 0.5 * a11 + 0.5 * a22
    val halfDiff = 0.5 * a22 - 0.5 * a11
    val rad = hypot(halfDiff, a12)
    require(halfTrace.isFinite() && halfDiff.isFinite() && rad.isFinite() && rad > 0.0) {
      "Eigenvalue discriminant terms must be finite and positive"
    }

    lambdaHigh = halfTrace + rad
    require(lambdaHigh.isFinite() && lambdaHigh > 0.0) {
      "Upper eigenvalue lambda2 must be finite and > 0, got $lambdaHigh"
    }

    // Cancellation-free determinant: sum of three strictly positive terms.
    val r1 = springConstant1 / mass1
    val r2 = springConstant2 / mass2
    val detA = r1 * r2 + (couplingConstant / mass1) * r2 + (couplingConstant / mass2) * r1
    val computedLow = if (detA.isFinite() && detA >= 2.2250738585072014e-308) {
      detA / lambdaHigh
    } else {
      halfTrace - rad
    }
    lambdaLow = if (computedLow.isFinite() && computedLow > 0.0) {
      if (computedLow <= lambdaHigh) computedLow else lambdaHigh
    } else {
      halfTrace - rad
    }

    require(lambdaLow.isFinite() && lambdaLow > 0.0) {
      "Lower eigenvalue lambda1 must be finite and > 0, got $lambdaLow"
    }

    // Cancellation-free eigenvector for lambdaLow using the larger diagonal entry of (A - lambdaLow * I).
    val negA12 = -a12 // Strictly positive because k_c > 0.
    if (a11 >= a22) {
      val d1 = (0.5 * a11 - 0.5 * a22) + rad
      val norm = hypot(negA12, d1)
      require(norm.isFinite() && norm > 0.0) { "Eigenvector normalization failed" }
      u1x = negA12 / norm
      u1y = d1 / norm
    } else {
      val d2 = (0.5 * a22 - 0.5 * a11) + rad
      val norm = hypot(d2, negA12)
      require(norm.isFinite() && norm > 0.0) { "Eigenvector normalization failed" }
      u1x = d2 / norm
      u1y = negA12 / norm
    }

    // Exact orthogonal eigenvector for the symmetric 2x2 matrix.
    u2x = u1y
    u2y = -u1x

    // Deterministic canonical sign convention.
    if (shouldFlipSign(u1x, u1y)) {
      u1x = -u1x
      u1y = -u1y
    }
    if (shouldFlipSign(u2x, u2y)) {
      u2x = -u2x
      u2y = -u2y
    }
  }

  val mode1 = buildNormalMode(
    index = 0,
    eigenvalue = lambdaLow,
    ux = u1x,
    uy = u1y,
    sqrtM1 = sqrtM1,
    sqrtM2 = sqrtM2,
  )
  val mode2 = buildNormalMode(
    index = 1,
    eigenvalue = lambdaHigh,
    ux = u2x,
    uy = u2y,
    sqrtM1 = sqrtM1,
    sqrtM2 = sqrtM2,
  )

  val isDegenerate = abs(lambdaHigh - lambdaLow) <= COUPLED_DEGENERACY_TOLERANCE * max(lambdaLow, lambdaHigh)
  return NormalModeAnalysis(
    a11 = a11,
    a22 = a22,
    a12 = a12,
    mode1 = mode1,
    mode2 = mode2,
    isDegenerate = isDegenerate,
  )
}

private fun shouldFlipSign(x: Double, y: Double): Boolean =
  if (abs(x) > EIGENVECTOR_SIGN_THRESHOLD) x < 0.0 else y < 0.0

private fun buildNormalMode(
  index: Int,
  eigenvalue: Double,
  ux: Double,
  uy: Double,
  sqrtM1: Double,
  sqrtM2: Double,
): NormalMode {
  require(eigenvalue.isFinite() && eigenvalue > 0.0) {
    "Mode ${index + 1} eigenvalue must be finite and > 0, got $eigenvalue"
  }
  val omega = sqrt(eigenvalue)
  val freqHz = omega / (2.0 * PI)
  val period = (2.0 * PI) / omega
  val phi1 = ux / sqrtM1
  val phi2 = uy / sqrtM2
  require(
    omega.isFinite() && omega > 0.0 &&
      freqHz.isFinite() && freqHz > 0.0 &&
      period.isFinite() && period > 0.0 &&
      ux.isFinite() && uy.isFinite() &&
      phi1.isFinite() && phi2.isFinite(),
  ) {
    "Mode ${index + 1} derived quantities must be finite"
  }
  return NormalMode(
    index = index,
    eigenvalue = eigenvalue,
    angularFrequency = omega,
    frequencyHz = freqHz,
    periodSeconds = period,
    massNormalizedVector1 = ux,
    massNormalizedVector2 = uy,
    eigenvector1 = phi1,
    eigenvector2 = phi2,
  )
}
