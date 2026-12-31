package com.example.ui.mechanics

import androidx.compose.runtime.Immutable
import com.example.physics.mechanics.AdvancedMechanicsLabEngine
import com.example.physics.mechanics.BulkModulusEval
import com.example.physics.mechanics.CoupledPendulumEval
import com.example.physics.mechanics.CoupledSystemEval
import com.example.physics.mechanics.ElasticDeformationEval
import com.example.physics.mechanics.GeneralizedCoordinatesEval
import com.example.physics.mechanics.HamiltonianEval
import com.example.physics.mechanics.HookesLawEval
import com.example.physics.mechanics.LabMetricValue
import com.example.physics.mechanics.LagrangianEval
import com.example.physics.mechanics.LeastActionEval
import com.example.physics.mechanics.MechanicsResult
import com.example.physics.mechanics.PhysicalPendulumEval
import com.example.physics.mechanics.RigidBodyDynamicsEval
import com.example.physics.mechanics.ShearModulusEval
import com.example.physics.mechanics.SimplePendulumEval
import com.example.physics.mechanics.SolutionOrigin
import com.example.physics.mechanics.StressStrainEval
import com.example.physics.mechanics.SymmetryConservationEval
import com.example.physics.mechanics.YoungsModulusEval
import com.example.physics.waves.CoupledOscillatorsParameters
import com.example.physics.waves.CoupledPendulumsParameters
import com.example.physics.waves.PendulumParameters
import com.example.physics.waves.PhysicalPendulumParameters
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs

// ---- Isolated pure-Kotlin parameter DTOs for M76–M92 ----

@Immutable
data class CoupledMassParams(
  val m1Kg: Double = 1.0,
  val m2Kg: Double = 1.0,
  val k1NPerM: Double = 16.0,
  val kCouplingNPerM: Double = 4.5,
  val k3NPerM: Double = 16.0,
  val x1InitM: Double = 0.6,
  val x2InitM: Double = 0.0,
  val durationS: Double = 10.0,
  val tProbeS: Double = 2.0,
)

@Immutable
data class CoupledPendulumParams(
  val m1Kg: Double = 1.0,
  val m2Kg: Double = 1.0,
  val l1M: Double = 1.0,
  val l2M: Double = 1.0,
  val couplingK: Double = 2.0,
  val theta1Deg: Double = 15.0,
  val theta2Deg: Double = 0.0,
  val durationS: Double = 10.0,
  val tProbeS: Double = 2.0,
)

@Immutable
data class SimplePendulumParams(
  val lengthM: Double = 1.2,
  val massKg: Double = 1.0,
  val gravityMps2: Double = 9.81,
  val initialAngleDeg: Double = 45.0,
  val durationS: Double = 6.0,
  val tProbeS: Double = 1.2,
)

enum class PhysicalPendulumPreset(val label: String) {
  UNIFORM_ROD("Rod (end)"),
  SOLID_DISK("Disk (rim)"),
  THIN_RING("Ring (rim)"),
}

@Immutable
data class PhysicalPendulumParams(
  val preset: PhysicalPendulumPreset = PhysicalPendulumPreset.UNIFORM_ROD,
  val massKg: Double = 1.5,
  val dimensionM: Double = 1.2,
  val comOffsetFrac: Double = 0.5, // for compound pendulum pivot tuning
  val initialAngleDeg: Double = 35.0,
  val durationS: Double = 6.0,
  val tProbeS: Double = 1.2,
)

@Immutable
data class ElasticDeformationParams(
  val youngGPa: Double = 200.0,
  val poissonRatio: Double = 0.30,
  val lengthM: Double = 2.0,
  val widthCm: Double = 5.0,
  val heightCm: Double = 8.0,
  val loadKN: Double = 12.0,
  val deltaTK: Double = 25.0,
)

@Immutable
data class StressStrainParams(
  val youngGPa: Double = 200.0,
  val poissonRatio: Double = 0.30,
  val sxxMPa: Double = 120.0,
  val syyMPa: Double = -40.0,
  val szzMPa: Double = 0.0,
  val sxyMPa: Double = 50.0,
)

@Immutable
data class YoungsModulusParams(
  val youngGPa: Double = 200.0,
  val poissonRatio: Double = 0.30,
  val lengthM: Double = 1.5,
  val areaCm2: Double = 2.0,
  val forceKN: Double = 40.0,
)

@Immutable
data class BulkModulusParams(
  val youngGPa: Double = 70.0,
  val poissonRatio: Double = 0.33,
  val volumeL: Double = 10.0,
  val deltaPMPa: Double = 50.0,
)

@Immutable
data class ShearModulusParams(
  val youngGPa: Double = 200.0,
  val poissonRatio: Double = 0.30,
  val outerRadiusCm: Double = 3.0,
  val innerRadiusCm: Double = 0.0,
  val lengthM: Double = 1.2,
  val torqueNm: Double = 350.0,
)

