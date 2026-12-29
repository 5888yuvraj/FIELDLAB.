package com.example.physics.foundations

import com.example.physics.math.DenseMatrix
import com.example.physics.math.EigenResult
import com.example.physics.math.LinearAlgebraResult
import com.example.physics.math.SymmetricEigenSolver
import com.example.physics.math.Vec3
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Metric signature convention for flat Minkowski spacetime.
 *
 * All core physics types in [RelativityTensorEngine] ([FourVector], [LorentzBoost],
 * [FourMomentum], [EmFieldTensor]) use **`TIMELIKE_PLUS` = `(+1, -1, -1, -1)`** ("particle physics"
 * / Jackson / Landau–Lifshitz signature):
 * - Contravariant position `x^μ = (ct, x, y, z)`
 * - Contravariant four-momentum `p^μ = (E/c, p_x, p_y, p_z)`
 * - Invariant interval `s² = x^μ x_μ = (ct)² - x² - y² - z²` (`> 0` timelike, `= 0` null, `< 0` spacelike)
 * - Mass-shell invariant `p^μ p_μ = (mc)²`
 */
enum class MetricSignature(val diag: DoubleArray) {
  /** West Coast / particle-physics signature `η = diag(+1, -1, -1, -1)`. Default for this engine. */
  TIMELIKE_PLUS(doubleArrayOf(1.0, -1.0, -1.0, -1.0)),

  /** East Coast / GR signature `η = diag(-1, +1, +1, +1)`. Provided for metric matrix generation. */
  SPACELIKE_PLUS(doubleArrayOf(-1.0, 1.0, 1.0, 1.0)),
}

/** Causal classification of a Minkowski [FourVector]. */
enum class IntervalClassification {
  TIMELIKE,
  LIGHTLIKE,
  SPACELIKE,
}

/**
 * Contravariant four-vector `v^μ = (v⁰, v¹, v², v³)` in Minkowski spacetime with signature
 * `(+1, -1, -1, -1)`.
 */
data class FourVector(
  val x0: Double,
  val x1: Double,
  val x2: Double,
  val x3: Double,
) {
  init {
    require(x0.isFinite() && x1.isFinite() && x2.isFinite() && x3.isFinite()) {
      "FourVector components must be finite, got ($x0, $x1, $x2, $x3)"
    }
  }

  /** Spatial 3-vector `(x¹, x², x³)`. */
  val spatial: Vec3 get() = Vec3(x1, x2, x3)

  operator fun plus(other: FourVector): FourVector =
    FourVector(x0 + other.x0, x1 + other.x1, x2 + other.x2, x3 + other.x3)

  operator fun minus(other: FourVector): FourVector =
    FourVector(x0 - other.x0, x1 - other.x1, x2 - other.x2, x3 - other.x3)

  operator fun times(scalar: Double): FourVector =
    FourVector(x0 * scalar, x1 * scalar, x2 * scalar, x3 * scalar)

  /** Covariant components `v_μ = η_{μν} v^ν = (v⁰, -v¹, -v², -v³)` under `(+, -, -, -)`. */
  fun toCovariant(): FourVector = FourVector(x0, -x1, -x2, -x3)

  /** Minkowski inner product `u^μ v_μ = u⁰v⁰ - u¹v¹ - u²v² - u³v³` under `(+, -, -, -)`. */
  fun minkowskiDot(other: FourVector): Double =
    x0 * other.x0 - x1 * other.x1 - x2 * other.x2 - x3 * other.x3

  /** Invariant squared norm `s² = v^μ v_μ`. */
  fun intervalSquared(): Double = minkowskiDot(this)

  /** Causal classification with relative scale-aware tolerance around zero. */
  fun classify(relTol: Double = 1e-12): IntervalClassification {
    val s2 = intervalSquared()
    val scale = x0 * x0 + x1 * x1 + x2 * x2 + x3 * x3
    val tol = relTol * scale
    return when {
      s2 > tol -> IntervalClassification.TIMELIKE
      s2 < -tol -> IntervalClassification.SPACELIKE
      else -> IntervalClassification.LIGHTLIKE
    }
  }

  fun toDoubleArray(): DoubleArray = doubleArrayOf(x0, x1, x2, x3)

  fun toColumnMatrix(): DenseMatrix =
    (DenseMatrix.columnVector(toDoubleArray()) as LinearAlgebraResult.Ok).value

  companion object {
    val ZERO = FourVector(0.0, 0.0, 0.0, 0.0)

    fun fromPosition(timeS: Double, positionM: Vec3): FourVector =
      FourVector(PhysicalConstants.SPEED_OF_LIGHT_C * timeS, positionM.x, positionM.y, positionM.z)

    fun fromArray(arr: DoubleArray): FourVector {
      require(arr.size == 4) { "Expected 4 elements, got ${arr.size}" }
      return FourVector(arr[0], arr[1], arr[2], arr[3])
    }
  }
}

/**
 * Pure proper orthochronous Lorentz boost matrix `Λ^μ_ν` in signature `(+, -, -, -)`.
 *
 * Sign convention: transforms coordinates from an unprimed frame `S` to a frame `S'` moving with
 * velocity `v = β c` relative to `S` (active coordinate transform: `x'^μ = Λ^μ_ν x^ν`).
 * Along `+x`: `ct' = γ(ct - βx)`, `x' = γ(x - βct)`, `y' = y`, `z' = z`.
 */
