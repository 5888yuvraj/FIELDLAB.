package com.example.physics.fluids

import com.example.physics.Vec2
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

// ---- Presets & DTOs for F49 & F60–F68 ----

enum class FlowFieldPreset(val label: String) {
  FREE_VORTEX("Free Vortex (Irrotational)"),
  SOLID_BODY_ROTATION("Solid-Body Rotation"),
  UNIFORM_SHEAR("Simple Shear Flow"),
  UNIFORM_STREAM("Uniform Stream"),
}

enum class PotentialPreset(val label: String) {
  UNIFORM_PLUS_SOURCE("Rankine Half-Body"),
  CYLINDER_FLOW("Cylinder (Uniform + Doublet)"),
  LIFTING_CYLINDER("Lifting Cylinder (+ Γ)"),
  SOURCE_SINK_PAIR("Source–Sink Pair"),
}

data class TurbulenceVorticesEval(
  val reynoldsNumber: Double,
  val vortexCirculation: Double,
  val coreRadiusM: Double,
  val fluctuationIntensityPct: Double,
  val phase: Double,
  val swirlVectors: List<Triple<Double, Double, Pair<Double, Double>>>, // (x, y, (u, v))
  val fluctuationSeries: List<Pair<Double, Double>>, // (t, u'/U)
  val isTurbulentRegime: Boolean,
  val warningNote: String?,
  val scopeNote: String,
)

data class VorticityEval(
  val fieldPreset: FlowFieldPreset,
  val strength: Double,
  val probeX: Double,
  val probeY: Double,
  val omegaZ: Double, // s⁻¹
  val exactOmegaZ: Double,
  val isIrrotational: Boolean,
  val gridVectors: List<Triple<Double, Double, Pair<Double, Double>>>,
  val scopeNote: String,
)

data class CirculationEval(
  val fieldPreset: FlowFieldPreset,
  val strength: Double,
  val contourRadiusM: Double,
  val circulationCcw: Double,
  val expectedStokesGamma: Double,
  val stokesDifference: Double,
  val isSingularCoreEnclosed: Boolean,
  val contourVectors: List<Triple<Double, Double, Pair<Double, Double>>>,
  val scopeNote: String,
)

data class RotationalComparisonEval(
  val strength: Double,
  val probeRadiusM: Double,
  val freeVortexOmegaZ: Double,
  val freeVortexGamma: Double,
  val solidBodyOmegaZ: Double,
  val solidBodyGamma: Double,
  val freeRadialSpeedCurve: List<Pair<Double, Double>>, // (r, v_θ)
  val solidRadialSpeedCurve: List<Pair<Double, Double>>, // (r, v_θ)
  val scopeNote: String,
)

data class PotentialFlowEval(
  val preset: PotentialPreset,
  val freeStreamU: Double,
  val strength: Double,
  val stagnationPoints: List<Vec2>,
  val samplePoint: Vec2,
  val samplePhi: Double,
  val samplePsi: Double,
  val sampleSpeed: Double,
  val streamlines: List<List<Vec2>>,
  val scopeNote: String,
)

data class LiftDragEval(
  val densityKgM3: Double,
  val speedMPerS: Double,
  val refAreaM2: Double,
  val cl: Double,
  val cd: Double,
  val dynamicPressurePa: Double,
  val liftForceN: Double,
  val dragForceN: Double,
  val resultantForceN: Double,
  val lOverD: Double?,
  val scopeNote: String,
)

data class MagnusEval(
  val fluid: FluidSubstancePreset,
  val radiusM: Double,
  val freeStreamU: Double,
  val spinRpm: Double,
  val circulationCwM2PerS: Double,
  val liftPerUnitSpanNPerM: Double,
  val idealCylinderLiftN: Double,
  val deflectionDirection: String,
  val streamlines: List<List<Vec2>>,
  val scopeNote: String,
)

data class AerofoilEval(
  val alphaDeg: Double,
  val speedMPerS: Double,
  val wingAreaM2: Double,
  val aspectRatio: Double,
  val cl: Double,
  val cdParasitic: Double,
  val cdInduced: Double,
  val cdTotal: Double,
  val liftForceN: Double,
  val dragForceN: Double,
  val lOverD: Double,
  val isStalled: Boolean,
  val polarCurveAlphaToCl: List<Pair<Double, Double>>,
  val polarCurveAlphaToCd: List<Pair<Double, Double>>,
  val warningNote: String?,
  val scopeNote: String,
)

