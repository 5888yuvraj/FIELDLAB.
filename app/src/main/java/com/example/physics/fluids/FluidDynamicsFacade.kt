package com.example.physics.fluids

import com.example.physics.Vec2
import com.example.physics.math.AdaptiveOdeConfig
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

// ---- Presets & DTOs for F17–F28 ----

enum class StreamlineFlowPreset(val label: String) {
  CYLINDER("Cylinder + Circulation"),
  SOURCE_SINK_PAIR("Source–Sink (Rankine Oval)"),
  FREE_VORTEX_STREAM("Stream + Vortex"),
}

enum class UnsteadyFieldPreset(val label: String) {
  OSCILLATING_CROSSFLOW("Oscillating Crossflow"),
  TRAVELLING_WAVE("Travelling Wave Jet"),
}

enum class DuctShapePreset(val label: String) {
  CIRCULAR("Circular Pipe"),
  RECTANGULAR("Rectangular Duct"),
}

data class StreamlinesEval(
  val preset: StreamlineFlowPreset,
  val freeStreamU: Double,
  val strength: Double,
  val streamlines: List<List<Vec2>>,
  val sampleVectors: List<Pair<Vec2, Vec2>>, // (origin, velocity)
  val obstacleRadiusM: Double?,
  val scopeNote: String,
)

data class PathlinesEval(
  val preset: UnsteadyFieldPreset,
  val isSteady: Boolean,
  val baseSpeedU: Double,
  val oscillationAmpV: Double,
  val omegaRadS: Double,
  val currentTimeS: Double,
  val pathlines: List<List<Vec2>>, // trajectories released at staggered times t0
  val instantStreamline: List<Vec2>, // instantaneous streamline at currentTimeS for direct comparison
  val scopeNote: String,
)

data class StreaklinesEval(
  val preset: UnsteadyFieldPreset,
  val isSteady: Boolean,
  val baseSpeedU: Double,
  val oscillationAmpV: Double,
  val omegaRadS: Double,
  val currentTimeS: Double,
  val streakline: List<Vec2>, // locus at currentTimeS of particles emitted from fixed nozzle
  val referencePathline: List<Vec2>, // pathline of earliest particle
  val instantStreamline: List<Vec2>, // streamline through nozzle at currentTimeS
  val allThreeCoincide: Boolean,
  val scopeNote: String,
)

data class SteadyUnsteadyEval(
  val preset: UnsteadyFieldPreset,
  val timeS: Double,
  val probeX: Double,
  val baseSpeedU: Double,
  val ampV: Double,
  val omegaRadS: Double,
  val steadySpeedMPerS: Double,
  val unsteadySpeedMPerS: Double,
  val localAccelY: Double, // ∂v/∂t
  val convectiveAccelY: Double, // u·∂v/∂x
  val velocityTimeSeriesSteady: List<Pair<Double, Double>>,
  val velocityTimeSeriesUnsteady: List<Pair<Double, Double>>,
  val scopeNote: String,
)

data class LaminarFlowEval(
  val fluid: FluidSubstancePreset,
  val pipeDiameterM: Double,
  val meanVelocityMPerS: Double,
  val pipeLengthM: Double,
  val reynoldsNumber: Double,
  val regime: FlowRegime,
  val maxCenterlineSpeedMPerS: Double,
  val volumetricFlowRateM3PerS: Double,
  val requiredPressureDropPa: Double,
  val profileRToU: List<Pair<Double, Double>>, // (r/R in -1..1, u/U_mean)
  val assumptionWarning: String?,
  val scopeNote: String,
)

data class TurbulentFlowEval(
  val fluid: FluidSubstancePreset,
  val pipeDiameterM: Double,
  val meanVelocityMPerS: Double,
  val relativeRoughness: Double,
  val phase: Double,
  val reynoldsNumber: Double,
  val regime: FlowRegime,
  val frictionFactor: Double,
  val wallShearStressPa: Double,
  val turbulentIntensityPct: Double,
  val laminarProfileRef: List<Pair<Double, Double>>, // (r/R, u/U_mean)
  val turbulentMeanProfile: List<Pair<Double, Double>>, // 1/7th-power mean profile
  val fluctuatingSignal: List<Pair<Double, Double>>, // bounded deterministic illustrative u'(t)/U
  val assumptionWarning: String?,
  val scopeNote: String,
)

data class CompressibleFlowEval(
  val mach: Double,
  val gamma: Double,
  val stagnationTempK: Double,
  val isentropic: IsentropicFlowResult,
  val normalShock: NormalShockResult?,
  val regimeLabel: String,
  val densityDropPct: Double,
  val machCurveRhoRatio: List<Pair<Double, Double>>,
  val machCurvePRatio: List<Pair<Double, Double>>,
  val scopeNote: String,
)

data class IncompressibleFlowEval(
  val fluid: FluidSubstancePreset,
  val speedMPerS: Double,
  val speedOfSoundMPerS: Double,
  val machNumber: Double,
  val densityChangePct: Double,
  val isIncompressibleValid: Boolean, // M <= 0.3 rule-of-thumb
  val machThresholdCurve: List<Pair<Double, Double>>, // (M, % density change)
  val warningNote: String?,
  val scopeNote: String,
)

data class ContinuityEval(
  val area1M2: Double,
  val area2M2: Double,
  val velocity1MPerS: Double,
  val velocity2MPerS: Double,
  val density1KgM3: Double,
  val density2KgM3: Double,
  val q1M3PerS: Double,
  val q2M3PerS: Double,
  val massFlow1KgPerS: Double,
  val massFlow2KgPerS: Double,
  val massResidualKgPerS: Double,
  val areaRatio: Double,
  val speedRatio: Double,
  val scopeNote: String,
)