@Immutable
data class HookesLawParams(
  val youngGPa: Double = 200.0,
  val poissonRatio: Double = 0.30,
  val exxMilli: Double = 1.0,
  val eyyMilli: Double = -0.3,
  val ezzMilli: Double = -0.3,
  val gammaXYMilli: Double = 0.8,
)

enum class LagrangianPreset(val label: String, val index: Int) {
  SIMPLE_PENDULUM("Simple Pend.", 0),
  DOUBLE_PENDULUM("Double Pend.", 1),
  HARMONIC_OSC("Harmonic Osc.", 2),
}

@Immutable
data class LagrangianLabParams(
  val preset: LagrangianPreset = LagrangianPreset.SIMPLE_PENDULUM,
  val massKg: Double = 1.2,
  val lengthOrK: Double = 1.0,
  val initialQ: Double = 0.7,
  val initialQDot: Double = 0.0,
  val durationS: Double = 5.0,
  val tProbeS: Double = 1.2,
)

@Immutable
data class HamiltonianLabParams(
  val massKg: Double = 1.0,
  val stiffnessOrL: Double = 4.0,
  val q0: Double = 0.9,
  val p0: Double = 0.0,
  val durationS: Double = 6.0,
  val nonlinearPendulum: Boolean = false,
  val tProbeS: Double = 1.5,
)

@Immutable
data class GeneralizedCoordsParams(
  val massKg: Double = 2.0,
  val radiusM: Double = 1.8,
  val phiDeg: Double = 42.0,
  val atwoodM1Kg: Double = 3.0,
  val atwoodM2Kg: Double = 1.5,
)

@Immutable
data class LeastActionParams(
  val freeFallMode: Boolean = true,
  val massKg: Double = 1.0,
  val gOrK: Double = 9.81,
  val durationS: Double = 2.0,
  val epsilon: Double = 0.05,
  val harmonicK: Int = 1,
)

@Immutable
data class SymmetryLabParams(
  val massKg: Double = 1.5,
  val r0M: Double = 1.6,
  val vPhi0MPerS: Double = 1.8,
  val centralKappa: Double = 4.0,
  val durationS: Double = 6.0,
  val tProbeS: Double = 1.5,
)

@Immutable
data class RigidBodyDynamicsParams(
  val massKg: Double = 3.0,
  val dimX: Double = 0.7,
  val dimY: Double = 1.3,
  val dimZ: Double = 2.0,
  val omegaX: Double = 0.6,
  val omegaY: Double = 2.4,
  val omegaZ: Double = 0.8,
  val torqueZNm: Double = 0.0,
  val durationS: Double = 4.0,
  val tProbeS: Double = 1.0,
)

// ---- Typed Visual Payloads for ExtendedMechanicsCanvas ----

sealed interface ExtendedVisualPayload {
  data class CoupledMassVisual(val eval: CoupledSystemEval, val probeFrac: Double) : ExtendedVisualPayload
  data class CoupledPendulumVisual(val eval: CoupledPendulumEval, val probeFrac: Double) : ExtendedVisualPayload
  data class SimplePendulumVisual(val eval: SimplePendulumEval, val probeFrac: Double) : ExtendedVisualPayload
  data class PhysicalPendulumVisual(val eval: PhysicalPendulumEval, val isCompound: Boolean, val probeFrac: Double) : ExtendedVisualPayload
  data class ElasticityVisual(val eval: ElasticDeformationEval) : ExtendedVisualPayload
  data class StressStrainVisual(val eval: StressStrainEval) : ExtendedVisualPayload
  data class YoungsModulusVisual(val eval: YoungsModulusEval) : ExtendedVisualPayload
  data class BulkModulusVisual(val eval: BulkModulusEval) : ExtendedVisualPayload
  data class ShearModulusVisual(val eval: ShearModulusEval) : ExtendedVisualPayload
  data class HookesLawVisual(val eval: HookesLawEval) : ExtendedVisualPayload
  data class LagrangianVisual(val eval: LagrangianEval, val probeFrac: Double) : ExtendedVisualPayload
  data class HamiltonianVisual(val eval: HamiltonianEval, val probeFrac: Double) : ExtendedVisualPayload
  data class GeneralizedCoordsVisual(val eval: GeneralizedCoordinatesEval) : ExtendedVisualPayload
  data class LeastActionVisual(val eval: LeastActionEval) : ExtendedVisualPayload
  data class SymmetryVisual(val eval: SymmetryConservationEval, val probeFrac: Double) : ExtendedVisualPayload
  data class RigidBodyVisual(val eval: RigidBodyDynamicsEval, val probeFrac: Double) : ExtendedVisualPayload
}

@Immutable
data class ExtendedMechanicsLabSnapshot(
  val payload: ExtendedVisualPayload,
  val metrics: List<LabMetricValue>,
  val regimeLabel: String,
  val interpretation: String,
  val edgeNote: String? = null,
  val stageBadgeLabel: String? = null,
  val origin: SolutionOrigin = SolutionOrigin.EXACT_ANALYTICAL,
  val tProbeS: Double = 0.0,
  val tMaxS: Double = 0.0,
)