data class NormalShockEval(
  val m1: Double,
  val gamma: Double,
  val m2: Double,
  val p2OverP1: Double,
  val rho2OverRho1: Double,
  val t2OverT1: Double,
  val p02OverP01: Double,
  val entropyJumpOverR: Double, // Δs / R = -ln(p02/p01) >= 0
  val curveM1ToP2P1: List<Pair<Double, Double>>,
  val scopeNote: String,
)

data class SupersonicFlowEval(
  val mach: Double,
  val gamma: Double,
  val stagnationTempK: Double,
  val speedOfSoundMPerS: Double,
  val flowSpeedMPerS: Double,
  val machAngleDeg: Double?, // null for M < 1
  val pOverP0: Double,
  val tOverT0: Double,
  val rhoOverRho0: Double,
  val areaOverAStar: Double,
  val isSupersonic: Boolean,
  val machCurveToAngleDeg: List<Pair<Double, Double>>,
  val scopeNote: String,
)

/**
 * Pure Kotlin/JVM facade for CI-12 **`F49`** and **`F60–F68`** (`F-E: Advanced fluid mechanics`).
 * Directly reuses EF-8 [PotentialFlowAndCfdEngine] and [FluidMechanicsEngine].
 * Stops strictly after `F68` (`Supersonic flow`).
 */
object FluidAdvancedFacade {

  private fun err(msg: String) = FluidResult.Err(FluidFailure.InvalidInput(msg))

  // ---- F49: Turbulence and vortices (illustrative coherent eddy + bounded fluctuations, NOT DNS/LES) ----
  fun evaluateTurbulenceVortices(
    reynoldsNumber: Double = 6_500.0,
    vortexCirculation: Double = 3.0,
    coreRadiusM: Double = 0.25,
    phase: Double = 0.25,
  ): FluidResult<TurbulenceVorticesEval> {
    if (!reynoldsNumber.isFinite() || reynoldsNumber !in 50.0..200_000.0) return err("reynoldsNumber must be in [50, 200000]")
    if (!vortexCirculation.isFinite() || vortexCirculation !in -8.0..8.0) return err("vortexCirculation must be in [-8, 8] m²/s")
    if (!coreRadiusM.isFinite() || coreRadiusM !in 0.08..0.8) return err("coreRadiusM must be in [0.08, 0.8] m")

    val isTurb = reynoldsNumber >= 2_300.0
    val intensity = if (isTurb) (0.04 + 0.14 * ((reynoldsNumber - 2_300.0) / 50_000.0).coerceIn(0.0, 1.0)) else 0.0
    // Rankine vortex core + illustrative coherent eddy pair & bounded harmonic fluctuations
    val vectors = ArrayList<Triple<Double, Double, Pair<Double, Double>>>(81)
    for (ix in -4..4) {
      for (iy in -4..4) {
        val x = ix * 0.22
        val y = iy * 0.22
        val r = hypot(x, y)
        val vTheta = if (r < coreRadiusM) {
          (vortexCirculation / (2.0 * PI * coreRadiusM * coreRadiusM)) * r
        } else {
          vortexCirculation / (2.0 * PI * max(1e-6, r))
        }
        val baseU = if (r > 1e-6) -vTheta * (y / r) else 0.0
        val baseV = if (r > 1e-6) vTheta * (x / r) else 0.0
        val flucU = intensity * 1.4 * sin(3.7 * x + 2.9 * y + phase * 2.0 * PI)
        val flucV = intensity * 1.4 * cos(2.5 * x - 4.1 * y + phase * 2.0 * PI)
        vectors.add(Triple(x, y, (baseU + flucU) to (baseV + flucV)))
      }
    }
    val series = (0..32).map { i ->
      val t = i / 32.0
      val s = intensity * (0.55 * sin(2.0 * PI * (3.0 * t + phase)) + 0.30 * sin(2.0 * PI * (7.0 * t - 2.0 * phase)) + 0.15 * cos(2.0 * PI * (13.0 * t + phase)))
      t to s
    }
    val warn = if (isTurb) {
      "Illustrative coherent-eddy + bounded fluctuation model only — NOT a validated DNS/LES/RANS turbulence solver."
    } else null
    return FluidResult.Ok(
      TurbulenceVorticesEval(
        reynoldsNumber = reynoldsNumber,
        vortexCirculation = vortexCirculation,
        coreRadiusM = coreRadiusM,
        fluctuationIntensityPct = intensity * 100.0,
        phase = phase,
        swirlVectors = vectors,
        fluctuationSeries = series,
        isTurbulentRegime = isTurb,
        warningNote = warn,
        scopeNote = "Distinguishes smooth laminar Rankine vortex (Re < 2300) from illustrative turbulent coherent structures with bounded harmonic velocity fluctuations (non-CFD).",
      ),
    )
  }