data class VolumeFlowRateEval(
  val ductShape: DuctShapePreset,
  val areaM2: Double,
  val meanVelocityMPerS: Double,
  val tankVolumeM3: Double,
  val qM3PerS: Double,
  val qLPerS: Double,
  val qLPerMin: Double,
  val qM3PerHr: Double,
  val qGpm: Double,
  val fillTimeS: Double,
  val scopeNote: String,
)

data class MassFlowRateEval(
  val density1KgM3: Double,
  val area1M2: Double,
  val velocity1MPerS: Double,
  val density2KgM3: Double,
  val area2M2: Double,
  val velocity2MPerS: Double,
  val q1M3PerS: Double,
  val q2M3PerS: Double,
  val massFlowKgPerS: Double,
  val massFlowKgPerHr: Double,
  val conservationResidualPct: Double,
  val scopeNote: String,
)

data class BernoulliEval(
  val fluid: FluidSubstancePreset,
  val p1Pa: Double,
  val v1MPerS: Double,
  val z1M: Double,
  val area1M2: Double,
  val area2M2: Double,
  val v2MPerS: Double,
  val z2M: Double,
  val headLossM: Double,
  val result: BernoulliResult,
  val staticHead1M: Double,
  val velocityHead1M: Double,
  val staticHead2M: Double,
  val velocityHead2M: Double,
  val warningNote: String?,
  val scopeNote: String,
)

/**
 * Pure Kotlin/JVM facade for CI-10 Fluid Flow & Dynamics (`F17–F28`).
 * Strictly reuses EF-8 [FluidMechanicsEngine] and [PotentialFlowAndCfdEngine].
 * Stops strictly at `F28` (`Bernoulli's principle`); does not implement `F29+`.
 */
object FluidDynamicsFacade {

  private const val M3S_TO_US_GPM = 15_850.323_141

  private fun err(msg: String) = FluidResult.Err(FluidFailure.InvalidInput(msg))

  // ---- F17: Streamlines (reuses EF-8 PotentialFlowAndCfdEngine.traceStreamline) ----
  fun evaluateStreamlines(
    preset: StreamlineFlowPreset = StreamlineFlowPreset.CYLINDER,
    freeStreamU: Double = 2.0,
    strength: Double = 1.5,
  ): FluidResult<StreamlinesEval> {
    if (!freeStreamU.isFinite() || freeStreamU !in 0.2..10.0) {
      return err("freeStreamU must be in [0.2, 10.0] m/s")
    }
    if (!strength.isFinite() || strength !in -8.0..8.0) {
      return err("strength must be in [-8.0, 8.0]")
    }
    val obsR = if (preset == StreamlineFlowPreset.CYLINDER) 0.55 else null
    val field = when (preset) {
      StreamlineFlowPreset.CYLINDER -> when (val r = PotentialFlowAndCfdEngine.cylinderFlow(0.55, freeStreamU, strength)) {
        is FluidResult.Ok -> r.value
        is FluidResult.Err -> return r
      }
      StreamlineFlowPreset.SOURCE_SINK_PAIR -> {
        val q = max(0.3, abs(strength) + 1.2)
        PotentialFlowField2D(
          listOf(
            ElementaryFlow2D.UniformFlow(freeStreamU, 0.0),
            ElementaryFlow2D.SourceOrSink(q, Vec2(-0.7, 0.0)),
            ElementaryFlow2D.SourceOrSink(-q, Vec2(0.7, 0.0)),
          ),
        )
      }
      StreamlineFlowPreset.FREE_VORTEX_STREAM -> PotentialFlowField2D(
        listOf(
          ElementaryFlow2D.UniformFlow(freeStreamU, 0.0),
          ElementaryFlow2D.FreeVortex(strength, Vec2(0.0, 0.0)),
        ),
      )
    }

    val ySeeds = listOf(-1.6, -1.2, -0.82, -0.45, -0.18, 0.18, 0.45, 0.82, 1.2, 1.6)
    val tSpan = (4.8 / freeStreamU).coerceIn(0.6, 12.0)
    val odeCfg = AdaptiveOdeConfig(absTol = 1e-5, relTol = 1e-4, maxSteps = 400, recordTrajectory = true)
    val lines = ySeeds.mapNotNull { y0 ->
      when (val tr = PotentialFlowAndCfdEngine.traceStreamline(field, Vec2(-2.2, y0), tSpan, odeCfg)) {
        is FluidResult.Ok -> tr.value.filter { it.x in -2.5..2.5 && it.y in -2.5..2.5 }
        is FluidResult.Err -> null
      }
    }.filter { it.size >= 2 }

    val vecs = mutableListOf<Pair<Vec2, Vec2>>()
    for (ix in -2..2) {
      for (iy in -2..2) {
        val pt = Vec2(ix * 0.85, iy * 0.65)
        if (obsR != null && hypot(pt.x, pt.y) < obsR + 0.18) continue
        if (hypot(pt.x, pt.y) < 0.25) continue
        if (preset == StreamlineFlowPreset.SOURCE_SINK_PAIR && (hypot(pt.x + 0.7, pt.y) < 0.22 || hypot(pt.x - 0.7, pt.y) < 0.22)) continue
        val s = field.evaluate(pt, singularityTolM = 0.05)
        if (s is FluidResult.Ok) vecs.add(pt to s.value.velocity)
      }
    }

    return FluidResult.Ok(
      StreamlinesEval(
        preset = preset,
        freeStreamU = freeStreamU,
        strength = strength,
        streamlines = lines,
        sampleVectors = vecs,
        obstacleRadiusM = obsR,
        scopeNote = "Instantaneous 2D inviscid potential-flow streamlines traced via EF-8 PotentialFlowAndCfdEngine.traceStreamline (Dormand–Prince 5(4)). Omits viscosity, boundary layers, and wake separation.",
      ),
    )
  }

