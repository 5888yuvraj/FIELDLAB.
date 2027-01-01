package com.example.physics.electromagnetism

import com.example.physics.foundations.EmFdtdBoundaryCondition
import com.example.physics.foundations.EmFieldTensor
import com.example.physics.foundations.Grid2D
import com.example.physics.foundations.PhysicalConstants
import com.example.physics.math.Complex
import com.example.physics.math.Vec3
import com.example.physics.plasma.MhdDiagnosticsResult
import com.example.physics.plasma.MhdParameters
import com.example.physics.plasma.MhdWaveSpeedsResult
import com.example.physics.plasma.PlasmaAndMhdEngine
import com.example.physics.plasma.PlasmaParameters
import com.example.physics.plasma.PlasmaResult
import com.example.physics.plasma.PlasmaScalesResult
import com.example.physics.plasma.StixParametersResult
import com.example.physics.relativity.BoostedEmFieldsResult
import com.example.physics.relativity.RelativityEngine
import com.example.physics.relativity.RelativityResult
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure Kotlin/JVM facade for Branch EM Group `EM-G` (`EM87–EM105`): boundary conditions,
 * waveguides, cavities, antennas, scattering, skin effect, dielectric/magnetic loss & dispersion,
 * plasma oscillations & waves, MHD, relativistic EM & tensors, Larmor/synchrotron/Cherenkov radiation,
 * and 2D `TM_z` FDTD computational EM.
 *
 * Reuses [MagnetostaticsAndInductionEngine], [MaxwellFdtdAndWaveguideEngine], [PlasmaAndMhdEngine],
 * [RelativityEngine], and [EmFieldTensor].
 */
object AdvancedEmFacade {
  private const val C = PhysicalConstants.SPEED_OF_LIGHT_C
  private const val EPS0 = PhysicalConstants.VACUUM_PERMITTIVITY_EPS0
  private const val MU0 = PhysicalConstants.VACUUM_PERMEABILITY_MU0
  private const val E_CHARGE = PhysicalConstants.ELEMENTARY_CHARGE_E

  data class IndependentBoundaryResult(
    val electrostatic: ElectrostaticBoundaryResult,
    val magnetostatic: MagneticBoundaryResult,
    val allSatisfied: Boolean,
  )

  /**
   * `EM87`: Evaluates planar interface boundary conditions from **independently specified**
   * medium-1 and medium-2 fields (zero manufacturing of `E₂` or `B₂`, so violations fail honestly).
   * Reuses [ElectrostaticsFieldEngine.verifyBoundaryConditions] and
   * [MagnetostaticsAndInductionEngine.verifyBoundaryConditions].
   */
  fun evaluateIndependentBoundary(
    epsR1: Double,
    epsR2: Double,
    e1NormVPerM: Double,
    e1TangVPerM: Double,
    e2NormVPerM: Double,
    e2TangVPerM: Double,
    sigmaFreeCPerM2: Double,
    muR1: Double,
    muR2: Double,
    b1NormT: Double,
    b1TangT: Double,
    b2NormT: Double,
    b2TangT: Double,
    kFreeAPerM: Double,
    tol: Double = 1e-3,
  ): EmResult<IndependentBoundaryResult> {
    val normal = Vec3(0.0, 0.0, 1.0)
    val eRes = when (
      val r = ElectrostaticsFieldEngine.verifyBoundaryConditions(
        e1VPerM = Vec3(e1TangVPerM, 0.0, e1NormVPerM),
        e2VPerM = Vec3(e2TangVPerM, 0.0, e2NormVPerM),
        epsR1 = epsR1,
        epsR2 = epsR2,
        unitNormal1To2 = normal,
        freeSurfaceChargeCPerM2 = sigmaFreeCPerM2,
        tol = tol,
      )
    ) {
      is EmResult.Ok -> r.value
      is EmResult.Err -> return r
    }
    // n̂ × (H_2 - H_1) = K_free; for n̂ = ẑ and H along x̂, ẑ × x̂ = ŷ => K_free along ŷ
    val mRes = when (
      val r = MagnetostaticsAndInductionEngine.verifyBoundaryConditions(
        b1T = Vec3(b1TangT, 0.0, b1NormT),
        b2T = Vec3(b2TangT, 0.0, b2NormT),
        muR1 = muR1,
        muR2 = muR2,
        unitNormal1To2 = normal,
        freeSurfaceCurrentAPerM = Vec3(0.0, kFreeAPerM, 0.0),
        tol = tol,
      )
    ) {
      is EmResult.Ok -> r.value
      is EmResult.Err -> return r
    }
    return EmResult.Ok(IndependentBoundaryResult(eRes, mRes, eRes.satisfied && mRes.satisfied))
  }

  /** Legacy helper updated to accept independent `b2` components directly (never manufactures `b2`). */
  fun evaluateBoundary(
    b1NormalT: Double,
    b1TangT: Double,
    b2NormalT: Double,
    b2TangT: Double,
    muR1: Double,
    muR2: Double,
    kFreeAPerM: Double = 0.0,
    tol: Double = 1e-3,
  ): EmResult<MagneticBoundaryResult> = MagnetostaticsAndInductionEngine.verifyBoundaryConditions(
    b1T = Vec3(b1TangT, 0.0, b1NormalT),
    b2T = Vec3(b2TangT, 0.0, b2NormalT),
    muR1 = muR1,
    muR2 = muR2,
    unitNormal1To2 = Vec3(0.0, 0.0, 1.0),
    freeSurfaceCurrentAPerM = Vec3(0.0, kFreeAPerM, 0.0),
    tol = tol,
  )

  /** `EM88`: Rectangular or circular waveguide mode via [MaxwellFdtdAndWaveguideEngine]. */
  fun evaluateWaveguide(
    aCm: Double,
    bCm: Double,
    freqGhz: Double,
    isCircular: Boolean,
    isTe: Boolean,
    m: Int,
    n: Int,
    epsR: Double = 1.0,
  ): EmResult<WaveguideModeResult> {
    val type = if (isTe) WaveguideModeType.TE else WaveguideModeType.TM
    return if (isCircular) {
      MaxwellFdtdAndWaveguideEngine.circularWaveguideMode(aCm * 1e-2, type, m, n, freqGhz * 1e9, relativePermittivity = epsR)
    } else {
      MaxwellFdtdAndWaveguideEngine.rectangularWaveguideMode(aCm * 1e-2, bCm * 1e-2, type, m, n, freqGhz * 1e9, relativePermittivity = epsR)
    }
  }

