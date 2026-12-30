package com.example.physics.mechanics

import com.example.physics.foundations.PhysicalConstants
import com.example.physics.math.DenseMatrix
import com.example.physics.math.LinearAlgebraResult
import com.example.physics.math.Vec3
import kotlin.math.cos
import kotlin.math.sin

/**
 * Reusable benchmark natural-mechanical and generalized-coordinate systems for EF-18 (`M87–M91`).
 *
 * Sign conventions: `+Y` upward, uniform gravity `g = 9.80665 m/s²` (`PhysicalConstants.STANDARD_GRAVITY_G0`),
 * angles `θ` measured counterclockwise from the downward vertical (`-Y`).
 */
object AnalyticalSystems {

  /** 1-DOF simple harmonic oscillator: `L = ½ m ẋ² - ½ k x²`. */
  fun harmonicOscillator(
    massKg: Double,
    springConstantNPerM: Double,
    dampingKgPerS: Double = 0.0,
  ): NaturalMechanicalSystem {
    require(massKg.isFinite() && massKg > 0.0) { "massKg must be positive" }
    require(springConstantNPerM.isFinite() && springConstantNPerM >= 0.0) { "k must be >= 0" }
    require(dampingKgPerS.isFinite() && dampingKgPerS >= 0.0) { "damping must be >= 0" }
    return object : NaturalMechanicalSystem {
      override val name = "Harmonic Oscillator"
      override val dof = 1
      override val coordinateLabels = listOf("x")
      override val coordinateUnits = listOf("m")
      override fun massMatrix(q: DoubleArray, t: Double): DenseMatrix =
        (DenseMatrix.fromRows(arrayOf(doubleArrayOf(massKg))) as LinearAlgebraResult.Ok).value
      override fun potentialEnergy(q: DoubleArray, t: Double): Double = 0.5 * springConstantNPerM * q[0] * q[0]
      override fun generalizedForce(q: DoubleArray, qDot: DoubleArray, t: Double): DoubleArray =
        doubleArrayOf(-dampingKgPerS * qDot[0])
    }
  }

  /** 1-DOF simple pendulum of length `l`, mass `m`: `L = ½ m l² θ̇² - m g l (1 - cos θ)`. */
  fun simplePendulum(
    massKg: Double,
    lengthM: Double,
    gravityMps2: Double = PhysicalConstants.STANDARD_GRAVITY_G0,
    dampingNms: Double = 0.0,
  ): NaturalMechanicalSystem {
    require(massKg > 0.0 && lengthM > 0.0 && gravityMps2 >= 0.0 && dampingNms >= 0.0)
    val inertia = massKg * lengthM * lengthM
    return object : NaturalMechanicalSystem {
      override val name = "Simple Pendulum"
      override val dof = 1
      override val coordinateLabels = listOf("theta")
      override val coordinateUnits = listOf("rad")
      override fun massMatrix(q: DoubleArray, t: Double): DenseMatrix =
        (DenseMatrix.fromRows(arrayOf(doubleArrayOf(inertia))) as LinearAlgebraResult.Ok).value
      override fun potentialEnergy(q: DoubleArray, t: Double): Double = massKg * gravityMps2 * lengthM * (1.0 - cos(q[0]))
      override fun generalizedForce(q: DoubleArray, qDot: DoubleArray, t: Double): DoubleArray =
        doubleArrayOf(-dampingNms * qDot[0])
    }
  }

  /**
   * 2-DOF planar central-force particle in polar coordinates `q = (r, φ)`.
   * `φ` is a **cyclic coordinate** whose conjugate momentum `p_φ = m r² φ̇` (angular momentum) is conserved.
   */
  fun centralForcePolar(
    massKg: Double,
    potentialOfRadius: (Double) -> Double,
  ): NaturalMechanicalSystem {
    require(massKg.isFinite() && massKg > 0.0)
    return object : NaturalMechanicalSystem {
      override val name = "Central Force (Polar)"
      override val dof = 2
      override val coordinateLabels = listOf("r", "phi")
      override val coordinateUnits = listOf("m", "rad")
      override fun massMatrix(q: DoubleArray, t: Double): DenseMatrix {
        val r = q[0]
        return (DenseMatrix.fromRows(arrayOf(doubleArrayOf(massKg, 0.0), doubleArrayOf(0.0, massKg * r * r))) as LinearAlgebraResult.Ok).value
      }
      override fun potentialEnergy(q: DoubleArray, t: Double): Double = potentialOfRadius(q[0])
    }
  }