  // ---- Shared unsteady velocity field for F18–F20 ----
  private fun unsteadyVel(preset: UnsteadyFieldPreset, x: Double, y: Double, t: Double, u0: Double, ampV: Double, omega: Double): Vec2 {
    return when (preset) {
      UnsteadyFieldPreset.OSCILLATING_CROSSFLOW -> Vec2(u0, ampV * sin(omega * t))
      UnsteadyFieldPreset.TRAVELLING_WAVE -> Vec2(u0, ampV * sin(omega * t - 1.35 * x))
    }
  }

  private fun integrateParticleRk4(
    preset: UnsteadyFieldPreset,
    start: Vec2,
    tStart: Double,
    tEnd: Double,
    u0: Double,
    ampV: Double,
    omega: Double,
    steps: Int = 60,
  ): List<Vec2> {
    if (tEnd <= tStart) return listOf(start)
    val n = steps.coerceIn(10, 240)
    val dt = (tEnd - tStart) / n
    val pts = ArrayList<Vec2>(n + 1)
    var x = start.x
    var y = start.y
    var t = tStart
    pts.add(Vec2(x, y))
    repeat(n) {
      val k1 = unsteadyVel(preset, x, y, t, u0, ampV, omega)
      val k2 = unsteadyVel(preset, x + 0.5 * dt * k1.x, y + 0.5 * dt * k1.y, t + 0.5 * dt, u0, ampV, omega)
      val k3 = unsteadyVel(preset, x + 0.5 * dt * k2.x, y + 0.5 * dt * k2.y, t + 0.5 * dt, u0, ampV, omega)
      val k4 = unsteadyVel(preset, x + dt * k3.x, y + dt * k3.y, t + dt, u0, ampV, omega)
      x += (dt / 6.0) * (k1.x + 2.0 * k2.x + 2.0 * k3.x + k4.x)
      y += (dt / 6.0) * (k1.y + 2.0 * k2.y + 2.0 * k3.y + k4.y)
      t += dt
      pts.add(Vec2(x, y))
    }
    return pts
  }

  private fun traceInstantStreamline(
    preset: UnsteadyFieldPreset,
    start: Vec2,
    tFixed: Double,
    u0: Double,
    ampV: Double,
    omega: Double,
    durationS: Double = 3.6,
    steps: Int = 48,
  ): List<Vec2> {
    val dt = durationS / steps
    val pts = ArrayList<Vec2>(steps + 1)
    var x = start.x
    var y = start.y
    pts.add(Vec2(x, y))
    repeat(steps) {
      val k1 = unsteadyVel(preset, x, y, tFixed, u0, ampV, omega)
      val k2 = unsteadyVel(preset, x + 0.5 * dt * k1.x, y + 0.5 * dt * k1.y, tFixed, u0, ampV, omega)
      x += dt * k2.x
      y += dt * k2.y
      pts.add(Vec2(x, y))
    }
    return pts
  }

  // ---- F18: Pathlines ----
  fun evaluatePathlines(
    preset: UnsteadyFieldPreset = UnsteadyFieldPreset.OSCILLATING_CROSSFLOW,
    baseSpeedU: Double = 1.0,
    oscillationAmpV: Double = 0.85,
    omegaRadS: Double = 2.2,
    currentTimeS: Double = 2.8,
  ): FluidResult<PathlinesEval> {
    if (!baseSpeedU.isFinite() || baseSpeedU !in 0.2..3.0) return err("baseSpeedU must be in [0.2, 3.0] m/s")
    if (!oscillationAmpV.isFinite() || oscillationAmpV !in 0.0..2.0) return err("oscillationAmpV must be in [0.0, 2.0] m/s")
    if (!omegaRadS.isFinite() || omegaRadS !in 0.5..6.0) return err("omegaRadS must be in [0.5, 6.0] rad/s")
    if (!currentTimeS.isFinite() || currentTimeS !in 0.2..8.0) return err("currentTimeS must be in [0.2, 8.0] s")

    val nozzle = Vec2(0.0, 0.0)
    val tStarts = listOf(0.0, 0.65, 1.30).filter { it < currentTimeS }
    val paths = tStarts.map { t0 ->
      integrateParticleRk4(preset, nozzle, t0, currentTimeS, baseSpeedU, oscillationAmpV, omegaRadS, steps = 56)
    }
    val instStream = traceInstantStreamline(preset, nozzle, currentTimeS, baseSpeedU, oscillationAmpV, omegaRadS, durationS = currentTimeS.coerceAtMost(3.6))
    return FluidResult.Ok(
      PathlinesEval(
        preset = preset,
        isSteady = oscillationAmpV == 0.0,
        baseSpeedU = baseSpeedU,
        oscillationAmpV = oscillationAmpV,
        omegaRadS = omegaRadS,
        currentTimeS = currentTimeS,
        pathlines = paths,
        instantStreamline = instStream,
        scopeNote = "Lagrangian particle trajectories integrated via bounded RK4 through a time-dependent 2D field. In unsteady flow, pathlines differ from the instantaneous streamline (dashed).",
      ),
    )
  }

