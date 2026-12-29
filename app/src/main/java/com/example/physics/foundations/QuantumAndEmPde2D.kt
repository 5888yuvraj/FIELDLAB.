package com.example.physics.foundations

import com.example.physics.math.AnalysisResult
import com.example.physics.math.Complex
import com.example.physics.math.StabilityDiagnostics
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sqrt

/** Diagnostics and final state for a 2D Crank–Nicolson time-dependent Schrödinger evolution. */
class Schrodinger2DSolution internal constructor(
  val grid: Grid2D,
  private val finalRe: DoubleArray,
  private val finalIm: DoubleArray,
  val stepsCompleted: Int,
  val finalTime: Double,
  val initialNormSquared: Double,
  val finalNormSquared: Double,
  val maxNormDrift: Double,
  val initialExpectedEnergy: Double,
  val finalExpectedEnergy: Double,
  val maxSolverResidual: Double,
  val maxIterationsPerStep: Int,
  val isUnitaryWithinTolerance: Boolean,
) {
  fun psiAt(ix: Int, iy: Int): Complex {
    val idx = grid.index(ix, iy)
    return Complex(finalRe[idx], finalIm[idx])
  }

  fun probabilityDensityAt(ix: Int, iy: Int): Double {
    val idx = grid.index(ix, iy)
    return finalRe[idx] * finalRe[idx] + finalIm[idx] * finalIm[idx]
  }

  fun copyRe(): DoubleArray = finalRe.copyOf()
  fun copyIm(): DoubleArray = finalIm.copyOf()
}

/**
 * 2D time-dependent **Schrödinger equation** solver using **Crank–Nicolson** discretization on a
 * rectangular [Grid2D] with hard-wall (`ψ = 0`) Dirichlet boundaries:
 *
 * ```
 * i ℏ ∂ψ/∂t = [ -(ℏ² / 2m) ∇² + V(x, y) ] ψ
 * ```
 *
 * Scheme: `(I + i τ H) ψ^{n+1} = (I - i τ H) ψ^n`, where `τ = dt / (2 ℏ)`. Because
 * `(I + i τ H)⁻¹ (I - i τ H)` is the Cayley transform of the real symmetric Hamiltonian `H`, the
 * discrete propagator is **algebraically unitary** for every `dt > 0` up to the linear-solver
 * convergence tolerance.
 *
 * Implementation note: kinetic coefficients are pre-cancelled to `ℏ dt / (4 m dx²)` so SI-unit
 * simulations (`ℏ ~ 1e-34`, `m_e ~ 9e-31`) stay numerically well-scaled inside [ComplexBiCgStab].
 */
