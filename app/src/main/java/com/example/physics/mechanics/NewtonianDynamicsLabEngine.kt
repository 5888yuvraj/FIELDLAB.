package com.example.physics.mechanics

import com.example.physics.math.Quadrature
import com.example.physics.math.QuadratureResult
import com.example.physics.math.Vec3
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/** Selector for M25 Normal Reaction scenarios. */
enum class NormalScenario(val label: String) {
  HORIZONTAL_ANGLED_FORCE("Angled Push/Pull"),
  ELEVATOR("Elevator"),
  INCLINE("Inclined Plane"),
}

/** Selector for M26 Tension scenarios. */
enum class TensionScenario(val label: String) {
  VERTICAL_ELEVATOR("Vertical Cable"),
  TWIN_ROPES("Twin Symmetric Ropes"),
}

/** Selector for M32 Pulley systems. */
enum class PulleySystemType(val label: String) {
  ATWOOD("Atwood Machine"),
  TABLE_PULLEY("Table Pulley"),
}

/** Selector for M37 Variable force laws. */
enum class VariableForceLaw(val label: String) {
  HOOKE_SPRING("Spring −kx"),
  DAMPED_PULSE("Damped Pulse"),
  INVERSE_SQUARE("Repulsive 1/r²"),
}

/** Selector for M38–M40 drag law focus. */
enum class DragLawMode(val label: String) {
  LINEAR("Linear (−bv)"),
  QUADRATIC("Quadratic (−k|v|v)"),
  BOTH("Compare Both"),
}

/** 2D labeled arrow for pure-data FBD / force visual payloads (computed strictly in JVM layer). */
data class ForceArrow2D(
  val label: String,
  val fx: Double,
  val fy: Double,
  val isPseudo: Boolean = false,
  val isReaction: Boolean = false,
)

/** 2D point for force, drag, or time-series plots. */
data class PlotSeries2D(
  val label: String,
  val points: List<MotionPoint2D>,
  val isDashed: Boolean = false,
)

/** Typed geometric payload passed from [NewtonianDynamicsLabEngine] to the Canvas renderer. */
sealed interface DynamicsVisualPayload {
  data class VectorDiagram(
    val arrows: List<ForceArrow2D>,
    val netFx: Double,
    val netFy: Double,
    val title: String,
    val subtitle: String,
  ) : DynamicsVisualPayload

  data class ActionReactionDiagram(
    val massAKg: Double,
    val massBKg: Double,
    val forceN: Double,
    val accelA: Double,
    val accelB: Double,
  ) : DynamicsVisualPayload

  data class InclinedPlaneDiagram(
    val angleDeg: Double,
    val normalN: Double,
    val weightN: Double,
    val wParallelN: Double,
    val wPerpN: Double,
    val frictionUpN: Double,
    val appliedDownN: Double,
    val willSlip: Boolean,
  ) : DynamicsVisualPayload

  data class PulleyDiagram(
    val type: PulleySystemType,
    val m1Kg: Double,
    val m2Kg: Double,
    val accelMPerS2: Double,
    val tensionN: Double,
    val frictionN: Double = 0.0,
    val isStatic: Boolean = false,
  ) : DynamicsVisualPayload

  data class CircularForceDiagram(
    val radiusM: Double,
    val speedMPerS: Double,
    val angleRad: Double,
    val centripetalN: Double,
    val centrifugalPseudoN: Double,
    val showPseudoOutward: Boolean,
    val bankAngleDeg: Double = 0.0,
  ) : DynamicsVisualPayload

  data class RotatingFrameDiagram(
    val posX: Double,
    val posY: Double,
    val velX: Double,
    val velY: Double,
    val arrows: List<ForceArrow2D>,
    val plumbTiltDeg: Double = 0.0,
  ) : DynamicsVisualPayload

  data class CurvePlot(
    val xLabel: String,
    val yLabel: String,
    val series: List<PlotSeries2D>,
    val probeX: Double? = null,
    val referenceY: Double? = null,
    val referenceLabel: String? = null,
  ) : DynamicsVisualPayload
}

/** Complete evaluated output for any `M21–M40` concept. */
data class DynamicsLabSnapshot(
  val visual: DynamicsVisualPayload,
  val metrics: List<LabMetricValue>,
  val regimeLabel: String,
  val interpretation: String,
  val edgeNote: String? = null,
  val origin: SolutionOrigin = SolutionOrigin.EXACT_ANALYTICAL,
  val tProbeS: Double = 0.0,
  val tMaxS: Double = 8.0,
)

/** Parameters for `M21–M24` (Newton's laws & Free-body diagrams). */
data class NewtonLawsParams(
  val massKg: Double = 5.0,
  val massBKg: Double = 10.0,
  val appliedForceN: Double = 25.0,
  val appliedAngleDeg: Double = 25.0,
  val opposingForceN: Double = 10.0,
  val initialVelMPerS: Double = 4.0,
  val gravityMPerS2: Double = MechanicsUnits.DEFAULT_GRAVITY_M_S2,
  val includeGravityAndNormal: Boolean = true,
  val tProbeS: Double = 2.0,
  val tMaxS: Double = 6.0,
)

/** Parameters for `M25–M26` (Normal reaction & Tension). */
data class ContactTensionParams(
  val massKg: Double = 10.0,
  val appliedForceN: Double = 30.0,
  val angleDeg: Double = 35.0,
  val elevatorAccelMPerS2: Double = 0.0,
  val gravityMPerS2: Double = MechanicsUnits.DEFAULT_GRAVITY_M_S2,
  val normalScenario: NormalScenario = NormalScenario.HORIZONTAL_ANGLED_FORCE,
  val tensionScenario: TensionScenario = TensionScenario.VERTICAL_ELEVATOR,
)

/** Parameters for `M27–M30` (Friction & Inclined planes). */
data class FrictionInclineParams(
  val massKg: Double = 8.0,
  val muStatic: Double = 0.50,
  val muKinetic: Double = 0.35,
  val rollingCoeff: Double = 0.02,
  val appliedForceN: Double = 32.0,
  val initialSpeedMPerS: Double = 8.0,
  val inclineAngleDeg: Double = 28.0,
  val gravityMPerS2: Double = MechanicsUnits.DEFAULT_GRAVITY_M_S2,
)

/** Parameters for `M31–M32` (Connected bodies & Pulley systems). */
data class ConnectedPulleyParams(
  val m1Kg: Double = 6.0,
  val m2Kg: Double = 4.0,
  val appliedForceN: Double = 30.0,
  val muStatic: Double = 0.25,
  val muKinetic: Double = 0.18,
  val pulleyType: PulleySystemType = PulleySystemType.ATWOOD,
  val gravityMPerS2: Double = MechanicsUnits.DEFAULT_GRAVITY_M_S2,
)

/** Parameters for `M33–M36` (Centripetal/centrifugal, non-inertial frames, pseudo forces). */
data class FramesForcesParams(
  val massKg: Double = 4.0,
  val radiusM: Double = 5.0,
  val speedMPerS: Double = 8.0,
  val muAvailable: Double = 0.65,
  val frameAccelXMPerS2: Double = 3.0,
  val frameAccelYMPerS2: Double = 0.0,
  val omegaZRadPerS: Double = 1.6,
  val alphaZRadPerS2: Double = 0.5,
  val posXM: Double = 3.0,
  val posYM: Double = 1.0,
  val velXMPerS: Double = 1.5,
  val velYMPerS: Double = -2.0,
  val gravityMPerS2: Double = MechanicsUnits.DEFAULT_GRAVITY_M_S2,
  val tProbeS: Double = 1.0,
  val tMaxS: Double = 5.0,
)

/** Parameters for `M37` (Variable forces integrated via [MechanicsSimulator]). */
data class VariableForceParams(
  val law: VariableForceLaw = VariableForceLaw.HOOKE_SPRING,
  val massKg: Double = 2.0,
  val forceScale: Double = 20.0, // k (N/m) for spring, F0 (N) for pulse, k_q (N·m²) for 1/r²
  val x0M: Double = 1.5,
  val v0MPerS: Double = 0.0,
  val decayTauS: Double = 2.5,
  val pulseFreqHz: Double = 0.8,
  val durationS: Double = 6.0,
  val tProbeS: Double = 2.0,
)

/** Parameters for `M38–M40` (Drag forces, terminal velocity, motion under resistance). */
data class DragResistanceParams(
  val law: DragLawMode = DragLawMode.BOTH,
  val massKg: Double = 2.0,
  val linearCoeffNsPerM: Double = 1.2,
  val quadraticCoeffKgPerM: Double = 0.08,
  val speedMPerS: Double = 10.0,
  val v0DownMPerS: Double = 0.0,
  val gravityMPerS2: Double = MechanicsUnits.DEFAULT_GRAVITY_M_S2,
  val durationS: Double = 8.0,
  val tProbeS: Double = 3.0,
)

/**
 * Pure Kotlin/JVM Newtonian dynamics laboratory facade powering Branch `M`, Group **`M-B`**
 * (`M21–M40`). Strictly offline and independent of Android/Compose.
 *
 * Reuses accepted EF-6A [NewtonianDynamics], [MechanicsSimulator], and EF-2 [Quadrature].
 */
object NewtonianDynamicsLabEngine {

  private const val CURVE_SAMPLES = 65