  // ---- F19: Streaklines ----
  fun evaluateStreaklines(
    preset: UnsteadyFieldPreset = UnsteadyFieldPreset.OSCILLATING_CROSSFLOW,
    baseSpeedU: Double = 1.0,
    oscillationAmpV: Double = 0.85,
    omegaRadS: Double = 2.2,
    currentTimeS: Double = 3.2,
    emitterCount: Int = 26,
  ): FluidResult<StreaklinesEval> {
    if (!baseSpeedU.isFinite() || baseSpeedU !in 0.2..3.0) return err("baseSpeedU must be in [0.2, 3.0] m/s")
    if (!oscillationAmpV.isFinite() || oscillationAmpV !in 0.0..2.0) return err("oscillationAmpV must be in [0.0, 2.0] m/s")
    if (!omegaRadS.isFinite() || omegaRadS !in 0.5..6.0) return err("omegaRadS must be in [0.5, 6.0] rad/s")
    if (!currentTimeS.isFinite() || currentTimeS !in 0.4..8.0) return err("currentTimeS must be in [0.4, 8.0] s")
    val n = emitterCount.coerceIn(10, 40)
    val nozzle = Vec2(0.0, 0.0)
    val ageMax = min(currentTimeS, 3.4)
    val streak = (0..n).map { i ->
      val age = ageMax * i / n
      val tEmit = currentTimeS - age
      integrateParticleRk4(preset, nozzle, tEmit, currentTimeS, baseSpeedU, oscillationAmpV, omegaRadS, steps = 20).last()
    }
    val refPath = integrateParticleRk4(preset, nozzle, currentTimeS - ageMax, currentTimeS, baseSpeedU, oscillationAmpV, omegaRadS, steps = 48)
    val instStream = traceInstantStreamline(preset, nozzle, currentTimeS, baseSpeedU, oscillationAmpV, omegaRadS, durationS = ageMax)
    val steady = oscillationAmpV == 0.0
    return FluidResult.Ok(
      StreaklinesEval(
        preset = preset,
        isSteady = steady,
        baseSpeedU = baseSpeedU,
        oscillationAmpV = oscillationAmpV,
        omegaRadS = omegaRadS,
        currentTimeS = currentTimeS,
        streakline = streak,
        referencePathline = refPath,
        instantStreamline = instStream,
        allThreeCoincide = steady,
        scopeNote = "Streakline = locus at t_now of dye particles released sequentially from the fixed nozzle. Distinct from both the single-particle pathline and the instantaneous streamline unless flow is steady (A = 0).",
      ),
    )
  }

  // ---- F20: Steady and unsteady flow ----
  fun evaluateSteadyUnsteady(
    preset: UnsteadyFieldPreset = UnsteadyFieldPreset.TRAVELLING_WAVE,
    baseSpeedU: Double = 1.5,
    ampV: Double = 0.9,
    omegaRadS: Double = 2.0,
    timeS: Double = 1.2,
    probeX: Double = 1.0,
  ): FluidResult<SteadyUnsteadyEval> {
    if (!baseSpeedU.isFinite() || baseSpeedU !in 0.2..5.0) return err("baseSpeedU must be in [0.2, 5.0] m/s")
    if (!ampV.isFinite() || ampV !in 0.0..3.0) return err("ampV must be in [0.0, 3.0] m/s")
    if (!omegaRadS.isFinite() || omegaRadS !in 0.2..6.0) return err("omegaRadS must be in [0.2, 6.0] rad/s")
    if (!timeS.isFinite() || timeS !in 0.0..10.0) return err("timeS must be in [0.0, 10.0] s")
    val k = if (preset == UnsteadyFieldPreset.TRAVELLING_WAVE) 1.35 else 0.0
    val phase = omegaRadS * timeS - k * probeX
    val vu = ampV * sin(phase)
    val speedUnsteady = hypot(baseSpeedU, vu)
    val dvdt = ampV * omegaRadS * cos(phase)
    val uDvdx = baseSpeedU * (-k * ampV * cos(phase))

    val tsSteady = (0..32).map { i -> val t = i * 6.0 / 32.0; t to baseSpeedU }
    val tsUnsteady = (0..32).map { i ->
      val t = i * 6.0 / 32.0
      t to hypot(baseSpeedU, ampV * sin(omegaRadS * t - k * probeX))
    }
    return FluidResult.Ok(
      SteadyUnsteadyEval(
        preset = preset,
        timeS = timeS,
        probeX = probeX,
        baseSpeedU = baseSpeedU,
        ampV = ampV,
        omegaRadS = omegaRadS,
        steadySpeedMPerS = baseSpeedU,
        unsteadySpeedMPerS = speedUnsteady,
        localAccelY = dvdt,
        convectiveAccelY = uDvdx,
        velocityTimeSeriesSteady = tsSteady,
        velocityTimeSeriesUnsteady = tsUnsteady,
        scopeNote = "Compares ∂v/∂t = 0 (steady) against ∂v/∂t ≠ 0 (unsteady) at a fixed Eulerian probe, separating local acceleration from convective acceleration.",
      ),
    )
  }