@ConsistentCopyVisibility
data class LorentzBoost private constructor(
  val betaVector: Vec3,
  val gamma: Double,
  val matrix: DenseMatrix,
) {
  /** Dimensionless boost speed `|β| ∈ [0, 1)`. */
  val beta: Double get() = betaVector.magnitude()

  /** Velocity vector `v = β c` in m/s. */
  val velocityMPerS: Vec3 get() = betaVector * PhysicalConstants.SPEED_OF_LIGHT_C

  /** Rapidity `φ = artanh(|β|) = 0.5 ln((1 + β)/(1 - β))`. */
  val rapidity: Double
    get() {
      val b = beta
      return 0.5 * kotlin.math.ln((1.0 + b) / (1.0 - b))
    }

  /** Inverse boost with `-β`. */
  fun inverse(): LorentzBoost = fromBeta(-betaVector)

  /** Applies this boost to contravariant four-vector `v^μ`: `v'^μ = Λ^μ_ν v^ν`. */
  fun apply(v: FourVector): FourVector {
    val arr = (matrix.multiplyVector(v.toDoubleArray()) as LinearAlgebraResult.Ok).value
    return FourVector.fromArray(arr)
  }

  /**
   * Composes two Lorentz boosts `this ∘ other` (`Λ_total = Λ_this Λ_other`).
   *
   * Returns a general 4×4 [DenseMatrix] because composing two non-collinear pure boosts produces
   * a pure boost combined with a spatial Wigner rotation.
   */
  fun compose(other: LorentzBoost): DenseMatrix =
    (matrix.multiply(other.matrix) as LinearAlgebraResult.Ok).value

  /** Verifies Minkowski preservation `Λᵀ η Λ = η` within [tol]. */
  fun preservesMetric(tol: Double = 1e-11): Boolean =
    RelativityTensorEngine.isLorentzMatrix(matrix, tol)

  companion object {
    /** Constructs a boost from dimensionless velocity vector `β = v / c` with `|β| < 1`. */
    fun fromBeta(betaVec: Vec3): LorentzBoost {
      require(betaVec.isFinite()) { "betaVec must be finite, got $betaVec" }
      val b2 = betaVec.magnitudeSquared()
      require(b2 < 1.0) { "Superluminal or lightlike boost forbidden: |β|² = $b2 >= 1" }
      val gamma = 1.0 / sqrt(1.0 - b2)
      val factor = if (b2 == 0.0) 0.0 else (gamma - 1.0) / b2
      val bx = betaVec.x
      val by = betaVec.y
      val bz = betaVec.z

      val rows = arrayOf(
        doubleArrayOf(gamma, -gamma * bx, -gamma * by, -gamma * bz),
        doubleArrayOf(-gamma * bx, 1.0 + factor * bx * bx, factor * bx * by, factor * bx * bz),
        doubleArrayOf(-gamma * by, factor * by * bx, 1.0 + factor * by * by, factor * by * bz),
        doubleArrayOf(-gamma * bz, factor * bz * bx, factor * bz * by, 1.0 + factor * bz * bz),
      )
      val mat = (DenseMatrix.fromRows(rows) as LinearAlgebraResult.Ok).value
      return LorentzBoost(betaVec, gamma, mat)
    }

    /** Constructs a boost from velocity vector `v` in m/s with `|v| < c`. */
    fun fromVelocity(velocityMPerS: Vec3): LorentzBoost {
      require(velocityMPerS.isFinite()) { "velocityMPerS must be finite" }
      val c = PhysicalConstants.SPEED_OF_LIGHT_C
      return fromBeta(Vec3(velocityMPerS.x / c, velocityMPerS.y / c, velocityMPerS.z / c))
    }

    /** Constructs a boost from rapidity `φ` along unit direction [direction]. */
    fun fromRapidity(rapidity: Double, direction: Vec3): LorentzBoost {
      require(rapidity.isFinite()) { "rapidity must be finite" }
      val unit = direction.normalizedOrNull()
        ?: throw IllegalArgumentException("direction must be non-zero and finite")
      val b = kotlin.math.tanh(rapidity)
      return fromBeta(unit * b)
    }
  }
}

/** Relativistic four-momentum `p^μ = (E/c, p_x, p_y, p_z)` helpers in SI units (`(+, -, -, -)`). */
object FourMomentum {
  private val C = PhysicalConstants.SPEED_OF_LIGHT_C

  /** Massive particle four-momentum from rest mass `m >= 0` (kg) and velocity `v` (m/s, `|v| < c`). */
  fun fromMassAndVelocity(restMassKg: Double, velocityMPerS: Vec3): FourVector {
    require(restMassKg.isFinite() && restMassKg >= 0.0) { "restMassKg must be finite and >= 0" }
    val boost = LorentzBoost.fromVelocity(velocityMPerS)
    val gammaM = boost.gamma * restMassKg
    val p3 = velocityMPerS * gammaM
    return FourVector(gammaM * C, p3.x, p3.y, p3.z)
  }

  /** Four-momentum from rest mass `m >= 0` (kg) and 3-momentum `p` (kg·m/s). Supports massless `m = 0`. */
  fun fromMassAndMomentum(restMassKg: Double, momentumKgMPerS: Vec3): FourVector {
    require(restMassKg.isFinite() && restMassKg >= 0.0) { "restMassKg must be finite and >= 0" }
    require(momentumKgMPerS.isFinite()) { "momentumKgMPerS must be finite" }
    val mc = restMassKg * C
    val p0 = sqrt(mc * mc + momentumKgMPerS.magnitudeSquared())
    return FourVector(p0, momentumKgMPerS.x, momentumKgMPerS.y, momentumKgMPerS.z)
  }

