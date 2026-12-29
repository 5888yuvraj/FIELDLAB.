package com.example.physics.mechanics

import com.example.physics.math.CholeskyDecomposition
import com.example.physics.math.DenseMatrix
import com.example.physics.math.EigenResult
import com.example.physics.math.LinearAlgebraResult
import com.example.physics.math.SymmetricEigenSolver
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Small-strain linear **isotropic elastic material** in coherent SI units (Pa, 1/K) (M81–M86).
 *
 * Thermodynamic admissibility conditions enforced at construction:
 * - `E > 0`, `G > 0`, `K > 0`, `-1 < ν < 0.5`.
 * - Scope note: valid for infinitesimal-strain linear isotropic materials only; does NOT model
 *   plasticity, viscoelasticity, anisotropy, or finite-strain hyperelasticity.
 */
data class IsotropicMaterial(
  val youngModulusPa: Double,
  val poissonRatio: Double,
  val thermalExpansionPerK: Double = 0.0,
  val name: String = "custom",
) {
  init {
    require(youngModulusPa.isFinite() && youngModulusPa > 0.0) { "Young's modulus E must be > 0, got $youngModulusPa" }
    require(poissonRatio.isFinite() && poissonRatio > -1.0 && poissonRatio < 0.5) {
      "Poisson ratio ν must lie in (-1, 0.5) for thermodynamic stability, got $poissonRatio"
    }
    require(thermalExpansionPerK.isFinite()) { "thermalExpansionPerK must be finite" }
  }

  /** Shear modulus `G = E / (2(1 + ν))` (Pa, M85). */
  val shearModulusPa: Double get() = youngModulusPa / (2.0 * (1.0 + poissonRatio))

  /** Bulk modulus `K = E / (3(1 - 2ν))` (Pa, M84). */
  val bulkModulusPa: Double get() = youngModulusPa / (3.0 * (1.0 - 2.0 * poissonRatio))

  /** Isothermal compressibility `β = 1 / K` (Pa⁻¹). */
  val compressibilityPerPa: Double get() = 1.0 / bulkModulusPa

  /** First Lamé parameter `λ = E ν / ((1 + ν)(1 - 2ν))` (Pa). */
  val lameFirstPa: Double get() = (youngModulusPa * poissonRatio) / ((1.0 + poissonRatio) * (1.0 - 2.0 * poissonRatio))

  /**
   * 6×6 Voigt stiffness matrix `C` mapping `[ε_xx, ε_yy, ε_zz, γ_yz, γ_xz, γ_xy]` to
   * `[σ_xx, σ_yy, σ_zz, τ_yz, τ_xz, τ_xy]` (engineering shear strain `γ = 2ε`).
   */
  fun voigtStiffnessMatrix(): DenseMatrix {
    val lam = lameFirstPa
    val mu = shearModulusPa
    val c11 = lam + 2.0 * mu
    val rows = arrayOf(
      doubleArrayOf(c11, lam, lam, 0.0, 0.0, 0.0),
      doubleArrayOf(lam, c11, lam, 0.0, 0.0, 0.0),
      doubleArrayOf(lam, lam, c11, 0.0, 0.0, 0.0),
      doubleArrayOf(0.0, 0.0, 0.0, mu, 0.0, 0.0),
      doubleArrayOf(0.0, 0.0, 0.0, 0.0, mu, 0.0),
      doubleArrayOf(0.0, 0.0, 0.0, 0.0, 0.0, mu),
    )
    return (DenseMatrix.fromRows(rows) as LinearAlgebraResult.Ok).value
  }

  /** 6×6 Voigt compliance matrix `S = C⁻¹`. */
  fun voigtComplianceMatrix(): DenseMatrix {
    val invE = 1.0 / youngModulusPa
    val off = -poissonRatio * invE
    val invG = 1.0 / shearModulusPa
    val rows = arrayOf(
      doubleArrayOf(invE, off, off, 0.0, 0.0, 0.0),
      doubleArrayOf(off, invE, off, 0.0, 0.0, 0.0),
      doubleArrayOf(off, off, invE, 0.0, 0.0, 0.0),
      doubleArrayOf(0.0, 0.0, 0.0, invG, 0.0, 0.0),
      doubleArrayOf(0.0, 0.0, 0.0, 0.0, invG, 0.0),
      doubleArrayOf(0.0, 0.0, 0.0, 0.0, 0.0, invG),
    )
    return (DenseMatrix.fromRows(rows) as LinearAlgebraResult.Ok).value
  }

  /** Verifies symmetry and positive-definiteness of the 6×6 Voigt stiffness matrix via Cholesky. */
  fun isConstitutiveMatrixAdmissible(): Boolean {
    val c = voigtStiffnessMatrix()
    val sym = (c.isSymmetric(1e-12, 1e-10) as LinearAlgebraResult.Ok).value
    return sym && CholeskyDecomposition.factorize(c) is LinearAlgebraResult.Ok
  }

  companion object {
    fun fromYoungAndPoisson(ePa: Double, nu: Double, alphaPerK: Double = 0.0, name: String = "custom"): MechanicsResult<IsotropicMaterial> =
      if (!ePa.isFinite() || ePa <= 0.0 || !nu.isFinite() || nu <= -1.0 || nu >= 0.5 || !alphaPerK.isFinite()) {
        MechanicsResult.Err(MechanicsFailure.PhysicalConstraintViolation("Inadmissible elastic constants: E=$ePa, nu=$nu"))
      } else {
        MechanicsResult.Ok(IsotropicMaterial(ePa, nu, alphaPerK, name))
      }

    fun fromYoungAndShear(ePa: Double, gPa: Double, alphaPerK: Double = 0.0, name: String = "custom"): MechanicsResult<IsotropicMaterial> {
      if (!ePa.isFinite() || ePa <= 0.0 || !gPa.isFinite() || gPa <= 0.0) {
        return MechanicsResult.Err(MechanicsFailure.InvalidInput("E and G must be > 0"))
      }
      val nu = ePa / (2.0 * gPa) - 1.0
      return fromYoungAndPoisson(ePa, nu, alphaPerK, name)
    }

    fun fromYoungAndBulk(ePa: Double, kPa: Double, alphaPerK: Double = 0.0, name: String = "custom"): MechanicsResult<IsotropicMaterial> {
      if (!ePa.isFinite() || ePa <= 0.0 || !kPa.isFinite() || kPa <= 0.0) {
        return MechanicsResult.Err(MechanicsFailure.InvalidInput("E and K must be > 0"))
      }
      val nu = 0.5 * (1.0 - ePa / (3.0 * kPa))
      return fromYoungAndPoisson(ePa, nu, alphaPerK, name)
    }

    fun fromBulkAndShear(kPa: Double, gPa: Double, alphaPerK: Double = 0.0, name: String = "custom"): MechanicsResult<IsotropicMaterial> {
      if (!kPa.isFinite() || kPa <= 0.0 || !gPa.isFinite() || gPa <= 0.0) {
        return MechanicsResult.Err(MechanicsFailure.InvalidInput("K and G must be > 0"))
      }
      val e = (9.0 * kPa * gPa) / (3.0 * kPa + gPa)
      val nu = (3.0 * kPa - 2.0 * gPa) / (2.0 * (3.0 * kPa + gPa))
      return fromYoungAndPoisson(e, nu, alphaPerK, name)
    }

    fun fromLame(lambdaPa: Double, muPa: Double, alphaPerK: Double = 0.0, name: String = "custom"): MechanicsResult<IsotropicMaterial> {
      if (!lambdaPa.isFinite() || !muPa.isFinite() || muPa <= 0.0 || (3.0 * lambdaPa + 2.0 * muPa) <= 0.0) {
        return MechanicsResult.Err(MechanicsFailure.PhysicalConstraintViolation("Inadmissible Lamé parameters: λ=$lambdaPa, μ=$muPa"))
      }
      val e = muPa * (3.0 * lambdaPa + 2.0 * muPa) / (lambdaPa + muPa)
      val nu = lambdaPa / (2.0 * (lambdaPa + muPa))
      return fromYoungAndPoisson(e, nu, alphaPerK, name)
    }
  }
}