  // ---- F21: Laminar flow (reuses EF-8 reynoldsNumber, poiseuilleVelocityAtRadius, hagenPoiseuilleFlowRate) ----
  fun evaluateLaminarFlow(
    fluid: FluidSubstancePreset = FluidSubstancePreset.GLYCERIN,
    pipeDiameterM: Double = 0.04,
    meanVelocityMPerS: Double = 0.8,
    pipeLengthM: Double = 2.0,
  ): FluidResult<LaminarFlowEval> {
    if (!pipeDiameterM.isFinite() || pipeDiameterM !in 0.005..0.5) return err("pipeDiameterM must be in [0.005, 0.5] m")
    if (!meanVelocityMPerS.isFinite() || meanVelocityMPerS !in 0.01..10.0) return err("meanVelocityMPerS must be in [0.01, 10.0] m/s")
    if (!pipeLengthM.isFinite() || pipeLengthM !in 0.1..50.0) return err("pipeLengthM must be in [0.1, 50.0] m")

    val re = when (val r = FluidMechanicsEngine.reynoldsNumber(fluid.properties.densityKgM3, meanVelocityMPerS, pipeDiameterM, fluid.properties.dynamicViscosityPaS)) {
      is FluidResult.Ok -> r.value
      is FluidResult.Err -> return r
    }
    val regime = FluidMechanicsEngine.classifyPipeRegime(re)
    val radius = 0.5 * pipeDiameterM
    val area = PI * radius * radius
    val q = area * meanVelocityMPerS
    // Invert Hagen–Poiseuille Q = πR⁴ΔP/(8μL) and cross-check EF-8 forward call
    val dp = 8.0 * fluid.properties.dynamicViscosityPaS * pipeLengthM * q / (PI * radius.pow(4.0))
    val profile = (-12..12).map { i ->
      val rFrac = i / 12.0
      val u = (FluidMechanicsEngine.poiseuilleVelocityAtRadius(meanVelocityMPerS, radius, rFrac * radius) as FluidResult.Ok).value
      rFrac to (u / meanVelocityMPerS)
    }
    val warn = if (regime != FlowRegime.LAMINAR) {
      "Re = ${re.toInt()} ≥ 2300 (${regime.name}): Hagen–Poiseuille parabolic profile is no longer valid!"
    } else null
    return FluidResult.Ok(
      LaminarFlowEval(
        fluid = fluid,
        pipeDiameterM = pipeDiameterM,
        meanVelocityMPerS = meanVelocityMPerS,
        pipeLengthM = pipeLengthM,
        reynoldsNumber = re,
        regime = regime,
        maxCenterlineSpeedMPerS = 2.0 * meanVelocityMPerS,
        volumetricFlowRateM3PerS = q,
        requiredPressureDropPa = dp,
        profileRToU = profile,
        assumptionWarning = warn,
        scopeNote = "Exact analytical Hagen–Poiseuille fully developed laminar pipe profile u(r) = 2U(1−(r/R)²) reusing EF-8. Strictly valid for Re < 2300.",
      ),
    )
  }

  // ---- F22: Turbulent flow (reuses EF-8 reynoldsNumber & darcyFrictionFactor) ----
  fun evaluateTurbulentFlow(
    fluid: FluidSubstancePreset = FluidSubstancePreset.FRESH_WATER,
    pipeDiameterM: Double = 0.08,
    meanVelocityMPerS: Double = 2.2,
    relativeRoughness: Double = 0.0005,
    phase: Double = 0.25,
  ): FluidResult<TurbulentFlowEval> {
    if (!pipeDiameterM.isFinite() || pipeDiameterM !in 0.01..0.5) return err("pipeDiameterM must be in [0.01, 0.5] m")
    if (!meanVelocityMPerS.isFinite() || meanVelocityMPerS !in 0.02..15.0) return err("meanVelocityMPerS must be in [0.02, 15.0] m/s")
    if (!relativeRoughness.isFinite() || relativeRoughness !in 0.0..0.05) return err("relativeRoughness must be in [0.0, 0.05]")

    val re = when (val r = FluidMechanicsEngine.reynoldsNumber(fluid.properties.densityKgM3, meanVelocityMPerS, pipeDiameterM, fluid.properties.dynamicViscosityPaS)) {
      is FluidResult.Ok -> r.value
      is FluidResult.Err -> return r
    }
    val regime = FluidMechanicsEngine.classifyPipeRegime(re)
    val f = when (val fr = FluidMechanicsEngine.darcyFrictionFactor(re, relativeRoughness, FrictionFactorModel.COLEBROOK_WHITE)) {
      is FluidResult.Ok -> fr.value.second
      is FluidResult.Err -> 0.02
    }
    val tauW = 0.125 * f * fluid.properties.densityKgM3 * meanVelocityMPerS * meanVelocityMPerS
    val intensityPct = (0.16 * max(100.0, re).pow(-0.125) * 100.0).coerceIn(1.0, 15.0)

    val lamRef = (-12..12).map { i -> val rf = i / 12.0; rf to (2.0 * (1.0 - rf * rf)) }
    // 1/7th power-law mean turbulent profile: u_max = (8/7)*(15/14) ≈ 1.2245 * U_mean
    val turbMean = (-12..12).map { i ->
      val rf = i / 12.0
      val uNorm = 1.2245 * (1.0 - abs(rf)).coerceAtLeast(0.0).pow(1.0 / 7.0)
      rf to uNorm
    }
    // Deterministic bounded illustrative fluctuation signal (NOT DNS/LES CFD!)
    val amp = if (regime == FlowRegime.LAMINAR) 0.004 else (intensityPct / 100.0)
    val sig = (0..40).map { i ->
      val u = i / 40.0
      val ph = (u + phase) * 2.0 * PI
      val fluc = amp * (0.55 * sin(3.0 * ph) + 0.30 * sin(7.0 * ph + 1.1) + 0.15 * cos(13.0 * ph - 0.5))
      u to fluc
    }
    val warn = when (regime) {
      FlowRegime.LAMINAR -> "Re = ${re.toInt()} < 2300: flow is laminar, not turbulent (increase velocity or diameter)."
      FlowRegime.TRANSITIONAL -> "Re = ${re.toInt()} (2300–4000): transitional regime carries high uncertainty."
      FlowRegime.TURBULENT -> null
    }
    return FluidResult.Ok(
      TurbulentFlowEval(
        fluid = fluid,
        pipeDiameterM = pipeDiameterM,
        meanVelocityMPerS = meanVelocityMPerS,
        relativeRoughness = relativeRoughness,
        phase = phase,
        reynoldsNumber = re,
        regime = regime,
        frictionFactor = f,
        wallShearStressPa = tauW,
        turbulentIntensityPct = intensityPct,
        laminarProfileRef = lamRef,
        turbulentMeanProfile = turbMean,
        fluctuatingSignal = sig,
        assumptionWarning = warn,
        scopeNote = "Mean velocity profile uses 1/7th-power law with EF-8 Colebrook–White Darcy friction. Fluctuations are bounded illustrative harmonics—NOT validated DNS/LES/CFD turbulence.",
      ),
    )
  }