  /** Photon (massless) four-momentum from energy `E >= 0` (J) and propagation direction. */
  fun photon(energyJ: Double, direction: Vec3): FourVector {
    require(energyJ.isFinite() && energyJ >= 0.0) { "energyJ must be finite and >= 0" }
    val unit = direction.normalizedOrNull()
      ?: throw IllegalArgumentException("direction must be finite and non-zero")
    val p0 = energyJ / C
    val p3 = unit * p0
    return FourVector(p0, p3.x, p3.y, p3.z)
  }

  /** Total energy `E = p⁰ c` in joules. */
  fun totalEnergyJ(p: FourVector): Double = p.x0 * C

  /** Spatial 3-momentum `(p¹, p², p³)` in kg·m/s. */
  fun momentum3(p: FourVector): Vec3 = p.spatial

  /** Invariant rest mass `m = √(max(0, p^μ p_μ)) / c` in kg. */
  fun invariantMassKg(p: FourVector): Double {
    val s2 = p.intervalSquared()
    return if (s2 <= 0.0) 0.0 else sqrt(s2) / C
  }

  /** Kinetic energy `K = E - m c²` in joules (computed cleanly to avoid cancellation for `|p| ≪ mc`). */
  fun kineticEnergyJ(p: FourVector): Double {
    val m = invariantMassKg(p)
    val mc2 = m * C * C
    val p2 = p.spatial.magnitudeSquared()
    if (mc2 == 0.0) return totalEnergyJ(p)
    val pc2 = p2 * C * C
    return pc2 / (totalEnergyJ(p) + mc2)
  }

  /** Particle 3-velocity `v = p c² / E` in m/s (requires `E > 0`). */
  fun velocity3MPerS(p: FourVector): Vec3 {
    require(p.x0 > 0.0) { "Four-momentum energy component p0 must be > 0, got ${p.x0}" }
    return p.spatial * (C / p.x0)
  }
}

/**
 * Antisymmetric contravariant electromagnetic field tensor `F^{μν}` in SI units and
 * signature `(+1, -1, -1, -1)`:
 *
 * ```
 *         ⎛   0    -E_x/c  -E_y/c  -E_z/c ⎞
 * F^{μν} =⎜ E_x/c     0     -B_z     B_y  ⎟
 *         ⎜ E_y/c    B_z      0     -B_x  ⎟
 *         ⎝ E_z/c   -B_y     B_x      0   ⎠
 * ```
 *
 * Satisfies the covariant Lorentz force law `dp^μ/dτ = q F^{μν} u_ν` where `u^μ = γ(c, v)` and
 * `u_ν = η_{νρ} u^ρ = γ(c, -v)`.
 */
class EmFieldTensor private constructor(
  val matrix: DenseMatrix,
) {
  /** Extracts electric field `E` (V/m). */
  fun electricFieldVPerM(): Vec3 {
    val c = PhysicalConstants.SPEED_OF_LIGHT_C
    return Vec3(matrix[1, 0] * c, matrix[2, 0] * c, matrix[3, 0] * c)
  }

  /** Extracts magnetic field `B` (T). */
  fun magneticFieldTesla(): Vec3 = Vec3(-matrix[2, 3], -matrix[3, 1], -matrix[1, 2])

  /** Covariant tensor `F_{μν} = η_{μα} η_{νβ} F^{αβ}`. */
  fun covariantMatrix(): DenseMatrix {
    val eta = RelativityTensorEngine.minkowskiMetric(MetricSignature.TIMELIKE_PLUS)
    val left = (eta.multiply(matrix) as LinearAlgebraResult.Ok).value
    return (left.multiply(eta) as LinearAlgebraResult.Ok).value
  }

  /** Scalar Lorentz invariant `F_{μν} F^{μν} = 2 (B² - E² / c²)` in T². */
  fun invariantContractFF(): Double {
    val cov = covariantMatrix()
    var sum = 0.0
    for (mu in 0..3) {
      for (nu in 0..3) {
        sum += cov[mu, nu] * matrix[mu, nu]
      }
    }
    return sum
  }

  /** First EM invariant `B² - E² / c²` in T². */
  fun invariantB2MinusE2OverC2(): Double {
    val e = electricFieldVPerM()
    val b = magneticFieldTesla()
    val c = PhysicalConstants.SPEED_OF_LIGHT_C
    return b.magnitudeSquared() - e.magnitudeSquared() / (c * c)
  }

  /** Pseudoscalar EM invariant `E · B` in (V/m)·T (invariant under proper Lorentz transformations). */
  fun invariantEDotB(): Double = electricFieldVPerM().dot(magneticFieldTesla())

  /** Transforms `F'^{μν} = Λ^μ_α Λ^ν_β F^{αβ} = (Λ F Λᵀ)^{μν}`. */
  fun transform(lorentzMatrix: DenseMatrix): EmFieldTensor {
    require(lorentzMatrix.rows == 4 && lorentzMatrix.cols == 4) {
      "Lorentz transformation matrix must be 4×4"
    }
    val lf = (lorentzMatrix.multiply(matrix) as LinearAlgebraResult.Ok).value
    val lflt = (lf.multiply(lorentzMatrix.transpose()) as LinearAlgebraResult.Ok).value
    return fromMatrix(lflt)
  }

  /** Transforms `F^{μν}` into the frame defined by [boost]. */
  fun boost(boost: LorentzBoost): EmFieldTensor = transform(boost.matrix)

  /**
   * Covariant Lorentz four-force `K^μ = dp^μ/dτ = q F^{μν} u_ν` for charge `q` (C) and
   * contravariant four-velocity `u^μ = γ(c, v)` (m/s).
   */
  fun lorentzFourForce(chargeC: Double, fourVelocity: FourVector): FourVector {
    require(chargeC.isFinite()) { "chargeC must be finite" }
    val uCov = fourVelocity.toCovariant().toDoubleArray()
    val k = (matrix.multiplyVector(uCov) as LinearAlgebraResult.Ok).value
    return FourVector(chargeC * k[0], chargeC * k[1], chargeC * k[2], chargeC * k[3])
  }

  companion object {
    /** Constructs `F^{μν}` from SI electric field `E` (V/m) and magnetic field `B` (T). */
    fun fromFields(eVPerM: Vec3, bTesla: Vec3): EmFieldTensor {
      require(eVPerM.isFinite() && bTesla.isFinite()) { "E and B fields must be finite" }
      val c = PhysicalConstants.SPEED_OF_LIGHT_C
      val ex = eVPerM.x / c
      val ey = eVPerM.y / c
      val ez = eVPerM.z / c
      val rows = arrayOf(
        doubleArrayOf(0.0, -ex, -ey, -ez),
        doubleArrayOf(ex, 0.0, -bTesla.z, bTesla.y),
        doubleArrayOf(ey, bTesla.z, 0.0, -bTesla.x),
        doubleArrayOf(ez, -bTesla.y, bTesla.x, 0.0),
      )
      return EmFieldTensor((DenseMatrix.fromRows(rows) as LinearAlgebraResult.Ok).value)
    }

    /** Constructs `F^{μν}` from a 4×4 antisymmetric matrix, validating skew-symmetry. */
    fun fromMatrix(matrix: DenseMatrix, tol: Double = 1e-10): EmFieldTensor {
      require(matrix.rows == 4 && matrix.cols == 4) { "F tensor must be 4×4" }
      var scale = 0.0
      for (i in 0..3) {
        for (j in 0..3) scale = maxOf(scale, abs(matrix[i, j]))
      }
      val threshold = tol * maxOf(1.0, scale)
      for (i in 0..3) {
        require(abs(matrix[i, i]) <= threshold) {
          "Diagonal entry F[$i,$i]=${matrix[i, i]} violates antisymmetry"
        }
        for (j in (i + 1)..3) {
          require(abs(matrix[i, j] + matrix[j, i]) <= threshold) {
            "Entries F[$i,$j]=${matrix[i, j]} and F[$j,$i]=${matrix[j, i]} violate antisymmetry"
          }
        }
      }
      return EmFieldTensor(matrix)
    }
  }
}

