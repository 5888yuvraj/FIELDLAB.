package com.example.physics.mechanics

import com.example.physics.math.AdaptiveOdeConfig
import com.example.physics.math.AdaptiveOdeSolver
import com.example.physics.math.AnalysisResult
import com.example.physics.math.ExplicitRkMethod
import com.example.physics.math.ExplicitRungeKutta
import com.example.physics.math.OdeStepConfig
import com.example.physics.math.OdeSystem
import com.example.physics.math.Vec3
import kotlin.math.abs

/** Integrator selection for [MechanicsSimulator]. */
enum class MechanicsIntegrator {
  /** Adaptive Dormand–Prince 5(4) — recommended default for smooth or variable-scale force models. */
  ADAPTIVE_DOPRI5,

  /** Fixed-step classical 4th-order Runge–Kutta — uniform output sampling for smooth non-stiff systems. */
  FIXED_RK4,
}

/** Optional zero-crossing event monitor (e.g., ground contact `r.y == 0` or wall collision). */
data class SimulationEventSpec(
  val label: String,
  val eventFunction: (tS: Double, posM: Vec3, velMPerS: Vec3) -> Double,
  val stopOnTrigger: Boolean = true,
)

/** Triggered event timestamp and refined state (located via bisection). */
data class TriggeredEvent(
  val label: String,
  val timeS: Double,
  val state: ParticleState,
)

/** Full trajectory and conservation diagnostics returned by [MechanicsSimulator.simulate]. */
data class MechanicsSimulationResult(
  val states: List<ParticleState>,
  val origin: SolutionOrigin,
  val integratorUsed: MechanicsIntegrator,
  val initialEnergyJ: Double?,
  val finalEnergyJ: Double?,
  val maxAbsEnergyDriftJ: Double?,
  val initialMomentumKgMPerS: Vec3,
  val finalMomentumKgMPerS: Vec3,
  val maxAbsMomentumDriftKgMPerS: Double,
  val triggeredEvent: TriggeredEvent?,
  val rejectedSteps: Int,
  val warning: String?,
)

/**
 * Reusable force-model-driven 3D particle simulator built directly on top of FIELDLAB's existing
 * [AdaptiveOdeSolver] and [ExplicitRungeKutta] infrastructure.
 *
 * Diagnostics & safeguards:
 * - Tracks energy drift whenever [potentialEnergyAt] is provided (for conservative force models).
 * - Tracks linear-momentum drift for closed/force-free verification.
 * - Optional bisection event refinement for contact/crossing detection (`stopOnTrigger = true`).
 * - Flags excessive adaptive step rejections as a likely stiffness or discontinuity warning rather
 *   than silently hiding numerical distress.
 */
