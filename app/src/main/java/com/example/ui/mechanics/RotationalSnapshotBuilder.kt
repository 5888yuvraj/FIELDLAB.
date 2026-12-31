package com.example.ui.mechanics

import androidx.compose.runtime.Immutable
import com.example.physics.foundations.InertiaTensor
import com.example.physics.foundations.Quaternion
import com.example.physics.math.Vec3
import com.example.physics.mechanics.CompositeBodyPart
import com.example.physics.mechanics.InertiaShapePreset
import com.example.physics.mechanics.LabMetricValue
import com.example.physics.mechanics.MechanicsResult
import com.example.physics.mechanics.ParticleState
import com.example.physics.mechanics.ParticleSystem
import com.example.physics.mechanics.RigidBodyState
import com.example.physics.mechanics.RollingSlipSample
import com.example.physics.mechanics.RotationalMechanicsLabEngine
import com.example.physics.mechanics.SolutionOrigin
import com.example.physics.mechanics.SymmetricTopSample
import com.example.physics.mechanics.WorkEnergyMomentumLabEngine
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

// ---- Pure Kotlin parameter DTOs for M56–M75 (strictly isolated per concept) ----

@Immutable
data class RotPlotPoint(val x: Double, val y: Double)

@Immutable
data class Collision2DParams(
  val m1Kg: Double = 2.0,
  val v1SpeedMPerS: Double = 5.0,
  val radius1M: Double = 0.5,
  val m2Kg: Double = 2.0,
  val v2XMPerS: Double = 0.0,
  val v2YMPerS: Double = 0.0,
  val radius2M: Double = 0.5,
  val impactParameterM: Double = 0.45,
  val restitution: Double = 1.0,
  val tMaxS: Double = 3.0,
  val tProbeS: Double = 1.5,
)

@Immutable
data class RecoilParams(
  val m1Kg: Double = 2.0,
  val m2Kg: Double = 6.0,
  val releasedEnergyJ: Double = 24.0,
  val angleDeg: Double = 0.0,
  val parentVxMPerS: Double = 0.0,
  val parentVyMPerS: Double = 0.0,
  val tMaxS: Double = 3.0,
  val tProbeS: Double = 1.2,
)

enum class ComModePreset(val label: String) {
  DISCRETE_3("3 Particles"),
  COMPOSITE_DUMBBELL("Composite"),
}

@Immutable
data class CentreOfMassParams(
  val mode: ComModePreset = ComModePreset.DISCRETE_3,
  val m1Kg: Double = 2.0,
  val x1M: Double = -2.0,
  val y1M: Double = 0.5,
  val m2Kg: Double = 4.0,
  val x2M: Double = 2.0,
  val y2M: Double = 1.0,
  val m3Kg: Double = 3.0,
  val x3M: Double = 0.5,
  val y3M: Double = -1.8,
  val extForceXN: Double = 12.0,
)

enum class AngularAccelProfile(val label: String) {
  CONSTANT("Const α"),
  LINEAR_RAMP("Linear α(t)"),
  SINUSOIDAL("Sine α(t)"),
}

@Immutable
data class AngularKinematicsParams(
  val initialThetaDeg: Double = 0.0,
  val initialOmegaRadPerS: Double = 1.5,
  val alphaRadPerS2: Double = 0.8,
  val radiusM: Double = 1.2,
  val durationS: Double = 5.0,
  val profile: AngularAccelProfile = AngularAccelProfile.CONSTANT,
  val tProbeS: Double = 2.0,
)

@Immutable
data class TorqueLabParams(
  val leverArmM: Double = 2.0,
  val forceN: Double = 20.0,
  val angleDeg: Double = 60.0,
  val impulseDurationS: Double = 0.5,
  val showImpulse: Boolean = false,
)

@Immutable
data class InertiaLabParams(
  val preset: InertiaShapePreset = InertiaShapePreset.SOLID_CYLINDER,
  val massKg: Double = 4.0,
  val radiusM: Double = 0.8,
  val innerRadiusM: Double = 0.4,
  val lengthM: Double = 1.8,
  val widthM: Double = 1.2,
  val heightM: Double = 0.6,
)

enum class AngularMomentumSource(val label: String) {
  PARTICLE_PAIR("Particle Pair"),
  RIGID_BODY("Rigid Body"),
}

@Immutable
data class AngularMomentumParams(
  val source: AngularMomentumSource = AngularMomentumSource.PARTICLE_PAIR,
  val massKg: Double = 2.5,
  val radiusM: Double = 1.8,
  val speedMPerS: Double = 4.0,
  val angleDeg: Double = 70.0,
  val omegaZRadPerS: Double = 3.5,
)

@Immutable
data class AngularMomentumConservationParams(
  val massKg: Double = 3.0,
  val omegaX: Double = 0.8,
  val omegaY: Double = 2.2,
  val omegaZ: Double = 1.0,
  val durationS: Double = 3.0,
  val tProbeS: Double = 0.0,
)

@Immutable
data class RotationalEnergyParams(
  val preset: InertiaShapePreset = InertiaShapePreset.SOLID_SPHERE,
  val massKg: Double = 4.0,
  val radiusM: Double = 0.6,
  val omegaRadPerS: Double = 6.0,
  val comSpeedMPerS: Double = 3.6,
  val includeTranslation: Boolean = true,
)

enum class RotationalWorkMode(val label: String) {
  CONSTANT("Const τ"),
  VARIABLE_COS("τ₀ cos θ"),
  VARIABLE_RAMP("Linear τ(θ)"),
}

@Immutable
data class RotationalWorkPowerParams(
  val mode: RotationalWorkMode = RotationalWorkMode.VARIABLE_COS,
  val torqueNm: Double = 8.0,
  val deltaThetaRad: Double = 3.14159,
  val omegaRadPerS: Double = 4.5,
  val durationS: Double = 2.0,
)

enum class RollingShapeOption(val label: String, val cFactor: Double) {
  SOLID_SPHERE("Solid Sphere", 0.4),
  SOLID_CYLINDER("Solid Disk", 0.5),
  HOLLOW_SPHERE("Hollow Sphere", 2.0 / 3.0),
  HOOP("Hoop", 1.0),
}

@Immutable
data class RollingInclineParams(
  val shape: RollingShapeOption = RollingShapeOption.SOLID_SPHERE,
  val massKg: Double = 2.0,
  val radiusM: Double = 0.4,
  val angleDeg: Double = 28.0,
  val muStatic: Double = 0.45,
  val travelDistanceM: Double = 4.0,
  val tProbeS: Double = 0.6,
)

enum class RollingSlipMode(val label: String) {
  INCLINE("Incline"),
  HORIZONTAL("Horizontal"),
}

@Immutable
data class RollingSlipParams(
  val mode: RollingSlipMode = RollingSlipMode.INCLINE,
  val shape: RollingShapeOption = RollingShapeOption.SOLID_CYLINDER,
  val massKg: Double = 2.0,
  val radiusM: Double = 0.35,
  val angleDeg: Double = 32.0,
  val muStatic: Double = 0.14,
  val muKinetic: Double = 0.10,
  val v0MPerS: Double = 6.0,
  val omega0RadPerS: Double = 0.0,
  val durationS: Double = 2.0,
  val tProbeS: Double = 0.8,
)

enum class EquilibriumViewMode(val label: String) {
  BEAM("Supported Beam"),
  FORCE_COUPLE("Pivot Torque Balance"),
}

@Immutable
data class RotationalEquilibriumParams(
  val mode: EquilibriumViewMode = EquilibriumViewMode.BEAM,
  val beamLengthM: Double = 6.0,
  val load1PosM: Double = 1.8,
  val load1N: Double = 120.0,
  val load2PosM: Double = 4.5,
  val load2N: Double = 80.0,
  val torqueArmM: Double = 2.0,
  val leftForceN: Double = 40.0,
  val rightForceN: Double = 40.0,
)

@Immutable
data class ParallelAxisParams(
  val preset: InertiaShapePreset = InertiaShapePreset.THIN_ROD,
  val massKg: Double = 3.0,
  val radiusM: Double = 0.6,
  val lengthM: Double = 2.0,
  val shiftXM: Double = 0.8,
  val shiftYM: Double = 0.0,
)

@Immutable
data class PerpendicularAxisParams(
  val preset: InertiaShapePreset = InertiaShapePreset.THIN_DISK,
  val massKg: Double = 3.0,
  val radiusM: Double = 0.9,
  val lengthM: Double = 1.6,
  val widthM: Double = 1.0,
)

@Immutable
data class GyroscopeParams(
  val spinInertiaKgM2: Double = 0.06,
  val transverseInertiaKgM2: Double = 0.09,
  val spinRateRadPerS: Double = 90.0,
  val torqueNm: Double = 1.8,
  val durationS: Double = 4.0,
  val tProbeS: Double = 1.0,
)