/**
 * Symmetric 3×3 Cauchy **stress tensor** `σ` (Pa, tension positive, M82).
 */
data class SymmetricStress3D(
  val sxx: Double,
  val syy: Double,
  val szz: Double,
  val sxy: Double = 0.0,
  val sxz: Double = 0.0,
  val syz: Double = 0.0,
) {
  init {
    require(sxx.isFinite() && syy.isFinite() && szz.isFinite() && sxy.isFinite() && sxz.isFinite() && syz.isFinite()) {
      "Stress components must be finite"
    }
  }

  val tracePa: Double get() = sxx + syy + szz
  val meanNormalStressPa: Double get() = tracePa / 3.0
  val hydrostaticPressurePa: Double get() = -meanNormalStressPa

  fun deviatoric(): SymmetricStress3D {
    val m = meanNormalStressPa
    return SymmetricStress3D(sxx - m, syy - m, szz - m, sxy, sxz, syz)
  }

  /** Equivalent von Mises stress `σ_vm = √(½[(σ_xx-σ_yy)²+(σ_yy-σ_zz)²+(σ_zz-σ_xx)² + 6(σ_xy²+σ_xz²+σ_yz²)])` (Pa). */
  val vonMisesPa: Double
    get() {
      val d1 = sxx - syy
      val d2 = syy - szz
      val d3 = szz - sxx
      val sum = d1 * d1 + d2 * d2 + d3 * d3 + 6.0 * (sxy * sxy + sxz * sxz + syz * syz)
      return sqrt(0.5 * sum)
    }

  fun toMatrix(): DenseMatrix = (DenseMatrix.fromRows(
    arrayOf(doubleArrayOf(sxx, sxy, sxz), doubleArrayOf(sxy, syy, syz), doubleArrayOf(sxz, syz, szz)),
  ) as LinearAlgebraResult.Ok).value

  /** Principal stresses sorted ascending `σ₁ <= σ₂ <= σ₃` (Pa). */
  fun principalStressesPa(): DoubleArray {
    val eig = (SymmetricEigenSolver.solve(toMatrix()) as EigenResult.Ok).value
    return eig.copyEigenvalues()
  }

  /** Maximum shear stress `τ_max = (σ₃ - σ₁) / 2` (Pa). */
  fun maxShearStressPa(): Double {
    val p = principalStressesPa()
    return 0.5 * (p[2] - p[0])
  }
}

