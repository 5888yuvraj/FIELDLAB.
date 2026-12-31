package com.example.ui.mechanics

import androidx.compose.runtime.Immutable
import com.example.physics.Vec2
import com.example.physics.foundations.PhysicalConstants
import com.example.physics.math.ParametricCurve2D
import com.example.physics.math.ParametricCurve3D
import com.example.physics.math.SymplecticMethod
import com.example.physics.math.Vec3
import com.example.physics.math.VectorField2D
import com.example.physics.math.VectorField3D
import com.example.physics.mechanics.CollisionLabResult
import com.example.physics.mechanics.EfficiencyRegime
import com.example.physics.mechanics.LabMetricValue
import com.example.physics.mechanics.MechanicsIntegrator
import com.example.physics.mechanics.MechanicsResult
import com.example.physics.mechanics.MechanicsSimulator
import com.example.physics.mechanics.ParticleState
import com.example.physics.mechanics.ParticleSystem
import com.example.physics.mechanics.SolutionOrigin
import com.example.physics.mechanics.SymplecticCrossCheckSpec
import com.example.physics.mechanics.WorkEnergyMomentumLabEngine
import com.example.physics.mechanics.WorkSignRegime

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

@Immutable
data class WePlotPoint(val x: Double, val y: Double)

// ---- Scenario selectors for M41–M55 ----

enum class VariableWorkPreset(val label: String) {
  HOOKE_SPRING("Spring −kx"),
  OSCILLATORY("Sine Pulse"),
  PATH_2D("2D Line Int."),
  PATH_3D("3D Helix"),
}

enum class PotentialModelMode(val label: String) {
  UNIFORM_GRAVITY("Uniform mgh"),
  HOOKE_SPRING("Spring ½kx²"),
  NEWTONIAN_GRAVITY("Gravity −GMm/r"),
}

enum class ConservativeFieldPreset(val label: String) {
  CONSERVATIVE_2D("Cons. 2D (−∇U)"),
  VORTEX_2D("Non-cons. Vortex"),
  CONSERVATIVE_3D("Cons. 3D (−r)"),
}

enum class DissipativeModelPreset(val label: String) {
  COULOMB_FRICTION("Friction μₖ"),
  LINEAR_DRAG_CURVE("Drag Curve"),
  SAMPLED_TRAJECTORY("Sampled Path"),
}

enum class EfficiencyPreset(val label: String) {
  CONVENTIONAL("Normal 75%"),
  IDEAL("Ideal 100%"),
  NEGATIVE("Negative −15%"),
  OVER_UNITY("Over-Unity 135%"),
}

enum class ImpulseProfilePreset(val label: String) {
  CONSTANT("Constant"),
  GAUSSIAN_PULSE("Pulse"),
  CANCEL_SINE("Cancel Sine"),
  HALF_CYCLE_NET("Net ½-Cycle"),
}

// ---- Strictly isolated parameter DTOs for M41–M55 ----

@Immutable
data class ConstantWorkParams(
  val forceMagN: Double = 24.0,
  val displacementM: Double = 5.0,
  val angleDeg: Double = 35.0,
)

@Immutable
data class VariableWorkParams(
  val preset: VariableWorkPreset = VariableWorkPreset.HOOKE_SPRING,
  val scaleN: Double = 12.0,
  val xStartM: Double = 0.0,
  val xEndM: Double = 3.0,
  val subintervals: Int = 8,
)

@Immutable
data class KineticEnergyParams(
  val massKg: Double = 4.0,
  val initialSpeedMPerS: Double = 3.0,
  val finalSpeedMPerS: Double = 7.0,
)

@Immutable
data class PotentialEnergyParams(
  val model: PotentialModelMode = PotentialModelMode.UNIFORM_GRAVITY,
  val massKg: Double = 5.0,
  val heightM: Double = 12.0,
  val springKNPerM: Double = 80.0,
  val springXM: Double = 0.6,
  val orbitRadiusEarthRadii: Double = 1.5,
)

@Immutable
data class ConservativeForcesParams(
  val preset: ConservativeFieldPreset = ConservativeFieldPreset.CONSERVATIVE_2D,
  val pathBend: Double = 1.0,
)

@Immutable
data class DissipativeForcesParams(
  val preset: DissipativeModelPreset = DissipativeModelPreset.COULOMB_FRICTION,
  val massKg: Double = 4.0,
  val muStatic: Double = 0.45,
  val muKinetic: Double = 0.30,
  val appliedForceN: Double = 30.0,
  val displacementM: Double = 6.0,
  val dragB: Double = 2.0,
  val initialSpeedMPerS: Double = 6.0,
  val durationS: Double = 2.0,
  val sampleStepS: Double = 0.08,
)

@Immutable
data class WorkEnergyTheoremParams(
  val initialKineticJ: Double = 90.0,
  val finalKineticJ: Double = 45.0,
  val initialPotentialJ: Double = 10.0,
  val finalPotentialJ: Double = 40.0,
  val nonConservativeWorkJ: Double = -15.0,
  val toleranceJ: Double = 0.5,
)

@Immutable
data class EnergyConservationParams(
  val massKg: Double = 2.0,
  val springKNPerM: Double = 8.0,
  val amplitudeM: Double = 1.2,
  val durationS: Double = 6.283185307179586,
  val symplecticSteps: Int = 160,
  val tProbeS: Double = 0.8,
)

@Immutable
data class PowerParams(
  val forceN: Double = 40.0,
  val velocityMPerS: Double = 6.0,
  val angleDeg: Double = 25.0,
  val workJ: Double = 600.0,
  val durationS: Double = 5.0,
  val usefulOutputJ: Double = 450.0,
  val totalInputJ: Double = 600.0,
)

@Immutable
data class LinearMomentumParams(
  val m1Kg: Double = 3.0,
  val v1XMPerS: Double = 4.0,
  val v1YMPerS: Double = 1.5,
  val m2Kg: Double = 5.0,
  val v2XMPerS: Double = -1.5,
  val v2YMPerS: Double = 2.0,
)

@Immutable
data class ImpulseParams(
  val preset: ImpulseProfilePreset = ImpulseProfilePreset.CANCEL_SINE,
  val forceAmpN: Double = 15.0,
  val durationS: Double = 2.0,
  val frequencyHz: Double = 1.0,
  val tProbeS: Double = 0.5,
)

@Immutable
data class MomentumBalanceParams(
  val initialPx: Double = 8.0,
  val initialPy: Double = 2.0,
  val externalJx: Double = 4.0,
  val externalJy: Double = -1.0,
  val finalPx: Double = 12.0,
  val finalPy: Double = 1.0,
  val tolerance: Double = 0.25,
)

@Immutable
data class CollisionLabParams(
  val m1Kg: Double = 3.0,
  val v1BeforeMPerS: Double = 6.0,
  val m2Kg: Double = 5.0,
  val v2BeforeMPerS: Double = -2.0,
  val restitution: Double = 0.65,
  val tMaxS: Double = 4.0,
  val tProbeS: Double = 0.0,
)

// ---- Typed visual payloads consumed strictly by WorkEnergyCanvas ----

@Immutable
sealed interface WorkEnergyVisualPayload {
  data class ConstantWorkDiagram(
    val fx: Double,
    val fy: Double,
    val dx: Double,
    val dy: Double,
    val angleDeg: Double?,
    val workJ: Double,
    val signRegime: WorkSignRegime,
  ) : WorkEnergyVisualPayload

  data class VariableWorkPlot(
    val samples: List<WePlotPoint>,
    val xLabel: String,
    val yLabel: String,
    val workJ: Double,
    val isPathMode: Boolean,
    val tangentArrows: List<Pair<WePlotPoint, WePlotPoint>> = emptyList(),
  ) : WorkEnergyVisualPayload