object Schrodinger2DSolver {
  fun solve(
    grid: Grid2D,
    mass: Double,
    potential: (x: Double, y: Double) -> Double,
    initialPsi: (x: Double, y: Double) -> Complex,
    dt: Double,
    steps: Int,
    hbar: Double = PhysicalConstants.REDUCED_PLANCK_HBAR,
    solverConfig: IterativeSolverConfig = IterativeSolverConfig(absTol = 1e-12, relTol = 1e-11, maxIterations = 5_000),
    unitarityNormTol: Double = 1e-6,
  ): SparseResult<Schrodinger2DSolution> {
    if (!mass.isFinite() || mass <= 0.0) {
      return SparseResult.Err(SparseFailure.InvalidInput("mass must be finite and > 0, got $mass"))
    }
    if (!hbar.isFinite() || hbar <= 0.0) {
      return SparseResult.Err(SparseFailure.InvalidInput("hbar must be finite and > 0, got $hbar"))
    }
    if (!dt.isFinite() || dt <= 0.0) {
      return SparseResult.Err(SparseFailure.InvalidInput("dt must be finite and > 0, got $dt"))
    }
    if (steps < 1) {
      return SparseResult.Err(SparseFailure.InvalidInput("steps must be >= 1, got $steps"))
    }

    val ixCount = grid.nx - 2
    val iyCount = grid.ny - 2
    val m = ixCount * iyCount

    // Dimensionless Crank-Nicolson operator coefficients:
    // τ H = -(ℏ dt / 4m) (∂xx + ∂yy) + (dt / 2ℏ) V
    val kx = (hbar * dt) / (4.0 * mass * grid.dx * grid.dx)
    val ky = (hbar * dt) / (4.0 * mass * grid.dy * grid.dy)
    val potScale = dt / (2.0 * hbar)
    if (!kx.isFinite() || !ky.isFinite() || !potScale.isFinite()) {
      return SparseResult.Err(SparseFailure.NonFiniteOutput("Crank-Nicolson coefficient overflowed"))
    }

    // Physical Hamiltonian coefficients for ⟨ψ|H|ψ⟩ diagnostic
    val hkx = (hbar * hbar) / (2.0 * mass * grid.dx * grid.dx)
    val hky = (hbar * hbar) / (2.0 * mass * grid.dy * grid.dy)

    val lhsTriplets = ArrayList<ComplexSparseTriplet>(m * 5)
    val rhsTriplets = ArrayList<ComplexSparseTriplet>(m * 5)
    val hTriplets = ArrayList<SparseTriplet>(m * 5)
    val psiRe = DoubleArray(m)
    val psiIm = DoubleArray(m)

    fun intIdx(jx: Int, jy: Int): Int = jy * ixCount + jx

    for (jy in 0 until iyCount) {
      val y = grid.yAt(jy + 1)
      for (jx in 0 until ixCount) {
        val x = grid.xAt(jx + 1)
        val p = intIdx(jx, jy)
        val v = potential(x, y)
        val psi0 = initialPsi(x, y)
        if (!v.isFinite() || !psi0.isFinite) {
          return SparseResult.Err(SparseFailure.NonFiniteInput("Non-finite potential or initialPsi at ($x, $y)"))
        }
        psiRe[p] = psi0.re
        psiIm[p] = psi0.im

        val tauHDiag = 2.0 * (kx + ky) + potScale * v
        val hDiag = 2.0 * (hkx + hky) + v
        lhsTriplets.add(ComplexSparseTriplet(p, p, 1.0, tauHDiag))
        rhsTriplets.add(ComplexSparseTriplet(p, p, 1.0, -tauHDiag))
        hTriplets.add(SparseTriplet(p, p, hDiag))

        if (jx > 0) {
          val q = intIdx(jx - 1, jy)
          lhsTriplets.add(ComplexSparseTriplet(p, q, 0.0, -kx))
          rhsTriplets.add(ComplexSparseTriplet(p, q, 0.0, kx))
          hTriplets.add(SparseTriplet(p, q, -hkx))
        }
        if (jx < ixCount - 1) {
          val q = intIdx(jx + 1, jy)
          lhsTriplets.add(ComplexSparseTriplet(p, q, 0.0, -kx))
          rhsTriplets.add(ComplexSparseTriplet(p, q, 0.0, kx))
          hTriplets.add(SparseTriplet(p, q, -hkx))
        }
        if (jy > 0) {
          val q = intIdx(jx, jy - 1)
          lhsTriplets.add(ComplexSparseTriplet(p, q, 0.0, -ky))
          rhsTriplets.add(ComplexSparseTriplet(p, q, 0.0, ky))
          hTriplets.add(SparseTriplet(p, q, -hky))
        }
        if (jy < iyCount - 1) {
          val q = intIdx(jx, jy + 1)
          lhsTriplets.add(ComplexSparseTriplet(p, q, 0.0, -ky))
          rhsTriplets.add(ComplexSparseTriplet(p, q, 0.0, ky))
          hTriplets.add(SparseTriplet(p, q, -hky))
        }
      }
    }

    val lhs = when (val r = ComplexCsrMatrix.fromTriplets(m, m, lhsTriplets)) {
      is SparseResult.Ok -> r.value
      is SparseResult.Err -> return r
    }
    val rhs = when (val r = ComplexCsrMatrix.fromTriplets(m, m, rhsTriplets)) {
      is SparseResult.Ok -> r.value
      is SparseResult.Err -> return r
    }
    val hMat = when (val r = SparseCsrMatrix.fromTriplets(m, m, hTriplets)) {
      is SparseResult.Ok -> r.value
      is SparseResult.Err -> return r
    }

    val dA = grid.cellArea
    fun normSq(re: DoubleArray, im: DoubleArray): Double {
      var s = 0.0
      for (i in re.indices) s += re[i] * re[i] + im[i] * im[i]
      return s * dA
    }
    fun expectedEnergy(re: DoubleArray, im: DoubleArray): Double {
      val hRe = hMat.multiply(re)
      val hIm = hMat.multiply(im)
      var num = 0.0
      var den = 0.0
      for (i in re.indices) {
        num += re[i] * hRe[i] + im[i] * hIm[i]
        den += re[i] * re[i] + im[i] * im[i]
      }
      return if (den == 0.0) 0.0 else num / den
    }

    val n0 = normSq(psiRe, psiIm)
    val e0 = expectedEnergy(psiRe, psiIm)
    var curRe = psiRe
    var curIm = psiIm
    val bRe = DoubleArray(m)
    val bIm = DoubleArray(m)
    var maxDrift = 0.0
    var maxRes = 0.0
    var maxIters = 0

    for (step in 1..steps) {
      rhs.multiplyInto(curRe, curIm, bRe, bIm)
      val res = ComplexBiCgStab.solve(
        matrix = lhs,
        rhsRe = bRe,
        rhsIm = bIm,
        initialGuessRe = curRe,
        initialGuessIm = curIm,
        config = solverConfig,
      )
      if (!res.converged) {
        return SparseResult.Err(
          SparseFailure.SolverDidNotConverge(res.status, res.relativeResidual, "Step $step: ${res.diagnostic}"),
        )
      }
      curRe = res.copySolutionRe()
      curIm = res.copySolutionIm()
      val nCur = normSq(curRe, curIm)
      if (n0 > 0.0) {
        maxDrift = max(maxDrift, abs(nCur - n0) / n0)
      }
      maxRes = max(maxRes, res.relativeResidual)
      maxIters = max(maxIters, res.iterations)
    }

    val fullRe = DoubleArray(grid.nodeCount)
    val fullIm = DoubleArray(grid.nodeCount)
    for (jy in 0 until iyCount) {
      for (jx in 0 until ixCount) {
        val gIdx = grid.index(jx + 1, jy + 1)
        val p = intIdx(jx, jy)
        fullRe[gIdx] = curRe[p]
        fullIm[gIdx] = curIm[p]
      }
    }
    val nFinal = normSq(curRe, curIm)
    val eFinal = expectedEnergy(curRe, curIm)

    return SparseResult.Ok(
      Schrodinger2DSolution(
        grid = grid,
        finalRe = fullRe,
        finalIm = fullIm,
        stepsCompleted = steps,
        finalTime = steps * dt,
        initialNormSquared = n0,
        finalNormSquared = nFinal,
        maxNormDrift = maxDrift,
        initialExpectedEnergy = e0,
        finalExpectedEnergy = eFinal,
        maxSolverResidual = maxRes,
        maxIterationsPerStep = maxIters,
        isUnitaryWithinTolerance = maxDrift <= unitarityNormTol,
      ),
    )
  }
}