@Immutable
data class SymmetricTopParams(
  val massKg: Double = 0.5,
  val pivotToComM: Double = 0.12,
  val transverseI1KgM2: Double = 0.012,
  val spinI3KgM2: Double = 0.006,
  val initialThetaDeg: Double = 28.0,
  val initialSpinOmega3: Double = 55.0,
  val initialPhiDot: Double = 0.0,
  val durationS: Double = 2.4,
  val tProbeS: Double = 0.8,
)

// ---- Typed Visual Payloads for RotationalCanvas (zero physics computed in Canvas) ----

sealed interface RotationalVisualPayload {
  @Immutable
  data class Collision2DDiagram(
    val radius1M: Double,
    val radius2M: Double,
    val impactParameterM: Double,
    val normalX: Double,
    val normalY: Double,
    val v1BeforeX: Double,
    val v1BeforeY: Double,
    val v2BeforeX: Double,
    val v2BeforeY: Double,
    val v1AfterX: Double,
    val v1AfterY: Double,
    val v2AfterX: Double,
    val v2AfterY: Double,
    val keBeforeJ: Double,
    val keAfterJ: Double,
    val keLossJ: Double,
    val restitution: Double,
    val probeFrac: Double,
  ) : RotationalVisualPayload

  @Immutable
  data class RecoilDiagram(
    val m1Kg: Double,
    val m2Kg: Double,
    val parentVx: Double,
    val parentVy: Double,
    val v1AfterX: Double,
    val v1AfterY: Double,
    val v2AfterX: Double,
    val v2AfterY: Double,
    val pBeforeX: Double,
    val pBeforeY: Double,
    val pAfterX: Double,
    val pAfterY: Double,
    val releasedEnergyJ: Double,
    val probeFrac: Double,
  ) : RotationalVisualPayload

  @Immutable
  data class ComBodyPoint(val label: String, val x: Double, val y: Double, val massKg: Double)

  @Immutable
  data class CentreOfMassDiagram(
    val bodies: List<ComBodyPoint>,
    val comX: Double,
    val comY: Double,
    val extForceX: Double,
    val aComX: Double,
    val totalMassKg: Double,
    val isComposite: Boolean,
  ) : RotationalVisualPayload

  @Immutable
  data class AngularMotionDiagram(
    val focusMode: MechanicsMode,
    val radiusM: Double,
    val thetaRad: Double,
    val wrappedThetaRad: Double,
    val omegaRadPerS: Double,
    val alphaRadPerS2: Double,
    val curveTheta: List<RotPlotPoint>,
    val curveOmega: List<RotPlotPoint>,
    val curveAlpha: List<RotPlotPoint>,
    val durationS: Double,
    val tProbeS: Double,
  ) : RotationalVisualPayload

  @Immutable
  data class TorqueVectorDiagram(
    val leverArmM: Double,
    val perpLeverArmM: Double,
    val forceN: Double,
    val angleRad: Double,
    val signedTorqueZNm: Double,
    val angularImpulseZNmS: Double?,
  ) : RotationalVisualPayload

  @Immutable
  data class InertiaShapeDiagram(
    val mode: MechanicsMode,
    val preset: InertiaShapePreset,
    val principalX: Double,
    val principalY: Double,
    val principalZ: Double,
    val radiusM: Double,
    val innerRadiusM: Double,
    val lengthM: Double,
    val widthM: Double,
    val radiusOfGyrationM: Double,
    val isSpd: Boolean,
  ) : RotationalVisualPayload

  @Immutable
  data class AngularMomentumVectorDiagram(
    val isParticleMode: Boolean,
    val rX: Double,
    val rY: Double,
    val vX: Double,
    val vY: Double,
    val lMag: Double,
    val lZ: Double,
    val omegaZ: Double,
  ) : RotationalVisualPayload

  @Immutable
  data class AngularConservationDiagram(
    val lx0: Double,
    val ly0: Double,
    val lz0: Double,
    val lMag0: Double,
    val probeLx: Double,
    val probeLy: Double,
    val probeLz: Double,
    val probeOmegaX: Double,
    val probeOmegaY: Double,
    val probeOmegaZ: Double,
    val driftCurve: List<RotPlotPoint>,
    val energyDriftCurve: List<RotPlotPoint>,
    val isConserved: Boolean,
    val probeFrac: Double,
  ) : RotationalVisualPayload

  @Immutable
  data class RotationalEnergyDiagram(
    val kRotJ: Double,
    val kTransJ: Double,
    val kTotalJ: Double,
    val rotFraction: Double,
    val omegaRadPerS: Double,
    val preset: InertiaShapePreset,
  ) : RotationalVisualPayload

  @Immutable
  data class RotationalWorkPowerDiagram(
    val isVariable: Boolean,
    val torqueCurve: List<RotPlotPoint>,
    val deltaThetaRad: Double,
    val workJ: Double,
    val instPowerW: Double,
    val avgPowerW: Double,
    val omegaRadPerS: Double,
  ) : RotationalVisualPayload

  @Immutable
  data class RollingInclineDiagram(
    val angleRad: Double,
    val radiusM: Double,
    val shapeFactorC: Double,
    val travelDistanceM: Double,
    val progressFrac: Double,
    val pureRolling: Boolean,
    val kTransJ: Double,
    val kRotJ: Double,
    val potDropJ: Double,
    val frictionN: Double,
    val maxStaticN: Double,
  ) : RotationalVisualPayload

  @Immutable
  data class RollingSlipDiagram(
    val isIncline: Boolean,
    val angleRad: Double,
    val radiusM: Double,
    val isSlipping: Boolean,
    val samples: List<RollingSlipSample>,
    val activeSample: RollingSlipSample,
    val eLostJ: Double,
    val transitionTimeS: Double?,
  ) : RotationalVisualPayload

  @Immutable
  data class EquilibriumDiagram(
    val isBeam: Boolean,
    val beamLengthM: Double,
    val leftReactionN: Double,
    val rightReactionN: Double,
    val load1PosM: Double,
    val load1N: Double,
    val load2PosM: Double,
    val load2N: Double,
    val armM: Double,
    val leftForceN: Double,
    val rightForceN: Double,
    val netForceY: Double,
    val netTorqueZ: Double,
    val isBalanced: Boolean,
  ) : RotationalVisualPayload

  @Immutable
  data class ParallelAxisDiagram(
    val preset: InertiaShapePreset,
    val massKg: Double,
    val lengthM: Double,
    val radiusM: Double,
    val shiftXM: Double,
    val shiftYM: Double,
    val iComZ: Double,
    val iShiftedZ: Double,
    val deltaIz: Double,
  ) : RotationalVisualPayload

  @Immutable
  data class PerpendicularAxisDiagram(
    val preset: InertiaShapePreset,
    val ix: Double,
    val iy: Double,
    val iz: Double,
    val lengthM: Double,
    val widthM: Double,
    val radiusM: Double,
  ) : RotationalVisualPayload

  @Immutable
  data class GyroscopeDiagram(
    val forcedPrecessionRadPerS: Double,
    val torqueFreeRateRadPerS: Double?,
    val spinRateRadPerS: Double,
    val torqueNm: Double,
    val fastSpinRatio: Double?,
    val isFastSpinValid: Boolean,
    val azimuthRad: Double,
  ) : RotationalVisualPayload

  @Immutable
  data class SymmetricTopDiagram(
    val samples: List<SymmetricTopSample>,
    val activeSample: SymmetricTopSample,
    val minThetaRad: Double,
    val maxThetaRad: Double,
    val totalDeltaPhiRad: Double,
    val maxEnergyDriftJ: Double,
  ) : RotationalVisualPayload
}

@Immutable
data class RotationalLabSnapshot(
  val payload: RotationalVisualPayload,
  val metrics: List<LabMetricValue>,
  val regimeLabel: String,
  val interpretation: String,
  val edgeNote: String? = null,
  val stageBadgeLabel: String? = null,
  val origin: SolutionOrigin = SolutionOrigin.EXACT_ANALYTICAL,
  val tProbeS: Double = 0.0,
  val tMaxS: Double = 0.0,
)

/**
 * Pure Kotlin adapter bridging CI-4B facades ([WorkEnergyMomentumLabEngine] for `M56–M58`
 * and [RotationalMechanicsLabEngine] for `M59–M75`) to UI snapshots.
 * Contains zero duplicated physics formulas.
 */
object RotationalSnapshotBuilder {

  private fun errOf(res: MechanicsResult.Err): MechanicsResult.Err = res