  data class KineticEnergyDiagram(
    val massKg: Double,
    val curvePoints: List<WePlotPoint>,
    val v0: Double,
    val k0: Double,
    val v1: Double,
    val k1: Double,
    val deltaK: Double,
  ) : WorkEnergyVisualPayload

  data class PotentialEnergyDiagram(
    val model: PotentialModelMode,
    val curvePoints: List<WePlotPoint>,
    val xMarker: Double,
    val uMarker: Double,
    val xLabel: String,
    val referenceNote: String,
  ) : WorkEnergyVisualPayload

  data class ConservativeFieldDiagram(
    val arrows: List<Pair<WePlotPoint, WePlotPoint>>,
    val pathA: List<WePlotPoint>,
    val pathB: List<WePlotPoint>,
    val workA: Double,
    val workB: Double,
    val maxCurl: Double,
    val isConservative: Boolean,
    val is3DProjection: Boolean,
  ) : WorkEnergyVisualPayload

  data class DissipativeWorkDiagram(
    val preset: DissipativeModelPreset,
    val speedPoints: List<WePlotPoint>,
    val workNonConservativeJ: Double,
    val energyDissipatedJ: Double,
    val pathLengthM: Double,
    val frictionForceN: Double = 0.0,
    val appliedForceN: Double = 0.0,
    val isStatic: Boolean = false,
  ) : WorkEnergyVisualPayload

  data class EnergyTheoremBarDiagram(
    val k0: Double,
    val u0: Double,
    val e0: Double,
    val wNc: Double,
    val k1: Double,
    val u1: Double,
    val e1: Double,
    val residualJ: Double,
    val driftJ: Double,
    val theoremSatisfied: Boolean,
    val energyConserved: Boolean,
  ) : WorkEnergyVisualPayload

  data class ConservationDriftPlot(
    val kPoints: List<WePlotPoint>,
    val uPoints: List<WePlotPoint>,
    val ePoints: List<WePlotPoint>,
    val dopriDriftPoints: List<WePlotPoint>,
    val symplecticDriftPoints: List<WePlotPoint>,
    val tMaxS: Double,
    val tProbeS: Double,
  ) : WorkEnergyVisualPayload

  data class PowerEfficiencyDiagram(
    val fx: Double,
    val fy: Double,
    val vx: Double,
    val vy: Double,
    val pInstW: Double,
    val pAvgW: Double,
    val efficiency: Double,
    val regime: EfficiencyRegime,
  ) : WorkEnergyVisualPayload

  data class MomentumVectorDiagram(
    val p1x: Double,
    val p1y: Double,
    val p2x: Double,
    val p2y: Double,
    val pTotX: Double,
    val pTotY: Double,
    val vCmX: Double,
    val vCmY: Double,
  ) : WorkEnergyVisualPayload

  data class ImpulseAreaPlot(
    val forcePoints: List<WePlotPoint>,
    val impulseNs: Double,
    val averageForceN: Double?,
    val durationS: Double,
    val tProbeS: Double,
  ) : WorkEnergyVisualPayload

  data class MomentumBalanceDiagram(
    val p0x: Double,
    val p0y: Double,
    val jx: Double,
    val jy: Double,
    val predX: Double,
    val predY: Double,
    val p1x: Double,
    val p1y: Double,
    val residualMag: Double,
    val balanced: Boolean,
  ) : WorkEnergyVisualPayload

  data class CollisionStageDiagram(
    val m1Kg: Double,
    val m2Kg: Double,
    val v1Before: Double,
    val v2Before: Double,
    val v1After: Double,
    val v2After: Double,
    val keBefore: Double,
    val keAfter: Double,
    val keLoss: Double,
    val restitution: Double,
    val isCoalescing: Boolean,
    val tMaxS: Double,
    val tProbeS: Double,
    val scopeNote: String,
  ) : WorkEnergyVisualPayload
}

@Immutable
data class WorkEnergyLabSnapshot(
  val payload: WorkEnergyVisualPayload,
  val metrics: List<LabMetricValue>,
  val regimeLabel: String,
  val interpretation: String,
  val edgeNote: String? = null,
  val stageBadgeLabel: String? = null,
  val origin: SolutionOrigin = SolutionOrigin.EXACT_ANALYTICAL,
  val tProbeS: Double = 0.0,
  val tMaxS: Double = 4.0,
)

/**
 * Pure Kotlin snapshot builder adapting [WorkEnergyMomentumLabEngine] results into immutable
 * display models for `M41–M55` without duplicating core physics formulas in UI code.
 */
object WorkEnergySnapshotBuilder {

  private const val EARTH_MASS_KG = 5.97219e24
  private const val EARTH_RADIUS_M = 6.371e6

  fun evaluateConstantWork(p: ConstantWorkParams): MechanicsResult<WorkEnergyLabSnapshot> {
    val rad = p.angleDeg * PI / 180.0
    val force = Vec3(p.forceMagN * cos(rad), p.forceMagN * sin(rad), 0.0)
    val disp = Vec3(p.displacementM, 0.0, 0.0)
    val res = when (val r = WorkEnergyMomentumLabEngine.evaluateConstantWork(force, disp)) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    val regime = when (res.signRegime) {
      WorkSignRegime.POSITIVE -> "POSITIVE WORK"
      WorkSignRegime.NEGATIVE -> "NEGATIVE WORK"
      WorkSignRegime.ZERO_PERPENDICULAR -> "ZERO (90° ⊥)"
      WorkSignRegime.ZERO_INPUT -> "ZERO VECTOR"
    }
    val interp = when (res.signRegime) {
      WorkSignRegime.POSITIVE -> "Force component aligns with displacement, transferring energy into the body."
      WorkSignRegime.NEGATIVE -> "Force opposes displacement, extracting energy from the body."
      WorkSignRegime.ZERO_PERPENDICULAR -> "Force acts perpendicular to displacement, performing zero mechanical work."
      WorkSignRegime.ZERO_INPUT -> "Zero force or displacement yields zero work with undefined angle."
    }
    return MechanicsResult.Ok(
      WorkEnergyLabSnapshot(
        payload = WorkEnergyVisualPayload.ConstantWorkDiagram(force.x, force.y, disp.x, disp.y, res.angleDeg, res.workJ, res.signRegime),
        metrics = listOf(
          LabMetricValue("Work W", res.workJ, "J", 2),
          LabMetricValue("F∥ = F cos θ", res.tangentialForceN ?: 0.0, "N", 2),
          LabMetricValue("Angle θ", res.angleDeg ?: 0.0, "deg", 1),
          LabMetricValue("cos θ", res.cosTheta ?: 0.0, "", 3),
        ),
        regimeLabel = regime,
        interpretation = interp,
        origin = res.origin,
      ),
    )
  }