/** Pure Kotlin adapter delegating strictly to [AdvancedMechanicsLabEngine] for `M76–M92`. */
object ExtendedMechanicsSnapshotBuilder {

  fun evaluateCoupledMass(p: CoupledMassParams): MechanicsResult<ExtendedMechanicsLabSnapshot> {
    val params = try {
      CoupledOscillatorsParameters(
        mass1Kg = p.m1Kg,
        mass2Kg = p.m2Kg,
        spring1NPerM = p.k1NPerM,
        spring2NPerM = p.kCouplingNPerM,
        spring3NPerM = p.k3NPerM,
        initialX1M = p.x1InitM,
        initialX2M = p.x2InitM,
      )
    } catch (e: IllegalArgumentException) {
      return MechanicsResult.Err(com.example.physics.mechanics.MechanicsFailure.InvalidInput(e.message ?: "Invalid parameters"))
    }
    val eval = when (val r = AdvancedMechanicsLabEngine.evaluateCoupledMechanicalSystem(params, p.durationS)) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    val eig = eval.eigenSolution
    val frac = (p.tProbeS / p.durationS).coerceIn(0.0, 1.0)
    return MechanicsResult.Ok(
      ExtendedMechanicsLabSnapshot(
        payload = ExtendedVisualPayload.CoupledMassVisual(eval, frac),
        metrics = listOf(
          LabMetricValue("ω₁ (mode 1)", eig.mode1.angularFrequencyRadPerS, "rad/s", isHighlight = true),
          LabMetricValue("ω₂ (mode 2)", eig.mode2.angularFrequencyRadPerS, "rad/s", isHighlight = true),
          LabMetricValue("Beat f_b", eval.beatFrequencyHz, "Hz"),
          LabMetricValue("Max |ΔE|", eval.maxEnergyDriftJ, "J", precision = 5),
        ),
        regimeLabel = if (params.isSymmetricSystem) "SYMMETRIC" else "ASYMMETRIC",
        interpretation = "Normal-mode decomposition separates coupled displacements into independent eigenmodes ω₁ and ω₂.",
        edgeNote = eval.scopeNote,
        stageBadgeLabel = "2-DOF Coupled",
        origin = eval.origin,
        tProbeS = p.tProbeS.coerceIn(0.0, p.durationS),
        tMaxS = p.durationS,
      ),
    )
  }

  fun evaluateCoupledPendulums(p: CoupledPendulumParams): MechanicsResult<ExtendedMechanicsLabSnapshot> {
    val params = try {
      CoupledPendulumsParameters(
        mass1Kg = p.m1Kg,
        mass2Kg = p.m2Kg,
        length1M = p.l1M,
        length2M = p.l2M,
        couplingSpringNPerM = p.couplingK,
        initialTheta1Rad = p.theta1Deg * PI / 180.0,
        initialTheta2Rad = p.theta2Deg * PI / 180.0,
      )
    } catch (e: IllegalArgumentException) {
      return MechanicsResult.Err(com.example.physics.mechanics.MechanicsFailure.InvalidInput(e.message ?: "Invalid parameters"))
    }
    val eval = when (val r = AdvancedMechanicsLabEngine.evaluateCoupledPendulums(params, p.durationS)) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    val eig = eval.eigenSolution
    val frac = (p.tProbeS / p.durationS).coerceIn(0.0, 1.0)
    return MechanicsResult.Ok(
      ExtendedMechanicsLabSnapshot(
        payload = ExtendedVisualPayload.CoupledPendulumVisual(eval, frac),
        metrics = listOf(
          LabMetricValue("ω₁ sym", eig.mode1.angularFrequencyRadPerS, "rad/s", isHighlight = true),
          LabMetricValue("ω₂ anti", eig.mode2.angularFrequencyRadPerS, "rad/s", isHighlight = true),
          LabMetricValue("Beat T_b", eval.beatPeriodS ?: Double.NaN, "s"),
          LabMetricValue("Max |ΔE|", eval.maxEnergyDriftJ, "J", precision = 5),
        ),
        regimeLabel = if (params.isUncoupled) "UNCOUPLED" else "BEATING",
        interpretation = "Weak spring coupling transfers mechanical energy periodically between the two pendulums.",
        edgeNote = eval.scopeNote,
        stageBadgeLabel = "Small Angle",
        origin = eval.origin,
        tProbeS = p.tProbeS.coerceIn(0.0, p.durationS),
        tMaxS = p.durationS,
      ),
    )
  }