  fun evaluateCollision2D(p: Collision2DParams): MechanicsResult<RotationalLabSnapshot> {
    val v1 = Vec3(p.v1SpeedMPerS, 0.0, 0.0)
    val v2 = Vec3(p.v2XMPerS, p.v2YMPerS, 0.0)
    val r = when (
      val res = WorkEnergyMomentumLabEngine.evaluateCollision2DFromImpactParameter(
        m1Kg = p.m1Kg,
        v1BeforeMPerS = v1,
        radius1M = p.radius1M,
        m2Kg = p.m2Kg,
        v2BeforeMPerS = v2,
        radius2M = p.radius2M,
        impactParameterM = p.impactParameterM,
        restitution = p.restitution,
      )
    ) {
      is MechanicsResult.Ok -> res.value
      is MechanicsResult.Err -> return errOf(res)
    }
    val o = r.collision.outcome
    val probeFrac = if (p.tMaxS > 0.0) (p.tProbeS / p.tMaxS).coerceIn(0.0, 1.0) else 0.0
    val defl1Deg = r.body1DeflectionAngleRad?.let { it * 180.0 / PI } ?: Double.NaN
    return MechanicsResult.Ok(
      RotationalLabSnapshot(
        payload = RotationalVisualPayload.Collision2DDiagram(
          radius1M = p.radius1M,
          radius2M = p.radius2M,
          impactParameterM = p.impactParameterM,
          normalX = r.contactNormal.x,
          normalY = r.contactNormal.y,
          v1BeforeX = v1.x,
          v1BeforeY = v1.y,
          v2BeforeX = v2.x,
          v2BeforeY = v2.y,
          v1AfterX = r.v1AfterMPerS.x,
          v1AfterY = r.v1AfterMPerS.y,
          v2AfterX = r.v2AfterMPerS.x,
          v2AfterY = r.v2AfterMPerS.y,
          keBeforeJ = o.kineticEnergyBeforeJ,
          keAfterJ = o.kineticEnergyAfterJ,
          keLossJ = o.kineticEnergyLossJ,
          restitution = p.restitution,
          probeFrac = probeFrac,
        ),
        metrics = listOf(
          LabMetricValue("Deflection θ₁", defl1Deg, "deg", isHighlight = true),
          LabMetricValue("ΔK Loss", o.kineticEnergyLossJ, "J"),
          LabMetricValue("|p| Residual", r.momentumResidualKgMPerS, "kg·m/s", precision = 4),
          LabMetricValue("Restitution e", p.restitution, ""),
          LabMetricValue("v₁′ speed", r.v1AfterMPerS.magnitude(), "m/s"),
          LabMetricValue("v₂′ speed", r.v2AfterMPerS.magnitude(), "m/s"),
        ),
        regimeLabel = if (p.restitution >= 0.999) "2D ELASTIC" else "2D OBLIQUE",
        interpretation = "Smooth oblique XY-plane impact resolved along the contact normal from impact parameter b = ${fmt(p.impactParameterM)} m.",
        edgeNote = r.scopeNote,
        stageBadgeLabel = "XY Smooth Plane",
        origin = r.origin,
        tProbeS = p.tProbeS.coerceIn(0.0, p.tMaxS),
        tMaxS = p.tMaxS,
      ),
    )
  }

  fun evaluateRecoil(p: RecoilParams): MechanicsResult<RotationalLabSnapshot> {
    val rad = p.angleDeg * PI / 180.0
    val r = when (
      val res = WorkEnergyMomentumLabEngine.evaluateTwoBodyRecoil(
        m1Kg = p.m1Kg,
        m2Kg = p.m2Kg,
        releasedEnergyJ = p.releasedEnergyJ,
        separationDirection = Vec3(cos(rad), sin(rad), 0.0),
        parentVelocityMPerS = Vec3(p.parentVxMPerS, p.parentVyMPerS, 0.0),
      )
    ) {
      is MechanicsResult.Ok -> res.value
      is MechanicsResult.Err -> return errOf(res)
    }
    val probeFrac = if (p.tMaxS > 0.0) (p.tProbeS / p.tMaxS).coerceIn(0.0, 1.0) else 0.0
    return MechanicsResult.Ok(
      RotationalLabSnapshot(
        payload = RotationalVisualPayload.RecoilDiagram(
          m1Kg = r.m1Kg,
          m2Kg = r.m2Kg,
          parentVx = r.parentVelocityMPerS.x,
          parentVy = r.parentVelocityMPerS.y,
          v1AfterX = r.outcome.v1AfterMPerS.x,
          v1AfterY = r.outcome.v1AfterMPerS.y,
          v2AfterX = r.outcome.v2AfterMPerS.x,
          v2AfterY = r.outcome.v2AfterMPerS.y,
          pBeforeX = r.momentumBeforeKgMPerS.x,
          pBeforeY = r.momentumBeforeKgMPerS.y,
          pAfterX = r.momentumAfterKgMPerS.x,
          pAfterY = r.momentumAfterKgMPerS.y,
          releasedEnergyJ = p.releasedEnergyJ,
          probeFrac = probeFrac,
        ),
        metrics = listOf(
          LabMetricValue("ΔK Released", r.deltaKineticEnergyJ, "J", isHighlight = true),
          LabMetricValue("|v₁′|/|v₂′| (COM)", r.comSpeedRatioV1OverV2, ""),
          LabMetricValue("v₁′ speed", r.outcome.v1AfterMPerS.magnitude(), "m/s"),
          LabMetricValue("v₂′ speed", r.outcome.v2AfterMPerS.magnitude(), "m/s"),
          LabMetricValue("|p_res|", r.outcome.momentumResidualKgMPerS, "kg·m/s", precision = 4),
          LabMetricValue("K_before", r.kineticEnergyBeforeJ, "J"),
        ),
        regimeLabel = if (r.parentVelocityMPerS.magnitude() < 1e-6) "REST RECOIL" else "MOVING PARENT",
        interpretation = "Internal energy release preserves total linear momentum while splitting kinetic energy inversely with fragment mass in the COM frame.",
        stageBadgeLabel = "Δp = 0",
        origin = r.origin,
        tProbeS = p.tProbeS.coerceIn(0.0, p.tMaxS),
        tMaxS = p.tMaxS,
      ),
    )
  }

  fun evaluateCentreOfMass(p: CentreOfMassParams): MechanicsResult<RotationalLabSnapshot> {
    val isComposite = p.mode == ComModePreset.COMPOSITE_DUMBBELL
    val res = if (!isComposite) {
      val sys = ParticleSystem(
        listOf(
          ParticleState("m₁", p.m1Kg, Vec3(p.x1M, p.y1M, 0.0), Vec3.ZERO),
          ParticleState("m₂", p.m2Kg, Vec3(p.x2M, p.y2M, 0.0), Vec3.ZERO),
          ParticleState("m₃", p.m3Kg, Vec3(p.x3M, p.y3M, 0.0), Vec3.ZERO),
        ),
      )
      WorkEnergyMomentumLabEngine.evaluateCentreOfMass(sys, Vec3(p.extForceXN, 0.0, 0.0))
    } else {
      val parts = listOf(
        CompositeBodyPart("Part A", p.m1Kg, Vec3(p.x1M, p.y1M, 0.0), InertiaTensor.solidSphere(p.m1Kg, 0.35)),
        CompositeBodyPart("Part B", p.m2Kg, Vec3(p.x2M, p.y2M, 0.0), InertiaTensor.solidSphere(p.m2Kg, 0.45)),
      )
      WorkEnergyMomentumLabEngine.evaluateCompositeBodyCentreOfMass(parts, Vec3(p.extForceXN, 0.0, 0.0))
    }
    val r = when (res) {
      is MechanicsResult.Ok -> res.value
      is MechanicsResult.Err -> return errOf(res)
    }
    val bodies = if (!isComposite) {
      listOf(
        RotationalVisualPayload.ComBodyPoint("m₁", p.x1M, p.y1M, p.m1Kg),
        RotationalVisualPayload.ComBodyPoint("m₂", p.x2M, p.y2M, p.m2Kg),
        RotationalVisualPayload.ComBodyPoint("m₃", p.x3M, p.y3M, p.m3Kg),
      )
    } else {
      listOf(
        RotationalVisualPayload.ComBodyPoint("A", p.x1M, p.y1M, p.m1Kg),
        RotationalVisualPayload.ComBodyPoint("B", p.x2M, p.y2M, p.m2Kg),
      )
    }
    val com = r.comResult
    val metrics = buildList {
      add(LabMetricValue("x_cm", com.positionM.x, "m", isHighlight = true))
      add(LabMetricValue("y_cm", com.positionM.y, "m", isHighlight = true))
      add(LabMetricValue("Total M", com.totalMassKg, "kg"))
      add(LabMetricValue("a_cm,x", r.comAccelerationMPerS2.x, "m/s²"))
      r.compositeRigidBody?.let {
        add(LabMetricValue("I_zz (COM)", it.inertiaAboutCom.matrix[2, 2], "kg·m²"))
      } ?: add(LabMetricValue("König Res.", com.konigResidualJ, "J", precision = 4))
    }
    return MechanicsResult.Ok(
      RotationalLabSnapshot(
        payload = RotationalVisualPayload.CentreOfMassDiagram(
          bodies = bodies,
          comX = com.positionM.x,
          comY = com.positionM.y,
          extForceX = p.extForceXN,
          aComX = r.comAccelerationMPerS2.x,
          totalMassKg = com.totalMassKg,
          isComposite = isComposite,
        ),
        metrics = metrics,
        regimeLabel = if (isComposite) "COMPOSITE BODY" else "DISCRETE SYSTEM",
        interpretation = "Mass-weighted centre of mass obeys ΣF_ext = M a_cm independent of internal forces.",
        origin = r.origin,
      ),
    )
  }