  fun evaluateVariableWork(p: VariableWorkParams): MechanicsResult<WorkEnergyLabSnapshot> {
    return when (p.preset) {
      VariableWorkPreset.HOOKE_SPRING -> {
        val fFn: (Double) -> Double = { x -> -p.scaleN * x }
        val r = when (val out = WorkEnergyMomentumLabEngine.evaluateVariableWork1D(p.xStartM, p.xEndM, fFn, subintervals = p.subintervals)) {
          is MechanicsResult.Ok -> out.value
          is MechanicsResult.Err -> return out
        }
        val pts = sample1D(p.xStartM, p.xEndM, 64, fFn)
        MechanicsResult.Ok(
          WorkEnergyLabSnapshot(
            payload = WorkEnergyVisualPayload.VariableWorkPlot(pts, "x (m)", "F (N)", r.workJ, isPathMode = false),
            metrics = listOf(
              LabMetricValue("Work W", r.workJ, "J", 3),
              LabMetricValue("k", p.scaleN, "N/m", 2),
              LabMetricValue("Start x₁", p.xStartM, "m", 2),
              LabMetricValue("End x₂", p.xEndM, "m", 2),
            ),
            regimeLabel = if (r.workJ < 0.0) "NEGATIVE INTEGRAL" else "POSITIVE INTEGRAL",
            interpretation = "Adaptive Simpson quadrature of Hookean restoring force F(x) = −kx.",
            edgeNote = r.note,
            origin = r.origin,
          ),
        )
      }
      VariableWorkPreset.OSCILLATORY -> {
        val fFn: (Double) -> Double = { x -> p.scaleN * sin(PI * x) }
        val r = when (val out = WorkEnergyMomentumLabEngine.evaluateVariableWork1D(p.xStartM, p.xEndM, fFn, subintervals = max(4, p.subintervals))) {
          is MechanicsResult.Ok -> out.value
          is MechanicsResult.Err -> return out
        }
        val pts = sample1D(p.xStartM, p.xEndM, 80, fFn)
        MechanicsResult.Ok(
          WorkEnergyLabSnapshot(
            payload = WorkEnergyVisualPayload.VariableWorkPlot(pts, "x (m)", "F (N)", r.workJ, isPathMode = false),
            metrics = listOf(
              LabMetricValue("Signed W", r.workJ, "J", 3),
              LabMetricValue("Segments", r.subintervalsUsed.toDouble(), "", 0),
              LabMetricValue("Amp F₀", p.scaleN, "N", 2),
              LabMetricValue("Span Δx", p.xEndM - p.xStartM, "m", 2),
            ),
            regimeLabel = "OSCILLATORY 1D",
            interpretation = "Subdivided adaptive quadrature preserves signed cancellation between positive and negative force lobes.",
            edgeNote = r.note,
            origin = r.origin,
          ),
        )
      }
      VariableWorkPreset.PATH_2D -> {
        val field = VectorField2D { v -> Vec2(-p.scaleN * v.y, p.scaleN * v.x) }
        val curve = ParametricCurve2D(0.0, PI, { t -> Vec2(cos(t), sin(t)) }, { t -> Vec2(-sin(t), cos(t)) })
        val r = when (val out = WorkEnergyMomentumLabEngine.evaluateLineIntegralWork2D(field, curve, subintervals = max(2, p.subintervals))) {
          is MechanicsResult.Ok -> out.value
          is MechanicsResult.Err -> return out
        }
        val pts = (0..40).map { i ->
          val t = PI * i / 40.0
          val pos = curve.evaluatePosition(t)
          WePlotPoint(pos.x, pos.y)
        }
        val arrows = (0..8).map { i ->
          val t = PI * i / 8.0
          val pos = curve.evaluatePosition(t)
          val f = field.evaluate(pos)
          val scale = 0.25 / max(1.0, p.scaleN)
          WePlotPoint(pos.x, pos.y) to WePlotPoint(pos.x + f.x * scale, pos.y + f.y * scale)
        }
        MechanicsResult.Ok(
          WorkEnergyLabSnapshot(
            payload = WorkEnergyVisualPayload.VariableWorkPlot(pts, "x (m)", "y (m)", r.workJ, isPathMode = true, tangentArrows = arrows),
            metrics = listOf(
              LabMetricValue("Line Work W", r.workJ, "J", 3),
              LabMetricValue("Evals", (r.evaluationCount ?: 0).toDouble(), "", 0),
              LabMetricValue("Field Gain", p.scaleN, "N/m", 1),
              LabMetricValue("Path", PI, "m", 2),
            ),
            regimeLabel = "2D LINE INTEGRAL",
            interpretation = "EF-2 Gauss–Legendre line integral of rotational field F = F₀(−y, x) along a unit semicircle.",
            origin = r.origin,
          ),
        )
      }
      VariableWorkPreset.PATH_3D -> {
        val field = VectorField3D { v -> Vec3(p.scaleN * 0.2 * v.x, p.scaleN * 0.2 * v.y, p.scaleN * 0.4) }
        val curve = ParametricCurve3D(0.0, 2.0 * PI, { t -> Vec3(cos(t), sin(t), t / (2.0 * PI)) }, { t -> Vec3(-sin(t), cos(t), 1.0 / (2.0 * PI)) })
        val r = when (val out = WorkEnergyMomentumLabEngine.evaluateLineIntegralWork3D(field, curve, subintervals = max(4, p.subintervals))) {
          is MechanicsResult.Ok -> out.value
          is MechanicsResult.Err -> return out
        }
        val pts = (0..56).map { i ->
          val t = 2.0 * PI * i / 56.0
          val pos = curve.evaluatePosition(t)
          WePlotPoint(pos.x + 0.45 * pos.z, pos.y + 0.85 * pos.z)
        }
        val arrows = (0..8).map { i ->
          val t = 2.0 * PI * i / 8.0
          val pos = curve.evaluatePosition(t)
          val f = field.evaluate(pos)
          val px = pos.x + 0.45 * pos.z
          val py = pos.y + 0.85 * pos.z
          val sc = 0.04
          WePlotPoint(px, py) to WePlotPoint(px + (f.x + 0.45 * f.z) * sc, py + (f.y + 0.85 * f.z) * sc)
        }
        MechanicsResult.Ok(
          WorkEnergyLabSnapshot(
            payload = WorkEnergyVisualPayload.VariableWorkPlot(pts, "iso x", "iso y", r.workJ, isPathMode = true, tangentArrows = arrows),
            metrics = listOf(
              LabMetricValue("3D Work W", r.workJ, "J", 3),
              LabMetricValue("Evals", (r.evaluationCount ?: 0).toDouble(), "", 0),
              LabMetricValue("Field Scale", p.scaleN, "N", 1),
              LabMetricValue("Rise Δz", 1.0, "m", 2),
            ),
            regimeLabel = "3D LINE INTEGRAL",
            interpretation = "Isometric projection of a 3D helix integrated via EF-2 VectorIntegrals.vectorLineIntegral3D.",
            origin = r.origin,
          ),
        )
      }
    }
  }

  fun evaluateKineticEnergy(p: KineticEnergyParams): MechanicsResult<WorkEnergyLabSnapshot> {
    val cmp = when (
      val r = WorkEnergyMomentumLabEngine.compareKineticEnergy(
        initialMassKg = p.massKg,
        initialVelocityMPerS = Vec3(p.initialSpeedMPerS, 0.0, 0.0),
        finalVelocityMPerS = Vec3(p.finalSpeedMPerS, 0.0, 0.0),
      )
    ) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    val vMax = max(10.0, max(abs(p.initialSpeedMPerS), abs(p.finalSpeedMPerS)) * 1.2)
    val pts = (0..48).mapNotNull { i ->
      val v = vMax * i / 48.0
      val k = (WorkEnergyMomentumLabEngine.evaluateKineticEnergy(p.massKg, Vec3(v, 0.0, 0.0)) as? MechanicsResult.Ok)?.value?.kineticEnergyJ ?: return@mapNotNull null
      WePlotPoint(v, k)
    }
    val regime = when {
      cmp.deltaKineticJ > 1e-6 -> "ENERGY GAINED"
      cmp.deltaKineticJ < -1e-6 -> "ENERGY LOST"
      else -> "UNCHANGED"
    }
    return MechanicsResult.Ok(
      WorkEnergyLabSnapshot(
        payload = WorkEnergyVisualPayload.KineticEnergyDiagram(p.massKg, pts, p.initialSpeedMPerS, cmp.initial.kineticEnergyJ, p.finalSpeedMPerS, cmp.final.kineticEnergyJ, cmp.deltaKineticJ),
        metrics = listOf(
          LabMetricValue("K₀", cmp.initial.kineticEnergyJ, "J", 2),
          LabMetricValue("K₁", cmp.final.kineticEnergyJ, "J", 2),
          LabMetricValue("ΔK", cmp.deltaKineticJ, "J", 2),
          LabMetricValue("Ratio K₁/K₀", cmp.energyRatio ?: Double.NaN, "×", 2),
        ),
        regimeLabel = regime,
        interpretation = "Translational kinetic energy grows quadratically with speed: doubling |v| quadruples K.",
        edgeNote = if (cmp.energyRatio == null) "Ratio K₁/K₀ is undefined when initial speed v₀ = 0." else null,
        origin = cmp.origin,
      ),
    )
  }

