package com.example.physics.mechanics

import com.example.physics.foundations.InertiaTensor
import com.example.physics.foundations.PhysicalConstants
import com.example.physics.foundations.Quaternion
import com.example.physics.math.DenseMatrix
import com.example.physics.math.Vec3
import com.example.physics.waves.CoupledOscillatorsEigenSolution
import com.example.physics.waves.CoupledOscillatorsEngine
import com.example.physics.waves.CoupledOscillatorsParameters
import com.example.physics.waves.CoupledOscillatorsSnapshot
import com.example.physics.waves.CoupledPendulumsEigenSolution
import com.example.physics.waves.CoupledPendulumsEngine
import com.example.physics.waves.CoupledPendulumsParameters
import com.example.physics.waves.CoupledPendulumsSnapshot
import com.example.physics.waves.PendulumParameters
import com.example.physics.waves.PendulumPeriodEstimate
import com.example.physics.waves.PendulumSnapshot
import com.example.physics.waves.PhysicalPendulumParameters
import com.example.physics.waves.PhysicalPendulumSnapshot
import com.example.physics.waves.SimplePendulumEngine
import com.example.physics.waves.PhysicalPendulumEngine
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

// ---- Result DTOs for M76–M92 ----

data class CoupledSystemEval(
  val eigenSolution: CoupledOscillatorsEigenSolution,
  val samples: List<CoupledOscillatorsSnapshot>,
  val beatFrequencyHz: Double,
  val beatPeriodS: Double?,
  val maxEnergyDriftJ: Double,
  val scopeNote: String,
  val origin: SolutionOrigin = SolutionOrigin.NUMERICAL_APPROXIMATION,
)

data class CoupledPendulumEval(
  val eigenSolution: CoupledPendulumsEigenSolution,
  val samples: List<CoupledPendulumsSnapshot>,
  val beatFrequencyHz: Double,
  val beatPeriodS: Double?,
  val maxEnergyDriftJ: Double,
  val scopeNote: String,
  val origin: SolutionOrigin = SolutionOrigin.NUMERICAL_APPROXIMATION,
)

data class SimplePendulumEval(
  val parameters: PendulumParameters,
  val periodEstimate: PendulumPeriodEstimate,
  val samples: List<PendulumSnapshot>,
  val maxEnergyDriftJ: Double,
  val scopeNote: String,
  val origin: SolutionOrigin = SolutionOrigin.NUMERICAL_APPROXIMATION,
)

data class PhysicalPendulumEval(
  val parameters: PhysicalPendulumParameters,
  val samples: List<PhysicalPendulumSnapshot>,
  val radiusOfGyrationCmM: Double,
  val conjugatePivotDistanceM: Double,
  val minimumPeriodOffsetM: Double,
  val maxEnergyDriftJ: Double,
  val scopeNote: String,
  val origin: SolutionOrigin = SolutionOrigin.NUMERICAL_APPROXIMATION,
)

data class ElasticDeformationEval(
  val material: IsotropicMaterial,
  val beamResult: BeamBendingResult,
  val axialResult: AxialDeformationResult,
  val thermalElongationM: Double,
  val constrainedThermalStressPa: Double,
  val stiffnessAdmissible: Boolean,
  val scopeNote: String,
  val origin: SolutionOrigin = SolutionOrigin.EXACT_ANALYTICAL,
)

data class StressStrainEval(
  val material: IsotropicMaterial,
  val stress: SymmetricStress3D,
  val strain: SymmetricStrain3D,
  val principalStressesPa: DoubleArray,
  val principalStrains: DoubleArray,
  val vonMisesPa: Double,
  val maxShearStressPa: Double,
  val volumetricStrain: Double,
  val strainEnergyDensityJPerM3: Double,
  val scopeNote: String,
  val origin: SolutionOrigin = SolutionOrigin.EXACT_ANALYTICAL,
)

data class YoungsModulusEval(
  val material: IsotropicMaterial,
  val axialResult: AxialDeformationResult,
  val curvePoints: List<Pair<Double, Double>>, // (strain, stressPa)
  val springStiffnessNPerM: Double,
  val scopeNote: String,
  val origin: SolutionOrigin = SolutionOrigin.EXACT_ANALYTICAL,
)

data class BulkModulusEval(
  val material: IsotropicMaterial,
  val deltaPressurePa: Double,
  val volumetricStrain: Double,
  val deltaVolumeM3: Double,
  val compressibilityPerPa: Double,
  val bulkModulusPa: Double,
  val curvePoints: List<Pair<Double, Double>>, // (deltaPressurePa, -deltaV/V)
  val scopeNote: String,
  val origin: SolutionOrigin = SolutionOrigin.EXACT_ANALYTICAL,
)