  fun evaluateSimplePendulum(p: SimplePendulumParams): MechanicsResult<ExtendedMechanicsLabSnapshot> {
    val params = try {
      PendulumParameters(
        lengthM = p.lengthM,
        gravityMPerS2 = p.gravityMps2,
        massKg = p.massKg,
        initialAngleRad = p.initialAngleDeg * PI / 180.0,
      )
    } catch (e: IllegalArgumentException) {
      return MechanicsResult.Err(com.example.physics.mechanics.MechanicsFailure.InvalidInput(e.message ?: "Invalid parameters"))
    }
    val eval = when (val r = AdvancedMechanicsLabEngine.evaluateSimplePendulum(params, p.durationS)) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    val frac = (p.tProbeS / p.durationS).coerceIn(0.0, 1.0)
    val pe = eval.periodEstimate
    return MechanicsResult.Ok(
      ExtendedMechanicsLabSnapshot(
        payload = ExtendedVisualPayload.SimplePendulumVisual(eval, frac),
        metrics = listOf(
          LabMetricValue("T nonlinear", pe.nonlinearPeriodSeconds ?: Double.NaN, "s", isHighlight = true),
          LabMetricValue("T₀ small", pe.smallAnglePeriodSeconds, "s"),
          LabMetricValue("T / T₀", pe.periodRatio ?: Double.NaN, "", precision = 4),
          LabMetricValue("Δ% vs SHM", pe.periodDeviationPercent ?: 0.0, "%"),
        ),
        regimeLabel = if ((pe.periodDeviationPercent ?: 0.0) > 2.0) "NONLINEAR" else "SMALL ANGLE",
        interpretation = "Large-angle period grows above T₀ = 2π√(L/g) according to the complete elliptic integral K(k).",
        edgeNote = eval.scopeNote,
        stageBadgeLabel = "Verlet vs SHM",
        origin = eval.origin,
        tProbeS = p.tProbeS.coerceIn(0.0, p.durationS),
        tMaxS = p.durationS,
      ),
    )
  }

  fun evaluatePhysicalOrCompoundPendulum(
    p: PhysicalPendulumParams,
    isCompound: Boolean,
  ): MechanicsResult<ExtendedMechanicsLabSnapshot> {
    val params = try {
      val rad = p.initialAngleDeg * PI / 180.0
      val l = p.dimensionM
      val m = p.massKg
      val d = (p.comOffsetFrac * l).coerceAtLeast(0.05)
      val iCm = when (p.preset) {
        PhysicalPendulumPreset.UNIFORM_ROD -> (1.0 / 12.0) * m * l * l
        PhysicalPendulumPreset.SOLID_DISK -> 0.5 * m * (0.5 * l) * (0.5 * l)
        PhysicalPendulumPreset.THIN_RING -> m * (0.5 * l) * (0.5 * l)
      }
      PhysicalPendulumParameters(
        massKg = m,
        comDistanceM = d,
        momentOfInertiaKgM2 = iCm + m * d * d,
        initialAngleRad = rad,
      )
    } catch (e: IllegalArgumentException) {
      return MechanicsResult.Err(com.example.physics.mechanics.MechanicsFailure.InvalidInput(e.message ?: "Invalid parameters"))
    }
    val eval = when (val r = AdvancedMechanicsLabEngine.evaluatePhysicalPendulum(params, p.durationS, compoundFocus = isCompound)) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    val frac = (p.tProbeS / p.durationS).coerceIn(0.0, 1.0)
    val metrics = buildList {
      add(LabMetricValue("T₀ rigid", params.smallAnglePeriodSeconds, "s", isHighlight = true))
      add(LabMetricValue("L_eq = I/md", params.equivalentLengthM, "m", isHighlight = true))
      if (isCompound) {
        add(LabMetricValue("Conj. d₂", eval.conjugatePivotDistanceM, "m"))
        add(LabMetricValue("k_cm (min T)", eval.minimumPeriodOffsetM, "m"))
      } else {
        add(LabMetricValue("I pivot", params.momentOfInertiaKgM2, "kg·m²"))
        add(LabMetricValue("Max |ΔE|", eval.maxEnergyDriftJ, "J", precision = 5))
      }
    }
    return MechanicsResult.Ok(
      ExtendedMechanicsLabSnapshot(
        payload = ExtendedVisualPayload.PhysicalPendulumVisual(eval, isCompound, frac),
        metrics = metrics,
        regimeLabel = if (isCompound) "RECIPROCAL PIVOT" else "RIGID PENDULUM",
        interpretation = if (isCompound) {
          "Suspending at the centre of oscillation d₂ = L_eq − d₁ reproduces the exact same period T."
        } else {
          "Mass distribution enters through the equivalent simple-pendulum length L_eq = I/(m·d)."
        },
        edgeNote = eval.scopeNote,
        stageBadgeLabel = if (isCompound) "d₁ + d₂ = L_eq" else p.preset.label,
        origin = eval.origin,
        tProbeS = p.tProbeS.coerceIn(0.0, p.durationS),
        tMaxS = p.durationS,
      ),
    )
  }