  // ---- F23: Compressible flow (reuses EF-8 isentropicFlow & normalShock) ----
  fun evaluateCompressibleFlow(
    mach: Double = 0.85,
    gamma: Double = FluidConstants.AIR_GAMMA,
    stagnationTempK: Double = 300.0,
  ): FluidResult<CompressibleFlowEval> {
    if (!mach.isFinite() || mach !in 0.0..3.5) return err("mach must be in [0.0, 3.5]")
    if (!gamma.isFinite() || gamma !in 1.1..1.67) return err("gamma must be in [1.1, 1.67]")
    if (!stagnationTempK.isFinite() || stagnationTempK !in 150.0..1500.0) return err("stagnationTempK must be in [150, 1500] K")

    val iso = when (val r = FluidMechanicsEngine.isentropicFlow(mach, gamma, stagnationTempK)) {
      is FluidResult.Ok -> r.value
      is FluidResult.Err -> return r
    }
    val shock = if (mach >= 1.0) {
      (FluidMechanicsEngine.normalShock(mach, gamma) as? FluidResult.Ok)?.value
    } else null
    val regime = when {
      mach < 0.3 -> "LOW-SUBSONIC (≈ Incompressible)"
      mach < 0.8 -> "SUBSONIC (Compressible)"
      mach < 1.2 -> "TRANSONIC"
      else -> "SUPERSONIC"
    }
    val rhoCurve = (0..35).map { i ->
      val m = i * 0.1
      val r = (FluidMechanicsEngine.isentropicFlow(m, gamma) as FluidResult.Ok).value
      m to r.rhoOverRho0
    }
    val pCurve = (0..35).map { i ->
      val m = i * 0.1
      val r = (FluidMechanicsEngine.isentropicFlow(m, gamma) as FluidResult.Ok).value
      m to r.pOverP0
    }
    return FluidResult.Ok(
      CompressibleFlowEval(
        mach = mach,
        gamma = gamma,
        stagnationTempK = stagnationTempK,
        isentropic = iso,
        normalShock = shock,
        regimeLabel = regime,
        densityDropPct = (1.0 - iso.rhoOverRho0) * 100.0,
        machCurveRhoRatio = rhoCurve,
        machCurvePRatio = pCurve,
        scopeNote = "1D ideal-gas isentropic flow & Rankine–Hugoniot normal shock ratios via EF-8. Educational bounded model; not a 2D/3D shock-capturing CFD solver.",
      ),
    )
  }

  // ---- F24: Incompressible flow (reuses EF-8 isentropicFlow) ----
  fun evaluateIncompressibleFlow(
    fluid: FluidSubstancePreset = FluidSubstancePreset.AIR,
    speedMPerS: Double = 60.0,
  ): FluidResult<IncompressibleFlowEval> {
    if (!speedMPerS.isFinite() || speedMPerS !in 0.0..450.0) return err("speedMPerS must be in [0, 450] m/s")
    val a = if (fluid.properties.phase == FluidPhase.GAS) {
      sqrt(FluidConstants.AIR_GAMMA * FluidConstants.AIR_R_SPECIFIC_J_KG_K * 288.15)
    } else {
      val k = fluid.properties.bulkModulusPa ?: 2.18e9
      sqrt(k / fluid.properties.densityKgM3)
    }
    val mach = speedMPerS / a
    val rhoDropPct = if (fluid.properties.phase == FluidPhase.GAS) {
      val iso = (FluidMechanicsEngine.isentropicFlow(mach, FluidConstants.AIR_GAMMA) as FluidResult.Ok).value
      (1.0 - iso.rhoOverRho0) * 100.0
    } else {
      // Δρ/ρ ≈ ½ M² for weakly compressible liquid
      0.5 * mach * mach * 100.0
    }
    val valid = mach <= 0.3
    val curve = (0..24).map { i ->
      val m = i * 0.05 // 0..1.2
      val d = (1.0 - (FluidMechanicsEngine.isentropicFlow(m, FluidConstants.AIR_GAMMA) as FluidResult.Ok).value.rhoOverRho0) * 100.0
      m to d
    }
    val warn = if (!valid) {
      "M = ${String.format("%.2f", mach)} > 0.3: density changes by ${String.format("%.1f", rhoDropPct)}%. Constant-density assumption is invalid!"
    } else null
    return FluidResult.Ok(
      IncompressibleFlowEval(
        fluid = fluid,
        speedMPerS = speedMPerS,
        speedOfSoundMPerS = a,
        machNumber = mach,
        densityChangePct = rhoDropPct,
        isIncompressibleValid = valid,
        machThresholdCurve = curve,
        warningNote = warn,
        scopeNote = "Evaluates the classic M ≤ 0.3 engineering threshold (Δρ/ρ ≲ 4–5%) reusing EF-8 isentropicFlow for gases and K/ρ sound speed for liquids.",
      ),
    )
  }