  fun evaluateAngularKinematics(mode: MechanicsMode, p: AngularKinematicsParams): MechanicsResult<RotationalLabSnapshot> {
    val theta0 = p.initialThetaDeg * PI / 180.0
    val sampleCount = 48
    return if (p.profile == AngularAccelProfile.CONSTANT) {
      val r = when (
        val res = RotationalMechanicsLabEngine.evaluateUniformAngularKinematics(
          initialThetaRad = theta0,
          initialOmegaRadPerS = p.initialOmegaRadPerS,
          alphaRadPerS2 = p.alphaRadPerS2,
          timeS = p.tProbeS,
          radiusM = p.radiusM,
        )
      ) {
        is MechanicsResult.Ok -> res.value
        is MechanicsResult.Err -> return errOf(res)
      }
      val curveTheta = ArrayList<RotPlotPoint>(sampleCount + 1)
      val curveOmega = ArrayList<RotPlotPoint>(sampleCount + 1)
      val curveAlpha = ArrayList<RotPlotPoint>(sampleCount + 1)
      for (i in 0..sampleCount) {
        val t = p.durationS * i / sampleCount
        val pt = (RotationalMechanicsLabEngine.evaluateUniformAngularKinematics(theta0, p.initialOmegaRadPerS, p.alphaRadPerS2, t) as? MechanicsResult.Ok)?.value
          ?: continue
        curveTheta.add(RotPlotPoint(t, pt.thetaRad))
        curveOmega.add(RotPlotPoint(t, pt.omegaRadPerS))
        curveAlpha.add(RotPlotPoint(t, pt.alphaRadPerS2))
      }
      MechanicsResult.Ok(
        RotationalLabSnapshot(
          payload = RotationalVisualPayload.AngularMotionDiagram(
            focusMode = mode,
            radiusM = p.radiusM,
            thetaRad = r.thetaRad,
            wrappedThetaRad = r.wrappedThetaRad,
            omegaRadPerS = r.omegaRadPerS,
            alphaRadPerS2 = r.alphaRadPerS2,
            curveTheta = curveTheta,
            curveOmega = curveOmega,
            curveAlpha = curveAlpha,
            durationS = p.durationS,
            tProbeS = p.tProbeS,
          ),
          metrics = listOf(
            LabMetricValue("Angle θ", r.thetaRad, "rad", isHighlight = mode == MechanicsMode.ANGULAR_DISPLACEMENT),
            LabMetricValue("Wrapped θ", r.wrappedThetaRad * 180.0 / PI, "deg"),
            LabMetricValue("ω(t)", r.omegaRadPerS, "rad/s", isHighlight = mode == MechanicsMode.ANGULAR_VELOCITY),
            LabMetricValue("α(t)", r.alphaRadPerS2, "rad/s²", isHighlight = mode == MechanicsMode.ANGULAR_ACCELERATION),
            LabMetricValue("Revolutions", r.revolutions, "rev"),
            LabMetricValue("Rim Speed v", r.tangentialSpeedMPerS ?: 0.0, "m/s"),
          ),
          regimeLabel = if (abs(p.alphaRadPerS2) < 1e-6) "UNIFORM SPIN" else "CONST α",
          interpretation = "Constant angular acceleration integrates exactly with rim arc s = rΔθ, v_t = rω, and a_c = rω².",
          origin = r.origin,
          tProbeS = p.tProbeS,
          tMaxS = p.durationS,
        ),
      )
    } else {
      val alphaFn: (Double) -> Double = when (p.profile) {
        AngularAccelProfile.LINEAR_RAMP -> { t -> p.alphaRadPerS2 * (t / p.durationS) }
        AngularAccelProfile.SINUSOIDAL -> { t -> p.alphaRadPerS2 * sin(2.0 * PI * t / p.durationS) }
        AngularAccelProfile.CONSTANT -> { _ -> p.alphaRadPerS2 }
      }
      val r = when (
        val res = RotationalMechanicsLabEngine.evaluateVariableAngularKinematics(
          initialThetaRad = theta0,
          initialOmegaRadPerS = p.initialOmegaRadPerS,
          durationS = p.durationS,
          sampleCount = sampleCount,
          alphaAtTime = alphaFn,
        )
      ) {
        is MechanicsResult.Ok -> res.value
        is MechanicsResult.Err -> return errOf(res)
      }
      val frac = (p.tProbeS / p.durationS).coerceIn(0.0, 1.0)
      val idx = (frac * (r.samples.size - 1)).toInt().coerceIn(0, r.samples.lastIndex)
      val cur = r.samples[idx]
      MechanicsResult.Ok(
        RotationalLabSnapshot(
          payload = RotationalVisualPayload.AngularMotionDiagram(
            focusMode = mode,
            radiusM = p.radiusM,
            thetaRad = cur.thetaRad,
            wrappedThetaRad = cur.wrappedThetaRad,
            omegaRadPerS = cur.omegaRadPerS,
            alphaRadPerS2 = cur.alphaRadPerS2,
            curveTheta = r.samples.map { RotPlotPoint(it.timeS, it.thetaRad) },
            curveOmega = r.samples.map { RotPlotPoint(it.timeS, it.omegaRadPerS) },
            curveAlpha = r.samples.map { RotPlotPoint(it.timeS, it.alphaRadPerS2) },
            durationS = p.durationS,
            tProbeS = cur.timeS,
          ),
          metrics = listOf(
            LabMetricValue("Angle θ", cur.thetaRad, "rad", isHighlight = mode == MechanicsMode.ANGULAR_DISPLACEMENT),
            LabMetricValue("Net Δθ", cur.thetaRad - theta0, "rad"),
            LabMetricValue("ω(t)", cur.omegaRadPerS, "rad/s", isHighlight = mode == MechanicsMode.ANGULAR_VELOCITY),
            LabMetricValue("α(t)", cur.alphaRadPerS2, "rad/s²", isHighlight = mode == MechanicsMode.ANGULAR_ACCELERATION),
            LabMetricValue("Final θ", r.finalThetaRad, "rad"),
            LabMetricValue("Final ω", r.finalOmegaRadPerS, "rad/s"),
          ),
          regimeLabel = "VARIABLE α(t)",
          interpretation = "Time-dependent angular acceleration α(t) integrated via EF-2 AdaptiveOdeSolver.",
          stageBadgeLabel = "DOPRI5",
          origin = r.origin,
          tProbeS = cur.timeS,
          tMaxS = p.durationS,
        ),
      )
    }
  }

  fun evaluateTorque(p: TorqueLabParams): MechanicsResult<RotationalLabSnapshot> {
    val rad = p.angleDeg * PI / 180.0
    val rVec = Vec3(p.leverArmM, 0.0, 0.0)
    val fVec = Vec3(p.forceN * cos(rad), p.forceN * sin(rad), 0.0)
    val r = when (val res = RotationalMechanicsLabEngine.evaluateTorque(rVec, fVec)) {
      is MechanicsResult.Ok -> res.value
      is MechanicsResult.Err -> return errOf(res)
    }
    val angImp = if (p.showImpulse) {
      when (val jr = RotationalMechanicsLabEngine.evaluateAngularImpulse(r.torqueNm, p.impulseDurationS)) {
        is MechanicsResult.Ok -> jr.value.z
        is MechanicsResult.Err -> return errOf(jr)
      }
    } else null
    val metrics = buildList {
      add(LabMetricValue("Torque τ_z", r.signedTorqueZNm, "N·m", isHighlight = true))
      add(LabMetricValue("|τ|", r.magnitudeNm, "N·m"))
      add(LabMetricValue("Lever r_⊥", r.perpendicularLeverArmM ?: 0.0, "m"))
      add(LabMetricValue("Angle", r.angleDeg ?: Double.NaN, "deg"))
      if (angImp != null) {
        add(LabMetricValue("Impulse J_z", angImp, "N·m·s", isHighlight = true))
      }
    }
    return MechanicsResult.Ok(
      RotationalLabSnapshot(
        payload = RotationalVisualPayload.TorqueVectorDiagram(
          leverArmM = p.leverArmM,
          perpLeverArmM = r.perpendicularLeverArmM ?: 0.0,
          forceN = p.forceN,
          angleRad = rad,
          signedTorqueZNm = r.signedTorqueZNm,
          angularImpulseZNmS = angImp,
        ),
        metrics = metrics,
        regimeLabel = if (r.signedTorqueZNm >= 0.0) "CCW (+Z)" else "CW (−Z)",
        interpretation = "Cross product τ = r × F scales with the perpendicular lever arm r_⊥ = r sin θ.",
        origin = r.origin,
      ),
    )
  }