  fun evaluateElasticity(p: ElasticDeformationParams): MechanicsResult<ExtendedMechanicsLabSnapshot> {
    val eval = when (
      val r = AdvancedMechanicsLabEngine.evaluateElasticityDeformation(
        youngModulusPa = p.youngGPa * 1e9,
        poissonRatio = p.poissonRatio,
        thermalAlphaPerK = 12e-6,
        beamLengthM = p.lengthM,
        beamWidthM = p.widthCm * 0.01,
        beamHeightM = p.heightCm * 0.01,
        loadN = p.loadKN * 1e3,
        deltaTK = p.deltaTK,
      )
    ) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    return MechanicsResult.Ok(
      ExtendedMechanicsLabSnapshot(
        payload = ExtendedVisualPayload.ElasticityVisual(eval),
        metrics = listOf(
          LabMetricValue("Deflect δ", eval.beamResult.maxDeflectionM * 1000.0, "mm", isHighlight = true),
          LabMetricValue("Shear G", eval.material.shearModulusPa * 1e-9, "GPa"),
          LabMetricValue("Bulk K", eval.material.bulkModulusPa * 1e-9, "GPa"),
          LabMetricValue("Thermal ΔL", eval.thermalElongationM * 1000.0, "mm"),
        ),
        regimeLabel = if (eval.stiffnessAdmissible) "SPD ADMISSIBLE" else "INVALID",
        interpretation = "Small-strain linear elasticity relates cantilever bending δ = PL³/(3EI), axial stretch, and thermal expansion.",
        edgeNote = eval.scopeNote,
        stageBadgeLabel = "E, G, K",
        origin = eval.origin,
      ),
    )
  }

  fun evaluateStressStrain(p: StressStrainParams): MechanicsResult<ExtendedMechanicsLabSnapshot> {
    val eval = when (
      val r = AdvancedMechanicsLabEngine.evaluateStressStrain(
        youngModulusPa = p.youngGPa * 1e9,
        poissonRatio = p.poissonRatio,
        sxxPa = p.sxxMPa * 1e6,
        syyPa = p.syyMPa * 1e6,
        szzPa = p.szzMPa * 1e6,
        sxyPa = p.sxyMPa * 1e6,
      )
    ) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    return MechanicsResult.Ok(
      ExtendedMechanicsLabSnapshot(
        payload = ExtendedVisualPayload.StressStrainVisual(eval),
        metrics = listOf(
          LabMetricValue("von Mises", eval.vonMisesPa * 1e-6, "MPa", isHighlight = true),
          LabMetricValue("σ₃ max", eval.principalStressesPa[2] * 1e-6, "MPa"),
          LabMetricValue("σ₁ min", eval.principalStressesPa[0] * 1e-6, "MPa"),
          LabMetricValue("τ_max", eval.maxShearStressPa * 1e-6, "MPa"),
          LabMetricValue("Vol. ε_v", eval.volumetricStrain * 1e3, "×10⁻³"),
        ),
        regimeLabel = "MOHR / 3D",
        interpretation = "Symmetric stress eigenvalues give principal stresses σ₁ ≤ σ₂ ≤ σ₃ and maximum shear τ_max = (σ₃ − σ₁)/2.",
        edgeNote = eval.scopeNote,
        stageBadgeLabel = "Mohr Circle",
        origin = eval.origin,
      ),
    )
  }

  fun evaluateYoungsModulus(p: YoungsModulusParams): MechanicsResult<ExtendedMechanicsLabSnapshot> {
    val eval = when (
      val r = AdvancedMechanicsLabEngine.evaluateYoungsModulus(
        youngModulusPa = p.youngGPa * 1e9,
        poissonRatio = p.poissonRatio,
        lengthM = p.lengthM,
        areaM2 = p.areaCm2 * 1e-4,
        axialForceN = p.forceKN * 1e3,
      )
    ) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    val sig = eval.axialResult.segmentStressesPa.first()
    val eps = eval.axialResult.segmentStrains.first()
    return MechanicsResult.Ok(
      ExtendedMechanicsLabSnapshot(
        payload = ExtendedVisualPayload.YoungsModulusVisual(eval),
        metrics = listOf(
          LabMetricValue("Stress σ", sig * 1e-6, "MPa", isHighlight = true),
          LabMetricValue("Strain ε", eps * 1e3, "×10⁻³", isHighlight = true),
          LabMetricValue("ΔL", eval.axialResult.totalElongationM * 1e3, "mm"),
          LabMetricValue("Energy U", eval.axialResult.elasticStrainEnergyJ, "J"),
        ),
        regimeLabel = "UNIAXIAL σ = Eε",
        interpretation = "Slope of the linear stress–strain curve equals Young's modulus E = σ/ε in Pa.",
        edgeNote = eval.scopeNote,
        origin = eval.origin,
      ),
    )
  }