  private fun velocityOf(preset: FlowFieldPreset, strength: Double, x: Double, y: Double): Vec2 = when (preset) {
    FlowFieldPreset.FREE_VORTEX -> {
      val r2 = max(0.015, x * x + y * y)
      val k = strength / (2.0 * PI)
      Vec2(-k * y / r2, k * x / r2)
    }
    FlowFieldPreset.SOLID_BODY_ROTATION -> Vec2(-strength * y, strength * x)
    FlowFieldPreset.UNIFORM_SHEAR -> Vec2(strength * y, 0.0)
    FlowFieldPreset.UNIFORM_STREAM -> Vec2(strength, 0.0)
  }

  // ---- F60: Vorticity (ω_z = ∂v/∂x − ∂u/∂y, reusing EF-8 for potential fields) ----
  fun evaluateVorticity(
    preset: FlowFieldPreset = FlowFieldPreset.SOLID_BODY_ROTATION,
    strength: Double = 2.0,
    probeX: Double = 0.5,
    probeY: Double = 0.25,
  ): FluidResult<VorticityEval> {
    if (!strength.isFinite() || strength !in -5.0..5.0) return err("strength must be in [-5, 5]")
    val h = 1e-4
    val omegaZ = if (preset == FlowFieldPreset.FREE_VORTEX || preset == FlowFieldPreset.UNIFORM_STREAM) {
      val field = if (preset == FlowFieldPreset.FREE_VORTEX) {
        PotentialFlowField2D(listOf(ElementaryFlow2D.FreeVortex(strength)))
      } else {
        PotentialFlowField2D(listOf(ElementaryFlow2D.UniformFlow(strength, 0.0)))
      }
      val r = PotentialFlowAndCfdEngine.estimateVorticityZ(field, Vec2(probeX.coerceAtLeast(0.15), probeY), stepM = 1e-5)
      (r as? FluidResult.Ok)?.value ?: 0.0
    } else {
      val dvdx = (velocityOf(preset, strength, probeX + h, probeY).y - velocityOf(preset, strength, probeX - h, probeY).y) / (2.0 * h)
      val dudy = (velocityOf(preset, strength, probeX, probeY + h).x - velocityOf(preset, strength, probeX, probeY - h).x) / (2.0 * h)
      dvdx - dudy
    }
    val exact = when (preset) {
      FlowFieldPreset.FREE_VORTEX -> 0.0 // outside core
      FlowFieldPreset.UNIFORM_STREAM -> 0.0
      FlowFieldPreset.SOLID_BODY_ROTATION -> 2.0 * strength
      FlowFieldPreset.UNIFORM_SHEAR -> -strength
    }
    val grid = ArrayList<Triple<Double, Double, Pair<Double, Double>>>(49)
    for (ix in -3..3) for (iy in -3..3) {
      val x = ix * 0.30; val y = iy * 0.30
      val v = velocityOf(preset, strength, x, y)
      grid.add(Triple(x, y, v.x to v.y))
    }
    return FluidResult.Ok(
      VorticityEval(
        fieldPreset = preset,
        strength = strength,
        probeX = probeX,
        probeY = probeY,
        omegaZ = omegaZ,
        exactOmegaZ = exact,
        isIrrotational = abs(exact) < 1e-9,
        gridVectors = grid,
        scopeNote = "2D vorticity ω_z = ∂v/∂x − ∂u/∂y (reuses EF-8 estimateVorticityZ for potential fields). Solid-body ω_z = 2Ω; simple shear ω_z = −S; free vortex ω_z = 0 outside singular core.",
      ),
    )
  }