  fun evaluatePotentialEnergy(p: PotentialEnergyParams): MechanicsResult<WorkEnergyLabSnapshot> {
    return when (p.model) {
      PotentialModelMode.UNIFORM_GRAVITY -> {
        val res = when (val r = WorkEnergyMomentumLabEngine.evaluateUniformGravitationalPotential(p.massKg, p.heightM)) {
          is MechanicsResult.Ok -> r.value
          is MechanicsResult.Err -> return r
        }
        val hMin = minOf(-5.0, p.heightM - 5.0)
        val hMax = max(15.0, p.heightM + 5.0)
        val pts = (0..40).mapNotNull { i ->
          val h = hMin + (hMax - hMin) * i / 40.0
          val u = (WorkEnergyMomentumLabEngine.evaluateUniformGravitationalPotential(p.massKg, h) as? MechanicsResult.Ok)?.value?.potentialEnergyJ ?: return@mapNotNull null
          WePlotPoint(h, u)
        }
        MechanicsResult.Ok(
          WorkEnergyLabSnapshot(
            payload = WorkEnergyVisualPayload.PotentialEnergyDiagram(p.model, pts, p.heightM, res.potentialEnergyJ, "h (m)", "Zero ref: h = 0 m"),
            metrics = listOf(
              LabMetricValue("U_g", res.potentialEnergyJ, "J", 2),
              LabMetricValue("Φ = U/m", res.specificPotentialJPerKg ?: 0.0, "J/kg", 2),
              LabMetricValue("Height h", p.heightM, "m", 2),
              LabMetricValue("Mass m", p.massKg, "kg", 2),
            ),
            regimeLabel = if (res.potentialEnergyJ < 0.0) "BELOW REF (U < 0)" else "UNIFORM GRAVITY",
            interpretation = "Linear uniform gravitational potential U_g = mgh with reference level U = 0 at h = 0 m.",
            origin = res.origin,
          ),
        )
      }
      PotentialModelMode.HOOKE_SPRING -> {
        val res = when (val r = WorkEnergyMomentumLabEngine.evaluateSpringPotential(p.springKNPerM, p.springXM)) {
          is MechanicsResult.Ok -> r.value
          is MechanicsResult.Err -> return r
        }
        val span = max(1.5, abs(p.springXM) * 1.4)
        val pts = (0..48).mapNotNull { i ->
          val x = -span + (2.0 * span) * i / 48.0
          val u = (WorkEnergyMomentumLabEngine.evaluateSpringPotential(p.springKNPerM, x) as? MechanicsResult.Ok)?.value?.potentialEnergyJ ?: return@mapNotNull null
          WePlotPoint(x, u)
        }
        MechanicsResult.Ok(
          WorkEnergyLabSnapshot(
            payload = WorkEnergyVisualPayload.PotentialEnergyDiagram(p.model, pts, p.springXM, res.potentialEnergyJ, "x (m)", "Zero ref: x = 0 m"),
            metrics = listOf(
              LabMetricValue("U_s", res.potentialEnergyJ, "J", 2),
              LabMetricValue("Stiffness k", p.springKNPerM, "N/m", 1),
              LabMetricValue("Stretch x", p.springXM, "m", 2),
              LabMetricValue("Force −kx", -p.springKNPerM * p.springXM, "N", 2),
            ),
            regimeLabel = "HOOKEAN WELL",
            interpretation = "Symmetric parabolic elastic energy well U_s = ½kx²; zero energy at equilibrium x = 0.",
            origin = res.origin,
          ),
        )
      }
      PotentialModelMode.NEWTONIAN_GRAVITY -> {
        val rM = p.orbitRadiusEarthRadii * EARTH_RADIUS_M
        val res = when (val r = WorkEnergyMomentumLabEngine.evaluateNewtonianGravitationalPotential(EARTH_MASS_KG, p.massKg, rM)) {
          is MechanicsResult.Ok -> r.value
          is MechanicsResult.Err -> return r
        }
        val pts = (0..48).mapNotNull { i ->
          val rr = 1.0 + 4.0 * i / 48.0
          val u = (WorkEnergyMomentumLabEngine.evaluateNewtonianGravitationalPotential(EARTH_MASS_KG, p.massKg, rr * EARTH_RADIUS_M) as? MechanicsResult.Ok)?.value?.potentialEnergyJ ?: return@mapNotNull null
          WePlotPoint(rr, u / 1e6)
        }
        MechanicsResult.Ok(
          WorkEnergyLabSnapshot(
            payload = WorkEnergyVisualPayload.PotentialEnergyDiagram(p.model, pts, p.orbitRadiusEarthRadii, res.potentialEnergyJ / 1e6, "r / R_⊕", "Zero ref: r → ∞"),
            metrics = listOf(
              LabMetricValue("U_G", res.potentialEnergyJ / 1e6, "MJ", 2),
              LabMetricValue("Φ = −GM/r", (res.specificPotentialJPerKg ?: 0.0) / 1e6, "MJ/kg", 2),
              LabMetricValue("r / R_⊕", p.orbitRadiusEarthRadii, "R_⊕", 2),
              LabMetricValue("Test Mass", p.massKg, "kg", 1),
            ),
            regimeLabel = "BOUND WELL (U < 0)",
            interpretation = "Attractive Newtonian gravity well U = −GMm/r relative to zero potential at infinity.",
            origin = res.origin,
          ),
        )
      }
    }
  }