  fun evaluateInertia(mode: MechanicsMode, p: InertiaLabParams): MechanicsResult<RotationalLabSnapshot> {
    val r = when (
      val res = RotationalMechanicsLabEngine.evaluateInertiaPreset(
        preset = p.preset,
        massKg = p.massKg,
        radiusM = p.radiusM,
        innerRadiusM = p.innerRadiusM,
        lengthM = p.lengthM,
        widthM = p.widthM,
        heightM = p.heightM,
      )
    ) {
      is MechanicsResult.Ok -> res.value
      is MechanicsResult.Err -> return errOf(res)
    }
    val iz = r.tensor.matrix[2, 2]
    val kResult = when (val kr = RotationalMechanicsLabEngine.evaluateRadiusOfGyration(iz, p.massKg)) {
      is MechanicsResult.Ok -> kr.value
      is MechanicsResult.Err -> return errOf(kr)
    }
    return MechanicsResult.Ok(
      RotationalLabSnapshot(
        payload = RotationalVisualPayload.InertiaShapeDiagram(
          mode = mode,
          preset = p.preset,
          principalX = r.principalMomentsKgM2.x,
          principalY = r.principalMomentsKgM2.y,
          principalZ = r.principalMomentsKgM2.z,
          radiusM = p.radiusM,
          innerRadiusM = p.innerRadiusM,
          lengthM = p.lengthM,
          widthM = p.widthM,
          radiusOfGyrationM = kResult.radiusOfGyrationM,
          isSpd = r.isStrictlyPositiveDefinite,
        ),
        metrics = listOf(
          LabMetricValue("I_zz (spin)", iz, "kg·m²", isHighlight = mode == MechanicsMode.MOMENT_OF_INERTIA),
          LabMetricValue("Gyration k", kResult.radiusOfGyrationM, "m", isHighlight = mode == MechanicsMode.RADIUS_OF_GYRATION),
          LabMetricValue("I_xx", r.tensor.matrix[0, 0], "kg·m²"),
          LabMetricValue("I_yy", r.tensor.matrix[1, 1], "kg·m²"),
          LabMetricValue("Mass M", p.massKg, "kg"),
        ),
        regimeLabel = if (r.isStrictlyPositiveDefinite) "SPD TENSOR" else "PSD / SINGULAR",
        interpretation = r.geometricAssumption,
        edgeNote = if (!r.isStrictlyPositiveDefinite) r.eulerIntegrationNote else null,
        stageBadgeLabel = p.preset.label,
        origin = r.origin,
      ),
    )
  }

  fun evaluateAngularMomentum(p: AngularMomentumParams): MechanicsResult<RotationalLabSnapshot> {
    if (p.source == AngularMomentumSource.PARTICLE_PAIR) {
      val rad = p.angleDeg * PI / 180.0
      val vx = p.speedMPerS * cos(rad)
      val vy = p.speedMPerS * sin(rad)
      val sys = ParticleSystem(
        listOf(
          ParticleState("p₁", p.massKg, Vec3(p.radiusM, 0.0, 0.0), Vec3(vx, vy, 0.0)),
          ParticleState("p₂", p.massKg, Vec3(-p.radiusM, 0.0, 0.0), Vec3(-vx, -vy, 0.0)),
        ),
      )
      val r = when (val res = RotationalMechanicsLabEngine.evaluateSystemAngularMomentum(sys)) {
        is MechanicsResult.Ok -> res.value
        is MechanicsResult.Err -> return errOf(res)
      }
      return MechanicsResult.Ok(
        RotationalLabSnapshot(
          payload = RotationalVisualPayload.AngularMomentumVectorDiagram(
            isParticleMode = true,
            rX = p.radiusM,
            rY = 0.0,
            vX = vx,
            vY = vy,
            lMag = r.magnitude,
            lZ = r.totalAngularMomentum.z,
            omegaZ = 0.0,
          ),
          metrics = listOf(
            LabMetricValue("L_z total", r.totalAngularMomentum.z, "kg·m²/s", isHighlight = true),
            LabMetricValue("|L|", r.magnitude, "kg·m²/s"),
            LabMetricValue("Each |Lᵢ|", r.particleContributions.first().magnitude(), "kg·m²/s"),
            LabMetricValue("Speed |v|", p.speedMPerS, "m/s"),
          ),
          regimeLabel = "ORBITAL PAIR",
          interpretation = "Neumaier-summed orbital angular momentum L = Σ rᵢ × (mᵢ vᵢ) reinforces along Z for opposite tangential velocities.",
          origin = r.origin,
        ),
      )
    } else {
      val inertia = InertiaTensor.solidCylinder(p.massKg, p.radiusM.coerceAtLeast(0.2), 1.0)
      val state = RigidBodyState(omegaBodyRadPerS = Vec3(0.0, 0.0, p.omegaZRadPerS))
      val lVec = when (val res = RotationalMechanicsLabEngine.evaluateRigidBodyAngularMomentum(state, inertia)) {
        is MechanicsResult.Ok -> res.value
        is MechanicsResult.Err -> return errOf(res)
      }
      return MechanicsResult.Ok(
        RotationalLabSnapshot(
          payload = RotationalVisualPayload.AngularMomentumVectorDiagram(
            isParticleMode = false,
            rX = p.radiusM,
            rY = 0.0,
            vX = 0.0,
            vY = p.omegaZRadPerS * p.radiusM,
            lMag = lVec.magnitude(),
            lZ = lVec.z,
            omegaZ = p.omegaZRadPerS,
          ),
          metrics = listOf(
            LabMetricValue("L_z = I_z ω", lVec.z, "kg·m²/s", isHighlight = true),
            LabMetricValue("I_zz", inertia.matrix[2, 2], "kg·m²"),
            LabMetricValue("ω_z", p.omegaZRadPerS, "rad/s"),
            LabMetricValue("Mass M", p.massKg, "kg"),
          ),
          regimeLabel = "RIGID SPIN",
          interpretation = "World-frame spin angular momentum L = R (I_body ω_body) for a uniform cylinder spinning about its symmetry axis.",
          origin = SolutionOrigin.EXACT_ANALYTICAL,
        ),
      )
    }
  }

  fun evaluateAngularConservation(p: AngularMomentumConservationParams): MechanicsResult<RotationalLabSnapshot> {
    val inertia = InertiaTensor.solidBox(p.massKg, 0.8, 1.5, 2.2)
    val initial = RigidBodyState(
      orientation = Quaternion.IDENTITY,
      omegaBodyRadPerS = Vec3(p.omegaX, p.omegaY, p.omegaZ),
    )
    val r = when (
      val res = RotationalMechanicsLabEngine.evaluateAngularMomentumConservation(
        initialState = initial,
        inertiaBody = inertia,
        durationS = p.durationS,
        outputStepS = p.durationS / 40.0,
        tolerance = 1e-4,
      )
    ) {
      is MechanicsResult.Ok -> res.value
      is MechanicsResult.Err -> return errOf(res)
    }
    val states = r.trajectory.states
    val frac = if (p.durationS > 0.0) (p.tProbeS / p.durationS).coerceIn(0.0, 1.0) else 0.0
    val idx = (frac * (states.size - 1)).toInt().coerceIn(0, states.lastIndex)
    val curState = states[idx]
    val l0 = r.trajectory.initialAngularMomentumWorld
    val curL = curState.angularMomentumWorld(inertia)
    val driftCurve = states.map { s ->
      RotPlotPoint(s.timeS, (s.angularMomentumWorld(inertia) - l0).magnitude())
    }
    val e0 = r.trajectory.initialRotationalEnergyJ
    val eDriftCurve = states.map { s ->
      RotPlotPoint(s.timeS, abs(inertia.rotationalKineticEnergyJ(s.omegaBodyRadPerS) - e0))
    }
    return MechanicsResult.Ok(
      RotationalLabSnapshot(
        payload = RotationalVisualPayload.AngularConservationDiagram(
          lx0 = l0.x,
          ly0 = l0.y,
          lz0 = l0.z,
          lMag0 = l0.magnitude(),
          probeLx = curL.x,
          probeLy = curL.y,
          probeLz = curL.z,
          probeOmegaX = curState.omegaBodyRadPerS.x,
          probeOmegaY = curState.omegaBodyRadPerS.y,
          probeOmegaZ = curState.omegaBodyRadPerS.z,
          driftCurve = driftCurve,
          energyDriftCurve = eDriftCurve,
          isConserved = r.isConservedWithinTolerance,
          probeFrac = frac,
        ),
        metrics = listOf(
          LabMetricValue("|L₀| world", l0.magnitude(), "kg·m²/s", isHighlight = true),
          LabMetricValue("Max |ΔL|", r.trajectory.maxAngularMomentumDrift, "kg·m²/s", precision = 5),
          LabMetricValue("Max |ΔK_rot|", r.trajectory.maxRotationalEnergyDriftJ, "J", precision = 5),
          LabMetricValue("K_rot₀", e0, "J"),
          LabMetricValue("Max |Δq|", r.trajectory.maxQuaternionNormError, "", precision = 6),
        ),
        regimeLabel = if (r.isConservedWithinTolerance) "L CONSERVED" else "DRIFT > TOL",
        interpretation = "Asymmetric rigid body tumbles torque-free (ω precesses in body frame) while world-frame L stays constant.",
        edgeNote = r.scopeNote,
        stageBadgeLabel = "Fixed-COM 3D",
        origin = r.origin,
        tProbeS = curState.timeS,
        tMaxS = p.durationS,
      ),
    )
  }