  data class WaveguideDispersionSweep(
    val mode: WaveguideModeResult,
    val freqSweepGhz: DoubleArray,
    val betaCurveRadPerM: DoubleArray,
    val alphaCurveNpPerM: DoubleArray,
  )

  /** `EM88`: Computes waveguide mode dispersion curves `β(f)` and `α(f)` around cutoff `f_c`. */
  fun evaluateWaveguideDispersion(
    aCm: Double,
    bCm: Double,
    freqGhz: Double,
    isCircular: Boolean,
    isTe: Boolean,
    m: Int,
    n: Int,
    epsR: Double = 1.0,
  ): EmResult<WaveguideDispersionSweep> {
    val active = when (val r = evaluateWaveguide(aCm, bCm, freqGhz, isCircular, isTe, m, n, epsR)) {
      is EmResult.Ok -> r.value
      is EmResult.Err -> return r
    }
    val fcGhz = active.cutoffFrequencyHz * 1e-9
    val fMax = maxOf(fcGhz * 2.5, freqGhz * 1.4, 2.0)
    val fMin = maxOf(0.5, fcGhz * 0.25)
    val pts = 60
    val fs = DoubleArray(pts) { fMin + it * (fMax - fMin) / (pts - 1) }
    val betas = DoubleArray(pts)
    val alphas = DoubleArray(pts)
    val cMed = C / sqrt(epsR)
    val kc = active.cutoffWavenumberRadPerM
    for (i in 0 until pts) {
      val k = 2.0 * PI * fs[i] * 1e9 / cMed
      val diff = k * k - kc * kc
      if (diff >= 0.0) {
        betas[i] = sqrt(diff)
        alphas[i] = 0.0
      } else {
        betas[i] = 0.0
        alphas[i] = sqrt(-diff)
      }
    }
    return EmResult.Ok(WaveguideDispersionSweep(active, fs, betas, alphas))
  }

  /** `EM89`: Rectangular PEC resonant cavity eigenfrequency via [MaxwellFdtdAndWaveguideEngine.rectangularCavityMode]. */
  fun evaluateCavity(aCm: Double, bCm: Double, dCm: Double, m: Int, n: Int, p: Int, epsR: Double = 1.0): EmResult<CavityModeResult> =
    MaxwellFdtdAndWaveguideEngine.rectangularCavityMode(aCm * 1e-2, bCm * 1e-2, dCm * 1e-2, m, n, p, epsR)

  data class CavitySpectrumResult(
    val active: CavityModeResult,
    val modes: List<CavityModeResult>,
  )

  /** `EM89`: Active eigenmode plus sorted neighboring `(m,n,p)` resonant frequencies. */
  fun evaluateCavitySpectrum(
    aCm: Double,
    bCm: Double,
    dCm: Double,
    m: Int,
    n: Int,
    p: Int,
    epsR: Double = 1.0,
  ): EmResult<CavitySpectrumResult> {
    val active = when (val r = evaluateCavity(aCm, bCm, dCm, m, n, p, epsR)) {
      is EmResult.Ok -> r.value
      is EmResult.Err -> return r
    }
    val list = mutableListOf<CavityModeResult>()
    for (mm in 0..2) {
      for (nn in 0..2) {
        for (pp in 0..2) {
          val zeros = (if (mm == 0) 1 else 0) + (if (nn == 0) 1 else 0) + (if (pp == 0) 1 else 0)
          if (zeros <= 1) {
            (evaluateCavity(aCm, bCm, dCm, mm, nn, pp, epsR) as? EmResult.Ok)?.value?.let { list.add(it) }
          }
        }
      }
    }
    val sorted = list.sortedBy { it.resonantFrequencyHz }.take(12).toMutableList()
    if (sorted.none { it.m == active.m && it.n == active.n && it.p == active.p }) {
      sorted.add(active)
      sorted.sortBy { it.resonantFrequencyHz }
    }
    return EmResult.Ok(CavitySpectrumResult(active, sorted))
  }

  data class AntennaPatternResult(
    val antenna: DipoleAntennaResult,
    val reactiveNearFieldM: Double,
    val radiatingNearFieldM: Double,
    val thetaDeg: DoubleArray,
    val gainPattern: DoubleArray,
  )

  /** `EM90–EM92`: Short & half-wave dipole antennas, radiation patterns, near-field vs Fraunhofer zones. */
  fun evaluateAntenna(freqMhz: Double, currentA: Double, isHalfWave: Boolean, rangeM: Double = 10.0): EmResult<AntennaPatternResult> {
    val fHz = freqMhz * 1e6
    val lambda = C / fHz
    val ant = when (val res = if (isHalfWave) {
      MaxwellFdtdAndWaveguideEngine.halfWaveDipoleAntenna(fHz, currentA, rangeM)
    } else {
      MaxwellFdtdAndWaveguideEngine.shortDipoleAntenna(0.05 * lambda, fHz, currentA, rangeM)
    }) {
      is EmResult.Ok -> res.value
      is EmResult.Err -> return res
    }
    val dLen = if (isHalfWave) 0.5 * lambda else 0.05 * lambda
    val reactiveNear = 0.62 * sqrt(dLen * dLen * dLen / lambda)
    val radiatingNear = ant.fraunhoferDistanceM
    val n = 73
    val thetas = DoubleArray(n) { it * 180.0 / (n - 1) }
    val pattern = DoubleArray(n) { idx ->
      val th = thetas[idx] * PI / 180.0
      val s = sin(th)
      if (!isHalfWave || abs(s) < 1e-4) s * s
      else {
        val f = cos(0.5 * PI * cos(th)) / s
        (f * f).coerceIn(0.0, 1.0)
      }
    }
    return EmResult.Ok(AntennaPatternResult(ant, reactiveNear, radiatingNear, thetas, pattern))
  }