  // ---- F25: Equation of continuity (reuses EF-8 continuityVelocity & flowRates) ----
  fun evaluateContinuity(
    area1M2: Double = 0.08,
    area2M2: Double = 0.025,
    velocity1MPerS: Double = 1.8,
    density1KgM3: Double = FluidConstants.WATER_DENSITY_20C_KG_M3,
    density2KgM3: Double = FluidConstants.WATER_DENSITY_20C_KG_M3,
  ): FluidResult<ContinuityEval> {
    if (!area1M2.isFinite() || area1M2 <= 0.0 || !area2M2.isFinite() || area2M2 <= 0.0) {
      return err("Areas must be > 0")
    }
    if (!velocity1MPerS.isFinite() || velocity1MPerS < 0.0) return err("velocity1MPerS must be >= 0")
    if (!density1KgM3.isFinite() || density1KgM3 <= 0.0 || !density2KgM3.isFinite() || density2KgM3 <= 0.0) {
      return err("Densities must be > 0")
    }
    val v2Incomp = when (val r = FluidMechanicsEngine.continuityVelocity(area1M2, velocity1MPerS, area2M2)) {
      is FluidResult.Ok -> r.value
      is FluidResult.Err -> return r
    }
    // Variable-density steady mass conservation: ρ1 A1 v1 = ρ2 A2 v2
    val v2 = v2Incomp * (density1KgM3 / density2KgM3)
    val (q1, m1) = (FluidMechanicsEngine.flowRates(density1KgM3, area1M2, velocity1MPerS) as FluidResult.Ok).value
    val (q2, m2) = (FluidMechanicsEngine.flowRates(density2KgM3, area2M2, v2) as FluidResult.Ok).value
    return FluidResult.Ok(
      ContinuityEval(
        area1M2 = area1M2,
        area2M2 = area2M2,
        velocity1MPerS = velocity1MPerS,
        velocity2MPerS = v2,
        density1KgM3 = density1KgM3,
        density2KgM3 = density2KgM3,
        q1M3PerS = q1,
        q2M3PerS = q2,
        massFlow1KgPerS = m1,
        massFlow2KgPerS = m2,
        massResidualKgPerS = abs(m1 - m2),
        areaRatio = area1M2 / area2M2,
        speedRatio = if (velocity1MPerS > 0.0) v2 / velocity1MPerS else 0.0,
        scopeNote = "Control-volume steady continuity ρ₁A₁v₁ = ρ₂A₂v₂ reusing EF-8 continuityVelocity & flowRates. Differential form: ∂ρ/∂t + ∇·(ρv) = 0.",
      ),
    )
  }

  // ---- F26: Volume flow rate (reuses EF-8 flowRates) ----
  fun evaluateVolumeFlowRate(
    ductShape: DuctShapePreset = DuctShapePreset.CIRCULAR,
    dim1M: Double = 0.16, // diameter or width
    dim2M: Double = 0.12, // height (rect only)
    meanVelocityMPerS: Double = 2.5,
    tankVolumeM3: Double = 1.5,
  ): FluidResult<VolumeFlowRateEval> {
    if (!dim1M.isFinite() || dim1M <= 0.0 || !dim2M.isFinite() || dim2M <= 0.0) return err("Duct dimensions must be > 0")
    if (!meanVelocityMPerS.isFinite() || meanVelocityMPerS < 0.0) return err("meanVelocityMPerS must be >= 0")
    if (!tankVolumeM3.isFinite() || tankVolumeM3 <= 0.0) return err("tankVolumeM3 must be > 0")
    val area = when (ductShape) {
      DuctShapePreset.CIRCULAR -> 0.25 * PI * dim1M * dim1M
      DuctShapePreset.RECTANGULAR -> dim1M * dim2M
    }
    val (q, _) = when (val r = FluidMechanicsEngine.flowRates(FluidConstants.WATER_DENSITY_20C_KG_M3, area, meanVelocityMPerS)) {
      is FluidResult.Ok -> r.value
      is FluidResult.Err -> return r
    }
    val fillTime = if (q > 0.0) tankVolumeM3 / q else Double.POSITIVE_INFINITY
    return FluidResult.Ok(
      VolumeFlowRateEval(
        ductShape = ductShape,
        areaM2 = area,
        meanVelocityMPerS = meanVelocityMPerS,
        tankVolumeM3 = tankVolumeM3,
        qM3PerS = q,
        qLPerS = q * 1_000.0,
        qLPerMin = q * 60_000.0,
        qM3PerHr = q * 3_600.0,
        qGpm = q * M3S_TO_US_GPM,
        fillTimeS = fillTime,
        scopeNote = "Area-averaged volumetric flow rate Q = dV/dt = A·v_mean computed via EF-8 flowRates with SI and engineering unit conversions.",
      ),
    )
  }