data class ShearModulusEval(
  val material: IsotropicMaterial,
  val shaftResult: ShaftTorsionResult,
  val shearModulusPa: Double,
  val curvePoints: List<Pair<Double, Double>>, // (twistRad, torqueNm)
  val scopeNote: String,
  val origin: SolutionOrigin = SolutionOrigin.EXACT_ANALYTICAL,
)

data class HookesLawEval(
  val material: IsotropicMaterial,
  val inputStrain: SymmetricStrain3D,
  val outputStress: SymmetricStress3D,
  val roundTripStrain: SymmetricStrain3D,
  val roundTripMaxError: Double,
  val strainEnergyDensityJPerM3: Double,
  val stiffnessAdmissible: Boolean,
  val scopeNote: String,
  val origin: SolutionOrigin = SolutionOrigin.EXACT_ANALYTICAL,
)

data class LagrangianEval(
  val systemName: String,
  val evaluation: GeneralizedEvaluation,
  val trajectory: AnalyticalTrajectory,
  val constrainedMultiplierN: Double?,
  val scopeNote: String,
  val origin: SolutionOrigin = SolutionOrigin.NUMERICAL_APPROXIMATION,
)

data class HamiltonianEval(
  val systemName: String,
  val legendre: LegendreTransformResult,
  val qDotHamilton: DoubleArray,
  val pDotHamilton: DoubleArray,
  val poissonQP: Double,
  val trajectory: AnalyticalTrajectory,
  val scopeNote: String,
  val origin: SolutionOrigin = SolutionOrigin.NUMERICAL_APPROXIMATION,
)

data class GeneralizedCoordinatesEval(
  val rM: Double,
  val phiRad: Double,
  val xM: Double,
  val yM: Double,
  val massMatrix: DenseMatrix,
  val theoreticalMetricPhiPhi: Double,
  val metricError: Double,
  val atwoodConstraintTensionN: Double,
  val atwoodAccelMPerS2: Double,
  val scopeNote: String,
  val origin: SolutionOrigin = SolutionOrigin.NUMERICAL_APPROXIMATION,
)

data class LeastActionSample(val epsilon: Double, val actionJS: Double)

data class LeastActionEval(
  val check: LeastActionCheckResult,
  val sweep: List<LeastActionSample>,
  val classicalPath: List<Pair<Double, Double>>,
  val variedPath: List<Pair<Double, Double>>,
  val scopeNote: String,
  val origin: SolutionOrigin = SolutionOrigin.NUMERICAL_APPROXIMATION,
)

data class SymmetryConservationEval(
  val cyclicResult: SymmetryConservationResult,
  val noetherResult: SymmetryConservationResult,
  val trajectory: AnalyticalTrajectory,
  val scopeNote: String,
  val origin: SolutionOrigin = SolutionOrigin.NUMERICAL_APPROXIMATION,
)

data class RigidBodyDynamicsEval(
  val trajectory: RigidBodyRotationTrajectory,
  val principalMomentsKgM2: Vec3,
  val bodyName: String,
  val scopeNote: String,
  val origin: SolutionOrigin = SolutionOrigin.NUMERICAL_APPROXIMATION,
)

/**
 * Thin, stateless integration facade for Mechanics **`M76–M92`** (`GROUP M-E: Advanced classical mechanics`).
 * Strictly reuses existing accepted EF-2, EF-6A, EF-6B, EF-18, and Waves/Oscillations engines.
 * Contains zero duplicated numerical solvers.
 */
object AdvancedMechanicsLabEngine {