/** Euler-angle rotation sequence conventions (intrinsic rotations). */
enum class EulerOrder {
  /** Aerospace Tait–Bryan yaw–pitch–roll: intrinsic `Z-Y'-X''` (`R = R_z(α) R_y(β) R_x(γ)`). */
  ZYX,

  /** Classical mechanics (Goldstein) convention: intrinsic `Z-X'-Z''` (`R = R_z(α) R_x(β) R_z(γ)`). */
  ZXZ,

  /** Quantum mechanics (Wigner D-matrix) convention: intrinsic `Z-Y'-Z''` (`R = R_z(α) R_y(β) R_z(γ)`). */
  ZYZ,
}

/** Triple of Euler angles `(alpha, beta, gamma)` in radians under explicit [order]. */
data class EulerAngles(
  val alphaRad: Double,
  val betaRad: Double,
  val gammaRad: Double,
  val order: EulerOrder,
)

/**
 * Hamilton quaternion `q = w + x i + y j + z k` (`i² = j² = k² = ijk = -1`).
 *
 * Unit quaternions (`|q| = 1`) represent proper 3D rotations `SO(3)` via the sandwich product
 * `v' = q v q*`. Both `q` and `-q` represent the same rotation (`SU(2)` double cover).
 */
data class Quaternion(
  val w: Double,
  val x: Double,
  val y: Double,
  val z: Double,
) {
  init {
    require(w.isFinite() && x.isFinite() && y.isFinite() && z.isFinite()) {
      "Quaternion components must be finite, got ($w, $x, $y, $z)"
    }
  }

  val normSquared: Double get() = w * w + x * x + y * y + z * z

  /** Overflow-safe Euclidean norm `|q|`. */
  val norm: Double
    get() {
      val maxAbs = maxOf(abs(w), abs(x), abs(y), abs(z))
      if (maxAbs == 0.0) return 0.0
      val sw = w / maxAbs
      val sx = x / maxAbs
      val sy = y / maxAbs
      val sz = z / maxAbs
      return maxAbs * sqrt(sw * sw + sx * sx + sy * sy + sz * sz)
    }

  /** Returns the unit quaternion `q / |q|`. Throws if `q` is zero. */
  fun normalized(): Quaternion {
    val n = norm
    require(n > 0.0) { "Cannot normalize zero quaternion" }
    return Quaternion(w / n, x / n, y / n, z / n)
  }

  fun conjugate(): Quaternion = Quaternion(w, -x, -y, -z)

  /** Multiplicative inverse `q* / |q|²`. */
  fun inverse(): Quaternion {
    val ns = normSquared
    require(ns > 0.0) { "Cannot invert zero quaternion" }
    return Quaternion(w / ns, -x / ns, -y / ns, -z / ns)
  }

  /** Hamilton product `this ⊗ other`. */
  operator fun times(other: Quaternion): Quaternion = Quaternion(
    w = w * other.w - x * other.x - y * other.y - z * other.z,
    x = w * other.x + x * other.w + y * other.z - z * other.y,
    y = w * other.y - x * other.z + y * other.w + z * other.x,
    z = w * other.z + x * other.y - y * other.x + z * other.w,
  )

  fun dot(other: Quaternion): Double = w * other.w + x * other.x + y * other.y + z * other.z

  /** Active rotation of 3D vector [v] via `q v q*` (normalizes `this` first). */
  fun rotate(v: Vec3): Vec3 {
    val q = normalized()
    val u = Vec3(q.x, q.y, q.z)
    val t = u.cross(v) * 2.0
    return v + t * q.w + u.cross(t)
  }

  /** Spherical linear interpolation (SLERP) along the shortest arc for `t ∈ [0, 1]`. */
  fun slerp(other: Quaternion, t: Double): Quaternion {
    require(t.isFinite()) { "slerp parameter t must be finite" }
    val q1 = normalized()
    var q2 = other.normalized()
    var d = q1.dot(q2)
    if (d < 0.0) {
      d = -d
      q2 = Quaternion(-q2.w, -q2.x, -q2.y, -q2.z)
    }
    if (d > 0.999_995) {
      return Quaternion(
        w = q1.w + t * (q2.w - q1.w),
        x = q1.x + t * (q2.x - q1.x),
        y = q1.y + t * (q2.y - q1.y),
        z = q1.z + t * (q2.z - q1.z),
      ).normalized()
    }
    val theta = acos(d.coerceIn(-1.0, 1.0))
    val sinTheta = sin(theta)
    val a = sin((1.0 - t) * theta) / sinTheta
    val b = sin(t * theta) / sinTheta
    return Quaternion(
      w = a * q1.w + b * q2.w,
      x = a * q1.x + b * q2.x,
      y = a * q1.y + b * q2.y,
      z = a * q1.z + b * q2.z,
    )
  }

  /** Converts unit quaternion to proper orthogonal 3×3 rotation matrix `R ∈ SO(3)`. */
  fun toRotationMatrix(): DenseMatrix {
    val q = normalized()
    val ww = q.w * q.w
    val xx = q.x * q.x
    val yy = q.y * q.y
    val zz = q.z * q.z
    val xy = q.x * q.y
    val xz = q.x * q.z
    val yz = q.y * q.z
    val wx = q.w * q.x
    val wy = q.w * q.y
    val wz = q.w * q.z
    val rows = arrayOf(
      doubleArrayOf(ww + xx - yy - zz, 2.0 * (xy - wz), 2.0 * (xz + wy)),
      doubleArrayOf(2.0 * (xy + wz), ww - xx + yy - zz, 2.0 * (yz - wx)),
      doubleArrayOf(2.0 * (xz - wy), 2.0 * (yz + wx), ww - xx - yy + zz),
    )
    return (DenseMatrix.fromRows(rows) as LinearAlgebraResult.Ok).value
  }

  /** Converts unit quaternion to axis–angle `(unitAxis, angleRad ∈ [0, π])`. */
  fun toAxisAngle(): Pair<Vec3, Double> {
    var q = normalized()
    if (q.w < 0.0) q = Quaternion(-q.w, -q.x, -q.y, -q.z)
    val v = Vec3(q.x, q.y, q.z)
    val sinHalf = v.magnitude()
    val angle = 2.0 * atan2(sinHalf, q.w)
    if (sinHalf < 1e-15) return Pair(Vec3.UNIT_X, 0.0)
    return Pair(v / sinHalf, angle)
  }

  /** Converts this rotation to Euler angles under [order] with explicit gimbal-lock handling. */
  fun toEulerAngles(order: EulerOrder): EulerAngles {
    val r = toRotationMatrix()
    val eps = 1e-12
    return when (order) {
      EulerOrder.ZYX -> {
        val sinPitch = (-r[2, 0]).coerceIn(-1.0, 1.0)
        val pitch = asin(sinPitch)
        if (abs(cos(pitch)) > eps) {
          val yaw = atan2(r[1, 0], r[0, 0])
          val roll = atan2(r[2, 1], r[2, 2])
          EulerAngles(yaw, pitch, roll, order)
        } else {
          // Gimbal lock: set roll = 0 and solve combined yaw
          val yaw = atan2(-r[0, 1], r[1, 1])
          EulerAngles(yaw, pitch, 0.0, order)
        }
      }
      EulerOrder.ZXZ -> {
        val cosBeta = r[2, 2].coerceIn(-1.0, 1.0)
        val beta = acos(cosBeta)
        if (abs(sin(beta)) > eps) {
          val alpha = atan2(r[0, 2], -r[1, 2])
          val gamma = atan2(r[2, 0], r[2, 1])
          EulerAngles(alpha, beta, gamma, order)
        } else {
          val alpha = atan2(r[1, 0], r[0, 0])
          EulerAngles(alpha, beta, 0.0, order)
        }
      }
      EulerOrder.ZYZ -> {
        val cosBeta = r[2, 2].coerceIn(-1.0, 1.0)
        val beta = acos(cosBeta)
        if (abs(sin(beta)) > eps) {
          val alpha = atan2(r[1, 2], r[0, 2])
          val gamma = atan2(r[2, 1], -r[2, 0])
          EulerAngles(alpha, beta, gamma, order)
        } else {
          val alpha = atan2(r[1, 0], r[0, 0])
          EulerAngles(alpha, beta, 0.0, order)
        }
      }
    }
  }

  companion object {
    val IDENTITY = Quaternion(1.0, 0.0, 0.0, 0.0)

    /** Constructs a unit rotation quaternion from rotation [axis] (non-zero) and [angleRad]. */
    fun fromAxisAngle(axis: Vec3, angleRad: Double): Quaternion {
      require(angleRad.isFinite()) { "angleRad must be finite" }
      val u = axis.normalizedOrNull()
        ?: throw IllegalArgumentException("Rotation axis must be finite and non-zero")
      val half = 0.5 * angleRad
      val s = sin(half)
      return Quaternion(cos(half), u.x * s, u.y * s, u.z * s)
    }

    /** Constructs a unit quaternion from Euler angles under explicit [order]. */
    fun fromEulerAngles(alphaRad: Double, betaRad: Double, gammaRad: Double, order: EulerOrder): Quaternion =
      when (order) {
        EulerOrder.ZYX -> fromAxisAngle(Vec3.UNIT_Z, alphaRad) *
          fromAxisAngle(Vec3.UNIT_Y, betaRad) *
          fromAxisAngle(Vec3.UNIT_X, gammaRad)
        EulerOrder.ZXZ -> fromAxisAngle(Vec3.UNIT_Z, alphaRad) *
          fromAxisAngle(Vec3.UNIT_X, betaRad) *
          fromAxisAngle(Vec3.UNIT_Z, gammaRad)
        EulerOrder.ZYZ -> fromAxisAngle(Vec3.UNIT_Z, alphaRad) *
          fromAxisAngle(Vec3.UNIT_Y, betaRad) *
          fromAxisAngle(Vec3.UNIT_Z, gammaRad)
      }.normalized()

    /**
     * Shepperd's numerically stable conversion from a proper orthogonal 3×3 rotation matrix
     * `R ∈ SO(3)` to a unit quaternion (canonicalized with `w >= 0`).
     */
    fun fromRotationMatrix(r: DenseMatrix): Quaternion {
      require(r.rows == 3 && r.cols == 3) { "Rotation matrix must be 3×3" }
      val tr = r[0, 0] + r[1, 1] + r[2, 2]
      val raw = when {
        tr > 0.0 -> {
          val s = 2.0 * sqrt(tr + 1.0)
          Quaternion(0.25 * s, (r[2, 1] - r[1, 2]) / s, (r[0, 2] - r[2, 0]) / s, (r[1, 0] - r[0, 1]) / s)
        }
        r[0, 0] > r[1, 1] && r[0, 0] > r[2, 2] -> {
          val s = 2.0 * sqrt(1.0 + r[0, 0] - r[1, 1] - r[2, 2])
          Quaternion((r[2, 1] - r[1, 2]) / s, 0.25 * s, (r[0, 1] + r[1, 0]) / s, (r[0, 2] + r[2, 0]) / s)
        }
        r[1, 1] > r[2, 2] -> {
          val s = 2.0 * sqrt(1.0 + r[1, 1] - r[0, 0] - r[2, 2])
          Quaternion((r[0, 2] - r[2, 0]) / s, (r[0, 1] + r[1, 0]) / s, 0.25 * s, (r[1, 2] + r[2, 1]) / s)
        }
        else -> {
          val s = 2.0 * sqrt(1.0 + r[2, 2] - r[0, 0] - r[1, 1])
          Quaternion((r[1, 0] - r[0, 1]) / s, (r[0, 2] + r[2, 0]) / s, (r[1, 2] + r[2, 1]) / s, 0.25 * s)
        }
      }.normalized()
      return if (raw.w < 0.0) Quaternion(-raw.w, -raw.x, -raw.y, -raw.z) else raw
    }
  }
}