  fun evaluateRotationalEnergy(p: RotationalEnergyParams): MechanicsResult<RotationalLabSnapshot> {
    val inertiaRes = when (
      val ir = RotationalMechanicsLabEngine.evaluateInertiaPreset(p.preset, p.massKg, p.radiusM)
    ) {
      is MechanicsResult.Ok -> ir.value
      is MechanicsResult.Err -> return errOf(ir)
    }
    val comVel = if (p.includeTranslation) Vec3(p.comSpeedMPerS, 0.0, 0.0) else null
    val r = when (
      val res = RotationalMechanicsLabEngine.evaluateRotationalKineticEnergy(
        inertia = inertiaRes.tensor,
        omegaRadPerS = Vec3(0.0, 0.0, p.omegaRadPerS),
        massKg = if (p.includeTranslation) p.massKg else null,
        comVelocityMPerS = comVel,
      )
    ) {
      is MechanicsResult.Ok -> res.value
      is MechanicsResult.Err -> return errOf(res)
    }
    return MechanicsResult.Ok(
      RotationalLabSnapshot(
        payload = RotationalVisualPayload.RotationalEnergyDiagram(
          kRotJ = r.rotationalKineticEnergyJ,
          kTransJ = r.translationalKineticEnergyJ ?: 0.0,
          kTotalJ = r.totalKineticEnergyJ,
          rotFraction = r.rotationalFraction ?: 1.0,
          omegaRadPerS = p.omegaRadPerS,
          preset = p.preset,
        ),
        metrics = listOf(
          LabMetricValue("K_rot", r.rotationalKineticEnergyJ, "J", isHighlight = true),
          LabMetricValue("K_trans", r.translationalKineticEnergyJ ?: 0.0, "J"),
          LabMetricValue("K_total", r.totalKineticEnergyJ, "J"),
          LabMetricValue("Rot. Share", (r.rotationalFraction ?: 1.0) * 100.0, "%"),
          LabMetricValue("I_zz", inertiaRes.tensor.matrix[2, 2], "kg·m²"),
        ),
        regimeLabel = if (p.includeTranslation) "TRANS + ROT" else "PURE SPIN",
        interpretation = "Rotational kinetic energy K_rot = ½ ωᵀ I ω adds directly to translational energy ½ M v_cm².",
        origin = r.origin,
      ),
    )
  }

  fun evaluateRotationalWorkPower(p: RotationalWorkPowerParams): MechanicsResult<RotationalLabSnapshot> {
    val torqueFn: (Double) -> Double = when (p.mode) {
      RotationalWorkMode.CONSTANT -> { _ -> p.torqueNm }
      RotationalWorkMode.VARIABLE_COS -> { th -> p.torqueNm * cos(th) }
      RotationalWorkMode.VARIABLE_RAMP -> { th -> p.torqueNm * (th / p.deltaThetaRad.coerceAtLeast(0.1)) }
    }
    val wRes = if (p.mode == RotationalWorkMode.CONSTANT) {
      RotationalMechanicsLabEngine.evaluateConstantRotationalWork(
        Vec3(0.0, 0.0, p.torqueNm),
        Vec3(0.0, 0.0, p.deltaThetaRad),
      )
    } else {
      RotationalMechanicsLabEngine.evaluateVariableRotationalWork(0.0, p.deltaThetaRad, torqueFn)
    }
    val w = when (wRes) {
      is MechanicsResult.Ok -> wRes.value
      is MechanicsResult.Err -> return errOf(wRes)
    }
    val instPower = when (
      val pr = RotationalMechanicsLabEngine.evaluateRotationalPower(Vec3(0.0, 0.0, torqueFn(p.deltaThetaRad)), Vec3(0.0, 0.0, p.omegaRadPerS))
    ) {
      is MechanicsResult.Ok -> pr.value
      is MechanicsResult.Err -> return errOf(pr)
    }
    val avgPower = when (val ap = RotationalMechanicsLabEngine.evaluateAverageRotationalPower(w.workJ, p.durationS)) {
      is MechanicsResult.Ok -> ap.value
      is MechanicsResult.Err -> return errOf(ap)
    }
    val curve = (0..40).map { i ->
      val th = p.deltaThetaRad * i / 40.0
      RotPlotPoint(th, torqueFn(th))
    }
    return MechanicsResult.Ok(
      RotationalLabSnapshot(
        payload = RotationalVisualPayload.RotationalWorkPowerDiagram(
          isVariable = w.isVariableTorque,
          torqueCurve = curve,
          deltaThetaRad = p.deltaThetaRad,
          workJ = w.workJ,
          instPowerW = instPower,
          avgPowerW = avgPower,
          omegaRadPerS = p.omegaRadPerS,
        ),
        metrics = listOf(
          LabMetricValue("Work W", w.workJ, "J", isHighlight = true),
          LabMetricValue("P_inst = τ·ω", instPower, "W", isHighlight = true),
          LabMetricValue("P_avg = W/Δt", avgPower, "W"),
          LabMetricValue("Δθ", p.deltaThetaRad, "rad"),
          LabMetricValue("Evals", (w.evaluationCount ?: 1).toDouble(), "", precision = 0),
        ),
        regimeLabel = if (w.isVariableTorque) "∫ τ(θ) dθ" else "CONST τ",
        interpretation = "Signed rotational work integrates torque over angular displacement; instantaneous power is P = τ · ω.",
        origin = w.origin,
      ),
    )
  }

  fun evaluateRollingWithoutSlipping(p: RollingInclineParams): MechanicsResult<RotationalLabSnapshot> {
    val rad = p.angleDeg * PI / 180.0
    val iCom = p.shape.cFactor * p.massKg * p.radiusM * p.radiusM
    val r = when (
      val res = RotationalMechanicsLabEngine.evaluateRollingWithoutSlippingOnIncline(
        massKg = p.massKg,
        radiusM = p.radiusM,
        momentAboutAxisKgM2 = iCom,
        angleRad = rad,
        muStatic = p.muStatic,
        travelDistanceM = p.travelDistanceM,
      )
    ) {
      is MechanicsResult.Ok -> res.value
      is MechanicsResult.Err -> return errOf(res)
    }
    val tTotal = if (r.incline.accelerationMPerS2 > 1e-6) {
      sqrt(2.0 * p.travelDistanceM / r.incline.accelerationMPerS2)
    } else 2.0
    val probe = p.tProbeS.coerceIn(0.0, tTotal)
    val prog = (probe / tTotal).coerceIn(0.0, 1.0)
    return MechanicsResult.Ok(
      RotationalLabSnapshot(
        payload = RotationalVisualPayload.RollingInclineDiagram(
          angleRad = rad,
          radiusM = p.radiusM,
          shapeFactorC = r.incline.shapeFactorC,
          travelDistanceM = p.travelDistanceM,
          progressFrac = prog,
          pureRolling = r.incline.pureRollingMaintained,
          kTransJ = r.translationalKineticEnergyJ,
          kRotJ = r.rotationalKineticEnergyJ,
          potDropJ = r.potentialDropJ,
          frictionN = r.incline.requiredStaticFrictionN,
          maxStaticN = r.incline.maxStaticFrictionN,
        ),
        metrics = listOf(
          LabMetricValue("Accel a", r.incline.accelerationMPerS2, "m/s²", isHighlight = true),
          LabMetricValue("Speed v(s)", r.speedAtDistanceMPerS, "m/s"),
          LabMetricValue("K_trans", r.translationalKineticEnergyJ, "J"),
          LabMetricValue("K_rot", r.rotationalKineticEnergyJ, "J"),
          LabMetricValue("μ_s,min", r.incline.minMuStaticForNoSlip, ""),
          LabMetricValue("E residual", r.energyResidualJ, "J", precision = 4),
        ),
        regimeLabel = if (r.incline.pureRollingMaintained) "PURE ROLLING" else "SLIP THRESHOLD",
        interpretation = "Shape factor c = I/(MR²) determines acceleration a = g sin θ / (1 + c) and static-friction demand.",
        edgeNote = if (!r.incline.pureRollingMaintained) {
          "Available μ_s (${fmt(p.muStatic)}) is below μ_s,min (${fmt(r.incline.minMuStaticForNoSlip)}); switch to M70 to analyze slipping."
        } else null,
        stageBadgeLabel = p.shape.label,
        origin = r.origin,
        tProbeS = probe,
        tMaxS = tTotal,
      ),
    )
  }