  data class NearFarFieldDecayResult(
    val wavelengthM: Double,
    val reactiveBoundaryM: Double,
    val crossoverLambdaOver2PiM: Double,
    val fraunhoferDistanceM: Double,
    val probeRangeM: Double,
    val regionLabel: String,
    val logROverLambdaSweep: DoubleArray,
    val logReactiveCurve: DoubleArray,
    val logInductionCurve: DoubleArray,
    val logRadiationCurve: DoubleArray,
    val logTotalEThetaCurve: DoubleArray,
  )

  /**
   * `EM92`: Spatial distance decay of Hertzian dipole `E_θ(r, θ=90°)` terms:
   * - Electrostatic / reactive near-field: `1 / (kr)³`
   * - Induction field: `1 / (kr)²`
   * - Radiation far-field: `1 / (kr)`
   * Note: uses canonical short-dipole `kr` terms as spatial decay reference alongside `R_F = 2D²/λ` for the selected dipole.
   */
  fun evaluateDipoleNearFarField(
    freqMhz: Double,
    currentA: Double,
    isHalfWave: Boolean,
    probeRangeM: Double,
  ): EmResult<NearFarFieldDecayResult> {
    if (!freqMhz.isFinite() || freqMhz <= 0.0 || !currentA.isFinite() || currentA < 0.0 || !probeRangeM.isFinite() || probeRangeM <= 0.0) {
      return EmResult.Err(EmFailure.InvalidInput("Require positive f, range, and non-negative current"))
    }
    val antRes = evaluateAntenna(freqMhz, currentA, isHalfWave, probeRangeM)
    val ant = when (antRes) {
      is EmResult.Ok -> antRes.value
      is EmResult.Err -> return antRes
    }
    val lam = C / (freqMhz * 1e6)
    val crossover = lam / (2.0 * PI)
    val rF = maxOf(ant.radiatingNearFieldM, 2.0 * lam)
    val region = when {
      probeRangeM < crossover -> "Reactive Near-Field (1/r³)"
      probeRangeM < rF -> "Radiating Near / Fresnel (1/r²)"
      else -> "Fraunhofer Far-Field (1/r)"
    }
    val n = 61
    val logRLam = DoubleArray(n) { -1.5 + it * (3.0 / (n - 1)) } // r/λ from ~0.032 to ~31.6
    val logReac = DoubleArray(n)
    val logInd = DoubleArray(n)
    val logRad = DoubleArray(n)
    val logTot = DoubleArray(n)
    for (i in 0 until n) {
      val rOverLam = 10.0.pow(logRLam[i])
      val kr = 2.0 * PI * rOverLam
      val inv1 = 1.0 / kr
      val inv2 = inv1 * inv1
      val inv3 = inv2 * inv1
      // |1/(kr) + j/(kr)² - 1/(kr)³| -> real = (1/kr - 1/kr³), imag = 1/kr²
      val tot = hypot(inv1 - inv3, inv2)
      logReac[i] = log10(inv3).coerceIn(-8.0, 4.0)
      logInd[i] = log10(inv2).coerceIn(-8.0, 4.0)
      logRad[i] = log10(inv1).coerceIn(-8.0, 4.0)
      logTot[i] = log10(tot).coerceIn(-8.0, 4.0)
    }
    return EmResult.Ok(
      NearFarFieldDecayResult(
        wavelengthM = lam,
        reactiveBoundaryM = ant.reactiveNearFieldM,
        crossoverLambdaOver2PiM = crossover,
        fraunhoferDistanceM = ant.radiatingNearFieldM,
        probeRangeM = probeRangeM,
        regionLabel = region,
        logROverLambdaSweep = logRLam,
        logReactiveCurve = logReac,
        logInductionCurve = logInd,
        logRadiationCurve = logRad,
        logTotalEThetaCurve = logTot,
      ),
    )
  }

  data class MieCoreResult(
    val qSca: Double,
    val qExt: Double,
    val gAsymmetry: Double,
    val nTerms: Int,
  )

  data class ScatteringResult(
    val sizeParameterX: Double,
    val relativeRefractiveIndex: Double,
    val regime: String,
    val qSca: Double,
    val qExt: Double,
    val gAsymmetry: Double,
    val rayleighQSca: Double,
    val sigmaScaNm2: Double,
    val nMieTerms: Int,
    val lambdaSweepNm: DoubleArray,
    val qScaCurve: DoubleArray,
  )

  private fun mieCoefficient(u: Double, w: Double): Complex {
    if (u == 0.0) return Complex.ZERO
    return if (abs(w) >= abs(u)) {
      val r = u / w
      val d = 1.0 + r * r
      Complex((r * r) / d, r / d)
    } else {
      val r = w / u
      val d = 1.0 + r * r
      Complex(1.0 / d, r / d)
    }
  }