  fun evaluateConservativeForces(p: ConservativeForcesParams): MechanicsResult<WorkEnergyLabSnapshot> {
    return when (p.preset) {
      ConservativeFieldPreset.CONSERVATIVE_2D,
      ConservativeFieldPreset.VORTEX_2D,
      -> {
        val isConsPreset = p.preset == ConservativeFieldPreset.CONSERVATIVE_2D
        val field = if (isConsPreset) {
          VectorField2D { v -> Vec2(-2.0 * v.x * v.y, -v.x * v.x) }
        } else {
          VectorField2D { v -> Vec2(-v.y, v.x) }
        }
        val pathA = ParametricCurve2D(0.0, 1.0, { t -> Vec2(t, t) })
        val pathB = ParametricCurve2D(0.0, 1.0, { t -> Vec2(t, t + p.pathBend * t * (1.0 - t)) })
        val samples = listOf(Vec2(0.2, 0.2), Vec2(0.6, 0.4), Vec2(0.9, 0.8))
        val report = when (val r = WorkEnergyMomentumLabEngine.diagnoseConservative2D(field, samples, pathA = pathA, pathB = pathB)) {
          is MechanicsResult.Ok -> r.value
          is MechanicsResult.Err -> return r
        }
        val cmp = report.pathComparison!!
        val arrows = buildList {
          for (ix in 0..4) {
            for (iy in 0..4) {
              val x = ix * 0.25
              val y = iy * 0.25
              val f = field.evaluate(Vec2(x, y))
              add(WePlotPoint(x, y) to WePlotPoint(x + f.x * 0.08, y + f.y * 0.08))
            }
          }
        }
        val ptsA = (0..24).map { i -> pathA.evaluatePosition(i / 24.0).let { WePlotPoint(it.x, it.y) } }
        val ptsB = (0..24).map { i -> pathB.evaluatePosition(i / 24.0).let { WePlotPoint(it.x, it.y) } }
        MechanicsResult.Ok(
          WorkEnergyLabSnapshot(
            payload = WorkEnergyVisualPayload.ConservativeFieldDiagram(
              arrows = arrows,
              pathA = ptsA,
              pathB = ptsB,
              workA = cmp.pathAIntegral,
              workB = cmp.pathBIntegral,
              maxCurl = report.localDiagnostics.maxCurlMagnitude,
              isConservative = report.isConsistentWithConservative,
              is3DProjection = false,
            ),
            metrics = listOf(
              LabMetricValue("Path A W", cmp.pathAIntegral, "J", 3),
              LabMetricValue("Path B W", cmp.pathBIntegral, "J", 3),
              LabMetricValue("|W_A − W_B|", cmp.absoluteDifference, "J", 4),
              LabMetricValue("Max |∇×F|", report.localDiagnostics.maxCurlMagnitude, "N/m", 4),
            ),
            regimeLabel = if (report.isConsistentWithConservative) "CONSERVATIVE" else "NON-CONSERVATIVE",
            interpretation = if (report.isConsistentWithConservative) {
              "Zero curl and matching line integrals confirm path independence; ΔU = −∫F·dr = ${String.format("%.3f", report.recoveredDeltaPotentialJ ?: 0.0)} J."
            } else {
              "Non-zero curl produces path-dependent work between the exact same endpoints."
            },
            edgeNote = report.localDiagnostics.note,
            origin = report.origin,
          ),
        )
      }
      ConservativeFieldPreset.CONSERVATIVE_3D -> {
        val field = VectorField3D { v -> -v }
        val pathA = ParametricCurve3D(0.0, 1.0, { t -> Vec3(t, t, t) })
        val pathB = ParametricCurve3D(0.0, 1.0, { t -> Vec3(t, t + p.pathBend * t * (1.0 - t), t * t) })
        val samples = listOf(Vec3(0.2, 0.3, 0.4), Vec3(0.8, 0.5, 0.9))
        val report = when (val r = WorkEnergyMomentumLabEngine.diagnoseConservative3D(field, samples, pathA = pathA, pathB = pathB)) {
          is MechanicsResult.Ok -> r.value
          is MechanicsResult.Err -> return r
        }
        val cmp = report.pathComparison!!
        val arrows = buildList {
          for (ix in 0..4) {
            for (iy in 0..4) {
              val x = ix * 0.25
              val y = iy * 0.25
              val f = field.evaluate(Vec3(x, y, 0.3))
              add(WePlotPoint(x, y) to WePlotPoint(x + f.x * 0.09, y + f.y * 0.09))
            }
          }
        }
        val ptsA = (0..24).map { i -> pathA.evaluatePosition(i / 24.0).let { WePlotPoint(it.x + 0.15 * it.z, it.y + 0.15 * it.z) } }
        val ptsB = (0..24).map { i -> pathB.evaluatePosition(i / 24.0).let { WePlotPoint(it.x + 0.15 * it.z, it.y + 0.15 * it.z) } }
        MechanicsResult.Ok(
          WorkEnergyLabSnapshot(
            payload = WorkEnergyVisualPayload.ConservativeFieldDiagram(
              arrows = arrows,
              pathA = ptsA,
              pathB = ptsB,
              workA = cmp.pathAIntegral,
              workB = cmp.pathBIntegral,
              maxCurl = report.localDiagnostics.maxCurlMagnitude,
              isConservative = report.isConsistentWithConservative,
              is3DProjection = true,
            ),
            metrics = listOf(
              LabMetricValue("Path A W", cmp.pathAIntegral, "J", 3),
              LabMetricValue("Path B W", cmp.pathBIntegral, "J", 3),
              LabMetricValue("ΔU = −W", report.recoveredDeltaPotentialJ ?: 0.0, "J", 3),
              LabMetricValue("Max |∇×F|", report.localDiagnostics.maxCurlMagnitude, "N/m", 4),
            ),
            regimeLabel = "CONSERVATIVE 3D",
            interpretation = "EF-2 3D curl and path-independence verification for F = −r = −∇(½r²).",
            edgeNote = report.localDiagnostics.note,
            origin = report.origin,
          ),
        )
      }
    }
  }