/** Boundary condition supported by [MaxwellFdtd2DSolver]. */
enum class EmFdtdBoundaryCondition {
  /** Perfect electric conductor (`Ez = 0` on all outer boundaries). PML/Mur ABC are deferred. */
  PEC,
}

/** Diagnostics and final staggered field arrays for a 2D Yee-grid `TM_z` FDTD simulation. */
class MaxwellFdtd2DSolution internal constructor(
  val grid: Grid2D,
  private val ezData: DoubleArray, // nx * ny
  private val hxData: DoubleArray, // nx * (ny - 1)
  private val hyData: DoubleArray, // (nx - 1) * ny
  val stepsCompleted: Int,
  val finalTime: Double,
  val dt: Double,
  val cflLimitDt: Double,
  val courantNumber: Double,
  val cflSatisfied: Boolean,
  val electricEnergy: Double,
  val magneticEnergy: Double,
  val totalEnergy: Double,
  val maxAbsEz: Double,
  val peakEnergyHistory: DoubleArray,
  val stable: Boolean,
  val diagnostic: String,
) {
  fun ezAt(ix: Int, iy: Int): Double = ezData[grid.index(ix, iy)]
  fun hxAt(ix: Int, iyHalf: Int): Double = hxData[iyHalf * grid.nx + ix]
  fun hyAt(ixHalf: Int, iy: Int): Double = hyData[iy * (grid.nx - 1) + ixHalf]
  fun copyEz(): DoubleArray = ezData.copyOf()
  fun copyHx(): DoubleArray = hxData.copyOf()
  fun copyHy(): DoubleArray = hyData.copyOf()
}