/** Result of principal-axes decomposition of an [InertiaTensor]. */
data class PrincipalInertiaResult(
  /** Principal moments `I₁ <= I₂ <= I₃` (kg·m²). */
  val momentsKgM2: Vec3,
  /** Right-handed orthonormal matrix `R ∈ SO(3)` whose columns are the principal axes. */
  val principalAxes: DenseMatrix,
)

/**
 * Symmetric 3×3 rigid-body inertia tensor `I` in SI units (kg·m²).
 *
 * Sign convention (standard mechanics):
 * - Diagonal: `I_xx = Σ m (y² + z²)`, `I_yy = Σ m (x² + z²)`, `I_zz = Σ m (x² + y²)`
 * - Off-diagonal (products of inertia): `I_xy = -Σ m x y`, `I_xz = -Σ m x z`, `I_yz = -Σ m y z`
 * - Angular momentum: `L = I ω`; rotational kinetic energy: `T = ½ ωᵀ I ω`.
 */
class InertiaTensor private constructor(
  val matrix: DenseMatrix,
) {
  /** Rotation transform into a rotated frame `I' = R I Rᵀ`. Validates `R ∈ SO(3)`. */
  fun rotate(rotationMatrix: DenseMatrix, orthoTol: Double = 1e-10): InertiaTensor {
    require(rotationMatrix.rows == 3 && rotationMatrix.cols == 3) { "Rotation matrix must be 3×3" }
    val rt = rotationMatrix.transpose()
    val rrt = (rotationMatrix.multiply(rt) as LinearAlgebraResult.Ok).value
    val eye = (DenseMatrix.identity(3) as LinearAlgebraResult.Ok).value
    val diff = (rrt.subtract(eye) as LinearAlgebraResult.Ok).value
    for (i in 0..2) {
      for (j in 0..2) {
        require(abs(diff[i, j]) <= orthoTol) { "Matrix is not orthogonal within tolerance $orthoTol" }
      }
    }
    require(abs(RelativityTensorEngine.det3x3(rotationMatrix) - 1.0) <= orthoTol) {
      "Matrix must be proper rotation (det = +1)"
    }
    val ri = (rotationMatrix.multiply(matrix) as LinearAlgebraResult.Ok).value
    return fromMatrix((ri.multiply(rt) as LinearAlgebraResult.Ok).value)
  }

  /** Rotation transform via unit [Quaternion]: `I' = R(q) I R(q)ᵀ`. */
  fun rotate(quaternion: Quaternion): InertiaTensor = rotate(quaternion.toRotationMatrix())

  /** Parallel-axis (Steiner) shift from center-of-mass frame by displacement `d` (m): `I' = I_cm + M(|d|² E - d dᵀ)`. */
  fun parallelAxisShift(totalMassKg: Double, offsetFromComM: Vec3): InertiaTensor {
    require(totalMassKg.isFinite() && totalMassKg >= 0.0) { "totalMassKg must be finite and >= 0" }
    require(offsetFromComM.isFinite()) { "offsetFromComM must be finite" }
    val dx = offsetFromComM.x
    val dy = offsetFromComM.y
    val dz = offsetFromComM.z
    val d2 = dx * dx + dy * dy + dz * dz
    val shift = arrayOf(
      doubleArrayOf(totalMassKg * (d2 - dx * dx), -totalMassKg * dx * dy, -totalMassKg * dx * dz),
      doubleArrayOf(-totalMassKg * dy * dx, totalMassKg * (d2 - dy * dy), -totalMassKg * dy * dz),
      doubleArrayOf(-totalMassKg * dz * dx, -totalMassKg * dz * dy, totalMassKg * (d2 - dz * dz)),
    )
    val shiftMat = (DenseMatrix.fromRows(shift) as LinearAlgebraResult.Ok).value
    return fromMatrix((matrix.add(shiftMat) as LinearAlgebraResult.Ok).value)
  }

  /** Angular momentum `L = I ω` (kg·m²/s). */
  fun angularMomentum(omegaRadPerS: Vec3): Vec3 {
    require(omegaRadPerS.isFinite()) { "omegaRadPerS must be finite" }
    val v = (matrix.multiplyVector(doubleArrayOf(omegaRadPerS.x, omegaRadPerS.y, omegaRadPerS.z))
      as LinearAlgebraResult.Ok).value
    return Vec3(v[0], v[1], v[2])
  }

  /** Rotational kinetic energy `T = ½ ω · (I ω)` (J). */
  fun rotationalKineticEnergyJ(omegaRadPerS: Vec3): Double =
    0.5 * omegaRadPerS.dot(angularMomentum(omegaRadPerS))

  /** Rotation invariant: `tr(I) = I_xx + I_yy + I_zz`. */
  fun trace(): Double = (matrix.trace() as LinearAlgebraResult.Ok).value

  /** Rotation invariant: `det(I)`. */
  fun determinant(): Double = RelativityTensorEngine.det3x3(matrix)

  /**
   * Computes principal moments of inertia `I₁ <= I₂ <= I₃` and a right-handed orthonormal basis
   * `R ∈ SO(3)` (`Rᵀ I R = diag(I₁, I₂, I₃)`), reusing [SymmetricEigenSolver].
   */
  fun principalMomentsAndAxes(): PrincipalInertiaResult {
    val eigen = when (val r = SymmetricEigenSolver.solve(matrix)) {
      is EigenResult.Ok -> r.value
      is EigenResult.Err -> throw IllegalStateException("SymmetricEigenSolver failed: ${r.failure}")
    }
    val vals = eigen.copyEigenvalues()
    var q = eigen.copyEigenvectors()
    // Ensure right-handed frame det(Q) = +1 by flipping last column if needed.
    if (RelativityTensorEngine.det3x3(q) < 0.0) {
      val rows = Array(3) { row ->
        DoubleArray(3) { col -> if (col == 2) -q[row, col] else q[row, col] }
      }
      q = (DenseMatrix.fromRows(rows) as LinearAlgebraResult.Ok).value
    }
    return PrincipalInertiaResult(Vec3(vals[0], vals[1], vals[2]), q)
  }

  companion object {
    fun fromComponents(
      ixx: Double,
      iyy: Double,
      izz: Double,
      ixy: Double = 0.0,
      ixz: Double = 0.0,
      iyz: Double = 0.0,
    ): InertiaTensor {
      val rows = arrayOf(
        doubleArrayOf(ixx, ixy, ixz),
        doubleArrayOf(ixy, iyy, iyz),
        doubleArrayOf(ixz, iyz, izz),
      )
      return fromMatrix((DenseMatrix.fromRows(rows) as LinearAlgebraResult.Ok).value)
    }

    fun fromMatrix(matrix: DenseMatrix, symTol: Double = 1e-10): InertiaTensor {
      require(matrix.rows == 3 && matrix.cols == 3) { "Inertia tensor must be 3×3" }
      val sym = (matrix.isSymmetric(absTol = symTol, relTol = symTol) as LinearAlgebraResult.Ok).value
      require(sym) { "Inertia tensor must be symmetric within tolerance $symTol" }
      return InertiaTensor(matrix)
    }

    /** Constructs inertia tensor of discrete point masses `(massKg, positionM)` about the origin. */
    fun fromPointMasses(masses: List<Pair<Double, Vec3>>): InertiaTensor {
      var ixx = 0.0
      var iyy = 0.0
      var izz = 0.0
      var ixy = 0.0
      var ixz = 0.0
      var iyz = 0.0
      for ((m, p) in masses) {
        require(m.isFinite() && m >= 0.0) { "Mass must be finite and >= 0, got $m" }
        require(p.isFinite()) { "Position must be finite" }
        ixx += m * (p.y * p.y + p.z * p.z)
        iyy += m * (p.x * p.x + p.z * p.z)
        izz += m * (p.x * p.x + p.y * p.y)
        ixy -= m * p.x * p.y
        ixz -= m * p.x * p.z
        iyz -= m * p.y * p.z
      }
      return fromComponents(ixx, iyy, izz, ixy, ixz, iyz)
    }

    /** Uniform solid sphere of mass `M` and radius `R` about its center. */
    fun solidSphere(massKg: Double, radiusM: Double): InertiaTensor {
      require(massKg >= 0.0 && radiusM >= 0.0)
      val i = 0.4 * massKg * radiusM * radiusM
      return fromComponents(i, i, i)
    }

    /** Uniform hollow spherical shell of mass `M` and radius `R` about its center. */
    fun hollowSphere(massKg: Double, radiusM: Double): InertiaTensor {
      require(massKg >= 0.0 && radiusM >= 0.0)
      val i = (2.0 / 3.0) * massKg * radiusM * radiusM
      return fromComponents(i, i, i)
    }

    /** Uniform solid cylinder of mass `M`, radius `R`, length `L` aligned with the Z axis. */
    fun solidCylinder(massKg: Double, radiusM: Double, lengthM: Double): InertiaTensor {
      require(massKg >= 0.0 && radiusM >= 0.0 && lengthM >= 0.0)
      val izz = 0.5 * massKg * radiusM * radiusM
      val iperp = massKg * (3.0 * radiusM * radiusM + lengthM * lengthM) / 12.0
      return fromComponents(iperp, iperp, izz)
    }

    /** Uniform solid rectangular box of mass `M` and edge lengths `(lx, ly, lz)` about its center. */
    fun solidBox(massKg: Double, lxM: Double, lyM: Double, lzM: Double): InertiaTensor {
      require(massKg >= 0.0 && lxM >= 0.0 && lyM >= 0.0 && lzM >= 0.0)
      val c = massKg / 12.0
      return fromComponents(
        ixx = c * (lyM * lyM + lzM * lzM),
        iyy = c * (lxM * lxM + lzM * lzM),
        izz = c * (lxM * lxM + lyM * lyM),
      )
    }

    /** Uniform slender rod of mass `M` and length `L` aligned with the Z axis about its center. */
    fun thinRod(massKg: Double, lengthM: Double): InertiaTensor {
      require(massKg >= 0.0 && lengthM >= 0.0)
      val iperp = (massKg * lengthM * lengthM) / 12.0
      return fromComponents(iperp, iperp, 0.0)
    }
  }
}