  fun evaluateDissipativeForces(p: DissipativeForcesParams): MechanicsResult<WorkEnergyLabSnapshot> {
    return when (p.preset) {
      DissipativeModelPreset.COULOMB_FRICTION -> {
        val normal = p.massKg * PhysicalConstants.STANDARD_GRAVITY_G0
        val res = when (
          val r = WorkEnergyMomentumLabEngine.evaluateFrictionWork(
            normalForceN = normal,
            muStatic = max(p.muStatic, p.muKinetic),
            muKinetic = p.muKinetic,
            appliedTangentForceN = p.appliedForceN,
            displacementM = p.displacementM,
          )
        ) {
          is MechanicsResult.Ok -> r.value
          is MechanicsResult.Err -> return r
        }
        val pts = (0..24).map { i ->
          val frac = i / 24.0
          WePlotPoint(frac * abs(p.displacementM), res.workByFrictionJ * frac)
        }
        MechanicsResult.Ok(
          WorkEnergyLabSnapshot(
            payload = WorkEnergyVisualPayload.DissipativeWorkDiagram(
              preset = p.preset,
              speedPoints = pts,
              workNonConservativeJ = res.workByFrictionJ,
              energyDissipatedJ = res.energyDissipatedJ,
              pathLengthM = abs(p.displacementM),
              frictionForceN = res.friction.frictionForceN,
              appliedForceN = p.appliedForceN,
              isStatic = res.friction.isStatic,
            ),
            metrics = listOf(
              LabMetricValue("W_nc (fric)", res.workByFrictionJ, "J", 2),
              LabMetricValue("E dissipated", res.energyDissipatedJ, "J", 2),
              LabMetricValue("Friction f", res.friction.frictionForceN, "N", 2),
              LabMetricValue("Normal N", normal, "N", 2),
            ),
            regimeLabel = if (res.friction.isStatic) "STATIC HOLD" else "SLIDING LOSS",
            interpretation = "Friction opposes displacement, producing negative non-conservative work (thermal dissipation).",
            edgeNote = if (p.muStatic < p.muKinetic) "Adjusted μₛ ≥ μₖ for physical Coulomb ordering." else null,
            origin = res.origin,
          ),
        )
      }
      DissipativeModelPreset.LINEAR_DRAG_CURVE -> {
        val decay = p.dragB / max(0.1, p.massKg)
        val res = when (
          val r = WorkEnergyMomentumLabEngine.evaluateDissipativeWorkAlongCurve(
            uStart = 0.0,
            uEnd = p.durationS,
            positionAt = { t -> Vec3((p.initialSpeedMPerS / decay) * (1.0 - exp(-decay * t)), 0.0, 0.0) },
            velocityAt = { t -> Vec3(p.initialSpeedMPerS * exp(-decay * t), 0.0, 0.0) },
            nonConservativeForceAt = { _, _, v -> v * (-p.dragB) },
            subintervals = 4,
          )
        ) {
          is MechanicsResult.Ok -> r.value
          is MechanicsResult.Err -> return r
        }
        val pts = (0..40).map { i ->
          val t = p.durationS * i / 40.0
          WePlotPoint(t, p.initialSpeedMPerS * exp(-decay * t))
        }
        MechanicsResult.Ok(
          WorkEnergyLabSnapshot(
            payload = WorkEnergyVisualPayload.DissipativeWorkDiagram(
              preset = p.preset,
              speedPoints = pts,
              workNonConservativeJ = res.workNonConservativeJ,
              energyDissipatedJ = res.energyDissipatedJ,
              pathLengthM = res.totalPathLengthM,
            ),
            metrics = listOf(
              LabMetricValue("W_nc (drag)", res.workNonConservativeJ, "J", 3),
              LabMetricValue("E dissipated", res.energyDissipatedJ, "J", 3),
              LabMetricValue("Path Length", res.totalPathLengthM, "m", 2),
              LabMetricValue("Drag b", p.dragB, "N·s/m", 2),
            ),
            regimeLabel = "DRAG CURVE",
            interpretation = "Adaptive Simpson quadrature of F_nc = −bv directly along the analytical damped curve.",
            edgeNote = res.assumptionsNote,
            origin = res.origin,
          ),
        )
      }
      DissipativeModelPreset.SAMPLED_TRAJECTORY -> {
        val sim = when (
          val r = MechanicsSimulator.simulate(
            initialState = ParticleState("drag", p.massKg, Vec3.ZERO, Vec3(p.initialSpeedMPerS, 0.0, 0.0)),
            durationS = p.durationS,
            outputStepS = p.sampleStepS,
            forceModel = { _, _, v -> v * (-p.dragB) },
          )
        ) {
          is MechanicsResult.Ok -> r.value
          is MechanicsResult.Err -> return r
        }
        val res = when (
          val r = WorkEnergyMomentumLabEngine.evaluateDissipativeWorkAlongTrajectory(sim.states) { _, _, v -> v * (-p.dragB) }
        ) {
          is MechanicsResult.Ok -> r.value
          is MechanicsResult.Err -> return r
        }
        val deltaK = sim.states.last().kineticEnergyJ - sim.states.first().kineticEnergyJ
        val pts = sim.states.map { WePlotPoint(it.timeS, it.velocityMPerS.magnitude()) }
        MechanicsResult.Ok(
          WorkEnergyLabSnapshot(
            payload = WorkEnergyVisualPayload.DissipativeWorkDiagram(
              preset = p.preset,
              speedPoints = pts,
              workNonConservativeJ = res.workNonConservativeJ,
              energyDissipatedJ = res.energyDissipatedJ,
              pathLengthM = res.totalPathLengthM,
            ),
            metrics = listOf(
              LabMetricValue("W_nc (trap.)", res.workNonConservativeJ, "J", 3),
              LabMetricValue("ΔK (exact)", deltaK, "J", 3),
              LabMetricValue("|W_nc − ΔK|", abs(res.workNonConservativeJ - deltaK), "J", 4),
              LabMetricValue("Samples", (res.sampleCount ?: 0).toDouble(), "", 0),
            ),
            regimeLabel = "SAMPLED O(Δt²)",
            interpretation = "Trapezoidal power integration over ${res.sampleCount} DOPRI5 samples; reduce Δt to tighten agreement with ΔK.",
            edgeNote = "Sampling-density limitation: coarse Δt increases O(Δt²) quadrature error relative to ΔK. ${res.assumptionsNote}",
            origin = res.origin,
          ),
        )
      }
    }
  }

  fun evaluateWorkEnergyTheorem(p: WorkEnergyTheoremParams): MechanicsResult<WorkEnergyLabSnapshot> {
    val res = when (
      val r = WorkEnergyMomentumLabEngine.evaluateWorkEnergyTheorem(
        initialKineticJ = p.initialKineticJ,
        finalKineticJ = p.finalKineticJ,
        initialPotentialJ = p.initialPotentialJ,
        finalPotentialJ = p.finalPotentialJ,
        nonConservativeWorkJ = p.nonConservativeWorkJ,
        toleranceJ = p.toleranceJ,
      )
    ) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    val b = res.budget
    val regime = when {
      res.theoremSatisfied && res.mechanicalEnergyConserved -> "BALANCED · CONSERVED"
      res.theoremSatisfied -> "BALANCED · W_nc ≠ 0"
      else -> "RESIDUAL EXCEEDS TOL"
    }
    return MechanicsResult.Ok(
      WorkEnergyLabSnapshot(
        payload = WorkEnergyVisualPayload.EnergyTheoremBarDiagram(
          k0 = b.initialKineticJ, u0 = b.initialPotentialJ, e0 = b.totalInitialEnergyJ,
          wNc = b.nonConservativeWorkJ, k1 = b.finalKineticJ, u1 = b.finalPotentialJ,
          e1 = b.totalFinalEnergyJ, residualJ = b.workEnergyResidualJ, driftJ = b.mechanicalEnergyDriftJ,
          theoremSatisfied = res.theoremSatisfied, energyConserved = res.mechanicalEnergyConserved,
        ),
        metrics = listOf(
          LabMetricValue("Theorem Res.", b.workEnergyResidualJ, "J", 3),
          LabMetricValue("Mech. Drift ΔE", b.mechanicalEnergyDriftJ, "J", 3),
          LabMetricValue("ΔK + ΔU", b.deltaKineticJ + b.deltaPotentialJ, "J", 2),
          LabMetricValue("W_nc", b.nonConservativeWorkJ, "J", 2),
        ),
        regimeLabel = regime,
        interpretation = "Checks |ΔK + ΔU − W_nc| ≤ tol independently of mechanical-energy conservation |ΔE| ≤ tol.",
        edgeNote = if (!res.theoremSatisfied) "Theorem residual exceeds tolerance (${String.format("%.2f", res.toleranceJ)} J)." else null,
        origin = res.origin,
      ),
    )
  }