/**
 * 2D **Yee-grid Electromagnetic FDTD** solver for **`TM_z` polarization** (`Ez`, `Hx`, `Hy`) in SI
 * units with optional conductivity `σ` and inhomogeneous permittivity/permeability `(ε, μ)`.
 *
 * Staggered spatial layout (Yee cell):
 * - `Ez[ix, iy]` at `(x0 + ix·dx, y0 + iy·dy)` — size `nx × ny`.
 * - `Hx[ix, iy]` at `(x0 + ix·dx, y0 + (iy + 0.5)·dy)` — size `nx × (ny - 1)`.
 * - `Hy[ix, iy]` at `(x0 + (ix + 0.5)·dx, y0 + iy·dy)` — size `(nx - 1) × ny`.
 *
 * Leapfrog update equations (`∂/∂z = 0`):
 * - `μ ∂Hx/∂t = -∂Ez/∂y`
 * - `μ ∂Hy/∂t = +∂Ez/∂x`
 * - `ε ∂Ez/∂t + σ Ez = ∂Hy/∂x - ∂Hx/∂y - Jz` (semi-implicit update for lossy `σ >= 0`, SI Ampère–Maxwell sign)
 *
 * Exact 2D CFL stability limit: `dt <= 1 / (c_max * √(1/dx² + 1/dy²))`, where `c_max = max 1/√(ε μ)`.
 *
 * Omitted 3D effects: assumes invariance along `z` (`∂/∂z = 0`), decoupling `TM_z` (`Ez, Hx, Hy`)
 * from `TE_z` (`Hz, Ex, Ey`). Open-boundary radiation absorption (PML/Mur) is deferred; only
 * lossless reflecting **PEC** outer walls are implemented in EF-5. Energy diagnostics evaluate
 * `½ Σ ε Ez² dA + ½ Σ μ (Hx² + Hy²) dA` from the leapfrog-staggered fields (`O(dt²)` ripple).
 */
object MaxwellFdtd2DSolver {
  /** Exact 2D CFL time-step limit `1 / (maxSpeed * √(1/dx² + 1/dy²))`. */
  fun cflLimitDt(grid: Grid2D, maxWaveSpeed: Double): Double {
    require(maxWaveSpeed.isFinite() && maxWaveSpeed > 0.0) { "maxWaveSpeed must be finite and > 0" }
    val invH = hypot(1.0 / grid.dx, 1.0 / grid.dy)
    return 1.0 / (maxWaveSpeed * invH)
  }