  /**
   * Exact Lorenz–Mie series for a homogeneous, nonabsorbing sphere of real relative refractive
   * index `m = n_p / n_m > 0` and size parameter `x = 2πa / λ > 0` (Bohren & Huffman Ch. 4).
   *
   * - Downward recurrence for `D_n(mx) = ψ_n'(mx) / ψ_n(mx)`.
   * - Rescaled Miller downward recurrence for `ψ_n(x)` (prevents upward cancellation for `n > x`).
   * - Upward recurrence for `χ_n(x) = -x y_n(x)`.
   * - Overflow-safe real-numerator coefficient form enforcing exact `Q_ext = Q_sca` for real `m`.
   */
  internal fun computeMieSphere(x: Double, mRel: Double, nOverride: Int? = null): EmResult<MieCoreResult> {
    if (!x.isFinite() || x <= 0.0 || !mRel.isFinite() || mRel <= 0.0) {
      return EmResult.Err(EmFailure.InvalidInput("Require finite size parameter x > 0 and refractive index m > 0"))
    }
    if (x > 200.0) {
      return EmResult.Err(EmFailure.InvalidInput("Size parameter x must be <= 200 for bounded series"))
    }
    if (abs(mRel - 1.0) < 1e-12) {
      return EmResult.Ok(MieCoreResult(qSca = 0.0, qExt = 0.0, gAsymmetry = 0.0, nTerms = 1))
    }
    if (x < 1e-3 && nOverride == null) {
      val m2 = mRel * mRel
      val k = (m2 - 1.0) / (m2 + 2.0)
      val qR = (8.0 / 3.0) * x.pow(4.0) * k * k
      return EmResult.Ok(MieCoreResult(qSca = qR, qExt = qR, gAsymmetry = 0.0, nTerms = 1))
    }

    val y = mRel * x
    val nStop = (nOverride ?: ceil(x + 4.0 * x.pow(1.0 / 3.0) + 2.0).toInt()).coerceIn(1, 300)
    val nMaxD = maxOf(nStop, ceil(y).toInt()) + 25

    // 1. Logarithmic derivative D_n(y) = ψ_n'(y)/ψ_n(y) via downward recurrence
    val dArr = DoubleArray(nStop + 1)
    var dCur = 0.0
    for (n in nMaxD downTo 1) {
      val rn = n / y
      val denom = dCur + rn
      dCur = if (abs(denom) > 1e-30) rn - 1.0 / denom else rn - 1.0 / 1e-30
      if (n - 1 in 1..nStop) dArr[n - 1] = dCur
    }

    // 2. Riccati-Bessel ψ_n(x) via rescaled Miller downward recurrence
    val mStart = nStop + maxOf(30, ceil(3.0 * sqrt(nStop.toDouble())).toInt())
    val psi = DoubleArray(nStop + 1)
    var pNext = 0.0
    var pCurr = 1.0
    for (n in mStart downTo 1) {
      if (n <= nStop) psi[n] = pCurr
      val pPrev = ((2.0 * n + 1.0) / x) * pCurr - pNext
      pNext = pCurr
      pCurr = pPrev
      if (abs(pCurr) > 1e150) {
        pCurr *= 1e-150
        pNext *= 1e-150
        for (k in n..nStop) psi[k] *= 1e-150
      }
    }
    psi[0] = pCurr
    val sinX = sin(x)
    val cosX = cos(x)
    val scale = if (x < 1.0 || abs(sinX) >= abs(cosX)) {
      sinX / psi[0]
    } else {
      val psi1Exact = sinX / x - cosX
      psi1Exact / psi[1]
    }
    for (n in 0..nStop) psi[n] *= scale

    // 3. Upward recurrence for χ_n(x) and exact Mie coefficients a_n, b_n
    var chiPrev = -sinX
    var chiCurr = cosX
    val aCoeffs = Array(nStop + 1) { Complex.ZERO }
    val bCoeffs = Array(nStop + 1) { Complex.ZERO }
    var sumSca = 0.0
    var sumExt = 0.0
    var activeTerms = 0

    for (n in 1..nStop) {
      val chiN = ((2.0 * n - 1.0) / x) * chiCurr - chiPrev
      if (!chiN.isFinite() || abs(chiN) > 1e200) break
      val alpha = dArr[n] / mRel + n / x
      val beta = mRel * dArr[n] + n / x
      val ua = alpha * psi[n] - psi[n - 1]
      val wa = alpha * chiN - chiCurr
      val ub = beta * psi[n] - psi[n - 1]
      val wb = beta * chiN - chiCurr

      val an = mieCoefficient(ua, wa)
      val bn = mieCoefficient(ub, wb)
      aCoeffs[n] = an
      bCoeffs[n] = bn
      val w = 2.0 * n + 1.0
      sumSca += w * (an.absSquared() + bn.absSquared())
      sumExt += w * (an.re + bn.re)
      activeTerms = n

      chiPrev = chiCurr
      chiCurr = chiN
    }

    val invX2 = 2.0 / (x * x)
    val qSca = (invX2 * sumSca).coerceAtLeast(0.0)
    val qExt = (invX2 * sumExt).coerceAtLeast(0.0)
    var sumG = 0.0
    for (n in 1..activeTerms) {
      val an = aCoeffs[n]
      val bn = bCoeffs[n]
      sumG += ((2.0 * n + 1.0) / (n.toDouble() * (n + 1.0))) * (an.re * bn.re + an.im * bn.im)
      if (n < activeTerms) {
        val an1 = aCoeffs[n + 1]
        val bn1 = bCoeffs[n + 1]
        sumG += (n.toDouble() * (n + 2.0) / (n + 1.0)) *
          ((an.re * an1.re + an.im * an1.im) + (bn.re * bn1.re + bn.im * bn1.im))
      }
    }
    val g = if (qSca > 0.0) ((4.0 / (x * x * qSca)) * sumG).coerceIn(-1.0, 1.0) else 0.0
    return EmResult.Ok(MieCoreResult(qSca = qSca, qExt = qExt, gAsymmetry = g, nTerms = activeTerms))
  }

  /**
   * `EM93`: Exact homogeneous-sphere Lorenz–Mie scattering (`Q_sca`, `Q_ext`, `g`) for real
   * relative refractive index `m = n_p / n_m` in a nonabsorbing host medium.
   * Scope note: omits absorption (`Im(m) = 0`), nonspherical shapes, and multiple scattering.
   */
  fun evaluateScattering(
    particleRadiusNm: Double,
    wavelengthNm: Double,
    relativeRefractiveIndex: Double = 1.50,
  ): EmResult<ScatteringResult> {
    if (!particleRadiusNm.isFinite() || particleRadiusNm <= 0.0 ||
      !wavelengthNm.isFinite() || wavelengthNm <= 0.0 ||
      !relativeRefractiveIndex.isFinite() || relativeRefractiveIndex <= 0.0
    ) {
      return EmResult.Err(EmFailure.InvalidInput("Require finite positive radius, wavelength, and refractive index"))
    }
    val x = 2.0 * PI * particleRadiusNm / wavelengthNm
    val mie = when (val r = computeMieSphere(x, relativeRefractiveIndex)) {
      is EmResult.Ok -> r.value
      is EmResult.Err -> return r
    }
    val m2 = relativeRefractiveIndex * relativeRefractiveIndex
    val kRay = (m2 - 1.0) / (m2 + 2.0)
    val qRay = (8.0 / 3.0) * x.pow(4.0) * kRay * kRay
    val regime = when {
      abs(relativeRefractiveIndex - 1.0) < 1e-6 -> "Index-Matched (m = 1)"
      x < 0.1 -> "Rayleigh Limit (Q ∝ x⁴)"
      x < 10.0 -> "Mie Regime"
      else -> "Large-Sphere Mie (Q → 2)"
    }
    val n = 50
    val lMin = 250.0
    val lMax = 850.0
    val lams = DoubleArray(n) { lMin + it * (lMax - lMin) / (n - 1) }
    val qs = DoubleArray(n) { idx ->
      val xi = 2.0 * PI * particleRadiusNm / lams[idx]
      (computeMieSphere(xi, relativeRefractiveIndex) as? EmResult.Ok)?.value?.qSca ?: 0.0
    }
    val sigmaNm2 = mie.qSca * PI * particleRadiusNm * particleRadiusNm
    return EmResult.Ok(
      ScatteringResult(
        sizeParameterX = x,
        relativeRefractiveIndex = relativeRefractiveIndex,
        regime = regime,
        qSca = mie.qSca,
        qExt = mie.qExt,
        gAsymmetry = mie.gAsymmetry,
        rayleighQSca = qRay,
        sigmaScaNm2 = sigmaNm2,
        nMieTerms = mie.nTerms,
        lambdaSweepNm = lams,
        qScaCurve = qs,
      ),
    )
  }