  fun evaluateConservation(p: EnergyConservationParams): MechanicsResult<WorkEnergyLabSnapshot> {
    val m = p.massKg
    val k = p.springKNPerM
    val res = when (
      val r = WorkEnergyMomentumLabEngine.evaluateMechanicalEnergyConservation(
        initialState = ParticleState("sho", m, Vec3(p.amplitudeM, 0.0, 0.0), Vec3.ZERO),
        durationS = p.durationS,
        outputStepS = p.durationS / 80.0,
        conservativeForceModel = { _, rVec, _ -> Vec3(-k * rVec.x, 0.0, 0.0) },
        potentialEnergyAt = { rVec -> 0.5 * k * rVec.x * rVec.x },
        toleranceJ = 1e-4,
        integrator = MechanicsIntegrator.ADAPTIVE_DOPRI5,
        symplecticCrossCheck = SymplecticCrossCheckSpec(
          name = "SHO Verlet",
          q0 = doubleArrayOf(p.amplitudeM),
          v0 = doubleArrayOf(0.0),
          stepCount = p.symplecticSteps,
          acceleration = { _, q -> doubleArrayOf(-(k / m) * q[0]) },
          totalEnergy = { q, v, _ -> 0.5 * m * v[0] * v[0] + 0.5 * k * q[0] * q[0] },
          method = SymplecticMethod.VELOCITY_VERLET,
        ),
      )
    ) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    val kPts = res.simulation.states.map { WePlotPoint(it.timeS, it.kineticEnergyJ) }
    val uPts = res.simulation.states.map { WePlotPoint(it.timeS, 0.5 * k * it.positionM.x * it.positionM.x) }
    val ePts = res.simulation.states.mapIndexed { i, it -> WePlotPoint(it.timeS, kPts[i].y + uPts[i].y) }
    val dopriDrift = ePts.map { WePlotPoint(it.x, it.y - res.initialEnergyJ) }
    val symp = res.symplecticComparison!!
    val sTimes = symp.copyTimes()
    val sEnergies = symp.copyEnergies()
    val sympDrift = sTimes.indices.map { i -> WePlotPoint(sTimes[i], sEnergies[i] - symp.initialEnergyJ) }
    return MechanicsResult.Ok(
      WorkEnergyLabSnapshot(
        payload = WorkEnergyVisualPayload.ConservationDriftPlot(kPts, uPts, ePts, dopriDrift, sympDrift, p.durationS, p.tProbeS),
        metrics = listOf(
          LabMetricValue("Total E₀", res.initialEnergyJ, "J", 3),
          LabMetricValue("DOPRI5 Max |ΔE|", res.maxAbsEnergyDriftJ, "J", 6),
          LabMetricValue("Verlet Max |ΔE|", symp.maxEnergyDriftJ, "J", 5),
          LabMetricValue("Steps (Verlet)", p.symplecticSteps.toDouble(), "", 0),
        ),
        regimeLabel = if (res.isConservedWithinTolerance) "CONSERVED" else "DRIFT WARNING",
        interpretation = "Compares adaptive Dormand–Prince 5(4) against EF-18 Velocity Verlet symplectic energy error over one oscillation.",
        edgeNote = res.simulation.warning ?: "Symplectic Verlet bounds oscillatory drift without secular energy growth.",
        stageBadgeLabel = "DOPRI5 vs Verlet",
        origin = res.origin,
        tProbeS = p.tProbeS.coerceIn(0.0, p.durationS),
        tMaxS = p.durationS,
      ),
    )
  }

  fun evaluatePower(p: PowerParams): MechanicsResult<WorkEnergyLabSnapshot> {
    val rad = p.angleDeg * PI / 180.0
    val force = Vec3(p.forceN * cos(rad), p.forceN * sin(rad), 0.0)
    val vel = Vec3(p.velocityMPerS, 0.0, 0.0)
    val pInst = when (val r = WorkEnergyMomentumLabEngine.evaluateInstantaneousPower(force, vel)) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    val pAvg = when (val r = WorkEnergyMomentumLabEngine.evaluateAveragePower(p.workJ, p.durationS)) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    val eff = when (val r = WorkEnergyMomentumLabEngine.evaluateEfficiency(p.usefulOutputJ, p.totalInputJ)) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    val regimeLabel = when (eff.regime) {
      EfficiencyRegime.NEGATIVE_OUTPUT -> "NEGATIVE η"
      EfficiencyRegime.ZERO_OUTPUT -> "ZERO OUTPUT"
      EfficiencyRegime.CONVENTIONAL -> "CONVENTIONAL"
      EfficiencyRegime.UNIT_IDEAL -> "IDEAL (100%)"
      EfficiencyRegime.OVER_UNITY -> "OVER-UNITY (>100%)"
    }
    return MechanicsResult.Ok(
      WorkEnergyLabSnapshot(
        payload = WorkEnergyVisualPayload.PowerEfficiencyDiagram(force.x, force.y, vel.x, vel.y, pInst, pAvg, eff.efficiency, eff.regime),
        metrics = listOf(
          LabMetricValue("P_inst = F·v", pInst, "W", 2),
          LabMetricValue("P_avg = W/Δt", pAvg, "W", 2),
          LabMetricValue("Efficiency η", eff.efficiencyPercent, "%", 1),
          LabMetricValue("Angle θ", p.angleDeg, "deg", 1),
        ),
        regimeLabel = regimeLabel,
        interpretation = "Instantaneous dot-product power F·v alongside average power W/Δt and raw un-clamped efficiency.",
        edgeNote = eff.note,
        origin = eff.origin,
      ),
    )
  }

  fun evaluateLinearMomentum(p: LinearMomentumParams): MechanicsResult<WorkEnergyLabSnapshot> {
    val sys = ParticleSystem(
      listOf(
        ParticleState("p1", p.m1Kg, Vec3.ZERO, Vec3(p.v1XMPerS, p.v1YMPerS, 0.0)),
        ParticleState("p2", p.m2Kg, Vec3(2.0, 0.0, 0.0), Vec3(p.v2XMPerS, p.v2YMPerS, 0.0)),
      ),
    )
    val res = when (val r = WorkEnergyMomentumLabEngine.evaluateSystemMomentum(sys)) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    val p1 = res.particleMomenta[0].momentumKgMPerS
    val p2 = res.particleMomenta[1].momentumKgMPerS
    return MechanicsResult.Ok(
      WorkEnergyLabSnapshot(
        payload = WorkEnergyVisualPayload.MomentumVectorDiagram(p1.x, p1.y, p2.x, p2.y, res.totalMomentumKgMPerS.x, res.totalMomentumKgMPerS.y, res.centreOfMassVelocityMPerS.x, res.centreOfMassVelocityMPerS.y),
        metrics = listOf(
          LabMetricValue("|p₁|", p1.magnitude(), "kg·m/s", 2),
          LabMetricValue("|p₂|", p2.magnitude(), "kg·m/s", 2),
          LabMetricValue("|P_sys|", res.magnitudeKgMPerS, "kg·m/s", 2),
          LabMetricValue("|v_cm|", res.centreOfMassVelocityMPerS.magnitude(), "m/s", 2),
        ),
        regimeLabel = "SYSTEM VECTOR SUM",
        interpretation = "Head-to-tail sum of individual momenta p₁ + p₂ equals M v_cm for the two-particle system.",
        origin = res.origin,
      ),
    )
  }