  fun evaluateBulkModulus(p: BulkModulusParams): MechanicsResult<ExtendedMechanicsLabSnapshot> {
    val eval = when (
      val r = AdvancedMechanicsLabEngine.evaluateBulkModulus(
        youngModulusPa = p.youngGPa * 1e9,
        poissonRatio = p.poissonRatio,
        initialVolumeM3 = p.volumeL * 1e-3,
        deltaPressurePa = p.deltaPMPa * 1e6,
      )
    ) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    return MechanicsResult.Ok(
      ExtendedMechanicsLabSnapshot(
        payload = ExtendedVisualPayload.BulkModulusVisual(eval),
        metrics = listOf(
          LabMetricValue("Bulk K", eval.bulkModulusPa * 1e-9, "GPa", isHighlight = true),
          LabMetricValue("−ΔV/V", -eval.volumetricStrain * 1e3, "×10⁻³", isHighlight = true),
          LabMetricValue("ΔV", eval.deltaVolumeM3 * 1e6, "cm³"),
          LabMetricValue("Compress. β", eval.compressibilityPerPa * 1e12, "TPa⁻¹"),
        ),
        regimeLabel = if (p.poissonRatio > 0.45) "NEAR INCOMP." else "HYDROSTATIC",
        interpretation = "Uniform pressure ΔP compresses volume fractionally by ΔV/V = −ΔP/K.",
        edgeNote = eval.scopeNote,
        origin = eval.origin,
      ),
    )
  }

  fun evaluateShearModulus(p: ShearModulusParams): MechanicsResult<ExtendedMechanicsLabSnapshot> {
    val eval = when (
      val r = AdvancedMechanicsLabEngine.evaluateShearModulus(
        youngModulusPa = p.youngGPa * 1e9,
        poissonRatio = p.poissonRatio,
        outerRadiusM = p.outerRadiusCm * 0.01,
        innerRadiusM = p.innerRadiusCm * 0.01,
        lengthM = p.lengthM,
        torqueNm = p.torqueNm,
      )
    ) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    return MechanicsResult.Ok(
      ExtendedMechanicsLabSnapshot(
        payload = ExtendedVisualPayload.ShearModulusVisual(eval),
        metrics = listOf(
          LabMetricValue("Shear G", eval.shearModulusPa * 1e-9, "GPa", isHighlight = true),
          LabMetricValue("Twist φ", eval.shaftResult.angleOfTwistRad * 180.0 / PI, "deg", isHighlight = true),
          LabMetricValue("τ_max", eval.shaftResult.maxShearStressPa * 1e-6, "MPa"),
          LabMetricValue("k_t = GJ/L", eval.shaftResult.torsionalStiffnessNmPerRad, "N·m/rad"),
        ),
        regimeLabel = if (p.innerRadiusCm > 0.0) "HOLLOW SHAFT" else "SOLID SHAFT",
        interpretation = "Shear modulus G links torque T directly to twist angle φ = TL/(GJ).",
        edgeNote = eval.scopeNote,
        origin = eval.origin,
      ),
    )
  }

  fun evaluateHookesLaw(p: HookesLawParams): MechanicsResult<ExtendedMechanicsLabSnapshot> {
    val eval = when (
      val r = AdvancedMechanicsLabEngine.evaluateHookesLaw3D(
        youngModulusPa = p.youngGPa * 1e9,
        poissonRatio = p.poissonRatio,
        exx = p.exxMilli * 1e-3,
        eyy = p.eyyMilli * 1e-3,
        ezz = p.ezzMilli * 1e-3,
        gammaXY = p.gammaXYMilli * 1e-3,
      )
    ) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    return MechanicsResult.Ok(
      ExtendedMechanicsLabSnapshot(
        payload = ExtendedVisualPayload.HookesLawVisual(eval),
        metrics = listOf(
          LabMetricValue("σ_xx", eval.outputStress.sxx * 1e-6, "MPa", isHighlight = true),
          LabMetricValue("τ_xy", eval.outputStress.sxy * 1e-6, "MPa", isHighlight = true),
          LabMetricValue("u = ½σ:ε", eval.strainEnergyDensityJPerM3 * 1e-3, "kJ/m³"),
          LabMetricValue("Roundtrip err", eval.roundTripMaxError, "", precision = 6),
        ),
        regimeLabel = if (eval.stiffnessAdmissible) "VOIGT SPD" else "INADMISSIBLE",
        interpretation = "Forward and inverse isotropic Hooke's law satisfy S = C⁻¹ with Cholesky-verified stiffness admissibility.",
        edgeNote = eval.scopeNote,
        stageBadgeLabel = "C · ε = σ",
        origin = eval.origin,
      ),
    )
  }