object MechanicsSimulator {
  fun simulate(
    initialState: ParticleState,
    durationS: Double,
    outputStepS: Double,
    forceModel: (tS: Double, posM: Vec3, velMPerS: Vec3) -> Vec3,
    potentialEnergyAt: ((posM: Vec3) -> Double)? = null,
    integrator: MechanicsIntegrator = MechanicsIntegrator.ADAPTIVE_DOPRI5,
    absTol: Double = 1e-10,
    relTol: Double = 1e-9,
    event: SimulationEventSpec? = null,
  ): MechanicsResult<MechanicsSimulationResult> {
    if (!durationS.isFinite() || durationS <= 0.0 || !outputStepS.isFinite() || outputStepS <= 0.0) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("durationS and outputStepS must be finite and > 0"))
    }
    val m = initialState.massKg
    val sys = OdeSystem { t, y, out ->
      val r = Vec3(y[0], y[1], y[2])
      val v = Vec3(y[3], y[4], y[5])
      val f = forceModel(t, r, v)
      out[0] = v.x
      out[1] = v.y
      out[2] = v.z
      out[3] = f.x / m
      out[4] = f.y / m
      out[5] = f.z / m
    }

    val t0 = initialState.timeS
    val tEnd = t0 + durationS
    var curT = t0
    var curY = doubleArrayOf(
      initialState.positionM.x, initialState.positionM.y, initialState.positionM.z,
      initialState.velocityMPerS.x, initialState.velocityMPerS.y, initialState.velocityMPerS.z,
    )

    val states = ArrayList<ParticleState>()
    states.add(initialState)

    val p0 = initialState.momentumKgMPerS
    var maxPDrift = 0.0
    val e0 = potentialEnergyAt?.let { initialState.kineticEnergyJ + it(initialState.positionM) }
    var maxEDrift = if (e0 != null) 0.0 else null
    var rejectedTotal = 0
    var triggered: TriggeredEvent? = null

    val adaptiveCfg = AdaptiveOdeConfig(absTol = absTol, relTol = relTol, recordTrajectory = false)

    fun toParticleState(t: Double, y: DoubleArray): ParticleState = ParticleState(
      id = initialState.id,
      massKg = m,
      positionM = Vec3(y[0], y[1], y[2]),
      velocityMPerS = Vec3(y[3], y[4], y[5]),
      timeS = t,
    )

    fun integrateSegment(fromT: Double, fromY: DoubleArray, toT: Double): MechanicsResult<Pair<DoubleArray, Int>> {
      return when (integrator) {
        MechanicsIntegrator.ADAPTIVE_DOPRI5 -> when (val r = AdaptiveOdeSolver.solve(sys, fromT, fromY, toT, adaptiveCfg)) {
          is AnalysisResult.Ok -> MechanicsResult.Ok(Pair(r.value.finalState.copyValues(), r.value.stats.rejectedSteps))
          is AnalysisResult.Err -> MechanicsResult.Err(MechanicsFailure.NumericalFailure("Adaptive ODE failed: ${r.failure}"))
        }
        MechanicsIntegrator.FIXED_RK4 -> when (val r = ExplicitRungeKutta.solve(sys, fromT, fromY, toT, ExplicitRkMethod.RK4, OdeStepConfig(stepCount = 4, recordTrajectory = false))) {
          is AnalysisResult.Ok -> MechanicsResult.Ok(Pair(r.value.finalState.copyValues(), 0))
          is AnalysisResult.Err -> MechanicsResult.Err(MechanicsFailure.NumericalFailure("RK4 failed: ${r.failure}"))
        }
      }
    }

    var prevEventVal = event?.eventFunction?.invoke(curT, initialState.positionM, initialState.velocityMPerS)

    while (curT < tEnd - 1e-14 * durationS) {
      val nextT = minOf(tEnd, curT + outputStepS)
      val (nextY, rej) = when (val seg = integrateSegment(curT, curY, nextT)) {
        is MechanicsResult.Ok -> seg.value
        is MechanicsResult.Err -> return seg
      }
      rejectedTotal += rej
      val nextState = toParticleState(nextT, nextY)

      if (event != null && prevEventVal != null) {
        val nextEventVal = event.eventFunction(nextT, nextState.positionM, nextState.velocityMPerS)
        if (!nextEventVal.isFinite()) {
          return MechanicsResult.Err(MechanicsFailure.NonFiniteOutput("Event function '${event.label}' returned non-finite value"))
        }
        if (prevEventVal != 0.0 && (prevEventVal > 0.0) != (nextEventVal > 0.0)) {
          // Refine event crossing via bisection
          var loT = curT; var hiT = nextT
          var hiY = nextY
          repeat(40) {
            val midT = 0.5 * (loT + hiT)
            val mPair = when (val s = integrateSegment(curT, curY, midT)) {
              is MechanicsResult.Ok -> s.value
              is MechanicsResult.Err -> return s
            }
            val mState = toParticleState(midT, mPair.first)
            val mVal = event.eventFunction(midT, mState.positionM, mState.velocityMPerS)
            if ((prevEventVal > 0.0) == (mVal > 0.0)) {
              loT = midT
            } else {
              hiT = midT
              hiY = mPair.first
            }
          }
          val evState = toParticleState(hiT, hiY)
          triggered = TriggeredEvent(event.label, hiT, evState)
          states.add(evState)
          maxPDrift = maxOf(maxPDrift, (evState.momentumKgMPerS - p0).magnitude())
          if (e0 != null) {
            val eCur = evState.kineticEnergyJ + potentialEnergyAt(evState.positionM)
            maxEDrift = maxOf(maxEDrift ?: 0.0, abs(eCur - e0))
          }
          if (event.stopOnTrigger) break
          prevEventVal = nextEventVal
          curT = nextT
          curY = nextY
          continue
        }
        prevEventVal = nextEventVal
      }

      states.add(nextState)
      maxPDrift = maxOf(maxPDrift, (nextState.momentumKgMPerS - p0).magnitude())
      if (e0 != null) {
        val eCur = nextState.kineticEnergyJ + potentialEnergyAt(nextState.positionM)
        maxEDrift = maxOf(maxEDrift ?: 0.0, abs(eCur - e0))
      }
      curT = nextT
      curY = nextY
    }

    val lastState = states.last()
    val eFinal = potentialEnergyAt?.let { lastState.kineticEnergyJ + it(lastState.positionM) }
    val warn = if (rejectedTotal > 200) {
      "High adaptive step rejections ($rejectedTotal): force model may be stiff or discontinuous; consider reducing step size or checking discontinuities"
    } else null

    return MechanicsResult.Ok(
      MechanicsSimulationResult(
        states = states,
        origin = SolutionOrigin.NUMERICAL_APPROXIMATION,
        integratorUsed = integrator,
        initialEnergyJ = e0,
        finalEnergyJ = eFinal,
        maxAbsEnergyDriftJ = maxEDrift,
        initialMomentumKgMPerS = p0,
        finalMomentumKgMPerS = lastState.momentumKgMPerS,
        maxAbsMomentumDriftKgMPerS = maxPDrift,
        triggeredEvent = triggered,
        rejectedSteps = rejectedTotal,
        warning = warn,
      ),
    )
  }
}