  // ---- F61: Circulation (reuses EF-8 circulationAroundCircle for potential fields) ----
  fun evaluateCirculation(
    preset: FlowFieldPreset = FlowFieldPreset.FREE_VORTEX,
    strength: Double = 3.0,
    contourRadiusM: Double = 0.7,
  ): FluidResult<CirculationEval> {
    if (!strength.isFinite() || strength !in -8.0..8.0) return err("strength must be in [-8, 8]")
    if (!contourRadiusM.isFinite() || contourRadiusM !in 0.15..1.5) return err("contourRadiusM must be in [0.15, 1.5] m")

    val gamma = if (preset == FlowFieldPreset.FREE_VORTEX || preset == FlowFieldPreset.UNIFORM_STREAM) {
      val field = if (preset == FlowFieldPreset.FREE_VORTEX) {
        PotentialFlowField2D(listOf(ElementaryFlow2D.FreeVortex(strength)))
      } else {
        PotentialFlowField2D(listOf(ElementaryFlow2D.UniformFlow(strength, 0.0)))
      }
      when (val r = PotentialFlowAndCfdEngine.circulationAroundCircle(field, Vec2(0.0, 0.0), contourRadiusM)) {
        is FluidResult.Ok -> r.value
        is FluidResult.Err -> return r
      }
    } else {
      val n = 240
      val dTheta = 2.0 * PI / n
      var sum = 0.0
      for (i in 0 until n) {
        val th = i * dTheta
        val px = contourRadiusM * cos(th)
        val py = contourRadiusM * sin(th)
        val v = velocityOf(preset, strength, px, py)
        sum += (-v.x * sin(th) + v.y * cos(th)) * contourRadiusM * dTheta
      }
      sum
    }
    val expected = when (preset) {
      FlowFieldPreset.FREE_VORTEX -> strength
      FlowFieldPreset.SOLID_BODY_ROTATION -> 2.0 * strength * PI * contourRadiusM * contourRadiusM
      FlowFieldPreset.UNIFORM_SHEAR -> -strength * PI * contourRadiusM * contourRadiusM
      FlowFieldPreset.UNIFORM_STREAM -> 0.0
    }
    val contourVecs = (0 until 16).map { i ->
      val th = 2.0 * PI * i / 16.0
      val px = contourRadiusM * cos(th); val py = contourRadiusM * sin(th)
      val v = velocityOf(preset, strength, px, py)
      Triple(px, py, v.x to v.y)
    }
    return FluidResult.Ok(
      CirculationEval(
        fieldPreset = preset,
        strength = strength,
        contourRadiusM = contourRadiusM,
        circulationCcw = gamma,
        expectedStokesGamma = expected,
        stokesDifference = abs(gamma - expected),
        isSingularCoreEnclosed = preset == FlowFieldPreset.FREE_VORTEX,
        contourVectors = contourVecs,
        scopeNote = "Counter-clockwise line integral Γ = ∮ u·ds (reuses EF-8 adaptive Simpson quadrature). Matches Stokes' theorem ∬ ω_z dA; free vortex encloses singular core so Γ = strength despite ω_z = 0 outside.",
      ),
    )
  }

  // ---- F62: Irrotational and rotational flow ----
  fun evaluateRotationalComparison(
    strength: Double = 2.5,
    probeRadiusM: Double = 0.6,
  ): FluidResult<RotationalComparisonEval> {
    if (!strength.isFinite() || strength !in 0.2..6.0) return err("strength must be in [0.2, 6.0]")
    if (!probeRadiusM.isFinite() || probeRadiusM !in 0.15..1.5) return err("probeRadiusM must be in [0.15, 1.5] m")
    val free = evaluateVorticity(FlowFieldPreset.FREE_VORTEX, strength, probeRadiusM, 0.0)
    val freeC = evaluateCirculation(FlowFieldPreset.FREE_VORTEX, strength, probeRadiusM)
    val solid = evaluateVorticity(FlowFieldPreset.SOLID_BODY_ROTATION, strength, probeRadiusM, 0.0)
    val solidC = evaluateCirculation(FlowFieldPreset.SOLID_BODY_ROTATION, strength, probeRadiusM)
    val fCurve = (1..20).map { i -> val r = 0.12 + 1.38 * i / 20.0; r to (strength / (2.0 * PI * r)) }
    val sCurve = (1..20).map { i -> val r = 0.12 + 1.38 * i / 20.0; r to (strength * r) }
    return FluidResult.Ok(
      RotationalComparisonEval(
        strength = strength,
        probeRadiusM = probeRadiusM,
        freeVortexOmegaZ = (free as FluidResult.Ok).value.omegaZ,
        freeVortexGamma = (freeC as FluidResult.Ok).value.circulationCcw,
        solidBodyOmegaZ = (solid as FluidResult.Ok).value.omegaZ,
        solidBodyGamma = (solidC as FluidResult.Ok).value.circulationCcw,
        freeRadialSpeedCurve = fCurve,
        solidRadialSpeedCurve = sCurve,
        scopeNote = "Direct comparison: free vortex (irrotational outside core: ω_z = 0 yet Γ ≠ 0) vs solid-body rotation (rotational: ω_z = 2Ω, fluid elements spin locally).",
      ),
    )
  }