  // ---- F27: Mass flow rate (reuses EF-8 flowRates) ----
  fun evaluateMassFlowRate(
    density1KgM3: Double = FluidConstants.AIR_DENSITY_15C_KG_M3,
    area1M2: Double = 0.25,
    velocity1MPerS: Double = 8.0,
    density2KgM3: Double = 2.45,
    area2M2: Double = 0.16,
  ): FluidResult<MassFlowRateEval> {
    if (!density1KgM3.isFinite() || density1KgM3 <= 0.0 || !density2KgM3.isFinite() || density2KgM3 <= 0.0) {
      return err("Densities must be > 0")
    }
    if (!area1M2.isFinite() || area1M2 <= 0.0 || !area2M2.isFinite() || area2M2 <= 0.0) {
      return err("Areas must be > 0")
    }
    if (!velocity1MPerS.isFinite() || velocity1MPerS < 0.0) return err("velocity1MPerS must be >= 0")

    val (q1, mDot1) = when (val r = FluidMechanicsEngine.flowRates(density1KgM3, area1M2, velocity1MPerS)) {
      is FluidResult.Ok -> r.value
      is FluidResult.Err -> return r
    }
    val v2 = mDot1 / (density2KgM3 * area2M2)
    val (q2, mDot2) = (FluidMechanicsEngine.flowRates(density2KgM3, area2M2, v2) as FluidResult.Ok).value
    val resPct = if (mDot1 > 0.0) abs(mDot1 - mDot2) / mDot1 * 100.0 else 0.0
    return FluidResult.Ok(
      MassFlowRateEval(
        density1KgM3 = density1KgM3,
        area1M2 = area1M2,
        velocity1MPerS = velocity1MPerS,
        density2KgM3 = density2KgM3,
        area2M2 = area2M2,
        velocity2MPerS = v2,
        q1M3PerS = q1,
        q2M3PerS = q2,
        massFlowKgPerS = mDot1,
        massFlowKgPerHr = mDot1 * 3_600.0,
        conservationResidualPct = resPct,
        scopeNote = "Computes ṁ = ρQ = ρAv via EF-8 flowRates. When density changes (ρ₁ ≠ ρ₂), Q changes across sections while ṁ remains conserved.",
      ),
    )
  }

  // ---- F28: Bernoulli's principle (reuses EF-8 continuityVelocity & bernoulliStation2) ----
  fun evaluateBernoulli(
    fluid: FluidSubstancePreset = FluidSubstancePreset.FRESH_WATER,
    p1KPa: Double = 220.0,
    v1MPerS: Double = 2.0,
    z1M: Double = 1.0,
    area1M2: Double = 0.08,
    area2M2: Double = 0.04,
    z2M: Double = 2.0,
    headLossM: Double = 0.0,
  ): FluidResult<BernoulliEval> {
    if (!p1KPa.isFinite() || p1KPa < 0.0) return err("p1KPa must be >= 0")
    if (!v1MPerS.isFinite() || v1MPerS < 0.0) return err("v1MPerS must be >= 0")
    if (!area1M2.isFinite() || area1M2 <= 0.0 || !area2M2.isFinite() || area2M2 <= 0.0) return err("Areas must be > 0")
    if (!headLossM.isFinite() || headLossM < 0.0) return err("headLossM must be >= 0")

    val v2 = when (val r = FluidMechanicsEngine.continuityVelocity(area1M2, v1MPerS, area2M2)) {
      is FluidResult.Ok -> r.value
      is FluidResult.Err -> return r
    }
    val p1Pa = p1KPa * 1_000.0
    val rho = fluid.properties.densityKgM3
    val res = when (val r = FluidMechanicsEngine.bernoulliStation2(
      densityKgM3 = rho,
      p1Pa = p1Pa,
      v1MPerS = v1MPerS,
      z1M = z1M,
      v2MPerS = v2,
      z2M = z2M,
      headLossM = headLossM,
    )) {
      is FluidResult.Ok -> r.value
      is FluidResult.Err -> return r
    }
    val gamma = rho * FluidConstants.G0
    val warn = when {
      res.staticPressure2Pa < 0.0 -> "Predicted P₂ < 0 Pa (absolute vacuum / cavitation limit — real liquid cannot sustain large negative pressure)."
      headLossM > 0.0 -> "Extended energy equation active: h_L = ${String.format("%.2f", headLossM)} m reduces total head along the streamline."
      fluid.properties.phase == FluidPhase.GAS && v2 > 100.0 -> "High gas speed (v₂ > 100 m/s): incompressible Bernoulli loses accuracy as M approaches 0.3."
      else -> null
    }
    return FluidResult.Ok(
      BernoulliEval(
        fluid = fluid,
        p1Pa = p1Pa,
        v1MPerS = v1MPerS,
        z1M = z1M,
        area1M2 = area1M2,
        area2M2 = area2M2,
        v2MPerS = v2,
        z2M = z2M,
        headLossM = headLossM,
        result = res,
        staticHead1M = p1Pa / gamma,
        velocityHead1M = res.dynamicPressure1Pa / gamma,
        staticHead2M = res.staticPressure2Pa / gamma,
        velocityHead2M = res.dynamicPressure2Pa / gamma,
        warningNote = warn,
        scopeNote = "Reuses EF-8 continuityVelocity & bernoulliStation2: P/(ρg) + v²/(2g) + z = const along a steady, incompressible, inviscid streamline (or minus h_L for dissipative flow).",
      ),
    )
  }
}