  fun evaluateLagrangian(p: LagrangianLabParams): MechanicsResult<ExtendedMechanicsLabSnapshot> {
    val eval = when (
      val r = AdvancedMechanicsLabEngine.evaluateLagrangianSystem(
        systemPreset = p.preset.index,
        massKg = p.massKg,
        lengthOrK = p.lengthOrK,
        initialQ = p.initialQ,
        initialQDot = p.initialQDot,
        durationS = p.durationS,
      )
    ) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    val frac = (p.tProbeS / p.durationS).coerceIn(0.0, 1.0)
    return MechanicsResult.Ok(
      ExtendedMechanicsLabSnapshot(
        payload = ExtendedVisualPayload.LagrangianVisual(eval, frac),
        metrics = listOf(
          LabMetricValue("L₀ = T−V", eval.evaluation.lagrangianJ, "J", isHighlight = true),
          LabMetricValue("p₀ = ∂L/∂q̇", eval.evaluation.copyMomentum()[0], "SI"),
          LabMetricValue("Max |ΔE|", eval.trajectory.maxEnergyDriftJ, "J", precision = 5),
          LabMetricValue("Steps", eval.trajectory.solverSteps.toDouble(), "", precision = 0),
        ),
        regimeLabel = p.preset.label.uppercase(Locale.US),
        interpretation = "Euler–Lagrange equations d/dt(∂L/∂q̇) − ∂L/∂q = 0 integrated via EF-5 Dormand–Prince 5(4).",
        edgeNote = eval.scopeNote,
        stageBadgeLabel = "DOPRI5",
        origin = eval.origin,
        tProbeS = p.tProbeS.coerceIn(0.0, p.durationS),
        tMaxS = p.durationS,
      ),
    )
  }

  fun evaluateHamiltonian(p: HamiltonianLabParams): MechanicsResult<ExtendedMechanicsLabSnapshot> {
    val eval = when (
      val r = AdvancedMechanicsLabEngine.evaluateHamiltonianSystem(
        massKg = p.massKg,
        stiffnessK = p.stiffnessOrL,
        q0 = p.q0,
        p0 = p.p0,
        durationS = p.durationS,
        nonlinearPendulum = p.nonlinearPendulum,
      )
    ) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    val frac = (p.tProbeS / p.durationS).coerceIn(0.0, 1.0)
    return MechanicsResult.Ok(
      ExtendedMechanicsLabSnapshot(
        payload = ExtendedVisualPayload.HamiltonianVisual(eval, frac),
        metrics = listOf(
          LabMetricValue("H₀(q, p)", eval.legendre.hamiltonianJ, "J", isHighlight = true),
          LabMetricValue("{q, p}", eval.poissonQP, "", isHighlight = true, precision = 4),
          LabMetricValue("q̇ = ∂H/∂p", eval.qDotHamilton[0], "SI"),
          LabMetricValue("Max |ΔH|", eval.trajectory.maxEnergyDriftJ, "J", precision = 5),
        ),
        regimeLabel = if (p.nonlinearPendulum) "PENDULUM H" else "PHASE ORBIT",
        interpretation = "Hamiltonian flow preserves the phase-space contour H(q, p) = const with canonical bracket {q, p} = 1.",
        edgeNote = eval.scopeNote,
        stageBadgeLabel = "Phase Space",
        origin = eval.origin,
        tProbeS = p.tProbeS.coerceIn(0.0, p.durationS),
        tMaxS = p.durationS,
      ),
    )
  }

  fun evaluateGeneralizedCoords(p: GeneralizedCoordsParams): MechanicsResult<ExtendedMechanicsLabSnapshot> {
    val eval = when (
      val r = AdvancedMechanicsLabEngine.evaluateGeneralizedCoordinates(
        massKg = p.massKg,
        rM = p.radiusM,
        phiRad = p.phiDeg * PI / 180.0,
        atwoodM1Kg = p.atwoodM1Kg,
        atwoodM2Kg = p.atwoodM2Kg,
      )
    ) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    return MechanicsResult.Ok(
      ExtendedMechanicsLabSnapshot(
        payload = ExtendedVisualPayload.GeneralizedCoordsVisual(eval),
        metrics = listOf(
          LabMetricValue("M_rr", eval.massMatrix[0, 0], "kg", isHighlight = true),
          LabMetricValue("M_φφ", eval.massMatrix[1, 1], "kg·m²", isHighlight = true),
          LabMetricValue("Atwood T (λ)", eval.atwoodConstraintTensionN, "N"),
          LabMetricValue("Atwood a", eval.atwoodAccelMPerS2, "m/s²"),
        ),
        regimeLabel = "POLAR + KKT",
        interpretation = "Generalized coordinates reshape the kinetic metric M(q) = Jᵀ M_cart J; holonomic constraints introduce tension λ.",
        edgeNote = eval.scopeNote,
        stageBadgeLabel = "M(q) Metric",
        origin = eval.origin,
      ),
    )
  }