  data class SkinEffectResult(
    val wave: LossyPlaneWaveResult,
    val logFreqSweepHz: DoubleArray,
    val skinDepthSweepMm: DoubleArray,
    val depthSweepMm: DoubleArray,
    val attenuationProfile: DoubleArray,
  )

  /** `EM94`: Conductor skin effect reusing [MaxwellFdtdAndWaveguideEngine.analyzeLossyPlaneWave]. */
  fun evaluateSkinEffect(freqMhz: Double, conductivitySPerM: Double, muR: Double = 1.0): EmResult<SkinEffectResult> {
    if (!freqMhz.isFinite() || freqMhz <= 0.0 || !conductivitySPerM.isFinite() || conductivitySPerM <= 0.0 || !muR.isFinite() || muR <= 0.0) {
      return EmResult.Err(EmFailure.InvalidInput("Require positive f, conductivity σ, and μ_r"))
    }
    val wave = when (val r = MaxwellFdtdAndWaveguideEngine.analyzeLossyPlaneWave(freqMhz * 1e6, 1.0, muR, conductivitySPerM)) {
      is EmResult.Ok -> r.value
      is EmResult.Err -> return r
    }
    val n = 50
    val lfs = DoubleArray(n) { 3.0 + it * 0.14 } // 1 kHz .. ~10 GHz
    val deltasMm = DoubleArray(n) { idx ->
      val w = (MaxwellFdtdAndWaveguideEngine.analyzeLossyPlaneWave(10.0.pow(lfs[idx]), 1.0, muR, conductivitySPerM) as? EmResult.Ok)?.value
      ((w?.skinDepthM ?: 0.0) * 1e3).coerceAtMost(1000.0)
    }
    val dMm = wave.skinDepthM * 1e3
    val zMaxMm = if (dMm.isFinite() && dMm > 0.0) (dMm * 4.0).coerceIn(1e-4, 500.0) else 10.0
    val zs = DoubleArray(n) { it * zMaxMm / (n - 1) }
    val atten = DoubleArray(n) { idx -> exp(-wave.attenuationAlphaNpPerM * zs[idx] * 1e-3) }
    return EmResult.Ok(SkinEffectResult(wave, lfs, deltasMm, zs, atten))
  }

  data class DielectricLossResult(
    val wave: LossyPlaneWaveResult,
    val epsReal: Double,
    val epsImagEffective: Double,
    val logFreqSweepHz: DoubleArray,
    val tanDeltaSweep: DoubleArray,
  )

  /**
   * `EM95`: Imperfect-dielectric loss tangent `tan δ = σ / (ω ε₀ ε_r)` and `ε'' = σ / (ω ε₀)`.
   * Scope note: constant-`σ` conductive dielectric model (omits dipolar Debye relaxation peaks).
   */
  fun evaluateDielectricLoss(freqMhz: Double, epsR: Double, sigmaSPerM: Double): EmResult<DielectricLossResult> {
    if (!freqMhz.isFinite() || freqMhz <= 0.0 || !epsR.isFinite() || epsR < 1.0 || !sigmaSPerM.isFinite() || sigmaSPerM < 0.0) {
      return EmResult.Err(EmFailure.InvalidInput("Require f > 0, epsR >= 1, sigma >= 0"))
    }
    val fHz = freqMhz * 1e6
    val wave = when (val r = MaxwellFdtdAndWaveguideEngine.analyzeLossyPlaneWave(fHz, epsR, 1.0, sigmaSPerM)) {
      is EmResult.Ok -> r.value
      is EmResult.Err -> return r
    }
    val epsImag = sigmaSPerM / (2.0 * PI * fHz * EPS0)
    val n = 50
    val lfs = DoubleArray(n) { 5.0 + it * 0.12 } // 100 kHz .. 100 GHz
    val tans = DoubleArray(n) { idx ->
      val w = (MaxwellFdtdAndWaveguideEngine.analyzeLossyPlaneWave(10.0.pow(lfs[idx]), epsR, 1.0, sigmaSPerM) as? EmResult.Ok)?.value
      (w?.lossTangent ?: 0.0).coerceAtMost(100.0)
    }
    return EmResult.Ok(DielectricLossResult(wave, epsR, epsImag, lfs, tans))
  }

  data class LossAndDispersionResult(
    val wave: LossyPlaneWaveResult,
    val muReal: Double,
    val muImag: Double,
    val logFreqSweep: DoubleArray,
    val curveA: DoubleArray,
    val curveB: DoubleArray,
  )