/**
 * Symmetric 3×3 infinitesimal **strain tensor** `ε` (dimensionless, tensor shear `ε_ij = ½ γ_ij`, M82).
 */
data class SymmetricStrain3D(
  val exx: Double,
  val eyy: Double,
  val ezz: Double,
  val exy: Double = 0.0,
  val exz: Double = 0.0,
  val eyz: Double = 0.0,
) {
  init {
    require(exx.isFinite() && eyy.isFinite() && ezz.isFinite() && exy.isFinite() && exz.isFinite() && eyz.isFinite()) {
      "Strain components must be finite"
    }
  }

  /** Volumetric strain `ΔV / V = tr(ε) = ε_xx + ε_yy + ε_zz` (small-strain limit). */
  val volumetricStrain: Double get() = exx + eyy + ezz

  fun toMatrix(): DenseMatrix = (DenseMatrix.fromRows(
    arrayOf(doubleArrayOf(exx, exy, exz), doubleArrayOf(exy, eyy, eyz), doubleArrayOf(exz, eyz, ezz)),
  ) as LinearAlgebraResult.Ok).value

  fun principalStrains(): DoubleArray {
    val eig = (SymmetricEigenSolver.solve(toMatrix()) as EigenResult.Ok).value
    return eig.copyEigenvalues()
  }
}

/** Result of axial deformation of a uniform or series composite rod (M83, M86). */
data class AxialBarSegment(val lengthM: Double, val areaM2: Double, val material: IsotropicMaterial)
data class AxialDeformationResult(
  val totalElongationM: Double,
  val segmentElongationsM: List<Double>,
  val segmentStressesPa: List<Double>,
  val segmentStrains: List<Double>,
  val elasticStrainEnergyJ: Double,
)

/** Result of torsion of a circular solid or hollow shaft (M85). */
data class ShaftTorsionResult(
  val polarMomentM4: Double,
  val maxShearStressPa: Double,
  val angleOfTwistRad: Double,
  val torsionalStiffnessNmPerRad: Double,
  val strainEnergyJ: Double,
)

/** Standard analytical Euler–Bernoulli beam loading cases (small deflection, `E I` constant). */
enum class BeamLoadCase {
  CANTILEVER_END_POINT_LOAD,
  CANTILEVER_UNIFORM_DISTRIBUTED_LOAD,
  SIMPLY_SUPPORTED_CENTER_POINT_LOAD,
  SIMPLY_SUPPORTED_UNIFORM_DISTRIBUTED_LOAD,
}

data class BeamBendingResult(
  val flexuralRigidityNm2: Double,
  val maxBendingMomentNm: Double,
  val maxDeflectionM: Double,
  val maxSlopeRad: Double,
  val maxBendingStressPa: Double?, // Null if extremeFiberDistanceM not supplied
)