  /** M21 — Newton's first law (inertia, equilibrium, zero net force). */
  fun evaluateFirstLaw(p: NewtonLawsParams): MechanicsResult<DynamicsLabSnapshot> {
    if (!p.massKg.isFinite() || p.massKg <= 0.0) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("massKg must be finite and > 0"))
    }
    if (!p.gravityMPerS2.isFinite() || p.gravityMPerS2 < 0.0 || !p.initialVelMPerS.isFinite()) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("gravityMPerS2 must be finite and >= 0, initialVelMPerS finite"))
    }
    val w = p.massKg * p.gravityMPerS2
    val forces = buildList {
      add(ForceContribution("Applied F", Vec3(p.appliedForceN, 0.0, 0.0)))
      add(ForceContribution("Opposing F_op", Vec3(-p.opposingForceN, 0.0, 0.0)))
      if (p.includeGravityAndNormal) {
        add(ForceContribution("Weight mg", Vec3(0.0, -w, 0.0)))
        add(ForceContribution("Normal N", Vec3(0.0, w, 0.0)))
      }
    }
    val analysis = when (val r = NewtonianDynamics.analyzeFreeBody(p.massKg, forces, equilibriumTolN = 0.05)) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    val arrows = forces.map {
      ForceArrow2D(it.label, it.vectorN.x, it.vectorN.y, isReaction = it.label.startsWith("Normal"))
    }
    val edge = when {
      analysis.isEquilibrium && abs(p.initialVelMPerS) > 1e-3 ->
        "Dynamic equilibrium: ΣF ≈ 0 so velocity stays constant at ${fmt(p.initialVelMPerS)} m/s."
      analysis.isEquilibrium ->
        "Static equilibrium: ΣF ≈ 0 so the body remains at rest."
      else ->
        "Unbalanced net force (${fmt(analysis.netForceN.x)} N): add balancing force ${fmt(analysis.balancingForceN.x)} N to restore inertia."
    }
    return MechanicsResult.Ok(
      DynamicsLabSnapshot(
        visual = DynamicsVisualPayload.VectorDiagram(
          arrows = arrows,
          netFx = analysis.netForceN.x,
          netFy = analysis.netForceN.y,
          title = "Equilibrium Force Check",
          subtitle = "ΣF = 0 ⇔ a = 0",
        ),
        metrics = listOf(
          LabMetricValue("Net Force ΣFx", analysis.netForceN.x, "N", 2, true),
          LabMetricValue("Accel a_x", analysis.accelerationMPerS2.x, "m/s²", 3, true),
          LabMetricValue("Initial v₀", p.initialVelMPerS, "m/s", 2),
          LabMetricValue("Balancing F_eq", analysis.balancingForceN.x, "N", 2),
          LabMetricValue("Mass m", p.massKg, "kg", 2),
        ),
        regimeLabel = if (analysis.isEquilibrium) "EQUILIBRIUM (ΣF = 0)" else "ACCELERATING",
        interpretation = "An object preserves constant velocity (including rest) unless acted on by a nonzero net external force in an inertial frame.",
        edgeNote = edge,
      ),
    )
  }

  /** M22 — Newton's second law (`ΣF = m a`). */
  fun evaluateSecondLaw(p: NewtonLawsParams): MechanicsResult<DynamicsLabSnapshot> {
    if (!p.massKg.isFinite() || p.massKg <= 0.0) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("massKg must be finite and > 0"))
    }
    if (!p.gravityMPerS2.isFinite() || p.gravityMPerS2 < 0.0 ||
      !p.appliedForceN.isFinite() || !p.appliedAngleDeg.isFinite() ||
      !p.opposingForceN.isFinite() || !p.initialVelMPerS.isFinite() || !p.tProbeS.isFinite()
    ) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("Force, angle, velocity, gravity (>= 0), and tProbeS must be finite"))
    }
    val th = p.appliedAngleDeg * PI / 180.0
    val fx = p.appliedForceN * cos(th)
    val fy = p.appliedForceN * sin(th)
    val forces = listOf(
      ForceContribution("Applied F", Vec3(fx, fy, 0.0)),
      ForceContribution("Resist F_r", Vec3(-p.opposingForceN, 0.0, 0.0)),
      ForceContribution("Weight mg", Vec3(0.0, -p.massKg * p.gravityMPerS2, 0.0)),
      ForceContribution("Normal N", Vec3(0.0, (p.massKg * p.gravityMPerS2 - fy).coerceAtLeast(0.0), 0.0)),
    )
    val analysis = when (val r = NewtonianDynamics.analyzeFreeBody(p.massKg, forces)) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    val vAtT = p.initialVelMPerS + analysis.accelerationMPerS2.x * p.tProbeS
    val liftoff = fy > p.massKg * p.gravityMPerS2 + 1e-6
    return MechanicsResult.Ok(
      DynamicsLabSnapshot(
        visual = DynamicsVisualPayload.VectorDiagram(
          arrows = forces.map { ForceArrow2D(it.label, it.vectorN.x, it.vectorN.y, isReaction = it.label.startsWith("Normal")) },
          netFx = analysis.netForceN.x,
          netFy = analysis.netForceN.y,
          title = "ΣF = m a",
          subtitle = "a = ${fmt(analysis.accelerationMPerS2.magnitude())} m/s²",
        ),
        metrics = listOf(
          LabMetricValue("Net Force |ΣF|", analysis.netForceN.magnitude(), "N", 2, true),
          LabMetricValue("Accel |a|", analysis.accelerationMPerS2.magnitude(), "m/s²", 2, true),
          LabMetricValue("a_x", analysis.accelerationMPerS2.x, "m/s²", 2),
          LabMetricValue("a_y", analysis.accelerationMPerS2.y, "m/s²", 2),
          LabMetricValue("v_x(t_probe)", vAtT, "m/s", 2),
          LabMetricValue("Momentum p_x", p.massKg * vAtT, "kg·m/s", 2),
        ),
        regimeLabel = if (liftoff) "LIFTOFF (a_y > 0)" else "CONSTRAINED 1D",
        interpretation = "Net external force equals mass times acceleration (for constant mass), with acceleration pointing strictly along ΣF.",
        edgeNote = if (liftoff) "Upward component F sin θ exceeds mg: surface normal drops to 0 and the body lifts off." else null,
      ),
    )
  }

  /** M23 — Newton's third law action-reaction pair on two distinct masses. */
  fun evaluateThirdLaw(p: NewtonLawsParams): MechanicsResult<DynamicsLabSnapshot> {
    if (!p.massKg.isFinite() || p.massKg <= 0.0 || !p.massBKg.isFinite() || p.massBKg <= 0.0) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("Both masses must be finite and > 0"))
    }
    val pair = when (val r = NewtonianDynamics.actionReactionPair(Vec3(p.appliedForceN, 0.0, 0.0))) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    val fAonB = pair.first.x
    val fBonA = pair.second.x
    val aA = fBonA / p.massKg
    val aB = fAonB / p.massBKg
    val ratio = if (abs(aB) > 1e-9) abs(aA / aB) else 0.0
    return MechanicsResult.Ok(
      DynamicsLabSnapshot(
        visual = DynamicsVisualPayload.ActionReactionDiagram(p.massKg, p.massBKg, p.appliedForceN, aA, aB),
        metrics = listOf(
          LabMetricValue("F_{A on B}", fAonB, "N", 2, true),
          LabMetricValue("F_{B on A}", fBonA, "N", 2, true),
          LabMetricValue("Accel a_A", aA, "m/s²", 2),
          LabMetricValue("Accel a_B", aB, "m/s²", 2),
          LabMetricValue("Pair Sum", fAonB + fBonA, "N", 4),
          LabMetricValue("|a_A/a_B| = m_B/m_A", ratio, "", 2),
        ),
        regimeLabel = "ACTION = −REACTION",
        interpretation = "Action and reaction forces are equal in magnitude, opposite in direction, simultaneous, and act on DIFFERENT bodies — so they never cancel on a single FBD.",
        edgeNote = "Total internal momentum is conserved: m_A a_A + m_B a_B = 0.",
      ),
    )
  }

  /** M24 — General free-body diagram builder with Cartesian sum and equilibrant. */
  fun evaluateFreeBodyDiagram(p: NewtonLawsParams): MechanicsResult<DynamicsLabSnapshot> {
    if (!p.massKg.isFinite() || p.massKg <= 0.0) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("massKg must be finite and > 0"))
    }
    if (!p.gravityMPerS2.isFinite() || p.gravityMPerS2 < 0.0 ||
      !p.appliedForceN.isFinite() || !p.appliedAngleDeg.isFinite() || !p.opposingForceN.isFinite()
    ) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("Force, angle, and gravity (>= 0) must be finite"))
    }
    val th = p.appliedAngleDeg * PI / 180.0
    val pull = Vec3(p.appliedForceN * cos(th), p.appliedForceN * sin(th), 0.0)
    val weight = Vec3(0.0, -p.massKg * p.gravityMPerS2, 0.0)
    val drag = Vec3(-p.opposingForceN, 0.0, 0.0)
    val normalY = (p.massKg * p.gravityMPerS2 - pull.y).coerceAtLeast(0.0)
    val normal = Vec3(0.0, normalY, 0.0)
    val forces = listOf(
      ForceContribution("Pull F", pull),
      ForceContribution("Resistance", drag),
      ForceContribution("Weight mg", weight),
      ForceContribution("Normal N", normal),
    )
    val analysis = when (val r = NewtonianDynamics.analyzeFreeBody(p.massKg, forces)) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    return MechanicsResult.Ok(
      DynamicsLabSnapshot(
        visual = DynamicsVisualPayload.VectorDiagram(
          arrows = forces.map { ForceArrow2D(it.label, it.vectorN.x, it.vectorN.y, isReaction = it.label.startsWith("Normal")) },
          netFx = analysis.netForceN.x,
          netFy = analysis.netForceN.y,
          title = "Free-Body Diagram",
          subtitle = "Isolated mass m = ${fmt(p.massKg)} kg",
        ),
        metrics = listOf(
          LabMetricValue("ΣF_x", analysis.netForceN.x, "N", 2, true),
          LabMetricValue("ΣF_y", analysis.netForceN.y, "N", 2, true),
          LabMetricValue("|ΣF|", analysis.netForceN.magnitude(), "N", 2),
          LabMetricValue("Normal N", normalY, "N", 2),
          LabMetricValue("Equilibrant |F_eq|", analysis.balancingForceN.magnitude(), "N", 2),
          LabMetricValue("Accel |a|", analysis.accelerationMPerS2.magnitude(), "m/s²", 2),
        ),
        regimeLabel = if (analysis.isEquilibrium) "STATIC FBD" else "DYNAMIC FBD",
        interpretation = "Isolate the body of interest and draw every external force acting ON it (excluding internal pairs and forces the body exerts on surroundings).",
        edgeNote = if (pull.y > p.massKg * p.gravityMPerS2) "Vertical pull exceeds weight: normal force clamps to 0 N." else null,
      ),
    )
  }

  /** M25 — Normal reaction across horizontal angled force, elevator, and inclined plane. */
  fun evaluateNormalReaction(p: ContactTensionParams): MechanicsResult<DynamicsLabSnapshot> {
    if (!p.massKg.isFinite() || p.massKg <= 0.0 || !p.gravityMPerS2.isFinite() || p.gravityMPerS2 <= 0.0) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("massKg and gravity must be finite and > 0"))
    }
    if (!p.appliedForceN.isFinite() || !p.angleDeg.isFinite() || !p.elevatorAccelMPerS2.isFinite()) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("Force, angle, and elevator acceleration must be finite"))
    }
    val w = p.massKg * p.gravityMPerS2
    val th = p.angleDeg * PI / 180.0
    var normalRaw = w
    val arrows: List<ForceArrow2D>
    var edge: String? = null
    val regime: String
    when (p.normalScenario) {
      NormalScenario.HORIZONTAL_ANGLED_FORCE -> {
        val fy = p.appliedForceN * sin(th)
        normalRaw = w - fy
        val nClamped = normalRaw.coerceAtLeast(0.0)
        arrows = listOf(
          ForceArrow2D("Weight mg", 0.0, -w),
          ForceArrow2D("Normal N", 0.0, nClamped, isReaction = true),
          ForceArrow2D("Applied F", p.appliedForceN * cos(th), fy),
        )
        regime = if (normalRaw <= 0.0) "LIFTOFF (N = 0)" else "CONTACT SUPPORTED"
        if (normalRaw <= 0.0) edge = "Upward pull exceeds weight (F sin θ ≥ mg); contact breaks and N = 0."
      }
      NormalScenario.ELEVATOR -> {
        normalRaw = p.massKg * (p.gravityMPerS2 + p.elevatorAccelMPerS2)
        val nClamped = normalRaw.coerceAtLeast(0.0)
        arrows = listOf(
          ForceArrow2D("Weight mg", 0.0, -w),
          ForceArrow2D("Scale N", 0.0, nClamped, isReaction = true),
        )
        regime = when {
          normalRaw <= 1e-6 -> "WEIGHTLESS (a ≤ −g)"
          p.elevatorAccelMPerS2 > 0.05 -> "APPARENTLY HEAVIER"
          p.elevatorAccelMPerS2 < -0.05 -> "APPARENTLY LIGHTER"
          else -> "STEADY ELEVATOR"
        }
        if (normalRaw <= 1e-6) edge = "Downward acceleration reaches or exceeds g: apparent weight drops to 0 N."
      }
      NormalScenario.INCLINE -> {
        val clampedAngleDeg = p.angleDeg.coerceIn(0.0, 90.0)
        val clampedAngleRad = clampedAngleDeg * PI / 180.0
        val inc = when (
          val r = NewtonianDynamics.inclinedPlane(p.massKg, clampedAngleRad, gravityMPerS2 = p.gravityMPerS2)
        ) {
          is MechanicsResult.Ok -> r.value
          is MechanicsResult.Err -> return r
        }
        val clampNote = if (p.angleDeg != clampedAngleDeg) {
          "Angle clamped to [0°, 90°] (using ${fmt(clampedAngleDeg)}°)."
        } else if (clampedAngleDeg >= 89.0) {
          "Vertical wall limit (θ → 90°): normal force vanishes."
        } else null
        return MechanicsResult.Ok(
          DynamicsLabSnapshot(
            visual = DynamicsVisualPayload.InclinedPlaneDiagram(
              angleDeg = clampedAngleDeg,
              normalN = inc.normalForceN,
              weightN = w,
              wParallelN = inc.weightParallelN,
              wPerpN = inc.normalForceN,
              frictionUpN = 0.0,
              appliedDownN = 0.0,
              willSlip = inc.willSlip,
            ),
            metrics = listOf(
              LabMetricValue("Normal N = mg cos θ", inc.normalForceN, "N", 2, true),
              LabMetricValue("Weight mg", w, "N", 2),
              LabMetricValue("N / mg", inc.normalForceN / w, "", 3),
              LabMetricValue("Parallel mg sin θ", inc.weightParallelN, "N", 2),
            ),
            regimeLabel = "INCLINED CONTACT",
            interpretation = "Normal reaction is always perpendicular to the contact surface; on a ramp N = mg cos θ shrinks to zero at θ = 90°.",
            edgeNote = clampNote,
          ),
        )
      }
    }
    val n = normalRaw.coerceAtLeast(0.0)
    val netFx = arrows.sumOf { it.fx }
    val netFy = arrows.sumOf { it.fy }
    return MechanicsResult.Ok(
      DynamicsLabSnapshot(
        visual = DynamicsVisualPayload.VectorDiagram(arrows, netFx, netFy, "Normal Reaction", p.normalScenario.label),
        metrics = listOf(
          LabMetricValue("Normal N", n, "N", 2, true),
          LabMetricValue("Weight mg", w, "N", 2),
          LabMetricValue("Apparent Ratio N/mg", n / w, "", 3, true),
          LabMetricValue("g_eff", n / p.massKg, "m/s²", 2),
        ),
        regimeLabel = regime,
        interpretation = "Normal reaction is a self-adjusting contact force perpendicular to the surface that prevents interpenetration (N ≥ 0).",
        edgeNote = edge,
      ),
    )
  }

  /** M26 — Tension in ideal massless ropes (vertical elevator & symmetric twin ropes). */
  fun evaluateTension(p: ContactTensionParams): MechanicsResult<DynamicsLabSnapshot> {
    if (!p.massKg.isFinite() || p.massKg <= 0.0 || !p.gravityMPerS2.isFinite() || p.gravityMPerS2 <= 0.0) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("massKg and gravity must be finite and > 0"))
    }
    if (!p.angleDeg.isFinite() || !p.elevatorAccelMPerS2.isFinite()) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("Angle and elevator acceleration must be finite"))
    }
    val w = p.massKg * p.gravityMPerS2
    return if (p.tensionScenario == TensionScenario.VERTICAL_ELEVATOR) {
      val tRaw = p.massKg * (p.gravityMPerS2 + p.elevatorAccelMPerS2)
      val t = tRaw.coerceAtLeast(0.0)
      val slack = tRaw <= 1e-6
      MechanicsResult.Ok(
        DynamicsLabSnapshot(
          visual = DynamicsVisualPayload.VectorDiagram(
            arrows = listOf(ForceArrow2D("Tension T", 0.0, t, isReaction = true), ForceArrow2D("Weight mg", 0.0, -w)),
            netFx = 0.0,
            netFy = t - w,
            title = "Vertical Cable Tension",
            subtitle = "T = m(g + a)",
          ),
          metrics = listOf(
            LabMetricValue("Tension T", t, "N", 2, true),
            LabMetricValue("Weight mg", w, "N", 2),
            LabMetricValue("Ratio T / mg", t / w, "", 3),
            LabMetricValue("Cable a", p.elevatorAccelMPerS2, "m/s²", 2),
          ),
          regimeLabel = if (slack) "SLACK CABLE (T = 0)" else "TAUT CABLE",
          interpretation = "Ideal strings only pull (T ≥ 0). Accelerating upward increases tension to m(g + a); free fall makes the cable go slack.",
          edgeNote = if (slack) "Downward acceleration ≤ −g causes the rope to lose tension (T = 0)." else null,
        ),
      )
    } else {
      val thetaDeg = p.angleDeg.coerceIn(5.0, 89.0)
      val th = thetaDeg * PI / 180.0
      val t = w / (2.0 * sin(th))
      val tx = t * cos(th)
      val ty = t * sin(th)
      MechanicsResult.Ok(
        DynamicsLabSnapshot(
          visual = DynamicsVisualPayload.VectorDiagram(
            arrows = listOf(
              ForceArrow2D("T₁", -tx, ty, isReaction = true),
              ForceArrow2D("T₂", tx, ty, isReaction = true),
              ForceArrow2D("Weight mg", 0.0, -w),
            ),
            netFx = 0.0,
            netFy = 0.0,
            title = "Twin Symmetric Ropes",
            subtitle = "T = mg / (2 sin θ)",
          ),
          metrics = listOf(
            LabMetricValue("Each Rope T", t, "N", 2, true),
            LabMetricValue("Horizontal T_x", tx, "N", 2),
            LabMetricValue("Vertical T_y", ty, "N", 2),
            LabMetricValue("Weight mg", w, "N", 2),
            LabMetricValue("T / mg", t / w, "", 2),
          ),
          regimeLabel = if (thetaDeg < 15.0) "HIGH TENSION ANGLE" else "STATIC SUSPENSION",
          interpretation = "Two symmetric ropes share weight vertically (2T sin θ = mg); horizontal components cancel internally.",
          edgeNote = if (thetaDeg < 15.0) "Shallow angle (θ < 15°): rope tension diverges rapidly as 1/sin θ; a horizontal cable can never stay perfectly straight under weight." else null,
        ),
      )
    }
  }

  /** M27 — Static friction (`f_s ≤ μ_s N`). */
  fun evaluateStaticFriction(p: FrictionInclineParams): MechanicsResult<DynamicsLabSnapshot> {
    if (!p.massKg.isFinite() || p.massKg <= 0.0 || !p.gravityMPerS2.isFinite() || p.gravityMPerS2 <= 0.0) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("massKg and gravity must be finite and > 0"))
    }
    if (!p.muStatic.isFinite() || p.muStatic < 0.0 || !p.muKinetic.isFinite() || p.muKinetic < 0.0 || !p.appliedForceN.isFinite()) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("Friction coefficients must be finite and >= 0, appliedForceN finite"))
    }
    val muS = p.muStatic
    val muK = p.muKinetic.coerceAtMost(muS)
    val normal = p.massKg * p.gravityMPerS2
    val fric = when (val r = NewtonianDynamics.evaluateFriction(normal, muS, muK, p.appliedForceN, velocityTangentMPerS = 0.0)) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    val fMax = fric.maxStaticFrictionN
    val sweepPts = List(CURVE_SAMPLES) { i ->
      val fApp = (fMax * 1.6).coerceAtLeast(10.0) * i / (CURVE_SAMPLES - 1)
      val fOut = if (fApp <= fMax) fApp else fric.kineticFrictionN
      MotionPoint2D(fApp, fApp, fOut)
    }
    return MechanicsResult.Ok(
      DynamicsLabSnapshot(
        visual = DynamicsVisualPayload.CurvePlot(
          xLabel = "Applied Force F (N)",
          yLabel = "Friction |f| (N)",
          series = listOf(PlotSeries2D("Friction response", sweepPts)),
          probeX = abs(p.appliedForceN),
          referenceY = fMax,
          referenceLabel = "f_s,max = μ_s N",
        ),
        metrics = listOf(
          LabMetricValue("Friction |f|", abs(fric.frictionForceN), "N", 2, true),
          LabMetricValue("f_s,max = μ_s N", fMax, "N", 2, true),
          LabMetricValue("f_k = μ_k N", fric.kineticFrictionN, "N", 2),
          LabMetricValue("Normal N", normal, "N", 2),
          LabMetricValue("Net Force", fric.slipNetForceN, "N", 2),
          LabMetricValue("Breakaway Margin", (fMax - abs(p.appliedForceN)).coerceAtLeast(0.0), "N", 2),
        ),
        regimeLabel = if (fric.isStatic) "STATIC HOLD" else "SLIPPING (KINETIC)",
        interpretation = "Static friction matches the applied tangential force up to f_s,max = μ_s N, then drops suddenly to kinetic friction μ_k N once sliding begins.",
        edgeNote = if (p.muKinetic > p.muStatic) "μ_k was capped at μ_s to satisfy physical Coulomb constraint μ_k ≤ μ_s." else if (!fric.isStatic) "Threshold exceeded: static hold broke and block accelerates under kinetic friction." else null,
      ),
    )
  }

  /** M28 — Kinetic friction during active sliding. */
  fun evaluateKineticFriction(p: FrictionInclineParams): MechanicsResult<DynamicsLabSnapshot> {
    if (!p.massKg.isFinite() || p.massKg <= 0.0 || !p.gravityMPerS2.isFinite() || p.gravityMPerS2 <= 0.0) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("massKg and gravity must be finite and > 0"))
    }
    if (!p.muStatic.isFinite() || p.muStatic < 0.0 || !p.muKinetic.isFinite() || p.muKinetic < 0.0 ||
      !p.appliedForceN.isFinite() || !p.initialSpeedMPerS.isFinite()
    ) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("Friction coefficients must be finite and >= 0; force and velocity finite"))
    }
    val muK = p.muKinetic
    val muS = p.muStatic.coerceAtLeast(muK)
    val normal = p.massKg * p.gravityMPerS2
    val vDir = if (abs(p.initialSpeedMPerS) > 1e-6) p.initialSpeedMPerS else 1.0
    val fric = when (val r = NewtonianDynamics.evaluateFriction(normal, muS, muK, p.appliedForceN, velocityTangentMPerS = vDir)) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    val accel = fric.slipNetForceN / p.massKg
    val signedAccelAlongMotion = if (vDir >= 0.0) accel else -accel
    val stopDist = if (signedAccelAlongMotion < -1e-6 && abs(p.initialSpeedMPerS) > 1e-9) {
      (p.initialSpeedMPerS * p.initialSpeedMPerS) / (2.0 * abs(accel))
    } else Double.NaN
    return MechanicsResult.Ok(
      DynamicsLabSnapshot(
        visual = DynamicsVisualPayload.VectorDiagram(
          arrows = listOf(
            ForceArrow2D("Weight mg", 0.0, -normal),
            ForceArrow2D("Normal N", 0.0, normal, isReaction = true),
            ForceArrow2D("Applied F", p.appliedForceN, 0.0),
            ForceArrow2D("Kinetic f_k", fric.frictionForceN, 0.0, isReaction = true),
          ),
          netFx = fric.slipNetForceN,
          netFy = 0.0,
          title = "Sliding Friction FBD",
          subtitle = "f_k = μ_k N opposes v",
        ),
        metrics = listOf(
          LabMetricValue("Kinetic f_k", abs(fric.frictionForceN), "N", 2, true),
          LabMetricValue("Net F_x", fric.slipNetForceN, "N", 2),
          LabMetricValue("Accel a_x", accel, "m/s²", 2, true),
          LabMetricValue("Stop Dist v²/2|a|", stopDist, "m", 2),
          LabMetricValue("Power Loss f_k·v", abs(fric.frictionForceN * p.initialSpeedMPerS), "W", 1),
        ),
        regimeLabel = when {
          signedAccelAlongMotion < -1e-3 -> "DECELERATING"
          signedAccelAlongMotion > 1e-3 -> "ACCELERATING SLIP"
          else -> "CONSTANT SLIDE"
        },
        interpretation = "Kinetic friction opposes the instantaneous sliding velocity with nearly constant magnitude f_k = μ_k N, converting kinetic energy into heat.",
        edgeNote = if (stopDist.isNaN()) "Net force does not oppose current motion: block will not stop unless applied force is changed." else "Coasting deceleration stops the block in ${fmt(stopDist)} m.",
      ),
    )
  }

  /** M29 — Rolling resistance vs kinetic sliding. */
  fun evaluateRollingFriction(p: FrictionInclineParams): MechanicsResult<DynamicsLabSnapshot> {
    if (!p.massKg.isFinite() || p.massKg <= 0.0 || !p.gravityMPerS2.isFinite() || p.gravityMPerS2 <= 0.0) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("massKg and gravity must be finite and > 0"))
    }
    if (!p.rollingCoeff.isFinite() || p.rollingCoeff < 0.0 || !p.muKinetic.isFinite() || p.muKinetic < 0.0 ||
      !p.initialSpeedMPerS.isFinite() || p.initialSpeedMPerS < 0.0
    ) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("rollingCoeff, muKinetic, and initialSpeedMPerS must be finite and >= 0"))
    }
    val normal = p.massKg * p.gravityMPerS2
    val fRoll = when (val r = NewtonianDynamics.rollingResistanceForce(normal, p.rollingCoeff)) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    val fSlide = p.muKinetic * normal
    val aRoll = fRoll / p.massKg
    val aSlide = fSlide / p.massKg
    val dRoll = if (aRoll > 1e-6) (p.initialSpeedMPerS * p.initialSpeedMPerS) / (2.0 * aRoll) else Double.NaN
    val dSlide = if (aSlide > 1e-6) (p.initialSpeedMPerS * p.initialSpeedMPerS) / (2.0 * aSlide) else Double.NaN
    val tEnd = if (aRoll > 1e-6) (p.initialSpeedMPerS / aRoll).coerceIn(2.0, 80.0) else 20.0
    val rollPts = List(CURVE_SAMPLES) { i ->
      val t = tEnd * i / (CURVE_SAMPLES - 1)
      MotionPoint2D(t, t, (p.initialSpeedMPerS - aRoll * t).coerceAtLeast(0.0))
    }
    val slidePts = List(CURVE_SAMPLES) { i ->
      val t = tEnd * i / (CURVE_SAMPLES - 1)
      MotionPoint2D(t, t, (p.initialSpeedMPerS - aSlide * t).coerceAtLeast(0.0))
    }
    return MechanicsResult.Ok(
      DynamicsLabSnapshot(
        visual = DynamicsVisualPayload.CurvePlot(
          xLabel = "Time (s)",
          yLabel = "Speed v (m/s)",
          series = listOf(
            PlotSeries2D("Rolling (C_rr)", rollPts),
            PlotSeries2D("Sliding (μ_k)", slidePts, isDashed = true),
          ),
        ),
        metrics = listOf(
          LabMetricValue("Rolling F_rr", fRoll, "N", 2, true),
          LabMetricValue("Sliding f_k", fSlide, "N", 2),
          LabMetricValue("Roll Ratio C_rr/μ_k", if (p.muKinetic > 1e-6) p.rollingCoeff / p.muKinetic else Double.NaN, "", 3),
          LabMetricValue("Roll Coast Dist", dRoll, "m", 1, true),
          LabMetricValue("Slide Stop Dist", dSlide, "m", 1),
          LabMetricValue("Roll Decel", aRoll, "m/s²", 3),
        ),
        regimeLabel = "ROLLING RESISTANCE",
        interpretation = "Rolling resistance (F_rr = C_rr N) arises from hysteretic deformation at the contact patch and is typically 10–100× smaller than sliding friction.",
        edgeNote = "Solid emerald = rolling coast; dashed cyan = locked-wheel kinetic skid.",
      ),
    )
  }

  /** M30 — Inclined plane with weight decomposition and critical slip angle. */
  fun evaluateInclinedPlane(p: FrictionInclineParams): MechanicsResult<DynamicsLabSnapshot> {
    if (!p.massKg.isFinite() || p.massKg <= 0.0 || !p.gravityMPerS2.isFinite() || p.gravityMPerS2 <= 0.0) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("massKg and gravity must be finite and > 0"))
    }
    if (!p.muStatic.isFinite() || p.muStatic < 0.0 || !p.muKinetic.isFinite() || p.muKinetic < 0.0 ||
      !p.inclineAngleDeg.isFinite() || !p.appliedForceN.isFinite()
    ) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("Friction coefficients must be finite and >= 0; angle and applied force finite"))
    }
    val muS = p.muStatic
    val muK = p.muKinetic.coerceAtMost(muS)
    val clampedAngleDeg = p.inclineAngleDeg.coerceIn(0.0, 89.0)
    val angleRad = clampedAngleDeg * PI / 180.0
    val inc = when (
      val r = NewtonianDynamics.inclinedPlane(
        massKg = p.massKg,
        angleRad = angleRad,
        muStatic = muS,
        muKinetic = muK,
        appliedDownPlaneForceN = p.appliedForceN,
        gravityMPerS2 = p.gravityMPerS2,
      )
    ) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    val w = p.massKg * p.gravityMPerS2
    val thetaCDeg = inc.criticalSlipAngleRad * 180.0 / PI
    return MechanicsResult.Ok(
      DynamicsLabSnapshot(
        visual = DynamicsVisualPayload.InclinedPlaneDiagram(
          angleDeg = p.inclineAngleDeg.coerceIn(0.0, 89.0),
          normalN = inc.normalForceN,
          weightN = w,
          wParallelN = inc.weightParallelN,
          wPerpN = inc.normalForceN,
          frictionUpN = -inc.frictionForceN,
          appliedDownN = p.appliedForceN,
          willSlip = inc.willSlip,
        ),
        metrics = listOf(
          LabMetricValue("Normal mg cos θ", inc.normalForceN, "N", 2),
          LabMetricValue("mg sin θ (down)", inc.weightParallelN, "N", 2, true),
          LabMetricValue("Friction f", abs(inc.frictionForceN), "N", 2),
          LabMetricValue("f_s,max", inc.maxStaticFrictionN, "N", 2),
          LabMetricValue("a_down", inc.accelerationDownPlaneMPerS2, "m/s²", 2, true),
          LabMetricValue("Crit. Angle θ_c", thetaCDeg, "deg", 1),
        ),
        regimeLabel = if (inc.willSlip) "SLIDING" else "STATIC ON RAMP",
        interpretation = "Gravity splits into normal (mg cos θ) and down-plane (mg sin θ) components. Without external push, slip begins when θ > atan(μ_s).",
        edgeNote = if (p.appliedForceN == 0.0) "Angle of repose θ_c = ${fmt(thetaCDeg)}°." else "External down-plane force (${fmt(p.appliedForceN)} N) shifts the slip threshold.",
      ),
    )
  }

  /** M31 — Connected two-block system pushed/pulled horizontally with friction. */
  fun evaluateConnectedBodies(p: ConnectedPulleyParams): MechanicsResult<DynamicsLabSnapshot> {
    if (!p.m1Kg.isFinite() || p.m1Kg <= 0.0 || !p.m2Kg.isFinite() || p.m2Kg <= 0.0) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("Masses must be finite and > 0"))
    }
    if (!p.gravityMPerS2.isFinite() || p.gravityMPerS2 <= 0.0) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("gravityMPerS2 must be finite and > 0"))
    }
    if (!p.muStatic.isFinite() || p.muStatic < 0.0 || !p.muKinetic.isFinite() || p.muKinetic < 0.0 || !p.appliedForceN.isFinite()) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("Friction coefficients must be finite and >= 0; appliedForceN finite"))
    }
    val mTot = p.m1Kg + p.m2Kg
    val muS = p.muStatic
    val muK = p.muKinetic.coerceAtMost(muS)
    val fric = when (val r = NewtonianDynamics.evaluateFriction(mTot * p.gravityMPerS2, muS, muK, p.appliedForceN, 0.0)) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    val a = if (fric.isStatic) 0.0 else fric.slipNetForceN / mTot
    // Signed friction acting on trailing block m2 shares the same direction as total friction:
    // + when resisting leftward (-x) motion/tendency, - when resisting rightward (+x) motion/tendency.
    val f2Signed = fric.frictionForceN * (p.m2Kg / mTot)
    // m2 * a = T_signed + f2Signed  ==>  T_signed = m2 * a - f2Signed (= F_applied * m2 / (m1 + m2))
    val linkForceSigned = p.m2Kg * a - f2Signed
    val edge = when {
      p.muKinetic > p.muStatic -> "μ_k was capped at μ_s to satisfy physical Coulomb constraint μ_k ≤ μ_s."
      p.appliedForceN < 0.0 && !fric.isStatic -> "Negative applied force: kinetic friction acts in +x, yielding negative acceleration and link force on m₂."
      p.appliedForceN < 0.0 && fric.isStatic -> "Negative applied force held by static friction acting in +x."
      else -> null
    }
    return MechanicsResult.Ok(
      DynamicsLabSnapshot(
        visual = DynamicsVisualPayload.PulleyDiagram(
          type = PulleySystemType.TABLE_PULLEY,
          m1Kg = p.m1Kg,
          m2Kg = p.m2Kg,
          accelMPerS2 = a,
          tensionN = abs(linkForceSigned),
          frictionN = abs(fric.frictionForceN),
          isStatic = fric.isStatic,
        ),
        metrics = listOf(
          LabMetricValue("System Accel a", a, "m/s²", 2, true),
          LabMetricValue("Link Force / T", linkForceSigned, "N", 2, true),
          LabMetricValue("Total Mass M", mTot, "kg", 2),
          LabMetricValue("Total Friction", abs(fric.frictionForceN), "N", 2),
          LabMetricValue("Share on m₂", (p.m2Kg / mTot) * 100.0, "%", 1),
        ),
        regimeLabel = if (fric.isStatic) "LOCKED STATIC" else "COUPLED ACCEL",
        interpretation = "Ideal connected bodies share a single acceleration a = F_net / (m₁ + m₂); internal link force depends on the trailing block's inertia and signed friction.",
        edgeNote = edge,
      ),
    )
  }

  /** M32 — Ideal Atwood and Half-Atwood table-pulley systems. */
  fun evaluatePulleySystem(p: ConnectedPulleyParams): MechanicsResult<DynamicsLabSnapshot> {
    if (p.pulleyType == PulleySystemType.TABLE_PULLEY) {
      if (!p.muStatic.isFinite() || p.muStatic < 0.0 || !p.muKinetic.isFinite() || p.muKinetic < 0.0) {
        return MechanicsResult.Err(MechanicsFailure.InvalidInput("Friction coefficients must be finite and >= 0"))
      }
    }
    val res = when (p.pulleyType) {
      PulleySystemType.ATWOOD -> NewtonianDynamics.atwoodMachine(p.m1Kg, p.m2Kg, p.gravityMPerS2)
      PulleySystemType.TABLE_PULLEY -> NewtonianDynamics.tablePulleySystem(p.m1Kg, p.m2Kg, p.muStatic, p.muKinetic, p.gravityMPerS2)
    }
    val cb = when (res) {
      is MechanicsResult.Ok -> res.value
      is MechanicsResult.Err -> return res
    }
    val t = cb.tensionsN.firstOrNull() ?: 0.0
    val mountReaction = if (p.pulleyType == PulleySystemType.ATWOOD) 2.0 * t else t * sqrt(2.0)
    return MechanicsResult.Ok(
      DynamicsLabSnapshot(
        visual = DynamicsVisualPayload.PulleyDiagram(
          type = p.pulleyType,
          m1Kg = p.m1Kg,
          m2Kg = p.m2Kg,
          accelMPerS2 = cb.accelerationMPerS2,
          tensionN = t,
          isStatic = cb.isStatic,
        ),
        metrics = listOf(
          LabMetricValue("Accel a", cb.accelerationMPerS2, "m/s²", 2, true),
          LabMetricValue("Tension T", t, "N", 2, true),
          LabMetricValue("Net Drive F", cb.netDrivingForceN, "N", 2),
          LabMetricValue("Total Inertia M", cb.totalInertiaKg, "kg", 2),
          LabMetricValue("Pulley Load", mountReaction, "N", 2),
        ),
        regimeLabel = if (cb.isStatic) "BALANCED / STATIC" else "ACCELERATING",
        interpretation = if (p.pulleyType == PulleySystemType.ATWOOD) {
          "Atwood machine: a = (m₁−m₂)g/(m₁+m₂) and T = 2m₁m₂g/(m₁+m₂). Equal masses give a = 0 and T = mg."
        } else {
          "Table pulley: hanging mass m₂ drives both m₁ and m₂ against static/kinetic friction on the tabletop."
        },
        edgeNote = if (p.pulleyType == PulleySystemType.ATWOOD && abs(p.m1Kg - p.m2Kg) < 1e-4) "Balanced Atwood: zero acceleration, T = m·g." else null,
      ),
    )
  }

  /** M33 — Centripetal force for curved turns & ideal banking angle. */
  fun evaluateCentripetalForce(p: FramesForcesParams): MechanicsResult<DynamicsLabSnapshot> {
    if (!p.gravityMPerS2.isFinite() || p.gravityMPerS2 <= 0.0) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("gravityMPerS2 must be finite and > 0"))
    }
    if (!p.muAvailable.isFinite() || p.muAvailable < 0.0 || !p.tProbeS.isFinite()) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("muAvailable must be finite and >= 0; tProbeS finite"))
    }
    val fc = when (val r = NewtonianDynamics.centripetalForceN(p.massKg, p.speedMPerS, p.radiusM)) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    val muMin = (p.speedMPerS * p.speedMPerS) / (p.gravityMPerS2 * p.radiusM)
    val bankDeg = atan(muMin) * 180.0 / PI
    val vMax = sqrt(p.muAvailable * p.gravityMPerS2 * p.radiusM)
    val willSkid = abs(p.speedMPerS) > vMax + 1e-6
    val omega = p.speedMPerS / p.radiusM
    return MechanicsResult.Ok(
      DynamicsLabSnapshot(
        visual = DynamicsVisualPayload.CircularForceDiagram(
          radiusM = p.radiusM,
          speedMPerS = p.speedMPerS,
          angleRad = omega * p.tProbeS,
          centripetalN = fc,
          centrifugalPseudoN = 0.0,
          showPseudoOutward = false,
          bankAngleDeg = bankDeg,
        ),
        metrics = listOf(
          LabMetricValue("Centripetal F_c", fc, "N", 2, true),
          LabMetricValue("Required μ_min", muMin, "", 3, true),
          LabMetricValue("Max Safe Speed", vMax, "m/s", 2),
          LabMetricValue("Ideal Bank θ", bankDeg, "deg", 1),
          LabMetricValue("Angular ω", omega, "rad/s", 2),
        ),
        regimeLabel = if (willSkid) "SKID RISK (v > v_max)" else "GRIP MAINTAINED",
        interpretation = "Centripetal force is NOT a new fundamental force — it is the net inward force (friction, tension, gravity, or normal component) required to bend velocity at mv²/r.",
        edgeNote = if (willSkid) "Speed exceeds flat-turn friction limit (${fmt(vMax)} m/s): banking or higher μ needed." else null,
      ),
    )
  }

  /** M34 — Centrifugal (rotating-frame fictitious) force vs inertial centripetal force. */
  fun evaluateCentrifugalForce(p: FramesForcesParams): MechanicsResult<DynamicsLabSnapshot> {
    if (!p.radiusM.isFinite() || p.radiusM <= 0.0) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("radiusM must be finite and > 0"))
    }
    if (!p.gravityMPerS2.isFinite() || p.gravityMPerS2 <= 0.0) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("gravityMPerS2 must be finite and > 0"))
    }
    if (!p.omegaZRadPerS.isFinite() || !p.tProbeS.isFinite()) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("omegaZRadPerS and tProbeS must be finite"))
    }
    val omega = Vec3(0.0, 0.0, p.omegaZRadPerS)
    val pos = Vec3(p.radiusM, 0.0, 0.0)
    val res = when (val r = NewtonianDynamics.nonInertialPseudoForces(p.massKg, pos, Vec3.ZERO, omegaRadPerS = omega)) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    val fCf = res.centrifugalForceN.magnitude()
    val fC = fCf // Equal & opposite in rotating co-moving equilibrium
    val equivG = (p.omegaZRadPerS * p.omegaZRadPerS * p.radiusM) / p.gravityMPerS2
    return MechanicsResult.Ok(
      DynamicsLabSnapshot(
        visual = DynamicsVisualPayload.CircularForceDiagram(
          radiusM = p.radiusM,
          speedMPerS = abs(p.omegaZRadPerS) * p.radiusM,
          angleRad = p.omegaZRadPerS * p.tProbeS,
          centripetalN = fC,
          centrifugalPseudoN = fCf,
          showPseudoOutward = true,
        ),
        metrics = listOf(
          LabMetricValue("Centrifugal |F_cf|", fCf, "N", 2, true),
          LabMetricValue("Inward F_c (real)", fC, "N", 2, true),
          LabMetricValue("Tangential v = ωr", abs(p.omegaZRadPerS) * p.radiusM, "m/s", 2),
          LabMetricValue("Artificial g (ω²r/g)", equivG, "g", 2),
          LabMetricValue("Rotating Frame ΣF", 0.0, "N", 2),
        ),
        regimeLabel = "ROTATING FRAME",
        interpretation = "In the rotating frame, an outward pseudo force F_cf = mω²r r̂ balances the real inward force F_c so the stationary object reads ΣF' = 0.",
        edgeNote = "Fictitious force caveat: centrifugal force does NOT exist in an inertial frame and has no Newton 3rd-law reaction pair.",
      ),
    )
  }

  /** M35 — Linearly accelerating non-inertial reference frame (apparent gravity / plumb bob). */
  fun evaluateNonInertialFrame(p: FramesForcesParams): MechanicsResult<DynamicsLabSnapshot> {
    if (!p.gravityMPerS2.isFinite() || p.gravityMPerS2 <= 0.0) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("gravityMPerS2 must be finite and > 0"))
    }
    val aFrame = Vec3(p.frameAccelXMPerS2, p.frameAccelYMPerS2, 0.0)
    val res = when (val r = NewtonianDynamics.nonInertialPseudoForces(p.massKg, Vec3.ZERO, Vec3.ZERO, frameAccelMPerS2 = aFrame)) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    val w = Vec3(0.0, -p.massKg * p.gravityMPerS2, 0.0)
    val effWeight = w + res.translationalPseudoN
    val gEff = effWeight.magnitude() / p.massKg
    // Apparent vertical points along effWeight = (-m*a_x, -m*(g + a_y)).
    // Use unclamped signed denominator -effWeight.y = m*(g + a_y) so tilt spans full (-180°, 180°].
    val tiltDeg = if (gEff < 1e-12) 0.0 else atan2(-res.translationalPseudoN.x, -effWeight.y) * 180.0 / PI
    val edge = when {
      gEff < 1e-6 -> "Exact free-fall frame (g_eff = 0): apparent weight vanishes."
      effWeight.y > 0.0 -> "Extreme downward frame acceleration (a_y < −g): effective gravity reverses!"
      abs(effWeight.y) <= 1e-6 && abs(effWeight.x) > 0.0 -> "Downward frame acceleration matches g (a_y = −g): apparent gravity is purely horizontal (±90°)."
      else -> null
    }
    return MechanicsResult.Ok(
      DynamicsLabSnapshot(
        visual = DynamicsVisualPayload.RotatingFrameDiagram(
          posX = 0.0,
          posY = 0.0,
          velX = 0.0,
          velY = 0.0,
          arrows = listOf(
            ForceArrow2D("Real mg", w.x, w.y),
            ForceArrow2D("Pseudo −ma_f", res.translationalPseudoN.x, res.translationalPseudoN.y, isPseudo = true),
            ForceArrow2D("Apparent W_eff", effWeight.x, effWeight.y, isReaction = true),
          ),
          plumbTiltDeg = tiltDeg,
        ),
        metrics = listOf(
          LabMetricValue("Pseudo F_x", res.translationalPseudoN.x, "N", 2, true),
          LabMetricValue("Pseudo F_y", res.translationalPseudoN.y, "N", 2),
          LabMetricValue("g_eff = |W_eff|/m", gEff, "m/s²", 2, true),
          LabMetricValue("Plumb Tilt", tiltDeg, "deg", 1),
          LabMetricValue("Weight Ratio", gEff / p.gravityMPerS2, "", 2),
        ),
        regimeLabel = "ACCELERATING FRAME",
        interpretation = "Inside a frame accelerating at a_frame, Newton's law requires adding −m a_frame to real forces, tilting the apparent vertical opposite the horizontal acceleration.",
        edgeNote = edge,
      ),
    )
  }

  /** M36 — Complete pseudo-force decomposition (translational, Coriolis, centrifugal, Euler). */
  fun evaluatePseudoForces(p: FramesForcesParams): MechanicsResult<DynamicsLabSnapshot> {
    val rVec = Vec3(p.posXM, p.posYM, 0.0)
    val vVec = Vec3(p.velXMPerS, p.velYMPerS, 0.0)
    val aFrame = Vec3(p.frameAccelXMPerS2, p.frameAccelYMPerS2, 0.0)
    val omega = Vec3(0.0, 0.0, p.omegaZRadPerS)
    val alpha = Vec3(0.0, 0.0, p.alphaZRadPerS2)
    val res = when (val r = NewtonianDynamics.nonInertialPseudoForces(p.massKg, rVec, vVec, aFrame, omega, alpha)) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    return MechanicsResult.Ok(
      DynamicsLabSnapshot(
        visual = DynamicsVisualPayload.RotatingFrameDiagram(
          posX = p.posXM,
          posY = p.posYM,
          velX = p.velXMPerS,
          velY = p.velYMPerS,
          arrows = listOf(
            ForceArrow2D("Trans −ma_f", res.translationalPseudoN.x, res.translationalPseudoN.y, isPseudo = true),
            ForceArrow2D("Coriolis", res.coriolisForceN.x, res.coriolisForceN.y, isPseudo = true),
            ForceArrow2D("Centrifugal", res.centrifugalForceN.x, res.centrifugalForceN.y, isPseudo = true),
            ForceArrow2D("Euler −mα×r", res.eulerForceN.x, res.eulerForceN.y, isPseudo = true),
          ),
        ),
        metrics = listOf(
          LabMetricValue("Total |F_pseudo|", res.totalPseudoForceN.magnitude(), "N", 2, true),
          LabMetricValue("Translational", res.translationalPseudoN.magnitude(), "N", 2),
          LabMetricValue("Coriolis", res.coriolisForceN.magnitude(), "N", 2, true),
          LabMetricValue("Centrifugal", res.centrifugalForceN.magnitude(), "N", 2),
          LabMetricValue("Euler", res.eulerForceN.magnitude(), "N", 2),
        ),
        regimeLabel = "FULL PSEUDO DECOMP.",
        interpretation = "F_pseudo = −ma_f − 2m(ω×v') − m(ω×(ω×r')) − m(α×r'). Coriolis depends on velocity v'; Euler appears only when angular rate ω changes (α ≠ 0).",
      ),
    )
  }

  /** M37 — Variable forces integrated numerically with EF-6A [MechanicsSimulator] (Dormand–Prince 5(4)). */
  fun evaluateVariableForce(p: VariableForceParams): MechanicsResult<DynamicsLabSnapshot> {
    if (!p.massKg.isFinite() || p.massKg <= 0.0 || !p.durationS.isFinite() || p.durationS <= 0.0) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("massKg and durationS must be finite and > 0"))
    }
    if (!p.forceScale.isFinite() || !p.x0M.isFinite() || !p.v0MPerS.isFinite() ||
      !p.decayTauS.isFinite() || !p.pulseFreqHz.isFinite() || !p.tProbeS.isFinite()
    ) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("Variable-force parameters must be finite"))
    }
    if (p.law == VariableForceLaw.DAMPED_PULSE && p.decayTauS <= 0.0) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("decayTauS must be > 0 for DAMPED_PULSE"))
    }
    val forceFn: (Double, Vec3, Vec3) -> Vec3 = when (p.law) {
      VariableForceLaw.HOOKE_SPRING -> { _, r, _ -> Vec3(-p.forceScale * r.x, 0.0, 0.0) }
      VariableForceLaw.DAMPED_PULSE -> { t, _, _ ->
        Vec3(p.forceScale * sin(2.0 * PI * p.pulseFreqHz * t) * exp(-t / p.decayTauS), 0.0, 0.0)
      }
      VariableForceLaw.INVERSE_SQUARE -> { _, r, _ ->
        val dist = max(0.35, r.x + 0.5)
        Vec3(p.forceScale / (dist * dist), 0.0, 0.0)
      }
    }
    val potFn: ((Vec3) -> Double)? = when (p.law) {
      VariableForceLaw.HOOKE_SPRING -> { r -> 0.5 * p.forceScale * r.x * r.x }
      VariableForceLaw.INVERSE_SQUARE -> { r -> p.forceScale / max(0.35, r.x + 0.5) }
      VariableForceLaw.DAMPED_PULSE -> null
    }
    val initState = ParticleState(
      id = "var_force",
      massKg = p.massKg,
      positionM = Vec3(p.x0M, 0.0, 0.0),
      velocityMPerS = Vec3(p.v0MPerS, 0.0, 0.0),
    )
    val dtOut = (p.durationS / 60.0).coerceIn(1e-5, 0.25)
    val sim = when (
      val r = MechanicsSimulator.simulate(
        initialState = initState,
        durationS = p.durationS,
        outputStepS = dtOut,
        forceModel = forceFn,
        potentialEnergyAt = potFn,
        integrator = MechanicsIntegrator.ADAPTIVE_DOPRI5,
      )
    ) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    val impulse = if (p.law == VariableForceLaw.DAMPED_PULSE) {
      // Subdivide over simulation steps (and at least ~8 segments per cycle) so adaptive Simpson
      // cannot terminate early by sampling exact zero crossings of sin(2πft).
      val cycleSegs = if (abs(p.pulseFreqHz) > 0.0) {
        kotlin.math.ceil(8.0 * abs(p.pulseFreqHz) * p.durationS).toInt().coerceIn(1, 2048)
      } else 1
      val segCount = maxOf(sim.states.size - 1, cycleSegs)
      var totalImpulse = 0.0
      for (i in 0 until segCount) {
        val t0 = p.durationS * i / segCount
        val t1 = p.durationS * (i + 1) / segCount
        val seg = Quadrature.adaptiveSimpson({ t -> forceFn(t, Vec3.ZERO, Vec3.ZERO).x }, t0, t1, 1e-8, 1e-7)
        totalImpulse += when (seg) {
          is QuadratureResult.Succeeded -> seg.value
          is QuadratureResult.Failed -> return MechanicsResult.Err(MechanicsFailure.NumericalFailure("Impulse quadrature failed: ${seg.failure}"))
        }
      }
      totalImpulse
    } else {
      // Smooth piecewise cubic Hermite interpolation of (x, v) on each output interval [t_i, t_{i+1}]
      // avoids nearest-neighbor step discontinuities inside adaptive Simpson quadrature.
      var totalImpulse = 0.0
      for (i in 0 until sim.states.size - 1) {
        val s0 = sim.states[i]
        val s1 = sim.states[i + 1]
        val h = s1.timeS - s0.timeS
        if (h <= 0.0) continue
        val x0 = s0.positionM.x
        val v0 = s0.velocityMPerS.x
        val a0 = forceFn(s0.timeS, s0.positionM, s0.velocityMPerS).x / p.massKg
        val x1 = s1.positionM.x
        val v1 = s1.velocityMPerS.x
        val a1 = forceFn(s1.timeS, s1.positionM, s1.velocityMPerS).x / p.massKg
        val segResult = Quadrature.adaptiveSimpson(
          { t ->
            val u = ((t - s0.timeS) / h).coerceIn(0.0, 1.0)
            val u2 = u * u
            val u3 = u2 * u
            val h00 = 2.0 * u3 - 3.0 * u2 + 1.0
            val h10 = u3 - 2.0 * u2 + u
            val h01 = -2.0 * u3 + 3.0 * u2
            val h11 = u3 - u2
            val xInterp = h00 * x0 + h10 * h * v0 + h01 * x1 + h11 * h * v1
            val vInterp = h00 * v0 + h10 * h * a0 + h01 * v1 + h11 * h * a1
            forceFn(t, Vec3(xInterp, 0.0, 0.0), Vec3(vInterp, 0.0, 0.0)).x
          },
          s0.timeS,
          s1.timeS,
          1e-8,
          1e-7,
        )
        totalImpulse += when (segResult) {
          is QuadratureResult.Succeeded -> segResult.value
          is QuadratureResult.Failed -> return MechanicsResult.Err(MechanicsFailure.NumericalFailure("Impulse quadrature failed: ${segResult.failure}"))
        }
      }
      totalImpulse
    }
    val deltaP = sim.finalMomentumKgMPerS.x - sim.initialMomentumKgMPerS.x
    val xPts = sim.states.map { MotionPoint2D(it.timeS, it.timeS, it.positionM.x) }
    val vPts = sim.states.map { MotionPoint2D(it.timeS, it.timeS, it.velocityMPerS.x) }
    val probeSt = sim.states.minByOrNull { abs(it.timeS - p.tProbeS) } ?: sim.states.last()
    val fProbe = forceFn(probeSt.timeS, probeSt.positionM, probeSt.velocityMPerS).x
    return MechanicsResult.Ok(
      DynamicsLabSnapshot(
        visual = DynamicsVisualPayload.CurvePlot(
          xLabel = "Time (s)",
          yLabel = "x (m) / v (m/s)",
          series = listOf(
            PlotSeries2D("Position x(t)", xPts),
            PlotSeries2D("Velocity v(t)", vPts, isDashed = true),
          ),
          probeX = probeSt.timeS,
        ),
        metrics = listOf(
          LabMetricValue("x(t_probe)", probeSt.positionM.x, "m", 2, true),
          LabMetricValue("v(t_probe)", probeSt.velocityMPerS.x, "m/s", 2, true),
          LabMetricValue("F(t_probe)", fProbe, "N", 2),
          LabMetricValue("Δp = mΔv", deltaP, "N·s", 2),
          LabMetricValue("Impulse ∫F dt", impulse, "N·s", 2),
          LabMetricValue("Energy Drift", sim.maxAbsEnergyDriftJ ?: Double.NaN, "J", 5),
        ),
        regimeLabel = "DOPRI5 ODE",
        interpretation = "Non-constant forces require numerical integration (Dormand–Prince 5(4)). Impulse-momentum checks Δp = ∫F dt across the full trajectory.",
        edgeNote = sim.warning,
        origin = SolutionOrigin.NUMERICAL_APPROXIMATION,
        tProbeS = probeSt.timeS,
        tMaxS = p.durationS,
      ),
    )
  }

  /** M38 — Linear vs quadratic drag force scaling with speed. */
  fun evaluateDragForces(p: DragResistanceParams): MechanicsResult<DynamicsLabSnapshot> {
    if (!p.massKg.isFinite() || p.massKg <= 0.0 ||
      !p.linearCoeffNsPerM.isFinite() || p.linearCoeffNsPerM <= 0.0 ||
      !p.quadraticCoeffKgPerM.isFinite() || p.quadraticCoeffKgPerM <= 0.0 ||
      !p.gravityMPerS2.isFinite() || p.gravityMPerS2 <= 0.0 ||
      !p.speedMPerS.isFinite() || p.speedMPerS < 0.0
    ) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("mass, gravity, and drag coefficients must be finite and > 0; speed finite and >= 0"))
    }
    val w = p.massKg * p.gravityMPerS2
    val fLin = p.linearCoeffNsPerM * p.speedMPerS
    val fQuad = p.quadraticCoeffKgPerM * p.speedMPerS * p.speedMPerS
    val vCross = p.linearCoeffNsPerM / p.quadraticCoeffKgPerM
    val vMax = max(20.0, p.speedMPerS * 1.5)
    val linPts = List(CURVE_SAMPLES) { i ->
      val v = vMax * i / (CURVE_SAMPLES - 1)
      MotionPoint2D(v, v, p.linearCoeffNsPerM * v)
    }
    val quadPts = List(CURVE_SAMPLES) { i ->
      val v = vMax * i / (CURVE_SAMPLES - 1)
      MotionPoint2D(v, v, p.quadraticCoeffKgPerM * v * v)
    }
    val series = when (p.law) {
      DragLawMode.LINEAR -> listOf(PlotSeries2D("Linear bv", linPts))
      DragLawMode.QUADRATIC -> listOf(PlotSeries2D("Quadratic kv²", quadPts, isDashed = true))
      DragLawMode.BOTH -> listOf(PlotSeries2D("Linear bv", linPts), PlotSeries2D("Quadratic kv²", quadPts, isDashed = true))
    }
    return MechanicsResult.Ok(
      DynamicsLabSnapshot(
        visual = DynamicsVisualPayload.CurvePlot(
          xLabel = "Speed v (m/s)",
          yLabel = "Drag Force F_d (N)",
          series = series,
          probeX = p.speedMPerS,
          referenceY = w,
          referenceLabel = "Weight mg",
        ),
        metrics = listOf(
          LabMetricValue("Linear F = bv", fLin, "N", 2, true),
          LabMetricValue("Quad F = kv²", fQuad, "N", 2, true),
          LabMetricValue("Weight mg", w, "N", 2),
          LabMetricValue("Crossover b/k", vCross, "m/s", 2),
          LabMetricValue("Quad / mg", fQuad / w, "", 2),
          LabMetricValue("Drag Power kv³", fQuad * p.speedMPerS, "W", 1),
        ),
        regimeLabel = if (p.speedMPerS > vCross) "QUADRATIC DOMINATES" else "STOKES DOMINATES",
        interpretation = "Viscous low-Reynolds drag grows linearly (bv); turbulent high-speed drag grows quadratically (kv²), crossing over at v* = b/k.",
      ),
    )
  }

  /** M39 — Terminal velocity and approach curves (`v_t = mg/b` vs `√(mg/k)`). */
  fun evaluateTerminalVelocity(p: DragResistanceParams): MechanicsResult<DynamicsLabSnapshot> {
    if (!p.durationS.isFinite() || p.durationS <= 0.0 || !p.tProbeS.isFinite() || p.tProbeS < 0.0) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("durationS must be finite and > 0; tProbeS finite and >= 0"))
    }
    val vtLin = when (val r = NewtonianDynamics.terminalSpeedLinearDrag(p.massKg, p.linearCoeffNsPerM, p.gravityMPerS2)) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    val vtQuad = when (val r = NewtonianDynamics.terminalSpeedQuadraticDrag(p.massKg, p.quadraticCoeffKgPerM, p.gravityMPerS2)) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    val tauLin = p.massKg / p.linearCoeffNsPerM
    val tauQuad = vtQuad / p.gravityMPerS2
    val t90Lin = tauLin * ln(10.0)
    val t90Quad = tauQuad * 1.4722194895832204 // atanh(0.9)
    val linPts = ArrayList<MotionPoint2D>(CURVE_SAMPLES)
    val quadPts = ArrayList<MotionPoint2D>(CURVE_SAMPLES)
    for (i in 0 until CURVE_SAMPLES) {
      val t = p.durationS * i / (CURVE_SAMPLES - 1)
      val vLin = when (val r = NewtonianDynamics.verticalDropLinearDragFromRest(p.massKg, p.linearCoeffNsPerM, t, p.gravityMPerS2)) {
        is MechanicsResult.Ok -> r.value.first
        is MechanicsResult.Err -> return r
      }
      val vQuad = when (val r = NewtonianDynamics.verticalDropQuadraticDragFromRest(p.massKg, p.quadraticCoeffKgPerM, t, p.gravityMPerS2)) {
        is MechanicsResult.Ok -> r.value.first
        is MechanicsResult.Err -> return r
      }
      linPts.add(MotionPoint2D(t, t, vLin))
      quadPts.add(MotionPoint2D(t, t, vQuad))
    }
    val series = when (p.law) {
      DragLawMode.LINEAR -> listOf(PlotSeries2D("Linear v(t)", linPts))
      DragLawMode.QUADRATIC -> listOf(PlotSeries2D("Quadratic v(t)", quadPts, isDashed = true))
      DragLawMode.BOTH -> listOf(PlotSeries2D("Linear v(t)", linPts), PlotSeries2D("Quadratic v(t)", quadPts, isDashed = true))
    }
    val refVt = if (p.law == DragLawMode.LINEAR) vtLin else vtQuad
    return MechanicsResult.Ok(
      DynamicsLabSnapshot(
        visual = DynamicsVisualPayload.CurvePlot(
          xLabel = "Time (s)",
          yLabel = "Downward v (m/s)",
          series = series,
          probeX = p.tProbeS,
          referenceY = refVt,
          referenceLabel = "v_t",
        ),
        metrics = listOf(
          LabMetricValue("v_t (linear)", vtLin, "m/s", 2, true),
          LabMetricValue("v_t (quad)", vtQuad, "m/s", 2, true),
          LabMetricValue("τ_lin = m/b", tauLin, "s", 2),
          LabMetricValue("τ_quad = v_t/g", tauQuad, "s", 2),
          LabMetricValue("t₉₀% (lin)", t90Lin, "s", 2),
          LabMetricValue("t₉₀% (quad)", t90Quad, "s", 2),
        ),
        regimeLabel = "ASYMPTOTIC LIMIT",
        interpretation = "Terminal velocity occurs when upward drag balances downward weight (a = 0). Heavier objects fall faster: v_t ∝ m (linear) or v_t ∝ √m (quadratic).",
        edgeNote = "Speed asymptotically approaches v_t without ever strictly exceeding it from rest.",
      ),
    )
  }

  /** M40 — Full vertical motion under resistance vs vacuum free fall (linear, quadratic, and combined drag). */
  fun evaluateMotionUnderResistance(p: DragResistanceParams): MechanicsResult<DynamicsLabSnapshot> {
    if (!p.massKg.isFinite() || p.massKg <= 0.0 ||
      !p.gravityMPerS2.isFinite() || p.gravityMPerS2 <= 0.0 ||
      !p.durationS.isFinite() || p.durationS <= 0.0 ||
      !p.v0DownMPerS.isFinite() || !p.tProbeS.isFinite() || p.tProbeS < 0.0
    ) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("Invalid resistance parameters: mass, gravity, and duration must be finite and > 0; v0 finite, tProbeS >= 0"))
    }
    val validCoeffs = when (p.law) {
      DragLawMode.LINEAR -> p.linearCoeffNsPerM.isFinite() && p.linearCoeffNsPerM > 0.0 && p.quadraticCoeffKgPerM.isFinite() && p.quadraticCoeffKgPerM >= 0.0
      DragLawMode.QUADRATIC -> p.quadraticCoeffKgPerM.isFinite() && p.quadraticCoeffKgPerM > 0.0 && p.linearCoeffNsPerM.isFinite() && p.linearCoeffNsPerM >= 0.0
      DragLawMode.BOTH -> p.linearCoeffNsPerM.isFinite() && p.linearCoeffNsPerM > 0.0 && p.quadraticCoeffKgPerM.isFinite() && p.quadraticCoeffKgPerM > 0.0
    }
    if (!validCoeffs) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("Drag coefficients for mode ${p.law.name} must be finite and > 0"))
    }

    val tProbeRequested = p.tProbeS.coerceIn(0.0, p.durationS)
    val useClosedForm = p.law != DragLawMode.BOTH && abs(p.v0DownMPerS) < 1e-6
    val vacPts = List(CURVE_SAMPLES) { i ->
      val t = p.durationS * i / (CURVE_SAMPLES - 1)
      MotionPoint2D(t, t, p.v0DownMPerS * t + 0.5 * p.gravityMPerS2 * t * t)
    }

    val resPts: List<MotionPoint2D>
    val vNow: Double
    val yNow: Double
    val tProbeEff: Double
    val origin: SolutionOrigin
    if (useClosedForm) {
      origin = SolutionOrigin.EXACT_ANALYTICAL
      val pts = ArrayList<MotionPoint2D>(CURVE_SAMPLES)
      for (i in 0 until CURVE_SAMPLES) {
        val t = p.durationS * i / (CURVE_SAMPLES - 1)
        val pair = when (p.law) {
          DragLawMode.LINEAR -> when (val r = NewtonianDynamics.verticalDropLinearDragFromRest(p.massKg, p.linearCoeffNsPerM, t, p.gravityMPerS2)) {
            is MechanicsResult.Ok -> r.value
            is MechanicsResult.Err -> return r
          }
          DragLawMode.QUADRATIC -> when (val r = NewtonianDynamics.verticalDropQuadraticDragFromRest(p.massKg, p.quadraticCoeffKgPerM, t, p.gravityMPerS2)) {
            is MechanicsResult.Ok -> r.value
            is MechanicsResult.Err -> return r
          }
          DragLawMode.BOTH -> error("BOTH mode must use numerical ODE integration")
        }
        pts.add(MotionPoint2D(t, t, pair.second))
      }
      resPts = pts
      val nowPair = when (p.law) {
        DragLawMode.LINEAR -> when (val r = NewtonianDynamics.verticalDropLinearDragFromRest(p.massKg, p.linearCoeffNsPerM, tProbeRequested, p.gravityMPerS2)) {
          is MechanicsResult.Ok -> r.value
          is MechanicsResult.Err -> return r
        }
        DragLawMode.QUADRATIC -> when (val r = NewtonianDynamics.verticalDropQuadraticDragFromRest(p.massKg, p.quadraticCoeffKgPerM, tProbeRequested, p.gravityMPerS2)) {
          is MechanicsResult.Ok -> r.value
          is MechanicsResult.Err -> return r
        }
        DragLawMode.BOTH -> error("BOTH mode must use numerical ODE integration")
      }
      vNow = nowPair.first
      yNow = nowPair.second
      tProbeEff = tProbeRequested
    } else {
      origin = SolutionOrigin.NUMERICAL_APPROXIMATION
      val forceFn: (Double, Vec3, Vec3) -> Vec3 = { _, _, v ->
        val drag = signedDragForce(p.law, p.linearCoeffNsPerM, p.quadraticCoeffKgPerM, v.y)
        Vec3(0.0, p.massKg * p.gravityMPerS2 - drag, 0.0)
      }
      val sim = when (
        val r = MechanicsSimulator.simulate(
          initialState = ParticleState("drop", p.massKg, Vec3.ZERO, Vec3(0.0, p.v0DownMPerS, 0.0)),
          durationS = p.durationS,
          outputStepS = (p.durationS / 60.0).coerceIn(1e-5, 0.25),
          forceModel = forceFn,
        )
      ) {
        is MechanicsResult.Ok -> r.value
        is MechanicsResult.Err -> return r
      }
      resPts = sim.states.map { MotionPoint2D(it.timeS, it.timeS, it.positionM.y) }
      val st = sim.states.minByOrNull { abs(it.timeS - tProbeRequested) } ?: sim.states.last()
      vNow = st.velocityMPerS.y
      yNow = st.positionM.y
      tProbeEff = st.timeS
    }

    val yVacNow = p.v0DownMPerS * tProbeEff + 0.5 * p.gravityMPerS2 * tProbeEff * tProbeEff
    val vt = when (p.law) {
      DragLawMode.LINEAR -> when (val r = NewtonianDynamics.terminalSpeedLinearDrag(p.massKg, p.linearCoeffNsPerM, p.gravityMPerS2)) {
        is MechanicsResult.Ok -> r.value
        is MechanicsResult.Err -> return r
      }
      DragLawMode.QUADRATIC -> when (val r = NewtonianDynamics.terminalSpeedQuadraticDrag(p.massKg, p.quadraticCoeffKgPerM, p.gravityMPerS2)) {
        is MechanicsResult.Ok -> r.value
        is MechanicsResult.Err -> return r
      }
      DragLawMode.BOTH -> {
        val mg = p.massKg * p.gravityMPerS2
        val b = p.linearCoeffNsPerM
        val k = p.quadraticCoeffKgPerM
        // Stable positive root of k*vt^2 + b*vt - m*g = 0
        (2.0 * mg) / (b + sqrt(b * b + 4.0 * k * mg))
      }
    }
    val aNow = p.gravityMPerS2 - signedDragForce(p.law, p.linearCoeffNsPerM, p.quadraticCoeffKgPerM, vNow) / p.massKg
    val edge = when {
      vNow > vt -> "Launched faster than v_t: drag exceeds weight so object decelerates down toward terminal velocity."
      p.law == DragLawMode.BOTH -> "Combined drag F_d = -(bv + k|v|v) solved via Dormand–Prince 5(4) ODE integrator; v_t satisfies kv_t² + bv_t = mg."
      useClosedForm -> "Exact analytical solution from rest."
      else -> "Non-zero initial speed solved via Dormand–Prince 5(4) ODE integrator."
    }
    return MechanicsResult.Ok(
      DynamicsLabSnapshot(
        visual = DynamicsVisualPayload.CurvePlot(
          xLabel = "Time (s)",
          yLabel = "Drop Distance y (m)",
          series = listOf(
            PlotSeries2D("With drag", resPts),
            PlotSeries2D("Vacuum free fall", vacPts, isDashed = true),
          ),
          probeX = tProbeEff,
        ),
        metrics = listOf(
          LabMetricValue("Drop y(t)", yNow, "m", 2, true),
          LabMetricValue("Vacuum y_vac(t)", yVacNow, "m", 2),
          LabMetricValue("Speed v(t)", vNow, "m/s", 2, true),
          LabMetricValue("Accel a(t)", aNow, "m/s²", 2),
          LabMetricValue("Terminal v_t", vt, "m/s", 2),
          LabMetricValue("Drag Lag Δy", yVacNow - yNow, "m", 2),
        ),
        regimeLabel = if (vNow > vt) "DECEL TO v_t" else "RESISTED FALL",
        interpretation = "Air resistance shrinks drop distance relative to vacuum and reduces acceleration smoothly toward zero as v → v_t.",
        edgeNote = edge,
        origin = origin,
        tProbeS = tProbeEff,
        tMaxS = p.durationS,
      ),
    )
  }

  private fun signedDragForce(law: DragLawMode, b: Double, k: Double, v: Double): Double = when (law) {
    DragLawMode.LINEAR -> b * v
    DragLawMode.QUADRATIC -> k * abs(v) * v
    DragLawMode.BOTH -> b * v + k * abs(v) * v
  }

  private fun fmt(value: Double): String = String.format(java.util.Locale.US, "%.2f", value)
}