  // ---- M76: Coupled mechanical systems ----
  fun evaluateCoupledMechanicalSystem(
    parameters: CoupledOscillatorsParameters,
    durationS: Double,
    sampleCount: Int = 80,
  ): MechanicsResult<CoupledSystemEval> {
    if (!durationS.isFinite() || durationS <= 0.0 || sampleCount < 4) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("durationS must be > 0 and sampleCount >= 4"))
    }
    return runSafe {
      val engine = CoupledOscillatorsEngine(parameters)
      val samples = ArrayList<CoupledOscillatorsSnapshot>(sampleCount + 1)
      val dt = durationS / sampleCount
      samples.add(engine.snapshot())
      for (i in 1..sampleCount) {
        engine.step(dt)
        samples.add(engine.snapshot())
      }
      val eig = engine.normalModes
      val dOmega = abs(eig.mode2.angularFrequencyRadPerS - eig.mode1.angularFrequencyRadPerS)
      val beatFreq = dOmega / (2.0 * PI)
      val beatPeriod = if (beatFreq > 1e-6) 1.0 / beatFreq else null
      val e0 = samples.first().initialTotalEnergyJ
      val maxDrift = samples.maxOf { abs(it.energy.totalEnergy - e0) }
      CoupledSystemEval(
        eigenSolution = eig,
        samples = samples,
        beatFrequencyHz = beatFreq,
        beatPeriodS = beatPeriod,
        maxEnergyDriftJ = maxDrift,
        scopeNote = "Undamped 2-DOF linear spring-mass system (m₁, m₂, k₁, k_c, k₃); normal modes via CoupledOscillatorsEngine.",
      )
    }
  }

  // ---- M77: Coupled pendulums ----
  fun evaluateCoupledPendulums(
    parameters: CoupledPendulumsParameters,
    durationS: Double,
    sampleCount: Int = 80,
  ): MechanicsResult<CoupledPendulumEval> {
    if (!durationS.isFinite() || durationS <= 0.0 || sampleCount < 4) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("durationS must be > 0 and sampleCount >= 4"))
    }
    return runSafe {
      val engine = CoupledPendulumsEngine(parameters)
      val samples = ArrayList<CoupledPendulumsSnapshot>(sampleCount + 1)
      val dt = durationS / sampleCount
      samples.add(engine.snapshot())
      for (i in 1..sampleCount) {
        engine.step(dt)
        samples.add(engine.snapshot())
      }
      val eig = engine.normalModes
      val dOmega = abs(eig.mode2.angularFrequencyRadPerS - eig.mode1.angularFrequencyRadPerS)
      val beatFreq = dOmega / (2.0 * PI)
      val beatPeriod = if (beatFreq > 1e-6) 1.0 / beatFreq else null
      val e0 = samples.first().initialTotalEnergyJ
      val maxDrift = samples.maxOf { abs(it.energy.totalEnergyJ - e0) }
      CoupledPendulumEval(
        eigenSolution = eig,
        samples = samples,
        beatFrequencyHz = beatFreq,
        beatPeriodS = beatPeriod,
        maxEnergyDriftJ = maxDrift,
        scopeNote = "Small-angle linearized spring-coupled pendulums (sin θ ≈ θ); exact energy exchange shown for symmetric systems.",
      )
    }
  }

  // ---- M78: Simple pendulum ----
  fun evaluateSimplePendulum(
    parameters: PendulumParameters,
    durationS: Double,
    sampleCount: Int = 80,
  ): MechanicsResult<SimplePendulumEval> {
    if (!durationS.isFinite() || durationS <= 0.0 || sampleCount < 4) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("durationS must be > 0 and sampleCount >= 4"))
    }
    return runSafe {
      val engine = SimplePendulumEngine(parameters)
      val samples = ArrayList<PendulumSnapshot>(sampleCount + 1)
      val dt = durationS / sampleCount
      samples.add(engine.snapshot())
      for (i in 1..sampleCount) {
        engine.step(dt)
        samples.add(engine.snapshot())
      }
      val first = samples.first()
      val maxDrift = samples.maxOf { abs(it.energyDriftJ) }
      SimplePendulumEval(
        parameters = parameters,
        periodEstimate = first.periodEstimate,
        samples = samples,
        maxEnergyDriftJ = maxDrift,
        scopeNote = "Rigid massless rod, ideal pivot, zero drag. Compares nonlinear Velocity-Verlet trajectory against small-angle SHM T₀ = 2π√(L/g).",
      )
    }
  }

  // ---- M79 & M80: Physical pendulum & Compound pendulum ----
  fun evaluatePhysicalPendulum(
    parameters: PhysicalPendulumParameters,
    durationS: Double,
    sampleCount: Int = 80,
    compoundFocus: Boolean = false,
  ): MechanicsResult<PhysicalPendulumEval> {
    if (!durationS.isFinite() || durationS <= 0.0 || sampleCount < 4) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("durationS must be > 0 and sampleCount >= 4"))
    }
    return runSafe {
      val engine = PhysicalPendulumEngine(parameters)
      val samples = ArrayList<PhysicalPendulumSnapshot>(sampleCount + 1)
      val dt = durationS / sampleCount
      samples.add(engine.snapshot())
      for (i in 1..sampleCount) {
        engine.step(dt)
        samples.add(engine.snapshot())
      }
      val kCm = sqrt(parameters.centroidalInertiaKgM2 / parameters.massKg)
      val lEq = parameters.equivalentLengthM
      val conjugate = (lEq - parameters.comDistanceM).coerceAtLeast(0.0)
      val maxDrift = samples.maxOf { abs(it.energyDriftJ) }
      val note = if (compoundFocus) {
        "Compound pendulum exhibits reciprocal pivot symmetry: suspending from the centre of oscillation at d₂ = L_eq − d₁ = k_cm²/d₁ yields the identical period. Minimum period occurs at d* = k_cm."
      } else {
        "Rigid body satisfying parallel-axis constraint I ≥ m·d²; nonlinear period matches simple pendulum of equivalent length L_eq = I/(m·d)."
      }
      PhysicalPendulumEval(
        parameters = parameters,
        samples = samples,
        radiusOfGyrationCmM = kCm,
        conjugatePivotDistanceM = conjugate,
        minimumPeriodOffsetM = kCm,
        maxEnergyDriftJ = maxDrift,
        scopeNote = note,
      )
    }
  }

  // ---- M81: Elasticity and deformation ----
  fun evaluateElasticityDeformation(
    youngModulusPa: Double,
    poissonRatio: Double,
    thermalAlphaPerK: Double,
    beamLengthM: Double,
    beamWidthM: Double,
    beamHeightM: Double,
    loadN: Double,
    deltaTK: Double,
  ): MechanicsResult<ElasticDeformationEval> {
    if (!beamLengthM.isFinite() || beamLengthM <= 0.0 || !beamWidthM.isFinite() || beamWidthM <= 0.0 ||
      !beamHeightM.isFinite() || beamHeightM <= 0.0
    ) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("Beam dimensions must be finite and > 0 m"))
    }
    val mat = when (val r = IsotropicMaterial.fromYoungAndPoisson(youngModulusPa, poissonRatio, thermalAlphaPerK, "isotropic")) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    val area = beamWidthM * beamHeightM
    val iRect = (beamWidthM * beamHeightM * beamHeightM * beamHeightM) / 12.0
    val beam = when (
      val b = ElasticityMechanics.beamDeflection(
        BeamLoadCase.CANTILEVER_END_POINT_LOAD, mat, beamLengthM, iRect, loadN, 0.5 * beamHeightM,
      )
    ) {
      is MechanicsResult.Ok -> b.value
      is MechanicsResult.Err -> return b
    }
    val axial = when (val a = ElasticityMechanics.axialCompositeBar(listOf(AxialBarSegment(beamLengthM, area, mat)), loadN)) {
      is MechanicsResult.Ok -> a.value
      is MechanicsResult.Err -> return a
    }
    val thermal = when (val t = ElasticityMechanics.thermalExpansion(mat, beamLengthM, deltaTK)) {
      is MechanicsResult.Ok -> t.value
      is MechanicsResult.Err -> return t
    }
    return MechanicsResult.Ok(
      ElasticDeformationEval(
        material = mat,
        beamResult = beam,
        axialResult = axial,
        thermalElongationM = thermal.first,
        constrainedThermalStressPa = thermal.second,
        stiffnessAdmissible = mat.isConstitutiveMatrixAdmissible(),
        scopeNote = "Infinitesimal-strain linear isotropic elasticity (E > 0, −1 < ν < 0.5); excludes yielding, plasticity, buckling, and creep.",
      ),
    )
  }

  // ---- M82: Stress and strain ----
  fun evaluateStressStrain(
    youngModulusPa: Double,
    poissonRatio: Double,
    sxxPa: Double,
    syyPa: Double,
    szzPa: Double,
    sxyPa: Double,
  ): MechanicsResult<StressStrainEval> {
    val mat = when (val r = IsotropicMaterial.fromYoungAndPoisson(youngModulusPa, poissonRatio)) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    return runSafe {
      val stress = SymmetricStress3D(sxxPa, syyPa, szzPa, sxyPa, 0.0, 0.0)
      val strain = ElasticityMechanics.strainFromStress(mat, stress)
      val u = ElasticityMechanics.strainEnergyDensityJPerM3(stress, strain)
      StressStrainEval(
        material = mat,
        stress = stress,
        strain = strain,
        principalStressesPa = stress.principalStressesPa(),
        principalStrains = strain.principalStrains(),
        vonMisesPa = stress.vonMisesPa,
        maxShearStressPa = stress.maxShearStressPa(),
        volumetricStrain = strain.volumetricStrain,
        strainEnergyDensityJPerM3 = u,
        scopeNote = "Symmetric Cauchy stress σ (tension positive) and infinitesimal strain ε = ½(∇u + ∇uᵀ); Mohr's circle uses σ_xx, σ_yy, τ_xy plane.",
      )
    }
  }

  // ---- M83: Young's modulus ----
  fun evaluateYoungsModulus(
    youngModulusPa: Double,
    poissonRatio: Double,
    lengthM: Double,
    areaM2: Double,
    axialForceN: Double,
  ): MechanicsResult<YoungsModulusEval> {
    val mat = when (val r = IsotropicMaterial.fromYoungAndPoisson(youngModulusPa, poissonRatio)) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    val axial = when (val a = ElasticityMechanics.axialCompositeBar(listOf(AxialBarSegment(lengthM, areaM2, mat)), axialForceN)) {
      is MechanicsResult.Ok -> a.value
      is MechanicsResult.Err -> return a
    }
    val maxStrain = maxOf(0.002, abs(axial.segmentStrains.first()) * 1.4)
    val curve = (0..20).map { i ->
      val eps = -maxStrain * 0.25 + maxStrain * 1.25 * (i / 20.0)
      eps to mat.youngModulusPa * eps
    }
    val kAxial = mat.youngModulusPa * areaM2 / lengthM
    return MechanicsResult.Ok(
      YoungsModulusEval(
        material = mat,
        axialResult = axial,
        curvePoints = curve,
        springStiffnessNPerM = kAxial,
        scopeNote = "Linear uniaxial regime σ = E·ε (valid below proportional/yield limit); axial stiffness k = E·A/L.",
      ),
    )
  }

  // ---- M84: Bulk modulus ----
  fun evaluateBulkModulus(
    youngModulusPa: Double,
    poissonRatio: Double,
    initialVolumeM3: Double,
    deltaPressurePa: Double,
  ): MechanicsResult<BulkModulusEval> {
    if (!initialVolumeM3.isFinite() || initialVolumeM3 <= 0.0) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("initialVolumeM3 must be finite and > 0 m³"))
    }
    val mat = when (val r = IsotropicMaterial.fromYoungAndPoisson(youngModulusPa, poissonRatio)) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    val epsV = when (val v = ElasticityMechanics.volumetricStrainUnderPressure(mat, deltaPressurePa)) {
      is MechanicsResult.Ok -> v.value
      is MechanicsResult.Err -> return v
    }
    val dV = epsV * initialVolumeM3
    val pSpan = maxOf(1e7, abs(deltaPressurePa) * 1.5)
    val curve = (0..20).map { i ->
      val dp = pSpan * (i / 20.0)
      dp to (dp / mat.bulkModulusPa)
    }
    return MechanicsResult.Ok(
      BulkModulusEval(
        material = mat,
        deltaPressurePa = deltaPressurePa,
        volumetricStrain = epsV,
        deltaVolumeM3 = dV,
        compressibilityPerPa = mat.compressibilityPerPa,
        bulkModulusPa = mat.bulkModulusPa,
        curvePoints = curve,
        scopeNote = "Isothermal small-compression law ΔV/V = −ΔP/K with K = E / [3(1 − 2ν)]; K → ∞ as ν → 0.5 (incompressible limit).",
      ),
    )
  }

  // ---- M85: Shear modulus ----
  fun evaluateShearModulus(
    youngModulusPa: Double,
    poissonRatio: Double,
    outerRadiusM: Double,
    innerRadiusM: Double,
    lengthM: Double,
    torqueNm: Double,
  ): MechanicsResult<ShearModulusEval> {
    val mat = when (val r = IsotropicMaterial.fromYoungAndPoisson(youngModulusPa, poissonRatio)) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    val shaft = when (val s = ElasticityMechanics.circularShaftTorsion(mat, outerRadiusM, lengthM, torqueNm, innerRadiusM)) {
      is MechanicsResult.Ok -> s.value
      is MechanicsResult.Err -> return s
    }
    val span = maxOf(100.0, abs(torqueNm) * 1.5)
    val curve = (0..20).map { i ->
      val t = -span + 2.0 * span * (i / 20.0)
      val phi = t * lengthM / (mat.shearModulusPa * shaft.polarMomentM4)
      phi to t
    }
    return MechanicsResult.Ok(
      ShearModulusEval(
        material = mat,
        shaftResult = shaft,
        shearModulusPa = mat.shearModulusPa,
        curvePoints = curve,
        scopeNote = "Linear circular-shaft torsion φ = T L / (G J) with G = E / [2(1 + ν)]; requires r_inner < r_outer.",
      ),
    )
  }

  // ---- M86: Hooke's law ----
  fun evaluateHookesLaw3D(
    youngModulusPa: Double,
    poissonRatio: Double,
    exx: Double,
    eyy: Double,
    ezz: Double,
    gammaXY: Double,
  ): MechanicsResult<HookesLawEval> {
    val mat = when (val r = IsotropicMaterial.fromYoungAndPoisson(youngModulusPa, poissonRatio)) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    return runSafe {
      val eps = SymmetricStrain3D(exx, eyy, ezz, 0.5 * gammaXY, 0.0, 0.0)
      val sig = ElasticityMechanics.stressFromStrain(mat, eps)
      val epsBack = ElasticityMechanics.strainFromStress(mat, sig)
      val err = maxOf(
        abs(epsBack.exx - eps.exx),
        abs(epsBack.eyy - eps.eyy),
        abs(epsBack.ezz - eps.ezz),
        abs(epsBack.exy - eps.exy),
      )
      val u = ElasticityMechanics.strainEnergyDensityJPerM3(sig, eps)
      HookesLawEval(
        material = mat,
        inputStrain = eps,
        outputStress = sig,
        roundTripStrain = epsBack,
        roundTripMaxError = err,
        strainEnergyDensityJPerM3 = u,
        stiffnessAdmissible = mat.isConstitutiveMatrixAdmissible(),
        scopeNote = "Generalized 3D isotropic Hooke's law σ = λ tr(ε)I + 2Gε (engineering shear γ = 2ε_xy); Voigt matrix SPD verified via Cholesky.",
      )
    }
  }

  // ---- M87: Lagrangian mechanics ----
  fun evaluateLagrangianSystem(
    systemPreset: Int, // 0 = Simple Pendulum, 1 = Double Pendulum, 2 = Harmonic Oscillator
    massKg: Double,
    lengthOrK: Double,
    initialQ: Double,
    initialQDot: Double,
    durationS: Double,
  ): MechanicsResult<LagrangianEval> {
    if (!massKg.isFinite() || massKg <= 0.0 || !lengthOrK.isFinite() || lengthOrK <= 0.0 ||
      !initialQ.isFinite() || !initialQDot.isFinite() || !durationS.isFinite() || durationS <= 0.0
    ) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("Parameters must be finite and positive where required"))
    }
    val (sys, q0, v0) = when (systemPreset) {
      1 -> Triple(
        AnalyticalSystems.doublePendulum(massKg, massKg, lengthOrK, lengthOrK * 0.85),
        doubleArrayOf(initialQ, initialQ * 0.5),
        doubleArrayOf(initialQDot, 0.0),
      )
      2 -> Triple(
        AnalyticalSystems.harmonicOscillator(massKg, lengthOrK),
        doubleArrayOf(initialQ),
        doubleArrayOf(initialQDot),
      )
      else -> Triple(
        AnalyticalSystems.simplePendulum(massKg, lengthOrK),
        doubleArrayOf(initialQ),
        doubleArrayOf(initialQDot),
      )
    }
    val ev = when (val r = AnalyticalMechanicsEngine.evaluateLagrangian(sys, q0, v0)) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    val traj = when (val r = AnalyticalMechanicsEngine.integrateLagrangian(sys, q0, v0, 0.0, durationS)) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    return MechanicsResult.Ok(
      LagrangianEval(
        systemName = sys.name,
        evaluation = ev,
        trajectory = traj,
        constrainedMultiplierN = null,
        scopeNote = "Numerical Euler–Lagrange evolution (central FD + EF-5 Dormand–Prince 5(4)); not a symbolic CAS.",
      ),
    )
  }

  // ---- M88: Hamiltonian mechanics ----
  fun evaluateHamiltonianSystem(
    massKg: Double,
    stiffnessK: Double,
    q0: Double,
    p0: Double,
    durationS: Double,
    nonlinearPendulum: Boolean = false,
  ): MechanicsResult<HamiltonianEval> {
    if (!massKg.isFinite() || massKg <= 0.0 || !stiffnessK.isFinite() || stiffnessK <= 0.0 ||
      !q0.isFinite() || !p0.isFinite() || !durationS.isFinite() || durationS <= 0.0
    ) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("Parameters must be finite and positive"))
    }
    val natSys = if (nonlinearPendulum) {
      AnalyticalSystems.simplePendulum(massKg, stiffnessK)
    } else {
      AnalyticalSystems.harmonicOscillator(massKg, stiffnessK)
    }
    val leg = when (val r = AnalyticalMechanicsEngine.legendreFromMomentum(natSys, doubleArrayOf(q0), doubleArrayOf(p0))) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    val hSys = AnalyticalMechanicsEngine.hamiltonianOf(natSys)
    val (qd, pd) = when (val r = AnalyticalMechanicsEngine.hamiltonsEquations(hSys, doubleArrayOf(q0), doubleArrayOf(p0))) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    val pb = when (
      val r = AnalyticalMechanicsEngine.poissonBracket(1, { q, _, _ -> q[0] }, { _, p, _ -> p[0] }, doubleArrayOf(q0), doubleArrayOf(p0))
    ) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    val traj = when (val r = AnalyticalMechanicsEngine.integrateHamiltonian(hSys, doubleArrayOf(q0), doubleArrayOf(p0), 0.0, durationS)) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    return MechanicsResult.Ok(
      HamiltonianEval(
        systemName = hSys.name,
        legendre = leg,
        qDotHamilton = qd,
        pDotHamilton = pd,
        poissonQP = pb,
        trajectory = traj,
        scopeNote = "Exact Legendre transform (q, p, H) with Hamilton's equations q̇ = ∂H/∂p, ṗ = −∂H/∂q and canonical bracket {q, p} = 1.",
      ),
    )
  }

  // ---- M89: Generalized coordinates ----
  fun evaluateGeneralizedCoordinates(
    massKg: Double,
    rM: Double,
    phiRad: Double,
    atwoodM1Kg: Double,
    atwoodM2Kg: Double,
  ): MechanicsResult<GeneralizedCoordinatesEval> {
    if (!massKg.isFinite() || massKg <= 0.0 || !rM.isFinite() || rM <= 0.0 || !phiRad.isFinite() ||
      !atwoodM1Kg.isFinite() || atwoodM1Kg <= 0.0 || !atwoodM2Kg.isFinite() || atwoodM2Kg <= 0.0
    ) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("Masses and radius r must be finite and > 0"))
    }
    val mapping = AnalyticalSystems.polarParticleMapping(massKg)
    val mMat = when (val r = AnalyticalMechanicsEngine.inducedMassMatrix(mapping, doubleArrayOf(rM, phiRad))) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    val theoreticalPhiPhi = massKg * rM * rM
    val atwood = AnalyticalSystems.unconstrainedAtwoodPair(atwoodM1Kg, atwoodM2Kg)
    val rope = AnalyticalSystems.atwoodRopeConstraint(2.0)
    val con = when (
      val r = AnalyticalMechanicsEngine.computeConstrainedAcceleration(
        atwood, rope, doubleArrayOf(-1.0, -1.0), doubleArrayOf(0.0, 0.0),
      )
    ) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    return MechanicsResult.Ok(
      GeneralizedCoordinatesEval(
        rM = rM,
        phiRad = phiRad,
        xM = rM * cos(phiRad),
        yM = rM * sin(phiRad),
        massMatrix = mMat,
        theoreticalMetricPhiPhi = theoreticalPhiPhi,
        metricError = abs(mMat[1, 1] - theoreticalPhiPhi),
        atwoodConstraintTensionN = con.copyMultipliers()[0],
        atwoodAccelMPerS2 = con.copyQDDot()[0],
        scopeNote = "Induced kinetic metric M(q) = Jᵀ M_cart J in polar (r, φ) plus KKT Lagrange multiplier λ = T on a constrained Atwood pair.",
      ),
    )
  }

  // ---- M90: Principle of least action ----
  fun evaluateLeastAction(
    massKg: Double,
    gravityOrK: Double,
    durationS: Double,
    epsilon: Double,
    harmonicK: Int,
    freeFallMode: Boolean = true,
  ): MechanicsResult<LeastActionEval> {
    if (!massKg.isFinite() || massKg <= 0.0 || !gravityOrK.isFinite() || gravityOrK <= 0.0 ||
      !durationS.isFinite() || durationS <= 0.0 || !epsilon.isFinite() || epsilon <= 0.0 || harmonicK < 1
    ) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("Invalid action variational parameters"))
    }
    val sys: LagrangianSystem
    val qClass: (Double) -> DoubleArray
    val qDotClass: (Double) -> DoubleArray
    if (freeFallMode) {
      val g = gravityOrK
      val v0 = 0.5 * g * durationS
      sys = object : LagrangianSystem {
        override val name = "1D Free Fall"
        override val dof = 1
        override fun lagrangian(q: DoubleArray, qDot: DoubleArray, t: Double): Double =
          0.5 * massKg * qDot[0] * qDot[0] - massKg * g * q[0]
      }
      qClass = { t -> doubleArrayOf(v0 * t - 0.5 * g * t * t) }
      qDotClass = { t -> doubleArrayOf(v0 - g * t) }
    } else {
      val k = gravityOrK
      val omega = sqrt(k / massKg)
      sys = AnalyticalSystems.harmonicOscillator(massKg, k)
      qClass = { t -> doubleArrayOf(cos(omega * t)) }
      qDotClass = { t -> doubleArrayOf(-omega * sin(omega * t)) }
    }
    val check = when (
      val r = AnalyticalMechanicsEngine.verifyLeastActionStationarity(
        sys, qClass, qDotClass, 0.0, durationS, 0, epsilon, harmonicK,
      )
    ) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    val maxEps = maxOf(0.5, epsilon * 4.0)
    val sweep = (-8..8).mapNotNull { i ->
      val e = maxEps * (i / 8.0)
      val freq = harmonicK * PI / durationS
      val s = AnalyticalMechanicsEngine.computeAction(
        sys,
        { t -> doubleArrayOf(qClass(t)[0] + e * sin(freq * t)) },
        { t -> doubleArrayOf(qDotClass(t)[0] + e * freq * cos(freq * t)) },
        0.0, durationS, 120,
      )
      (s as? MechanicsResult.Ok)?.value?.let { LeastActionSample(e, it.actionJS) }
    }
    val freq = harmonicK * PI / durationS
    val cPath = (0..40).map { i ->
      val t = durationS * i / 40.0
      t to qClass(t)[0]
    }
    val vPath = (0..40).map { i ->
      val t = durationS * i / 40.0
      t to (qClass(t)[0] + maxOf(epsilon, 0.25) * sin(freq * t))
    }
    return MechanicsResult.Ok(
      LeastActionEval(
        check = check,
        sweep = sweep,
        classicalPath = cPath,
        variedPath = vPath,
        scopeNote = "Hamilton's principle S[q] = ∫L dt via EF-2 composite Simpson 1/3 with fixed-endpoint variation η(t) = ε sin(kπt/T). Note: classical paths are stationary (δS = 0), not always global minima beyond conjugate points.",
      ),
    )
  }

  // ---- M91: Conservation laws and symmetries ----
  fun evaluateSymmetryConservation(
    massKg: Double,
    r0M: Double,
    vPhi0MPerS: Double,
    durationS: Double,
    centralForceKappa: Double = 4.0,
  ): MechanicsResult<SymmetryConservationEval> {
    if (!massKg.isFinite() || massKg <= 0.0 || !r0M.isFinite() || r0M <= 0.0 ||
      !vPhi0MPerS.isFinite() || !durationS.isFinite() || durationS <= 0.0 || !centralForceKappa.isFinite() || centralForceKappa < 0.0
    ) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("Parameters must be finite and positive (r₀ > 0, m > 0)"))
    }
    val sys = AnalyticalSystems.centralForcePolar(massKg) { r ->
      val safeR = r.coerceAtLeast(0.05)
      -centralForceKappa / safeR
    }
    val phiDot0 = vPhi0MPerS / r0M
    val traj = when (
      val r = AnalyticalMechanicsEngine.integrateLagrangian(
        sys, doubleArrayOf(r0M, 0.0), doubleArrayOf(0.0, phiDot0), 0.0, durationS,
      )
    ) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    val cyclic = when (val r = AnalyticalMechanicsEngine.checkCyclicCoordinate(sys, traj, 1, 1e-4)) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    val noether = when (val r = AnalyticalMechanicsEngine.checkNoetherCharge(sys, traj, { doubleArrayOf(0.0, 1.0) }, 1e-4)) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    return MechanicsResult.Ok(
      SymmetryConservationEval(
        cyclicResult = cyclic,
        noetherResult = noether,
        trajectory = traj,
        scopeNote = "Noether rotational symmetry δφ = 1 (cyclic coordinate ∂L/∂φ = 0) yields conserved angular momentum L_z = p_φ = m r² φ̇.",
      ),
    )
  }

  // ---- M92: Rigid-body dynamics ----
  fun evaluateRigidBodyDynamics(
    massKg: Double,
    dimX: Double,
    dimY: Double,
    dimZ: Double,
    omegaX: Double,
    omegaY: Double,
    omegaZ: Double,
    torqueZNm: Double,
    durationS: Double,
  ): MechanicsResult<RigidBodyDynamicsEval> {
    if (!massKg.isFinite() || massKg <= 0.0 || !dimX.isFinite() || dimX <= 0.0 ||
      !dimY.isFinite() || dimY <= 0.0 || !dimZ.isFinite() || dimZ <= 0.0 ||
      !durationS.isFinite() || durationS <= 0.0
    ) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("Mass, box dimensions, and duration must be > 0"))
    }
    val inertia = InertiaTensor.solidBox(massKg, dimX, dimY, dimZ)
    val initial = RigidBodyState(
      orientation = Quaternion.IDENTITY,
      omegaBodyRadPerS = Vec3(omegaX, omegaY, omegaZ),
    )
    val traj = when (
      val r = RigidBodyMechanics.simulateRotation(
        initialState = initial,
        inertiaBody = inertia,
        durationS = durationS,
        outputStepS = durationS / 48.0,
        torqueBodyNm = { _, _, _ -> Vec3(0.0, 0.0, torqueZNm) },
      )
    ) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    val principals = Vec3(inertia.matrix[0, 0], inertia.matrix[1, 1], inertia.matrix[2, 2])
    return MechanicsResult.Ok(
      RigidBodyDynamicsEval(
        trajectory = traj,
        principalMomentsKgM2 = principals,
        bodyName = "Solid Asymmetric Box",
        scopeNote = "3D Euler rotational dynamics with unit-quaternion orientation integration (EF-6B RigidBodyMechanics). Fixed-COM frame; excludes translational force coupling.",
      ),
    )
  }

  private inline fun <T> runSafe(block: () -> T): MechanicsResult<T> = try {
    MechanicsResult.Ok(block())
  } catch (e: IllegalArgumentException) {
    MechanicsResult.Err(MechanicsFailure.InvalidInput(e.message ?: "Invalid physical input"))
  } catch (e: ArithmeticException) {
    MechanicsResult.Err(MechanicsFailure.NumericalFailure(e.message ?: "Numerical failure"))
  }
}