/**
 * Shared factory and validation helpers for Minkowski spacetime, Lorentz transformations,
 * electromagnetic field tensors, rigid-body inertia tensors, and 3D rotations.
 *
 * Pure Kotlin/JVM module reusing [DenseMatrix], [SymmetricEigenSolver], and [Vec3].
 */
object RelativityTensorEngine {
  /** Returns the 4×4 Minkowski metric matrix `η_{μν}` for the requested [signature]. */
  fun minkowskiMetric(signature: MetricSignature = MetricSignature.TIMELIKE_PLUS): DenseMatrix =
    (DenseMatrix.diagonal(signature.diag.copyOf()) as LinearAlgebraResult.Ok).value

  /** Verifies whether 4×4 matrix `Λ` satisfies `Λᵀ η Λ = η` within [tol]. */
  fun isLorentzMatrix(
    matrix: DenseMatrix,
    tol: Double = 1e-11,
    signature: MetricSignature = MetricSignature.TIMELIKE_PLUS,
  ): Boolean {
    if (matrix.rows != 4 || matrix.cols != 4) return false
    val eta = minkowskiMetric(signature)
    val left = (matrix.transpose().multiply(eta) as LinearAlgebraResult.Ok).value
    val prod = (left.multiply(matrix) as LinearAlgebraResult.Ok).value
    val diff = (prod.subtract(eta) as LinearAlgebraResult.Ok).value
    for (i in 0..3) {
      for (j in 0..3) {
        if (abs(diff[i, j]) > tol) return false
      }
    }
    return true
  }