/**
 * Generalized Hooke's law, strain energy, axial/thermal deformation, circular-shaft torsion, and
 * Euler–Bernoulli beam bending (M81–M86).
 */
object ElasticityMechanics {
  /** Forward Hooke's law: `σ = λ tr(ε) I + 2 G ε` (Pa, M86). */
  fun stressFromStrain(material: IsotropicMaterial, strain: SymmetricStrain3D): SymmetricStress3D {
    val lam = material.lameFirstPa
    val twoG = 2.0 * material.shearModulusPa
    val tr = strain.volumetricStrain
    return SymmetricStress3D(
      sxx = lam * tr + twoG * strain.exx,
      syy = lam * tr + twoG * strain.eyy,
      szz = lam * tr + twoG * strain.ezz,
      sxy = twoG * strain.exy,
      sxz = twoG * strain.exz,
      syz = twoG * strain.eyz,
    )
  }

  /** Inverse Hooke's law: `ε = ((1 + ν)/E) σ - (ν/E) tr(σ) I` (M86). */
  fun strainFromStress(material: IsotropicMaterial, stress: SymmetricStress3D): SymmetricStrain3D {
    val e = material.youngModulusPa
    val nu = material.poissonRatio
    val c1 = (1.0 + nu) / e
    val c2 = (nu / e) * stress.tracePa
    return SymmetricStrain3D(
      exx = c1 * stress.sxx - c2,
      eyy = c1 * stress.syy - c2,
      ezz = c1 * stress.szz - c2,
      exy = c1 * stress.sxy,
      exz = c1 * stress.sxz,
      eyz = c1 * stress.syz,
    )
  }

  /** Elastic strain energy density `u = ½ σ : ε = ½(σ_xx ε_xx + σ_yy ε_yy + σ_zz ε_zz + 2(σ_xy ε_xy + σ_xz ε_xz + σ_yz ε_yz))` (J/m³). */
  fun strainEnergyDensityJPerM3(stress: SymmetricStress3D, strain: SymmetricStrain3D): Double =
    0.5 * (
      stress.sxx * strain.exx + stress.syy * strain.eyy + stress.szz * strain.ezz +
        2.0 * (stress.sxy * strain.exy + stress.sxz * strain.exz + stress.syz * strain.eyz)
      )

  /** Volume change under uniform hydrostatic pressure increase `ΔP`: `ΔV/V = -ΔP / K` (M84). */
  fun volumetricStrainUnderPressure(material: IsotropicMaterial, deltaPressurePa: Double): MechanicsResult<Double> {
    if (!deltaPressurePa.isFinite()) return MechanicsResult.Err(MechanicsFailure.NonFiniteInput("deltaPressurePa must be finite"))
    return MechanicsResult.Ok(-deltaPressurePa / material.bulkModulusPa)
  }