  fun evaluateRollingWithSlipping(p: RollingSlipParams): MechanicsResult<RotationalLabSnapshot> {
    val iCom = p.shape.cFactor * p.massKg * p.radiusM * p.radiusM
    return if (p.mode == RollingSlipMode.HORIZONTAL) {
      val r = when (
        val res = RotationalMechanicsLabEngine.evaluateHorizontalRollingWithSlipping(
          massKg = p.massKg,
          radiusM = p.radiusM,
          momentAboutComKgM2 = iCom,
          v0MPerS = p.v0MPerS,
          omega0RadPerS = p.omega0RadPerS,
          muKinetic = p.muKinetic,
          sampleCount = 40,
        )
      ) {
        is MechanicsResult.Ok -> res.value
        is MechanicsResult.Err -> return errOf(res)
      }
      val tMax = r.transition.transitionTimeS.coerceAtLeast(0.5)
      val frac = (p.tProbeS / tMax).coerceIn(0.0, 1.0)
      val idx = (frac * (r.samples.size - 1)).toInt().coerceIn(0, r.samples.lastIndex)
      val act = r.samples[idx]
      MechanicsResult.Ok(
        RotationalLabSnapshot(
          payload = RotationalVisualPayload.RollingSlipDiagram(
            isIncline = false,
            angleRad = 0.0,
            radiusM = p.radiusM,
            isSlipping = true,
            samples = r.samples,
            activeSample = act,
            eLostJ = r.transition.frictionWorkLostJ,
            transitionTimeS = r.transition.transitionTimeS,
          ),
          metrics = listOf(
            LabMetricValue("t_roll", r.transition.transitionTimeS, "s", isHighlight = true),
            LabMetricValue("v_roll", r.transition.pureRollingLinearSpeedMPerS, "m/s"),
            LabMetricValue("v − ωR", act.slipSpeedMPerS, "m/s", isHighlight = true),
            LabMetricValue("E_lost", r.transition.frictionWorkLostJ, "J"),
            LabMetricValue("d_slip", r.transition.distanceDuringSlipM, "m"),
          ),
          regimeLabel = "SLIP → ROLL",
          interpretation = "Kinetic friction decelerates translation and spins up rotation until slip speed v − ωR vanishes.",
          edgeNote = r.assumptionNote,
          stageBadgeLabel = "Horizontal μₖ",
          origin = r.origin,
          tProbeS = act.timeS,
          tMaxS = tMax,
        ),
      )
    } else {
      val rad = p.angleDeg * PI / 180.0
      val r = when (
        val res = RotationalMechanicsLabEngine.evaluateInclineRollingWithSlipping(
          massKg = p.massKg,
          radiusM = p.radiusM,
          momentAboutAxisKgM2 = iCom,
          angleRad = rad,
          muStatic = p.muStatic,
          muKinetic = p.muKinetic,
          durationS = p.durationS,
          sampleCount = 40,
        )
      ) {
        is MechanicsResult.Ok -> res.value
        is MechanicsResult.Err -> return errOf(res)
      }
      val frac = (p.tProbeS / p.durationS).coerceIn(0.0, 1.0)
      val idx = (frac * (r.samples.size - 1)).toInt().coerceIn(0, r.samples.lastIndex)
      val act = r.samples[idx]
      MechanicsResult.Ok(
        RotationalLabSnapshot(
          payload = RotationalVisualPayload.RollingSlipDiagram(
            isIncline = true,
            angleRad = rad,
            radiusM = p.radiusM,
            isSlipping = r.isSlipping,
            samples = r.samples,
            activeSample = act,
            eLostJ = r.frictionEnergyLostJ,
            transitionTimeS = null,
          ),
          metrics = listOf(
            LabMetricValue("Slip v−ωR", act.slipSpeedMPerS, "m/s", isHighlight = true),
            LabMetricValue("E_lost", r.frictionEnergyLostJ, "J"),
            LabMetricValue("Accel a", r.incline.accelerationMPerS2, "m/s²"),
            LabMetricValue("α", r.incline.angularAccelerationRadPerS2, "rad/s²"),
            LabMetricValue("E residual", r.energyResidualJ, "J", precision = 4),
          ),
          regimeLabel = if (r.isSlipping) "SLIPPING" else "NO SLIP",
          interpretation = "Incline rolling from rest under μ_k ≤ μ_s tracks slip distance x − Rθ and kinetic-friction heat loss.",
          edgeNote = r.assumptionNote,
          stageBadgeLabel = "Incline (v₀=0)",
          origin = r.origin,
          tProbeS = act.timeS,
          tMaxS = p.durationS,
        ),
      )
    }
  }

  fun evaluateEquilibrium(p: RotationalEquilibriumParams): MechanicsResult<RotationalLabSnapshot> {
    return if (p.mode == EquilibriumViewMode.BEAM) {
      val r = when (
        val res = RotationalMechanicsLabEngine.evaluateSimplySupportedBeam(
          lengthM = p.beamLengthM,
          pointLoads = listOf(
            p.load1PosM.coerceIn(0.0, p.beamLengthM) to p.load1N,
            p.load2PosM.coerceIn(0.0, p.beamLengthM) to p.load2N,
          ),
        )
      ) {
        is MechanicsResult.Ok -> res.value
        is MechanicsResult.Err -> return errOf(res)
      }
      MechanicsResult.Ok(
        RotationalLabSnapshot(
          payload = RotationalVisualPayload.EquilibriumDiagram(
            isBeam = true,
            beamLengthM = p.beamLengthM,
            leftReactionN = r.leftReactionN,
            rightReactionN = r.rightReactionN,
            load1PosM = p.load1PosM.coerceIn(0.0, p.beamLengthM),
            load1N = p.load1N,
            load2PosM = p.load2PosM.coerceIn(0.0, p.beamLengthM),
            load2N = p.load2N,
            armM = p.torqueArmM,
            leftForceN = p.leftForceN,
            rightForceN = p.rightForceN,
            netForceY = r.forceBalanceResidualN,
            netTorqueZ = r.momentBalanceResidualNm,
            isBalanced = abs(r.forceBalanceResidualN) < 1e-6 && abs(r.momentBalanceResidualNm) < 1e-6,
          ),
          metrics = listOf(
            LabMetricValue("Left R_A", r.leftReactionN, "N", isHighlight = true),
            LabMetricValue("Right R_B", r.rightReactionN, "N", isHighlight = true),
            LabMetricValue("ΣF Residual", r.forceBalanceResidualN, "N", precision = 5),
            LabMetricValue("Στ Residual", r.momentBalanceResidualNm, "N·m", precision = 5),
          ),
          regimeLabel = "STATIC BEAM",
          interpretation = "Support reactions solve ΣF_y = 0 and Στ_A = 0 simultaneously for static beam equilibrium.",
          origin = SolutionOrigin.EXACT_ANALYTICAL,
        ),
      )
    } else {
      val forces = listOf(
        Vec3(-p.torqueArmM, 0.0, 0.0) to Vec3(0.0, -p.leftForceN, 0.0),
        Vec3(p.torqueArmM, 0.0, 0.0) to Vec3(0.0, -p.rightForceN, 0.0),
        Vec3.ZERO to Vec3(0.0, p.leftForceN + p.rightForceN, 0.0),
      )
      val r = when (val res = RotationalMechanicsLabEngine.evaluateStaticEquilibrium3D(Vec3.ZERO, forces, 1e-3, 1e-3)) {
        is MechanicsResult.Ok -> res.value
        is MechanicsResult.Err -> return errOf(res)
      }
      MechanicsResult.Ok(
        RotationalLabSnapshot(
          payload = RotationalVisualPayload.EquilibriumDiagram(
            isBeam = false,
            beamLengthM = 2.0 * p.torqueArmM,
            leftReactionN = p.leftForceN,
            rightReactionN = p.rightForceN,
            load1PosM = 0.0,
            load1N = p.leftForceN,
            load2PosM = 2.0 * p.torqueArmM,
            load2N = p.rightForceN,
            armM = p.torqueArmM,
            leftForceN = p.leftForceN,
            rightForceN = p.rightForceN,
            netForceY = r.netForceN.y,
            netTorqueZ = r.netTorqueAboutPivotNm.z,
            isBalanced = r.isStaticEquilibrium,
          ),
          metrics = listOf(
            LabMetricValue("Στ_z pivot", r.netTorqueAboutPivotNm.z, "N·m", isHighlight = true),
            LabMetricValue("ΣF_y", r.netForceN.y, "N"),
            LabMetricValue("Left Load", p.leftForceN, "N"),
            LabMetricValue("Right Load", p.rightForceN, "N"),
          ),
          regimeLabel = if (r.isStaticEquilibrium) "EQUILIBRIUM" else "UNBALANCED",
          interpretation = "Static equilibrium requires both zero net force and zero net torque about the pivot.",
          origin = SolutionOrigin.EXACT_ANALYTICAL,
        ),
      )
    }
  }