  // ---- F63: Potential flow (reuses EF-8 PotentialFlowField2D + cylinderFlow + traceStreamline) ----
  fun evaluatePotentialFlow(
    preset: PotentialPreset = PotentialPreset.CYLINDER_FLOW,
    freeStreamU: Double = 2.0,
    strength: Double = 4.0,
  ): FluidResult<PotentialFlowEval> {
    if (!freeStreamU.isFinite() || freeStreamU !in 0.5..8.0) return err("freeStreamU must be in [0.5, 8] m/s")
    if (!strength.isFinite() || strength !in -12.0..12.0) return err("strength must be in [-12, 12]")
    val rCyl = 0.65
    val field = when (preset) {
      PotentialPreset.UNIFORM_PLUS_SOURCE -> PotentialFlowField2D(
        listOf(ElementaryFlow2D.UniformFlow(freeStreamU, 0.0), ElementaryFlow2D.SourceOrSink(max(0.5, abs(strength)))),
      )
      PotentialPreset.CYLINDER_FLOW -> (PotentialFlowAndCfdEngine.cylinderFlow(rCyl, freeStreamU, 0.0) as FluidResult.Ok).value
      PotentialPreset.LIFTING_CYLINDER -> (PotentialFlowAndCfdEngine.cylinderFlow(rCyl, freeStreamU, strength) as FluidResult.Ok).value
      PotentialPreset.SOURCE_SINK_PAIR -> PotentialFlowField2D(
        listOf(
          ElementaryFlow2D.SourceOrSink(max(0.8, abs(strength)), Vec2(-0.6, 0.0)),
          ElementaryFlow2D.SourceOrSink(-max(0.8, abs(strength)), Vec2(0.6, 0.0)),
        ),
      )
    }
    val stag = when (preset) {
      PotentialPreset.CYLINDER_FLOW -> (PotentialFlowAndCfdEngine.cylinderStagnationPoints(rCyl, freeStreamU, 0.0) as FluidResult.Ok).value
      PotentialPreset.LIFTING_CYLINDER -> (PotentialFlowAndCfdEngine.cylinderStagnationPoints(rCyl, freeStreamU, strength) as FluidResult.Ok).value
      PotentialPreset.UNIFORM_PLUS_SOURCE -> listOf(Vec2(-max(0.5, abs(strength)) / (2.0 * PI * freeStreamU), 0.0))
      PotentialPreset.SOURCE_SINK_PAIR -> emptyList()
    }
    val samplePt = Vec2(0.0, 1.1)
    val smp = (field.evaluate(samplePt) as FluidResult.Ok).value
    val lines = ArrayList<List<Vec2>>()
    val yStarts = listOf(-1.35, -0.95, -0.58, -0.25, 0.25, 0.58, 0.95, 1.35)
    for (y0 in yStarts) {
      val sx = if (preset == PotentialPreset.SOURCE_SINK_PAIR) -0.58 else -2.2
      val pts = ArrayList<Vec2>(40)
      var p = Vec2(sx, if (preset == PotentialPreset.SOURCE_SINK_PAIR) y0 * 0.22 else y0)
      val dt = 0.06
      for (step in 0..75) {
        val ev = field.evaluate(p)
        if (ev !is FluidResult.Ok) break
        val vel = ev.value.velocity
        val spd = hypot(vel.x, vel.y)
        if (spd < 1e-4 || spd > 40.0) break
        pts.add(p)
        // Normalized RK2 step for smooth visual streamlines avoiding singularities
        val stepLen = dt.coerceAtMost(0.09)
        val mid = Vec2(p.x + 0.5 * stepLen * vel.x / spd, p.y + 0.5 * stepLen * vel.y / spd)
        val evMid = field.evaluate(mid)
        if (evMid !is FluidResult.Ok) break
        val vm = evMid.value.velocity
        val sm = hypot(vm.x, vm.y).coerceAtLeast(1e-4)
        p = Vec2(p.x + stepLen * vm.x / sm, p.y + stepLen * vm.y / sm)
        if (abs(p.x) > 2.4 || abs(p.y) > 1.8) break
      }
      if (pts.size >= 3) lines.add(pts)
    }
    return FluidResult.Ok(
      PotentialFlowEval(
        preset = preset,
        freeStreamU = freeStreamU,
        strength = strength,
        stagnationPoints = stag,
        samplePoint = samplePt,
        samplePhi = smp.potentialPhi,
        samplePsi = smp.streamFunctionPsi,
        sampleSpeed = smp.speedMPerS,
        streamlines = lines,
        scopeNote = "Reuses EF-8 PotentialFlowField2D (∇²φ = 0, ∇²ψ = 0). Inviscid, incompressible, irrotational superposition — omits boundary layers and wake separation.",
      ),
    )
  }