  /**
   * `EM96`: Single-pole Debye/Snoek magnetic permeability relaxation
   * `μ*(ω) = 1 + (μ_s - 1)/(1 + j f/f_r)`.
   * Scope note: linear single-pole relaxation (omits domain-wall resonance and saturation).
   */
  fun evaluateSkinDielectricDispersion(
    freqMhz: Double,
    epsR: Double,
    sigmaSPerM: Double,
    muStatic: Double = 200.0,
    relaxFreqMhz: Double = 50.0,
  ): EmResult<LossAndDispersionResult> {
    if (!freqMhz.isFinite() || freqMhz <= 0.0 || !muStatic.isFinite() || muStatic < 1.0 || !relaxFreqMhz.isFinite() || relaxFreqMhz <= 0.0) {
      return EmResult.Err(EmFailure.InvalidInput("Require positive f, f_relax, and muStatic >= 1"))
    }
    val fHz = freqMhz * 1e6
    val wave = when (val res = MaxwellFdtdAndWaveguideEngine.analyzeLossyPlaneWave(fHz, epsR, 1.0, sigmaSPerM)) {
      is EmResult.Ok -> res.value
      is EmResult.Err -> return res
    }
    val fRelax = relaxFreqMhz * 1e6
    val x = fHz / fRelax
    val muReal = 1.0 + (muStatic - 1.0) / (1.0 + x * x)
    val muImag = (muStatic - 1.0) * x / (1.0 + x * x)
    val n = 50
    val lfs = DoubleArray(n) { 4.0 + it * 0.14 } // 10 kHz .. 100 GHz
    val muP = DoubleArray(n) { idx ->
      val xr = 10.0.pow(lfs[idx]) / fRelax
      1.0 + (muStatic - 1.0) / (1.0 + xr * xr)
    }
    val muPP = DoubleArray(n) { idx ->
      val xr = 10.0.pow(lfs[idx]) / fRelax
      (muStatic - 1.0) * xr / (1.0 + xr * xr)
    }
    return EmResult.Ok(LossAndDispersionResult(wave, muReal, muImag, lfs, muP, muPP))
  }

  data class PlasmaOverview(
    val scales: PlasmaScalesResult,
    val epsRealAtFreq: Double,
    val isCutoff: Boolean,
    val stix: StixParametersResult,
    val ratioSweep: DoubleArray,
    val oModeN2: DoubleArray,
    val xModeN2: DoubleArray,
  )

  /** `EM97`, `EM98`: Plasma oscillations & magnetized EM wave dispersion reusing [PlasmaAndMhdEngine]. */
  fun evaluatePlasma(logDensityM3: Double, bFieldT: Double, freqRatioToFpe: Double): EmResult<PlasmaOverview> {
    val ne = 10.0.pow(logDensityM3.coerceIn(10.0, 22.0))
    val params = PlasmaParameters(
      electronDensityM3 = ne,
      electronTempK = 1e5,
      ionTempK = 5e4,
      bFieldMagT = bFieldT.coerceAtLeast(0.01),
      ionMassKg = PhysicalConstants.PROTON_MASS_KG,
    )
    val scales = when (val res = PlasmaAndMhdEngine.computePlasmaScales(params)) {
      is PlasmaResult.Ok -> res.value
      is PlasmaResult.Err -> return EmResult.Err(EmFailure.InvalidInput("Plasma scale calculation failed"))
    }
    val omega = scales.electronPlasmaFreqRadPerS * freqRatioToFpe.coerceAtLeast(0.1)
    val cold = when (val res = PlasmaAndMhdEngine.unmagnetizedColdPlasmaDielectric(omega, scales.electronPlasmaFreqRadPerS)) {
      is PlasmaResult.Ok -> res.value
      is PlasmaResult.Err -> return EmResult.Err(EmFailure.InvalidInput("Cold plasma dielectric failed"))
    }
    val stix = when (val res = PlasmaAndMhdEngine.stixParameters(omega, bFieldT.coerceAtLeast(0.01), ne, PhysicalConstants.PROTON_MASS_KG)) {
      is PlasmaResult.Ok -> res.value
      is PlasmaResult.Err -> return EmResult.Err(EmFailure.InvalidInput("Stix parameters failed"))
    }
    val n = 48
    val ratios = DoubleArray(n) { 0.4 + it * 0.08 }
    val oN2 = DoubleArray(n)
    val xN2 = DoubleArray(n)
    for (i in 0 until n) {
      val w = scales.electronPlasmaFreqRadPerS * ratios[i]
      val st = (PlasmaAndMhdEngine.stixParameters(w, bFieldT.coerceAtLeast(0.01), ne, PhysicalConstants.PROTON_MASS_KG) as? PlasmaResult.Ok)?.value
      oN2[i] = (st?.oModeNSquared ?: 0.0).coerceIn(-1.5, 2.5)
      xN2[i] = (st?.xModeNSquared ?: 0.0).coerceIn(-1.5, 2.5)
    }
    return EmResult.Ok(PlasmaOverview(scales, cold.epsR.re, cold.isCutoff, stix, ratios, oN2, xN2))
  }

  data class MhdOverview(
    val diagnostics: MhdDiagnosticsResult,
    val wavesAtAngle: MhdWaveSpeedsResult,
    val massDensityKgPerM3: Double,
    val angleDeg: DoubleArray,
    val vFastKmps: DoubleArray,
    val vAlfvenKmps: DoubleArray,
    val vSlowKmps: DoubleArray,
  )

  /**
   * `EM99`: Magnetohydrodynamics diagnostics & Friedrichs wave-speed diagram via [PlasmaAndMhdEngine].
   * When using [evaluateMhdFromDensity], density `ρ = n_e (m_p + m_e)` is derived consistently from
   * electron density assuming a quasi-neutral pure hydrogen plasma.
   */
  fun evaluateMhdFromDensity(
    logElectronDensityM3: Double,
    bFieldT: Double,
    pressurePa: Double,
    angleDeg: Double,
  ): EmResult<MhdOverview> {
    if (!logElectronDensityM3.isFinite() || !bFieldT.isFinite() || bFieldT < 0.0 ||
      !pressurePa.isFinite() || pressurePa < 0.0 || !angleDeg.isFinite()
    ) {
      return EmResult.Err(EmFailure.InvalidInput("Invalid MHD inputs"))
    }
    val ne = 10.0.pow(logElectronDensityM3.coerceIn(10.0, 22.0))
    val rho = ne * (PhysicalConstants.PROTON_MASS_KG + PhysicalConstants.ELECTRON_MASS_KG)
    return evaluateMhd(bFieldT, densityKgPerM3 = rho, pressurePa = pressurePa, angleDeg = angleDeg)
  }