  fun evaluateParallelAxis(p: ParallelAxisParams): MechanicsResult<RotationalLabSnapshot> {
    val base = when (
      val ir = RotationalMechanicsLabEngine.evaluateInertiaPreset(
        preset = p.preset,
        massKg = p.massKg,
        radiusM = p.radiusM,
        lengthM = p.lengthM,
      )
    ) {
      is MechanicsResult.Ok -> ir.value
      is MechanicsResult.Err -> return errOf(ir)
    }
    val offset = Vec3(p.shiftXM, p.shiftYM, 0.0)
    val r = when (val res = RotationalMechanicsLabEngine.evaluateParallelAxisTheorem(base.tensor, p.massKg, offset)) {
      is MechanicsResult.Ok -> res.value
      is MechanicsResult.Err -> return errOf(res)
    }
    val d = offset.magnitude()
    return MechanicsResult.Ok(
      RotationalLabSnapshot(
        payload = RotationalVisualPayload.ParallelAxisDiagram(
          preset = p.preset,
          massKg = p.massKg,
          lengthM = p.lengthM,
          radiusM = p.radiusM,
          shiftXM = p.shiftXM,
          shiftYM = p.shiftYM,
          iComZ = base.tensor.matrix[2, 2],
          iShiftedZ = r.shiftedInertia.matrix[2, 2],
          deltaIz = r.deltaIzzKgM2,
        ),
        metrics = listOf(
          LabMetricValue("I_shifted,z", r.shiftedInertia.matrix[2, 2], "kg·m²", isHighlight = true),
          LabMetricValue("I_com,z", base.tensor.matrix[2, 2], "kg·m²"),
          LabMetricValue("ΔI = M d²", r.deltaIzzKgM2, "kg·m²"),
          LabMetricValue("Offset d", d, "m"),
        ),
        regimeLabel = "STEINER SHIFT",
        interpretation = "Shifting the Z rotation axis by d = ${fmt(d)} m from the COM increases I_zz by M d².",
        edgeNote = r.comOriginAssumption,
        stageBadgeLabel = p.preset.label,
        origin = r.origin,
      ),
    )
  }

  fun evaluatePerpendicularAxis(p: PerpendicularAxisParams): MechanicsResult<RotationalLabSnapshot> {
    val planarPreset = when (p.preset) {
      InertiaShapePreset.THIN_PLATE,
      InertiaShapePreset.THIN_DISK,
      InertiaShapePreset.HOLLOW_CYLINDER_HOOP,
      -> p.preset
      else -> InertiaShapePreset.THIN_DISK
    }
    val base = when (
      val ir = RotationalMechanicsLabEngine.evaluateInertiaPreset(
        preset = planarPreset,
        massKg = p.massKg,
        radiusM = p.radiusM,
        lengthM = p.lengthM,
        widthM = p.widthM,
      )
    ) {
      is MechanicsResult.Ok -> ir.value
      is MechanicsResult.Err -> return errOf(ir)
    }
    val ix = base.tensor.matrix[0, 0]
    val iy = base.tensor.matrix[1, 1]
    val r = when (val res = RotationalMechanicsLabEngine.evaluatePerpendicularAxisTheorem(ix, iy)) {
      is MechanicsResult.Ok -> res.value
      is MechanicsResult.Err -> return errOf(res)
    }
    return MechanicsResult.Ok(
      RotationalLabSnapshot(
        payload = RotationalVisualPayload.PerpendicularAxisDiagram(
          preset = planarPreset,
          ix = r.ixKgM2,
          iy = r.iyKgM2,
          iz = r.izKgM2,
          lengthM = p.lengthM,
          widthM = p.widthM,
          radiusM = p.radiusM,
        ),
        metrics = listOf(
          LabMetricValue("I_z = I_x + I_y", r.izKgM2, "kg·m²", isHighlight = true),
          LabMetricValue("I_x (in-plane)", r.ixKgM2, "kg·m²"),
          LabMetricValue("I_y (in-plane)", r.iyKgM2, "kg·m²"),
        ),
        regimeLabel = "PLANAR LAMINA",
        interpretation = "For zero-thickness lamina in the x–y plane, perpendicular axis moment equals the sum of two orthogonal in-plane moments.",
        edgeNote = r.laminaAssumption,
        stageBadgeLabel = planarPreset.label,
        origin = r.origin,
      ),
    )
  }

  fun evaluateGyroscope(p: GyroscopeParams): MechanicsResult<RotationalLabSnapshot> {
    val r = when (
      val res = RotationalMechanicsLabEngine.evaluateSteadyGyroscopicPrecession(
        spinMomentKgM2 = p.spinInertiaKgM2,
        transverseMomentKgM2 = p.transverseInertiaKgM2,
        spinRateRadPerS = p.spinRateRadPerS,
        torqueMagnitudeNm = p.torqueNm,
      )
    ) {
      is MechanicsResult.Ok -> res.value
      is MechanicsResult.Err -> return errOf(res)
    }
    val az = r.forcedPrecessionRateRadPerS * p.tProbeS
    return MechanicsResult.Ok(
      RotationalLabSnapshot(
        payload = RotationalVisualPayload.GyroscopeDiagram(
          forcedPrecessionRadPerS = r.forcedPrecessionRateRadPerS,
          torqueFreeRateRadPerS = r.torqueFreeBodyPrecessionRateRadPerS,
          spinRateRadPerS = p.spinRateRadPerS,
          torqueNm = p.torqueNm,
          fastSpinRatio = r.fastSpinRatio,
          isFastSpinValid = r.isFastSpinApproximationValid,
          azimuthRad = az,
        ),
        metrics = buildList {
          add(LabMetricValue("Ω_p forced", r.forcedPrecessionRateRadPerS, "rad/s", isHighlight = true))
          add(LabMetricValue("L_spin", r.spinAngularMomentumKgM2PerS, "kg·m²/s"))
          add(LabMetricValue("Spin Energy", r.spinEnergyJ, "J"))
          r.fastSpinRatio?.let { add(LabMetricValue("I_s ω_s² / |τ|", it, "")) }
          r.torqueFreeBodyPrecessionRateRadPerS?.let { add(LabMetricValue("ω_b (free)", it, "rad/s")) }
        },
        regimeLabel = when {
          abs(p.torqueNm) < 1e-6 -> "TORQUE-FREE"
          r.isFastSpinApproximationValid -> "FAST SPIN"
          else -> "WEAK SPIN WARN"
        },
        interpretation = "Perpendicular gravitational torque shifts spin angular momentum L horizontally at steady precession rate Ω_p = τ / (I_s ω_s).",
        edgeNote = r.validityWarning ?: r.scopeNote,
        origin = r.origin,
        tProbeS = p.tProbeS.coerceIn(0.0, p.durationS),
        tMaxS = p.durationS,
      ),
    )
  }

  fun evaluateSymmetricTop(p: SymmetricTopParams): MechanicsResult<RotationalLabSnapshot> {
    val thetaRad = p.initialThetaDeg * PI / 180.0
    val r = when (
      val res = RotationalMechanicsLabEngine.evaluateHeavySymmetricTop(
        massKg = p.massKg,
        pivotToComM = p.pivotToComM,
        transverseInertiaI1KgM2 = p.transverseI1KgM2,
        spinInertiaI3KgM2 = p.spinI3KgM2,
        initialThetaRad = thetaRad,
        initialThetaDotRadPerS = 0.0,
        initialPhiDotRadPerS = p.initialPhiDot,
        initialSpinOmega3RadPerS = p.initialSpinOmega3,
        durationS = p.durationS,
        outputStepS = p.durationS / 60.0,
      )
    ) {
      is MechanicsResult.Ok -> res.value
      is MechanicsResult.Err -> return errOf(res)
    }
    val samples = r.trajectory.samples
    val frac = (p.tProbeS / p.durationS).coerceIn(0.0, 1.0)
    val idx = (frac * (samples.size - 1)).toInt().coerceIn(0, samples.lastIndex)
    val act = samples[idx]
    return MechanicsResult.Ok(
      RotationalLabSnapshot(
        payload = RotationalVisualPayload.SymmetricTopDiagram(
          samples = samples,
          activeSample = act,
          minThetaRad = r.trajectory.minThetaRad,
          maxThetaRad = r.trajectory.maxThetaRad,
          totalDeltaPhiRad = r.trajectory.totalPrecessionDeltaPhiRad,
          maxEnergyDriftJ = r.trajectory.maxEnergyDriftJ,
        ),
        metrics = listOf(
          LabMetricValue("Tilt θ(t)", act.nutationThetaRad * 180.0 / PI, "deg", isHighlight = true),
          LabMetricValue("Precess. Δφ", r.trajectory.totalPrecessionDeltaPhiRad, "rad"),
          LabMetricValue("Nutation Δθ", (r.trajectory.maxThetaRad - r.trajectory.minThetaRad) * 180.0 / PI, "deg"),
          LabMetricValue("Max |ΔE|", r.trajectory.maxEnergyDriftJ, "J", precision = 5),
        ),
        regimeLabel = "PRECESS + NUTATE",
        interpretation = "Heavy symmetric top couples azimuthal precession φ(t) with polar nutation θ(t) between turning angles.",
        edgeNote = "${r.angleConventionNote} ${r.singularityNote}",
        stageBadgeLabel = "θ = 0 upright",
        origin = r.origin,
        tProbeS = act.timeS,
        tMaxS = p.durationS,
      ),
    )
  }

  private fun fmt(v: Double): String = String.format(Locale.US, "%.2f", v)
}