  /**
   * 2-DOF planar double pendulum `q = (θ₁, θ₂)` with coupled configuration-dependent mass matrix
   * `M(q)` (classic benchmark for Euler–Lagrange & Hamiltonian equivalence).
   */
  fun doublePendulum(
    m1Kg: Double,
    m2Kg: Double,
    l1M: Double,
    l2M: Double,
    gravityMps2: Double = PhysicalConstants.STANDARD_GRAVITY_G0,
  ): NaturalMechanicalSystem {
    require(m1Kg > 0.0 && m2Kg > 0.0 && l1M > 0.0 && l2M > 0.0 && gravityMps2 >= 0.0)
    return object : NaturalMechanicalSystem {
      override val name = "Double Pendulum"
      override val dof = 2
      override val coordinateLabels = listOf("theta1", "theta2")
      override val coordinateUnits = listOf("rad", "rad")
      override fun massMatrix(q: DoubleArray, t: Double): DenseMatrix {
        val d = q[0] - q[1]
        val m11 = (m1Kg + m2Kg) * l1M * l1M
        val m12 = m2Kg * l1M * l2M * cos(d)
        val m22 = m2Kg * l2M * l2M
        return (DenseMatrix.fromRows(arrayOf(doubleArrayOf(m11, m12), doubleArrayOf(m12, m22))) as LinearAlgebraResult.Ok).value
      }
      override fun potentialEnergy(q: DoubleArray, t: Double): Double {
        val y1 = -l1M * cos(q[0])
        val y2 = y1 - l2M * cos(q[1])
        return m1Kg * gravityMps2 * y1 + m2Kg * gravityMps2 * y2
      }
    }
  }

  /**
   * Constrained Atwood machine expressed in redundant Cartesian vertical coordinates `q = (y₁, y₂)`
   * with holonomic rope-length constraint `φ(y₁, y₂) = y₁ + y₂ + L = 0` (`y` upward, pulley at `0`).
   * The Lagrange multiplier `λ` equals the rope tension magnitude.
   */
  fun unconstrainedAtwoodPair(
    m1Kg: Double,
    m2Kg: Double,
    gravityMps2: Double = PhysicalConstants.STANDARD_GRAVITY_G0,
  ): NaturalMechanicalSystem {
    require(m1Kg > 0.0 && m2Kg > 0.0 && gravityMps2 >= 0.0)
    return object : NaturalMechanicalSystem {
      override val name = "Atwood Machine (Unconstrained Pair)"
      override val dof = 2
      override val coordinateLabels = listOf("y1", "y2")
      override val coordinateUnits = listOf("m", "m")
      override fun massMatrix(q: DoubleArray, t: Double): DenseMatrix =
        (DenseMatrix.fromRows(arrayOf(doubleArrayOf(m1Kg, 0.0), doubleArrayOf(0.0, m2Kg))) as LinearAlgebraResult.Ok).value
      override fun potentialEnergy(q: DoubleArray, t: Double): Double =
        m1Kg * gravityMps2 * q[0] + m2Kg * gravityMps2 * q[1]
    }
  }

  /** Holonomic rope constraint `y₁ + y₂ + ropeLengthM = 0` for [unconstrainedAtwoodPair]. */
  fun atwoodRopeConstraint(ropeLengthM: Double): HolonomicConstraints {
    require(ropeLengthM.isFinite() && ropeLengthM > 0.0)
    return object : HolonomicConstraints {
      override val dof = 2
      override val constraintCount = 1
      override fun evaluate(q: DoubleArray, t: Double): DoubleArray = doubleArrayOf(q[0] + q[1] + ropeLengthM)
    }
  }

  /** Generalized coordinate mapping for planar polar particle `q = (r, φ)` -> `(r cos φ, r sin φ, 0)`. */
  fun polarParticleMapping(massKg: Double): GeneralizedCoordinateMapping {
    require(massKg.isFinite() && massKg > 0.0)
    return object : GeneralizedCoordinateMapping {
      override val dof = 2
      override val particleMassesKg = doubleArrayOf(massKg)
      override fun positions(q: DoubleArray): Array<Vec3> =
        arrayOf(Vec3(q[0] * cos(q[1]), q[0] * sin(q[1]), 0.0))
    }
  }

  /** Separable 1-DOF Hamiltonian helper `H(q, p) = p²/(2m) + V(q)`. */
  fun separableHamiltonian1D(
    name: String,
    massKg: Double,
    potential: (Double) -> Double,
  ): HamiltonianSystem {
    require(massKg.isFinite() && massKg > 0.0)
    return object : HamiltonianSystem {
      override val name = name
      override val dof = 1
      override fun hamiltonian(q: DoubleArray, p: DoubleArray, t: Double): Double =
        (p[0] * p[0]) / (2.0 * massKg) + potential(q[0])
    }
  }
}