  fun evaluateLeastAction(p: LeastActionParams): MechanicsResult<ExtendedMechanicsLabSnapshot> {
    val eval = when (
      val r = AdvancedMechanicsLabEngine.evaluateLeastAction(
        massKg = p.massKg,
        gravityOrK = p.gOrK,
        durationS = p.durationS,
        epsilon = p.epsilon,
        harmonicK = p.harmonicK,
        freeFallMode = p.freeFallMode,
      )
    ) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    val c = eval.check
    return MechanicsResult.Ok(
      ExtendedMechanicsLabSnapshot(
        payload = ExtendedVisualPayload.LeastActionVisual(eval),
        metrics = listOf(
          LabMetricValue("S[q_class]", c.baselineActionJS, "J·s", isHighlight = true),
          LabMetricValue("δS/δε", c.estimatedFirstVariation, "J·s", precision = 4),
          LabMetricValue("δ²S/δε²", c.estimatedSecondVariation, "J·s"),
          LabMetricValue("Local Min?", if (c.isLocalMinimum) 1.0 else 0.0, if (c.isLocalMinimum) "YES" else "NO", precision = 0),
        ),
        regimeLabel = if (c.isStationary) "STATIONARY δS≈0" else "NON-STATIONARY",
        interpretation = "Nearby fixed-endpoint paths perturb the action S[q + εη] quadratically about the stationary classical trajectory.",
        edgeNote = eval.scopeNote,
        stageBadgeLabel = "Simpson 1/3",
        origin = eval.origin,
      ),
    )
  }

  fun evaluateSymmetry(p: SymmetryLabParams): MechanicsResult<ExtendedMechanicsLabSnapshot> {
    val eval = when (
      val r = AdvancedMechanicsLabEngine.evaluateSymmetryConservation(
        massKg = p.massKg,
        r0M = p.r0M,
        vPhi0MPerS = p.vPhi0MPerS,
        durationS = p.durationS,
        centralForceKappa = p.centralKappa,
      )
    ) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    val frac = (p.tProbeS / p.durationS).coerceIn(0.0, 1.0)
    return MechanicsResult.Ok(
      ExtendedMechanicsLabSnapshot(
        payload = ExtendedVisualPayload.SymmetryVisual(eval, frac),
        metrics = listOf(
          LabMetricValue("Noether I=L_z", eval.noetherResult.initialInvariant, "kg·m²/s", isHighlight = true),
          LabMetricValue("Max |∂L/∂φ|", eval.cyclicResult.maxPartialLByQ, "N·m", precision = 6),
          LabMetricValue("Rel. Drift", eval.noetherResult.relativeInvariantDrift, "", precision = 6),
          LabMetricValue("Conserved", if (eval.noetherResult.isConserved) 1.0 else 0.0, if (eval.noetherResult.isConserved) "YES" else "NO", precision = 0),
        ),
        regimeLabel = if (eval.cyclicResult.isCyclicCoordinate) "CYCLIC φ" else "BROKEN SYM",
        interpretation = "Rotational invariance of the central potential makes φ cyclic and strictly conserves conjugate angular momentum.",
        edgeNote = eval.scopeNote,
        stageBadgeLabel = "Noether",
        origin = eval.origin,
        tProbeS = p.tProbeS.coerceIn(0.0, p.durationS),
        tMaxS = p.durationS,
      ),
    )
  }

  fun evaluateRigidBody(p: RigidBodyDynamicsParams): MechanicsResult<ExtendedMechanicsLabSnapshot> {
    val eval = when (
      val r = AdvancedMechanicsLabEngine.evaluateRigidBodyDynamics(
        massKg = p.massKg,
        dimX = p.dimX,
        dimY = p.dimY,
        dimZ = p.dimZ,
        omegaX = p.omegaX,
        omegaY = p.omegaY,
        omegaZ = p.omegaZ,
        torqueZNm = p.torqueZNm,
        durationS = p.durationS,
      )
    ) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    val frac = (p.tProbeS / p.durationS).coerceIn(0.0, 1.0)
    return MechanicsResult.Ok(
      ExtendedMechanicsLabSnapshot(
        payload = ExtendedVisualPayload.RigidBodyVisual(eval, frac),
        metrics = listOf(
          LabMetricValue("|L₀| world", eval.trajectory.initialAngularMomentumWorld.magnitude(), "kg·m²/s", isHighlight = true),
          LabMetricValue("Max |ΔL|", eval.trajectory.maxAngularMomentumDrift, "kg·m²/s", precision = 5),
          LabMetricValue("Max |ΔK|", eval.trajectory.maxRotationalEnergyDriftJ, "J", precision = 5),
          LabMetricValue("Max |Δq|", eval.trajectory.maxQuaternionNormError, "", precision = 6),
        ),
        regimeLabel = if (abs(p.torqueZNm) < 1e-6) "TORQUE-FREE" else "TORQUED",
        interpretation = "Asymmetric rigid-body rotation evolves body angular rate ω(t) and orientation quaternion q(t) under Euler's equations.",
        edgeNote = eval.scopeNote,
        stageBadgeLabel = "Fixed-COM 3D",
        origin = eval.origin,
        tProbeS = p.tProbeS.coerceIn(0.0, p.durationS),
        tMaxS = p.durationS,
      ),
    )
  }
}