  /** Axial deformation of one or more series-connected segments carrying tensile/compressive load [axialForceN] (M83, M86). */
  fun axialCompositeBar(segments: List<AxialBarSegment>, axialForceN: Double): MechanicsResult<AxialDeformationResult> {
    if (segments.isEmpty() || !axialForceN.isFinite()) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("Non-empty segments and finite axialForceN required"))
    }
    val dLs = ArrayList<Double>(segments.size)
    val stresses = ArrayList<Double>(segments.size)
    val strains = ArrayList<Double>(segments.size)
    var totalDL = 0.0
    var energy = 0.0
    for (seg in segments) {
      if (!seg.lengthM.isFinite() || seg.lengthM <= 0.0 || !seg.areaM2.isFinite() || seg.areaM2 <= 0.0) {
        return MechanicsResult.Err(MechanicsFailure.InvalidInput("Segment length and area must be > 0"))
      }
      val sigma = axialForceN / seg.areaM2
      val eps = sigma / seg.material.youngModulusPa
      val dL = eps * seg.lengthM
      dLs.add(dL); stresses.add(sigma); strains.add(eps)
      totalDL += dL
      energy += 0.5 * axialForceN * dL
    }
    return MechanicsResult.Ok(AxialDeformationResult(totalDL, dLs, stresses, strains, energy))
  }

  /** Free linear thermal elongation `ΔL = α L ΔT` (m) and fully constrained thermal stress `σ = -E α ΔT` (Pa). */
  fun thermalExpansion(material: IsotropicMaterial, lengthM: Double, deltaTK: Double): MechanicsResult<Pair<Double, Double>> {
    if (!lengthM.isFinite() || lengthM <= 0.0 || !deltaTK.isFinite()) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("lengthM > 0 and finite deltaTK required"))
    }
    val dL = material.thermalExpansionPerK * lengthM * deltaTK
    val sigmaConstrained = -material.youngModulusPa * material.thermalExpansionPerK * deltaTK
    return MechanicsResult.Ok(Pair(dL, sigmaConstrained))
  }

  /**
   * Torsion of a uniform circular solid (`innerRadiusM = 0`) or hollow shaft of length [lengthM]
   * carrying torque [torqueNm] (M85).
   */
  fun circularShaftTorsion(
    material: IsotropicMaterial,
    outerRadiusM: Double,
    lengthM: Double,
    torqueNm: Double,
    innerRadiusM: Double = 0.0,
  ): MechanicsResult<ShaftTorsionResult> {
    if (!outerRadiusM.isFinite() || outerRadiusM <= 0.0 || !innerRadiusM.isFinite() ||
      innerRadiusM < 0.0 || innerRadiusM >= outerRadiusM || !lengthM.isFinite() || lengthM <= 0.0 ||
      !torqueNm.isFinite()
    ) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("Invalid shaft geometry or torque"))
    }
    val j = 0.5 * PI * (outerRadiusM.pow(4) - innerRadiusM.pow(4))
    val g = material.shearModulusPa
    val tauMax = abs(torqueNm) * outerRadiusM / j
    val twist = torqueNm * lengthM / (g * j)
    val kTors = (g * j) / lengthM
    val energy = 0.5 * torqueNm * twist
    return MechanicsResult.Ok(ShaftTorsionResult(j, tauMax, twist, kTors, energy))
  }

  /** Euler–Bernoulli flexural bending stress `σ = -M y / I` (Pa). */
  fun bendingStress(momentNm: Double, yFromNeutralAxisM: Double, secondMomentIzzM4: Double): MechanicsResult<Double> {
    if (!momentNm.isFinite() || !yFromNeutralAxisM.isFinite() || !secondMomentIzzM4.isFinite() || secondMomentIzzM4 <= 0.0) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("secondMomentIzzM4 must be > 0 and inputs finite"))
    }
    return MechanicsResult.Ok(-(momentNm * yFromNeutralAxisM) / secondMomentIzzM4)
  }

  /**
   * Analytical Euler–Bernoulli deflection, slope, and peak bending moment for standard beam cases.
   * For point-load cases, [loadMagnitude] is force `P` (N). For UDL cases, [loadMagnitude] is `w` (N/m).
   */
  fun beamDeflection(
    loadCase: BeamLoadCase,
    material: IsotropicMaterial,
    lengthM: Double,
    secondMomentIzzM4: Double,
    loadMagnitude: Double,
    extremeFiberDistanceM: Double? = null,
  ): MechanicsResult<BeamBendingResult> {
    if (!lengthM.isFinite() || lengthM <= 0.0 || !secondMomentIzzM4.isFinite() || secondMomentIzzM4 <= 0.0 || !loadMagnitude.isFinite()) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("lengthM > 0, secondMoment > 0, and finite load required"))
    }
    val ei = material.youngModulusPa * secondMomentIzzM4
    val l = lengthM
    val p = abs(loadMagnitude)
    val (mMax, dMax, sMax) = when (loadCase) {
      BeamLoadCase.CANTILEVER_END_POINT_LOAD ->
        Triple(p * l, (p * l * l * l) / (3.0 * ei), (p * l * l) / (2.0 * ei))
      BeamLoadCase.CANTILEVER_UNIFORM_DISTRIBUTED_LOAD ->
        Triple(0.5 * p * l * l, (p * l.pow(4)) / (8.0 * ei), (p * l * l * l) / (6.0 * ei))
      BeamLoadCase.SIMPLY_SUPPORTED_CENTER_POINT_LOAD ->
        Triple(0.25 * p * l, (p * l * l * l) / (48.0 * ei), (p * l * l) / (16.0 * ei))
      BeamLoadCase.SIMPLY_SUPPORTED_UNIFORM_DISTRIBUTED_LOAD ->
        Triple((p * l * l) / 8.0, (5.0 * p * l.pow(4)) / (384.0 * ei), (p * l * l * l) / (24.0 * ei))
    }
    val sigmaMax = extremeFiberDistanceM?.let { abs(mMax * it) / secondMomentIzzM4 }
    return MechanicsResult.Ok(BeamBendingResult(ei, mMax, dMax, sMax, sigmaMax))
  }
}