  fun simulate(
    grid: Grid2D,
    dt: Double,
    steps: Int,
    relativePermittivity: (x: Double, y: Double) -> Double = { _, _ -> 1.0 },
    relativePermeability: (x: Double, y: Double) -> Double = { _, _ -> 1.0 },
    conductivitySPerM: (x: Double, y: Double) -> Double = { _, _ -> 0.0 },
    initialEz: (x: Double, y: Double) -> Double = { _, _ -> 0.0 },
    sourceJz: (x: Double, y: Double, t: Double) -> Double = { _, _, _ -> 0.0 },
    boundary: EmFdtdBoundaryCondition = EmFdtdBoundaryCondition.PEC,
    allowUnstableDt: Boolean = false,
  ): SparseResult<MaxwellFdtd2DSolution> {
    if (!dt.isFinite() || dt <= 0.0) {
      return SparseResult.Err(SparseFailure.InvalidInput("dt must be finite and > 0, got $dt"))
    }
    if (steps < 1) {
      return SparseResult.Err(SparseFailure.InvalidInput("steps must be >= 1, got $steps"))
    }
    require(boundary == EmFdtdBoundaryCondition.PEC)

    val nx = grid.nx
    val ny = grid.ny
    val eps0 = PhysicalConstants.VACUUM_PERMITTIVITY_EPS0
    val mu0 = PhysicalConstants.VACUUM_PERMEABILITY_MU0
    val dx = grid.dx
    val dy = grid.dy

    val ez = DoubleArray(nx * ny)
    val epsField = DoubleArray(nx * ny)
    val ca = DoubleArray(nx * ny)
    val cb = DoubleArray(nx * ny)

    val hx = DoubleArray(nx * (ny - 1))
    val muHx = DoubleArray(nx * (ny - 1))
    val hy = DoubleArray((nx - 1) * ny)
    val muHy = DoubleArray((nx - 1) * ny)

    var maxSpeed = 0.0
    for (iy in 0 until ny) {
      val y = grid.yAt(iy)
      for (ix in 0 until nx) {
        val x = grid.xAt(ix)
        val idx = grid.index(ix, iy)
        val epsR = relativePermittivity(x, y)
        val muR = relativePermeability(x, y)
        val sigma = conductivitySPerM(x, y)
        val ez0 = initialEz(x, y)
        if (!epsR.isFinite() || epsR < 1.0 || !muR.isFinite() || muR < 1.0 ||
          !sigma.isFinite() || sigma < 0.0 || !ez0.isFinite()
        ) {
          return SparseResult.Err(
            SparseFailure.InvalidInput("Invalid material or initial Ez at ($x, $y): epsR=$epsR, muR=$muR, sigma=$sigma"),
          )
        }
        val eps = eps0 * epsR
        val mu = mu0 * muR
        epsField[idx] = eps
        val loss = (sigma * dt) / (2.0 * eps)
        ca[idx] = (1.0 - loss) / (1.0 + loss)
        cb[idx] = (dt / eps) / (1.0 + loss)
        // Enforce PEC outer boundary on initial Ez
        val isBoundary = ix == 0 || ix == nx - 1 || iy == 0 || iy == ny - 1
        ez[idx] = if (isBoundary) 0.0 else ez0
        maxSpeed = max(maxSpeed, 1.0 / sqrt(eps * mu))
      }
    }

    for (iy in 0 until ny - 1) {
      val yHalf = grid.yAt(iy) + 0.5 * dy
      for (ix in 0 until nx) {
        val x = grid.xAt(ix)
        val muR = relativePermeability(x, yHalf)
        if (!muR.isFinite() || muR < 1.0) {
          return SparseResult.Err(SparseFailure.InvalidInput("Invalid muR at Hx($x, $yHalf)"))
        }
        muHx[iy * nx + ix] = mu0 * muR
      }
    }
    for (iy in 0 until ny) {
      val y = grid.yAt(iy)
      for (ix in 0 until nx - 1) {
        val xHalf = grid.xAt(ix) + 0.5 * dx
        val muR = relativePermeability(xHalf, y)
        if (!muR.isFinite() || muR < 1.0) {
          return SparseResult.Err(SparseFailure.InvalidInput("Invalid muR at Hy($xHalf, $y)"))
        }
        muHy[iy * (nx - 1) + ix] = mu0 * muR
      }
    }

    val cflDt = cflLimitDt(grid, maxSpeed)
    val cflSatisfied = dt <= cflDt
    val courant = when (val r = StabilityDiagnostics.courantNumber(maxSpeed, dt, 1.0 / hypot(1.0 / dx, 1.0 / dy))) {
      is AnalysisResult.Ok -> r.value
      is AnalysisResult.Err -> dt / cflDt
    }
    if (!cflSatisfied && !allowUnstableDt) {
      return SparseResult.Err(
        SparseFailure.InvalidInput(
          "Time step dt=$dt exceeds 2D Yee CFL limit $cflDt (Courant=$courant > 1.0); reduce dt or pass allowUnstableDt=true",
        ),
      )
    }

    val dA = grid.cellArea
    val energyHist = DoubleArray(steps)
    var maxEz = 0.0
    var eEnergy = 0.0
    var mEnergy = 0.0
    var stable = true
    var diag = if (cflSatisfied) "CFL satisfied (S=$courant)" else "CFL VIOLATED (S=$courant > 1.0)"

    for (n in 0 until steps) {
      // 1. Update Hx^{n+1/2} = Hx^{n-1/2} - (dt / mu) * dEz/dy
      for (iy in 0 until ny - 1) {
        for (ix in 0 until nx) {
          val hIdx = iy * nx + ix
          val dEzDy = (ez[grid.index(ix, iy + 1)] - ez[grid.index(ix, iy)]) / dy
          hx[hIdx] -= (dt / muHx[hIdx]) * dEzDy
        }
      }
      // 2. Update Hy^{n+1/2} = Hy^{n-1/2} + (dt / mu) * dEz/dx
      for (iy in 0 until ny) {
        for (ix in 0 until nx - 1) {
          val hIdx = iy * (nx - 1) + ix
          val dEzDx = (ez[grid.index(ix + 1, iy)] - ez[grid.index(ix, iy)]) / dx
          hy[hIdx] += (dt / muHy[hIdx]) * dEzDx
        }
      }
      // 3. Update interior Ez^{n+1} (outer edges stay 0 for PEC)
      val tSource = (n + 0.5) * dt
      for (iy in 1 until ny - 1) {
        val y = grid.yAt(iy)
        for (ix in 1 until nx - 1) {
          val x = grid.xAt(ix)
          val idx = grid.index(ix, iy)
          val jz = sourceJz(x, y, tSource)
          val curlH = (hy[iy * (nx - 1) + ix] - hy[iy * (nx - 1) + (ix - 1)]) / dx -
            (hx[iy * nx + ix] - hx[(iy - 1) * nx + ix]) / dy
          ez[idx] = ca[idx] * ez[idx] + cb[idx] * (curlH - jz)
        }
      }

      // Compute electromagnetic energy diagnostic
      eEnergy = 0.0
      mEnergy = 0.0
      for (i in ez.indices) {
        val v = ez[i]
        if (!v.isFinite()) {
          stable = false
          diag = "Non-finite Ez encountered at step ${n + 1} (CFL S=$courant)"
          break
        }
        val a = abs(v)
        if (a > maxEz) maxEz = a
        eEnergy += 0.5 * epsField[i] * v * v * dA
      }
      if (!stable) break
      for (i in hx.indices) {
        val v = hx[i]
        if (!v.isFinite()) { stable = false; break }
        mEnergy += 0.5 * muHx[i] * v * v * dA
      }
      for (i in hy.indices) {
        val v = hy[i]
        if (!v.isFinite()) { stable = false; break }
        mEnergy += 0.5 * muHy[i] * v * v * dA
      }
      energyHist[n] = eEnergy + mEnergy
    }

    return SparseResult.Ok(
      MaxwellFdtd2DSolution(
        grid = grid,
        ezData = ez,
        hxData = hx,
        hyData = hy,
        stepsCompleted = steps,
        finalTime = steps * dt,
        dt = dt,
        cflLimitDt = cflDt,
        courantNumber = courant,
        cflSatisfied = cflSatisfied,
        electricEnergy = eEnergy,
        magneticEnergy = mEnergy,
        totalEnergy = eEnergy + mEnergy,
        maxAbsEz = maxEz,
        peakEnergyHistory = energyHist,
        stable = stable && (eEnergy + mEnergy).isFinite(),
        diagnostic = diag,
      ),
    )
  }
}