  fun evaluateMhd(bFieldT: Double, densityKgPerM3: Double = 1e-12, pressurePa: Double = 1e-3, angleDeg: Double = 45.0): EmResult<MhdOverview> {
    val diag = when (val res = PlasmaAndMhdEngine.computeMhdDiagnostics(
      MhdParameters(densityKgPerM3, pressurePa, bFieldT.coerceAtLeast(1e-4), 1000.0, 1e4, 1e-5),
    )) {
      is PlasmaResult.Ok -> res.value
      is PlasmaResult.Err -> return EmResult.Err(EmFailure.InvalidInput("MHD diagnostic failed"))
    }
    val wNow = (PlasmaAndMhdEngine.mhdWaveSpeeds(diag.alfvenSpeedMps, diag.soundSpeedMps, angleDeg * PI / 180.0) as PlasmaResult.Ok).value
    val n = 61
    val angs = DoubleArray(n) { it * 180.0 / (n - 1) }
    val vf = DoubleArray(n)
    val va = DoubleArray(n)
    val vs = DoubleArray(n)
    for (i in 0 until n) {
      val ww = (PlasmaAndMhdEngine.mhdWaveSpeeds(diag.alfvenSpeedMps, diag.soundSpeedMps, angs[i] * PI / 180.0) as PlasmaResult.Ok).value
      vf[i] = ww.fastMagnetosonicSpeedMps * 1e-3
      va[i] = ww.shearAlfvenPhaseSpeedMps * 1e-3
      vs[i] = ww.slowMagnetosonicSpeedMps * 1e-3
    }
    return EmResult.Ok(MhdOverview(diag, wNow, densityKgPerM3, angs, vf, va, vs))
  }

  data class RelativisticEmOverview(
    val boosted: BoostedEmFieldsResult,
    val tensorMatrix: Array<DoubleArray>,
    val tensorAfterMatrix: Array<DoubleArray>,
    val inv1Before: Double,
    val inv2Before: Double,
    val inv1After: Double,
    val inv2After: Double,
  )

  /** `EM100`, `EM101`: Relativistic EM field boost & 4×4 `F^{μν}` / `F'^{μν}` tensor invariants via [RelativityEngine] & [EmFieldTensor]. */
  fun evaluateRelativisticEm(eY: Double, bZ: Double, betaX: Double): EmResult<RelativisticEmOverview> {
    val bx = betaX.coerceIn(-0.98, 0.98)
    val eVec = Vec3(100.0, eY, 0.0)
    val bVec = Vec3(0.0, 0.0, bZ)
    val tensorBefore = EmFieldTensor.fromFields(eVec, bVec)
    val boosted = when (val res = RelativityEngine.boostEmFields(eVec, bVec, Vec3(bx * C, 0.0, 0.0))) {
      is RelativityResult.Ok -> res.value
      is RelativityResult.Err -> return EmResult.Err(EmFailure.InvalidInput("Lorentz boost failed"))
    }
    val tensorAfter = EmFieldTensor.fromFields(boosted.ePrimeVPerM, boosted.bPrimeT)
    val matBefore = Array(4) { r -> DoubleArray(4) { c -> tensorBefore.matrix[r, c] } }
    val matAfter = Array(4) { r -> DoubleArray(4) { c -> tensorAfter.matrix[r, c] } }
    return EmResult.Ok(
      RelativisticEmOverview(
        boosted = boosted,
        tensorMatrix = matBefore,
        tensorAfterMatrix = matAfter,
        inv1Before = tensorBefore.invariantB2MinusE2OverC2(),
        inv2Before = tensorBefore.invariantEDotB(),
        inv1After = boosted.invariantB2MinusE2OverC2,
        inv2After = boosted.invariantEDotB,
      ),
    )
  }

  data class LarmorRadiationResult(
    val chargeC: Double,
    val accelMps2: Double,
    val totalPowerW: Double,
    val peakDPdOmegaWPerSr: Double,
    val thetaDeg: DoubleArray,
    val angularPatternNorm: DoubleArray,
  )

  /**
   * `EM102`: Non-relativistic Larmor radiation from an accelerating charge (`v ≪ c`, omits radiation reaction).
   * `P = q² a² / (6 π ε₀ c³)` and `dP/dΩ = (q² a² / (16 π² ε₀ c³)) sin²θ`.
   */
  fun evaluateLarmorRadiation(chargeMultiplesE: Double, logAccelMps2: Double): EmResult<LarmorRadiationResult> {
    if (!chargeMultiplesE.isFinite() || chargeMultiplesE == 0.0 || !logAccelMps2.isFinite()) {
      return EmResult.Err(EmFailure.InvalidInput("Require nonzero finite charge and finite log10(a)"))
    }
    val q = chargeMultiplesE * E_CHARGE
    val a = 10.0.pow(logAccelMps2.coerceIn(6.0, 24.0))
    val pTotal = when (val r = MaxwellFdtdAndWaveguideEngine.larmorRadiatedPowerW(q, a)) {
      is EmResult.Ok -> r.value
      is EmResult.Err -> return r
    }
    val peakDPdO = (q * q * a * a) / (16.0 * PI * PI * EPS0 * C * C * C)
    val n = 73
    val thetas = DoubleArray(n) { it * 360.0 / (n - 1) }
    val pattern = DoubleArray(n) { idx ->
      val s = sin(thetas[idx] * PI / 180.0)
      s * s
    }
    return EmResult.Ok(LarmorRadiationResult(q, a, pTotal, peakDPdO, thetas, pattern))
  }

  data class SynchrotronRadiationResult(
    val gamma: Double,
    val beta: Double,
    val bendRadiusM: Double,
    val totalPowerW: Double,
    val criticalFrequencyHz: Double,
    val criticalEnergyEv: Double,
    val beamingHalfAngleMrad: Double,
    val thetaDeg: DoubleArray,
    val beamingPatternNorm: DoubleArray,
  )