  // ---- F64: Lift and drag (reuses EF-8 liftAndDrag) ----
  fun evaluateLiftDrag(
    fluid: FluidSubstancePreset = FluidSubstancePreset.AIR,
    speedMPerS: Double = 35.0,
    refAreaM2: Double = 12.0,
    cl: Double = 0.85,
    cd: Double = 0.06,
  ): FluidResult<LiftDragEval> {
    if (!speedMPerS.isFinite() || speedMPerS !in 0.0..200.0) return err("speedMPerS must be in [0, 200] m/s")
    if (!refAreaM2.isFinite() || refAreaM2 !in 0.05..200.0) return err("refAreaM2 must be in [0.05, 200] m²")
    val rho = fluid.properties.densityKgM3
    val res = when (val r = PotentialFlowAndCfdEngine.liftAndDrag(rho, speedMPerS, refAreaM2, cl, cd)) {
      is FluidResult.Ok -> r.value
      is FluidResult.Err -> return r
    }
    return FluidResult.Ok(
      LiftDragEval(
        densityKgM3 = rho,
        speedMPerS = speedMPerS,
        refAreaM2 = refAreaM2,
        cl = cl,
        cd = cd,
        dynamicPressurePa = 0.5 * rho * speedMPerS * speedMPerS,
        liftForceN = res.liftForceN,
        dragForceN = res.dragForceN,
        resultantForceN = res.resultantForceN,
        lOverD = res.liftToDragRatio,
        scopeNote = "Reuses EF-8 liftAndDrag: L = ½ρv²AC_L (⊥ to flow) and D = ½ρv²AC_D (∥ to flow).",
      ),
    )
  }

  // ---- F65: Magnus effect (reuses EF-8 cylinderFlow + kuttaJoukowskiLiftPerUnitDepth) ----
  fun evaluateMagnus(
    fluid: FluidSubstancePreset = FluidSubstancePreset.AIR,
    radiusM: Double = 0.12,
    freeStreamU: Double = 18.0,
    spinRpm: Double = 1_200.0, // + = clockwise (topspin -> downward), - = counter-clockwise (backspin -> upward)
  ): FluidResult<MagnusEval> {
    if (!radiusM.isFinite() || radiusM !in 0.02..1.0) return err("radiusM must be in [0.02, 1.0] m")
    if (!freeStreamU.isFinite() || freeStreamU !in 0.5..60.0) return err("freeStreamU must be in [0.5, 60] m/s")
    if (!spinRpm.isFinite() || spinRpm !in -4_000.0..4_000.0) return err("spinRpm must be in [-4000, 4000] rpm")

    val omega = spinRpm * 2.0 * PI / 60.0
    // Idealized cylinder circulation Γ_cw = 2π R² ω (positive = clockwise => +Y upward per EF-8 convention!)
    // Let's follow physics carefully: for stream +X, BACKSPIN (CCW, ω_z > 0) drags top layer faster -> LOW P on top -> UPWARD (+Y) lift!
    // In EF-8 kuttaJoukowskiLiftPerUnitDepth: L' = ρ U Γ_cw. So clockwise spin in +X flow produces DOWNWARD (-Y) topspin force; CCW produces UPWARD (+Y).
    val gammaCcw = -omega * 2.0 * PI * radiusM * radiusM // positive spinRpm = CW (topspin) => gammaCcw < 0 => downward force
    val rho = fluid.properties.densityKgM3
    val liftPerSpan = when (val r = PotentialFlowAndCfdEngine.kuttaJoukowskiLiftPerUnitDepth(rho, freeStreamU, -gammaCcw)) {
      is FluidResult.Ok -> r.value // + = downward when CW? Wait: keep sign explicit!
      is FluidResult.Err -> return r
    }
    // Upward lift = -ρ U Γ_cw = +ρ U Γ_ccw (Wait: standard KJ for stream +X: top speed = U + Γ_cw/(2πR) => higher speed on top => LOWER pressure => UPWARD lift!)
    // So CW spin (top moves +X WITH flow) gives UPWARD lift! CCW gives DOWNWARD lift!
    // Let's verify using Bernoulli on EF-8 FreeVortex: FreeVortex(Γ_ccw) has u = -k y / r², so at top (y > 0), u_top = -k/r (against +X!).
    // Therefore CW (Γ_cw > 0, i.e., Γ_ccw < 0) speeds up the TOP -> lower P on top -> UPWARD (+Y) lift! EF-8's docstring is 100% RIGHT!
    val upwardLiftPerSpan = liftPerSpan
    val idealLift = upwardLiftPerSpan * (2.0 * radiusM)
    val dir = when {
      spinRpm > 5.0 -> "UPWARD (+Y, clockwise top-with-flow)"
      spinRpm < -5.0 -> "DOWNWARD (−Y, counter-clockwise)"
      else -> "NONE (NO SPIN)"
    }
    val pot = (evaluatePotentialFlow(PotentialPreset.LIFTING_CYLINDER, 2.0, (-spinRpm / 1_000.0) * 4.0) as FluidResult.Ok).value
    return FluidResult.Ok(
      MagnusEval(
        fluid = fluid,
        radiusM = radiusM,
        freeStreamU = freeStreamU,
        spinRpm = spinRpm,
        circulationCwM2PerS = -gammaCcw,
        liftPerUnitSpanNPerM = upwardLiftPerSpan,
        idealCylinderLiftN = idealLift,
        deflectionDirection = dir,
        streamlines = pot.streamlines,
        scopeNote = "Idealized inviscid Kutta–Joukowski model L' = ρ U Γ_cw (EF-8). Assumes Γ = 2πR²ω; real spheres/cylinders experience boundary-layer asymmetry and lower effective lift.",
      ),
    )
  }