  fun evaluateImpulse(p: ImpulseParams): MechanicsResult<WorkEnergyLabSnapshot> {
    val res = when (p.preset) {
      ImpulseProfilePreset.CONSTANT -> WorkEnergyMomentumLabEngine.evaluateConstantImpulse(Vec3(p.forceAmpN, 0.0, 0.0), p.durationS)
      ImpulseProfilePreset.GAUSSIAN_PULSE -> {
        val mid = 0.5 * p.durationS
        val sigma = max(0.08, p.durationS * 0.16)
        val fn: (Double) -> Vec3 = { t -> Vec3(p.forceAmpN * exp(-0.5 * ((t - mid) / sigma) * ((t - mid) / sigma)), 0.0, 0.0) }
        WorkEnergyMomentumLabEngine.evaluateVariableImpulse(0.0, p.durationS, fn, subintervals = 8)
      }
      ImpulseProfilePreset.CANCEL_SINE -> {
        val fn: (Double) -> Vec3 = { t -> Vec3(p.forceAmpN * sin(2.0 * PI * p.frequencyHz * t), 0.0, 0.0) }
        WorkEnergyMomentumLabEngine.evaluateOscillatoryImpulse(0.0, p.durationS, p.frequencyHz, fn)
      }
      ImpulseProfilePreset.HALF_CYCLE_NET -> {
        val dur = 0.5 / max(0.2, p.frequencyHz) + (1.0 / max(0.2, p.frequencyHz))
        val fn: (Double) -> Vec3 = { t -> Vec3(p.forceAmpN * sin(2.0 * PI * p.frequencyHz * t), 0.0, 0.0) }
        WorkEnergyMomentumLabEngine.evaluateOscillatoryImpulse(0.0, dur, p.frequencyHz, fn)
      }
    }
    val imp = when (res) {
      is MechanicsResult.Ok -> res.value
      is MechanicsResult.Err -> return res
    }
    val effDur = max(0.05, imp.signedDurationS)
    val pts = (0..80).map { i ->
      val t = effDur * i / 80.0
      val f = when (p.preset) {
        ImpulseProfilePreset.CONSTANT -> p.forceAmpN
        ImpulseProfilePreset.GAUSSIAN_PULSE -> {
          val mid = 0.5 * effDur
          val sigma = max(0.08, effDur * 0.16)
          p.forceAmpN * exp(-0.5 * ((t - mid) / sigma) * ((t - mid) / sigma))
        }
        ImpulseProfilePreset.CANCEL_SINE,
        ImpulseProfilePreset.HALF_CYCLE_NET,
        -> p.forceAmpN * sin(2.0 * PI * p.frequencyHz * t)
      }
      WePlotPoint(t, f)
    }
    return MechanicsResult.Ok(
      WorkEnergyLabSnapshot(
        payload = WorkEnergyVisualPayload.ImpulseAreaPlot(pts, imp.impulseNs.x, imp.averageForceN?.x, effDur, p.tProbeS.coerceIn(0.0, effDur)),
        metrics = listOf(
          LabMetricValue("Net J_x", imp.impulseNs.x, "N·s", 3),
          LabMetricValue("F_avg", imp.averageForceN?.x ?: 0.0, "N", 3),
          LabMetricValue("Subintervals", imp.subintervalsUsed.toDouble(), "", 0),
          LabMetricValue("Duration", effDur, "s", 2),
        ),
        regimeLabel = if (abs(imp.impulseNs.x) < 1e-4) "CANCELLED (≈0)" else "SIGNED IMPULSE",
        interpretation = "Force-time area integrated with half-cycle subdivision and Neumaier summation to preserve signed lobes.",
        edgeNote = imp.note,
        origin = imp.origin,
        tProbeS = p.tProbeS.coerceIn(0.0, effDur),
        tMaxS = effDur,
      ),
    )
  }

  fun evaluateMomentumBalance(p: MomentumBalanceParams): MechanicsResult<WorkEnergyLabSnapshot> {
    val p0 = Vec3(p.initialPx, p.initialPy, 0.0)
    val jExt = Vec3(p.externalJx, p.externalJy, 0.0)
    val p1 = Vec3(p.finalPx, p.finalPy, 0.0)
    val res = when (val r = WorkEnergyMomentumLabEngine.evaluateMomentumBalance(p0, p1, jExt, p.tolerance)) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    return MechanicsResult.Ok(
      WorkEnergyLabSnapshot(
        payload = WorkEnergyVisualPayload.MomentumBalanceDiagram(p0.x, p0.y, jExt.x, jExt.y, res.predictedFinalMomentumKgMPerS.x, res.predictedFinalMomentumKgMPerS.y, p1.x, p1.y, res.residualMagnitudeKgMPerS, res.isBalancedWithinTolerance),
        metrics = listOf(
          LabMetricValue("|p_pred|", res.predictedFinalMomentumKgMPerS.magnitude(), "kg·m/s", 2),
          LabMetricValue("|p₁|", res.finalMomentumKgMPerS.magnitude(), "kg·m/s", 2),
          LabMetricValue("Residual |r|", res.residualMagnitudeKgMPerS, "kg·m/s", 3),
          LabMetricValue("Tolerance", res.toleranceKgMPerS, "kg·m/s", 2),
        ),
        regimeLabel = if (res.isBalancedWithinTolerance) "BALANCED" else "UNBALANCED",
        interpretation = if (jExt.magnitude() < 1e-9) {
          "Isolated system check (J_ext = 0): momentum is conserved when p₁ matches p₀."
        } else {
          "Impulse-momentum balance checks p₁ against predicted p₀ + J_ext."
        },
        edgeNote = if (!res.isBalancedWithinTolerance) "Residual exceeds tolerance by ${String.format("%.3f", res.residualMagnitudeKgMPerS - res.toleranceKgMPerS)} kg·m/s." else null,
        origin = res.origin,
      ),
    )
  }

  fun evaluateCollision(mode: MechanicsMode, p: CollisionLabParams): MechanicsResult<WorkEnergyLabSnapshot> {
    val result: MechanicsResult<CollisionLabResult> = when (mode) {
      MechanicsMode.ELASTIC_COLLISIONS ->
        WorkEnergyMomentumLabEngine.evaluateElasticCollision1D(p.m1Kg, p.v1BeforeMPerS, p.m2Kg, p.v2BeforeMPerS)
      MechanicsMode.INELASTIC_COLLISIONS ->
        WorkEnergyMomentumLabEngine.evaluatePartiallyInelasticCollision1D(p.m1Kg, p.v1BeforeMPerS, p.m2Kg, p.v2BeforeMPerS, p.restitution.coerceIn(0.05, 0.95))
      MechanicsMode.PERFECTLY_INELASTIC_COLLISIONS ->
        WorkEnergyMomentumLabEngine.evaluatePerfectlyInelasticCollision1D(p.m1Kg, p.v1BeforeMPerS, p.m2Kg, p.v2BeforeMPerS)
      else -> return MechanicsResult.Err(com.example.physics.mechanics.MechanicsFailure.InvalidInput("Unsupported collision mode: $mode"))
    }
    val col = when (result) {
      is MechanicsResult.Ok -> result.value
      is MechanicsResult.Err -> return result
    }
    val o = col.outcome
    return MechanicsResult.Ok(
      WorkEnergyLabSnapshot(
        payload = WorkEnergyVisualPayload.CollisionStageDiagram(
          m1Kg = p.m1Kg,
          m2Kg = p.m2Kg,
          v1Before = p.v1BeforeMPerS,
          v2Before = p.v2BeforeMPerS,
          v1After = o.v1AfterMPerS.x,
          v2After = o.v2AfterMPerS.x,
          keBefore = o.kineticEnergyBeforeJ,
          keAfter = o.kineticEnergyAfterJ,
          keLoss = o.kineticEnergyLossJ,
          restitution = o.restitutionUsed,
          isCoalescing = o.restitutionUsed == 0.0,
          tMaxS = p.tMaxS,
          tProbeS = p.tProbeS.coerceIn(0.0, p.tMaxS),
          scopeNote = col.scopeNote,
        ),
        metrics = listOf(
          LabMetricValue("v₁′ after", o.v1AfterMPerS.x, "m/s", 2),
          LabMetricValue("v₂′ after", o.v2AfterMPerS.x, "m/s", 2),
          LabMetricValue("ΔK loss", o.kineticEnergyLossJ, "J", 2),
          LabMetricValue("p residual", o.momentumResidualKgMPerS, "kg·m/s", 6),
        ),
        regimeLabel = col.type.label.uppercase(),
        interpretation = "Two-body 1D collision along +X: momentum conserved (residual ≈ ${String.format("%.1e", o.momentumResidualKgMPerS)}); ${String.format("%.1f", (col.fractionalEnergyLoss ?: 0.0) * 100.0)}% KE dissipated.",
        edgeNote = col.scopeNote,
        stageBadgeLabel = "e = ${String.format("%.2f", o.restitutionUsed)}",
        origin = col.origin,
        tProbeS = p.tProbeS.coerceIn(0.0, p.tMaxS),
        tMaxS = p.tMaxS,
      ),
    )
  }

  private fun sample1D(xStart: Double, xEnd: Double, count: Int, fn: (Double) -> Double): List<WePlotPoint> =
    (0..count).map { i ->
      val x = xStart + (xEnd - xStart) * i / count
      WePlotPoint(x, fn(x))
    }
}