  /**
   * `EM103`: Classical relativistic synchrotron radiation (perpendicular acceleration `a ⊥ v`).
   * Exact orbital-plane (`φ = 0`) Liénard beaming distribution:
   * `dP/dΩ ∝ (cos θ - β)² / (1 - β cos θ)⁵` (Jackson Eq. 14.38).
   * Scope note: classical electrodynamics (ignores quantum photon recoil / spin flip).
   */
  fun evaluateSynchrotronRadiation(
    gamma: Double,
    bendRadiusM: Double,
    chargeMultiplesE: Double = 1.0,
  ): EmResult<SynchrotronRadiationResult> {
    if (!gamma.isFinite() || gamma <= 1.0 || !bendRadiusM.isFinite() || bendRadiusM <= 0.0 ||
      !chargeMultiplesE.isFinite() || chargeMultiplesE == 0.0
    ) {
      return EmResult.Err(EmFailure.InvalidInput("Require gamma > 1, bendRadiusM > 0, and nonzero charge"))
    }
    val q = chargeMultiplesE * E_CHARGE
    val beta = sqrt(1.0 - 1.0 / (gamma * gamma))
    val pSynch = (q * q * C * beta.pow(4.0) * gamma.pow(4.0)) / (6.0 * PI * EPS0 * bendRadiusM * bendRadiusM)
    val omegaC = 1.5 * gamma * gamma * gamma * C / bendRadiusM
    val fCrit = omegaC / (2.0 * PI)
    val eCritEv = (PhysicalConstants.PLANCK_CONSTANT_H * fCrit) / PhysicalConstants.ELECTRON_VOLT_IN_JOULES
    val beamMrad = (1.0 / gamma) * 1e3
    // Focus angular window on ±5/γ (capped at ±90°) so forward headlight beaming is clearly visible
    val spanDeg = (5.0 / gamma * 180.0 / PI).coerceIn(0.15, 90.0)
    val n = 91
    val thetas = DoubleArray(n) { -spanDeg + it * (2.0 * spanDeg / (n - 1)) }
    val raw = DoubleArray(n) { idx ->
      val th = thetas[idx] * PI / 180.0
      val ct = cos(th)
      val num = (ct - beta) * (ct - beta)
      val den = (1.0 - beta * ct).coerceAtLeast(1e-18).pow(5.0)
      num / den
    }
    val maxRaw = raw.maxOrNull()?.coerceAtLeast(1e-30) ?: 1.0
    val norm = DoubleArray(n) { raw[it] / maxRaw }
    return EmResult.Ok(SynchrotronRadiationResult(gamma, beta, bendRadiusM, pSynch, fCrit, eCritEv, beamMrad, thetas, norm))
  }

  data class RadiationOverview(
    val larmorPowerW: Double,
    val synchrotronPowerW: Double,
    val criticalEnergyEv: Double,
    val beamingAngleMrad: Double,
    val cherenkovActive: Boolean,
    val cherenkovAngleDeg: Double,
    val betaSweep: DoubleArray,
    val angleCurveDeg: DoubleArray,
  )

  /** `EM104`: Cherenkov cone threshold `βn > 1` with strict finite and subluminal checks. */
  fun evaluateExoticRadiation(accelMps2: Double, gamma: Double, bendRadiusM: Double, mediumIndexN: Double, betaParticle: Double): EmResult<RadiationOverview> {
    if (!accelMps2.isFinite() || accelMps2 < 0.0 ||
      !gamma.isFinite() || gamma <= 1.0 ||
      !bendRadiusM.isFinite() || bendRadiusM <= 0.0 ||
      !mediumIndexN.isFinite() || mediumIndexN < 1.0 ||
      !betaParticle.isFinite() || betaParticle <= 0.0 || betaParticle >= 1.0
    ) {
      return EmResult.Err(EmFailure.InvalidInput("Require finite a >= 0, gamma > 1, R > 0, n >= 1, and 0 < beta < 1"))
    }
    val pLarmor = when (val r = MaxwellFdtdAndWaveguideEngine.larmorRadiatedPowerW(E_CHARGE, accelMps2)) {
      is EmResult.Ok -> r.value
      is EmResult.Err -> return r
    }
    val beta = sqrt(1.0 - 1.0 / (gamma * gamma))
    val pSynch = (E_CHARGE * E_CHARGE * C * beta.pow(4.0) * gamma.pow(4.0)) / (6.0 * PI * EPS0 * bendRadiusM * bendRadiusM)
    val omegaC = 1.5 * gamma * gamma * gamma * C / bendRadiusM
    val eCritEv = (PhysicalConstants.PLANCK_CONSTANT_H / (2.0 * PI) * omegaC) / PhysicalConstants.ELECTRON_VOLT_IN_JOULES
    val beamMrad = (1.0 / gamma) * 1e3
    val active = betaParticle * mediumIndexN > 1.0
    val thC = if (active) acos((1.0 / (betaParticle * mediumIndexN)).coerceIn(-1.0, 1.0)) * 180.0 / PI else 0.0
    val k = 48
    val betas = DoubleArray(k) { 0.5 + it * 0.495 / (k - 1) }
    val angs = DoubleArray(k) { idx ->
      val v = betas[idx] * mediumIndexN
      if (v > 1.0) acos((1.0 / v).coerceIn(-1.0, 1.0)) * 180.0 / PI else 0.0
    }
    return EmResult.Ok(RadiationOverview(pLarmor, pSynch, eCritEv, beamMrad, active, thC, betas, angs))
  }

  /** `EM105`: Live 2D `TM_z` PEC Yee-grid FDTD simulation delegating directly to [MaxwellFdtdAndWaveguideEngine.simulateFdtd2DTmz]. */
  fun runFdtdSimulation(steps: Int, epsCenter: Double = 1.0): EmResult<Fdtd2DTmzSimulationResult> {
    val grid = Grid2D(nx = 29, ny = 29, dx = 0.01, dy = 0.01)
    val dtLimit = 1.0 / (C * sqrt(1.0 / (grid.dx * grid.dx) + 1.0 / (grid.dy * grid.dy)))
    val dt = 0.65 * dtLimit
    val cx = 0.5 * grid.lx
    val cy = 0.5 * grid.ly
    val cfg = Fdtd2DTmzConfig(
      grid = grid,
      dtS = dt,
      steps = steps.coerceIn(1, 90),
      relativePermittivity = { x, y -> if (x > 0.62 * grid.lx && epsCenter > 1.0) epsCenter else 1.0 },
      initialEzVPerM = { x, y ->
        val r2 = (x - cx) * (x - cx) + (y - cy) * (y - cy)
        exp(-r2 / (0.025 * 0.025))
      },
      boundary = EmFdtdBoundaryCondition.PEC,
    )
    return MaxwellFdtdAndWaveguideEngine.simulateFdtd2DTmz(cfg)
  }
}