  // ---- F66: Aerofoil and wing dynamics (educational thin-aerofoil + finite-wing induced drag) ----
  fun evaluateAerofoil(
    alphaDeg: Double = 6.0,
    speedMPerS: Double = 45.0,
    wingAreaM2: Double = 14.0,
    aspectRatio: Double = 8.0,
    camberCl0: Double = 0.25,
  ): FluidResult<AerofoilEval> {
    if (!alphaDeg.isFinite() || alphaDeg !in -8.0..22.0) return err("alphaDeg must be in [-8, 22] deg")
    if (!speedMPerS.isFinite() || speedMPerS !in 5.0..150.0) return err("speedMPerS must be in [5, 150] m/s")
    if (!wingAreaM2.isFinite() || wingAreaM2 !in 1.0..100.0) return err("wingAreaM2 must be in [1, 100] m²")
    if (!aspectRatio.isFinite() || aspectRatio !in 3.0..20.0) return err("aspectRatio must be in [3, 20]")

    val oswaldE = 0.85
    val cd0 = 0.014
    fun clAt(aDeg: Double): Double {
      val aSlope = (2.0 * PI) / (1.0 + 2.0 / aspectRatio) // finite-wing Prandtl slope per rad
      val linear = camberCl0 + aSlope * Math.toRadians(aDeg)
      return if (aDeg <= 14.0) linear else (linear - 0.17 * (aDeg - 14.0)).coerceAtLeast(0.35)
    }
    fun cdAt(aDeg: Double): Pair<Double, Double> {
      val cl = clAt(aDeg)
      val cdi = (cl * cl) / (PI * oswaldE * aspectRatio)
      val stallPenalty = if (aDeg > 14.0) 0.028 * (aDeg - 14.0) * (aDeg - 14.0) * 0.15 else 0.0
      return (cd0 + stallPenalty) to cdi
    }
    val cl = clAt(alphaDeg)
    val (cdp, cdi) = cdAt(alphaDeg)
    val cdt = cdp + cdi
    val ld = (PotentialFlowAndCfdEngine.liftAndDrag(FluidConstants.AIR_DENSITY_15C_KG_M3, speedMPerS, wingAreaM2, cl, cdt) as FluidResult.Ok).value
    val clCurve = (-8..22).map { it.toDouble() to clAt(it.toDouble()) }
    val cdCurve = (-8..22).map { val p = cdAt(it.toDouble()); it.toDouble() to (p.first + p.second) }
    val stalled = alphaDeg > 14.0
    return FluidResult.Ok(
      AerofoilEval(
        alphaDeg = alphaDeg,
        speedMPerS = speedMPerS,
        wingAreaM2 = wingAreaM2,
        aspectRatio = aspectRatio,
        cl = cl,
        cdParasitic = cdp,
        cdInduced = cdi,
        cdTotal = cdt,
        liftForceN = ld.liftForceN,
        dragForceN = ld.dragForceN,
        lOverD = ld.liftToDragRatio ?: 0.0,
        isStalled = stalled,
        polarCurveAlphaToCl = clCurve,
        polarCurveAlphaToCd = cdCurve,
        warningNote = if (stalled) "Post-stall regime (α > 14°): flow separates rapidly, lift drops and drag spikes." else null,
        scopeNote = "Educational finite-wing thin-aerofoil approximation with Prandtl induced drag C_Di = C_L²/(π·e·AR) reusing EF-8 liftAndDrag. NOT a validated aircraft design tool.",
      ),
    )
  }