  /**
   * Computes exact relativistic velocity addition `u'` of velocity [objectVelocityMPerS] measured
   * in frame `S` as observed in frame `S'` moving at [frameBoost].
   */
  fun addVelocities(objectVelocityMPerS: Vec3, frameBoost: LorentzBoost): Vec3 {
    val c = PhysicalConstants.SPEED_OF_LIGHT_C
    val b = frameBoost.betaVector
    val b2 = b.magnitudeSquared()
    if (b2 == 0.0) return objectVelocityMPerS
    val uBeta = Vec3(objectVelocityMPerS.x / c, objectVelocityMPerS.y / c, objectVelocityMPerS.z / c)
    val uDotB = uBeta.dot(b)
    val denom = 1.0 - uDotB
    require(denom > 0.0) { "Invalid velocity addition denominator: $denom" }
    val invGamma = 1.0 / frameBoost.gamma
    val parallelScale = (uDotB / b2) * (1.0 - invGamma) - 1.0
    val uPrimeBeta = (uBeta * invGamma + b * parallelScale) / denom
    return uPrimeBeta * c
  }

  /** Exact cofactor determinant of a 3×3 matrix. */
  internal fun det3x3(m: DenseMatrix): Double {
    require(m.rows == 3 && m.cols == 3) { "Expected 3×3 matrix" }
    return m[0, 0] * (m[1, 1] * m[2, 2] - m[1, 2] * m[2, 1]) -
      m[0, 1] * (m[1, 0] * m[2, 2] - m[1, 2] * m[2, 0]) +
      m[0, 2] * (m[1, 0] * m[2, 1] - m[1, 1] * m[2, 0])
  }
}