  // ---- F67: Shock waves in compressible fluids (reuses EF-8 normalShock) ----
  fun evaluateNormalShock(
    m1: Double = 2.0,
    gamma: Double = FluidConstants.AIR_GAMMA,
  ): FluidResult<NormalShockEval> {
    if (!m1.isFinite() || m1 < 1.0 || m1 > 6.0) return err("Normal shock requires 1.0 ≤ M₁ ≤ 6.0")
    val s = when (val r = FluidMechanicsEngine.normalShock(m1, gamma)) {
      is FluidResult.Ok -> r.value
      is FluidResult.Err -> return r
    }
    val dsOverR = -ln(s.p02OverP01.coerceAtLeast(1e-12))
    val curve = (0..25).map { i ->
      val m = 1.0 + 4.0 * i / 25.0
      val ns = (FluidMechanicsEngine.normalShock(m, gamma) as FluidResult.Ok).value
      m to ns.p2OverP1
    }
    return FluidResult.Ok(
      NormalShockEval(
        m1 = m1,
        gamma = gamma,
        m2 = s.m2,
        p2OverP1 = s.p2OverP1,
        rho2OverRho1 = s.rho2OverRho1,
        t2OverT1 = s.t2OverT1,
        p02OverP01 = s.p02OverP01,
        entropyJumpOverR = dsOverR,
        curveM1ToP2P1 = curve,
        scopeNote = "Reuses EF-8 normalShock (Rankine–Hugoniot ideal gas, M₁ ≥ 1). Entropy rises (Δs/R = −ln(P₀₂/P₀₁) ≥ 0) and stagnation pressure drops across the shock.",
      ),
    )
  }

  // ---- F68: Supersonic flow (reuses EF-8 isentropicFlow + Mach angle/cone) ----
  fun evaluateSupersonicFlow(
    mach: Double = 2.2,
    gamma: Double = FluidConstants.AIR_GAMMA,
    stagnationTempK: Double = 300.0,
  ): FluidResult<SupersonicFlowEval> {
    if (!mach.isFinite() || mach !in 0.1..5.0) return err("mach must be in [0.1, 5.0]")
    if (!stagnationTempK.isFinite() || stagnationTempK !in 150.0..1_200.0) return err("stagnationTempK must be in [150, 1200] K")
    val iso = when (val r = FluidMechanicsEngine.isentropicFlow(mach, gamma, stagnationTempK)) {
      is FluidResult.Ok -> r.value
      is FluidResult.Err -> return r
    }
    val muDeg = if (mach >= 1.0) Math.toDegrees(asin(1.0 / mach)) else null
    val curve = (0..24).map { i ->
      val m = 1.0 + 4.0 * i / 24.0
      m to Math.toDegrees(asin(1.0 / m))
    }
    return FluidResult.Ok(
      SupersonicFlowEval(
        mach = mach,
        gamma = gamma,
        stagnationTempK = stagnationTempK,
        speedOfSoundMPerS = iso.speedOfSoundMPerS ?: 0.0,
        flowSpeedMPerS = iso.velocityMPerS ?: 0.0,
        machAngleDeg = muDeg,
        pOverP0 = iso.pOverP0,
        tOverT0 = iso.tOverT0,
        rhoOverRho0 = iso.rhoOverRho0,
        areaOverAStar = iso.areaOverAStar,
        isSupersonic = mach > 1.0,
        machCurveToAngleDeg = curve,
        scopeNote = "Reuses EF-8 isentropicFlow with Mach angle μ = arcsin(1/M) for M ≥ 1. Idealized inviscid calorically perfect gas; omits real-gas dissociation and viscous shock–boundary-layer interaction.",
      ),
    )
  }
}
