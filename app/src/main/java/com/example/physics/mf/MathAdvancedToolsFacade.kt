package com.example.physics.mf

import com.example.physics.foundations.DcGainResult
import com.example.physics.foundations.InertiaTensor
import com.example.physics.foundations.LaplaceTransferEngine
import com.example.physics.foundations.SpecialFunctions
import com.example.physics.foundations.StochasticAndStatsEngine
import com.example.physics.foundations.TimeResponseResult
import com.example.physics.math.AnalysisResult
import com.example.physics.math.CholeskyDecomposition
import com.example.physics.math.Complex
import com.example.physics.math.ComplexArray
import com.example.physics.math.ComplexFunctions
import com.example.physics.math.ConvergenceAnalysis
import com.example.physics.math.DenseMatrix
import com.example.physics.math.DenseSvdSolver
import com.example.physics.math.DerivativeScheme
import com.example.physics.math.DeterminantResult
import com.example.physics.math.EigenResult
import com.example.physics.math.ErrorPropagation
import com.example.physics.math.ExplicitRkMethod
import com.example.physics.math.ExplicitRungeKutta
import com.example.physics.math.FiniteDifference
import com.example.physics.math.FourierDirection
import com.example.physics.math.FourierNormalization
import com.example.physics.math.FourierResult
import com.example.physics.math.FourierTransform
import com.example.physics.math.GaussLegendreOrder
import com.example.physics.math.HarmonicConvention
import com.example.physics.math.LinearAlgebraResult
import com.example.physics.math.LuDecomposition
import com.example.physics.math.MatrixNorms
import com.example.physics.math.OdeStepConfig
import com.example.physics.math.OdeSystem
import com.example.physics.math.Phasors
import com.example.physics.math.Quadrature
import com.example.physics.math.QuadratureResult
import com.example.physics.math.RatioValue
import com.example.physics.math.StabilityDiagnostics
import com.example.physics.math.SvdResult
import com.example.physics.math.SymmetricEigenSolver
import com.example.physics.math.UncertainValue
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** Parameters for Group MF-D: Advanced mathematical tools (MF41–MF55). */
data class MathAdvancedToolsParams(
  // Complex numbers & functions (MF41–MF42)
  val z1Re: Double = 1.5,
  val z1Im: Double = 1.0,
  val z2Re: Double = -0.8,
  val z2Im: Double = 1.2,
  val complexFuncKind: Int = 0, // 0=exp(z), 1=sin(z), 2=z^2
  // Phasors (MF43)
  val phasorAmp: Double = 2.0,
  val phasorPhaseDeg: Double = 35.0,
  val phasorOmega: Double = 4.0,
  val phasorEngConvention: Boolean = true,
  // Fourier series & transform (MF44–MF45)
  val fourierHarmonics: Int = 5,
  val fourierWaveKind: Int = 0, // 0=Square, 1=Sawtooth, 2=Triangle
  val fftFreq1: Double = 4.0,
  val fftFreq2: Double = 11.0,
  // Laplace transform (MF46)
  val laplaceOmegaN: Double = 2.0,
  val laplaceZeta: Double = 0.35,
  // Probability & distributions (MF47–MF48)
  val probMean: Double = 0.0,
  val probSigma: Double = 1.0,
  val probKind: Int = 0, // 0=Normal, 1=Binomial(n=12,p=...), 2=Poisson(λ=...)
  val probParam: Double = 0.5,
  // Matrices, Eigen, Tensors (MF49–MF51)
  val matA11: Double = 3.0,
  val matA12: Double = 1.0,
  val matA22: Double = 2.0,
  val tensorIxz: Double = 0.4,
  // Numerical methods & stability (MF52–MF55)
  val numStepH: Double = 0.25,
  val odeDecayRate: Double = 1.0,
  val odeTEnd: Double = 2.0,
  val odeMaxSteps: Int = 64,
  val errBaseVal: Double = 4.0,
  val errSigma: Double = 0.12,
  val errPower: Double = 2.0,
  val cflSpeed: Double = 1.0,
  val cflDt: Double = 0.08,
  val cflDx: Double = 0.1,
)

/**
 * Pure-Kotlin facade for Group MF-D (`MF41–MF55`), reusing [Complex], [ComplexFunctions],
 * [Phasors], [FourierTransform], [LaplaceTransferEngine], [StochasticAndStatsEngine],
 * [SpecialFunctions], [DenseMatrix], [LuDecomposition], [SymmetricEigenSolver], [InertiaTensor],
 * [FiniteDifference], [Quadrature], [ExplicitRungeKutta], [ErrorPropagation],
 * [ConvergenceAnalysis], and [StabilityDiagnostics].
 */
object MathAdvancedToolsFacade {

  fun complexNumbers(p: MathAdvancedToolsParams): MathEvalOutput {
    val z1 = Complex(p.z1Re, p.z1Im)
    val z2 = Complex(p.z2Re, p.z2Im)
    val sum = z1 + z2
    val prod = z1 * z2
    val quot = if (!z2.isZero) ComplexFunctions.divide(z1, z2) else Complex.NAN
    return MathEvalOutput(
      equationReadout = "z₁ = ${MathFmt.complex(z1.re, z1.im, 2)},   z₂ = ${MathFmt.complex(z2.re, z2.im, 2)}",
      primaryMetrics = listOf(
        MathMetric("|z₁|", MathFmt.num(z1.abs(), 3)),
        MathMetric("arg(z₁)", MathFmt.fixed(Math.toDegrees(z1.arg()), 1), "°"),
        MathMetric("|z₁ · z₂|", MathFmt.num(prod.abs(), 3)),
      ),
      detailMetrics = listOf(
        MathMetric("z₁ + z₂", MathFmt.complex(sum.re, sum.im, 3)),
        MathMetric("z₁ · z₂", MathFmt.complex(prod.re, prod.im, 3)),
        MathMetric("z₁ / z₂", if (quot.isFinite) MathFmt.complex(quot.re, quot.im, 3) else "Undefined (z₂=0)"),
        MathMetric("z₁*", MathFmt.complex(z1.conj().re, z1.conj().im, 3)),
      ),
      visual = MathVisualPayload.ArgandPlot(
        title = "Argand Diagram: z₁, z₂, z₁+z₂, and z₁·z₂",
        vectors = listOf(
          NamedVector2D("z₁", 0.0, 0.0, z1.re, z1.im, MathColorRole.PRIMARY),
          NamedVector2D("z₂", 0.0, 0.0, z2.re, z2.im, MathColorRole.SECONDARY),
          NamedVector2D("z₁+z₂", 0.0, 0.0, sum.re, sum.im, MathColorRole.TERTIARY),
          NamedVector2D("z₁z₂", 0.0, 0.0, prod.re, prod.im, MathColorRole.WARNING),
        ),
        showUnitCircle = true,
      ),
      theorySummary = "Complex numbers combine magnitude and phase in a single algebraic object: multiplication multiplies moduli and adds arguments (angles), making rotations and wave superposition effortless.",
      assumptions = "Reuses convention-neutral Complex & ComplexFunctions.",
    )
  }

  fun complexFunctions(p: MathAdvancedToolsParams): MathEvalOutput {
    val z = Complex(p.z1Re, p.z1Im)
    val (name, fn) = when (p.complexFuncKind.coerceIn(0, 2)) {
      0 -> "exp(z)" to { w: Complex -> ComplexFunctions.exp(w) }
      1 -> "sin(z)" to { w: Complex -> ComplexFunctions.sin(w) }
      else -> "z²" to { w: Complex -> w * w }
    }
    val fz = fn(z)
    val xs = mutableListOf<Double>()
    val ys = mutableListOf<Double>()
    val r = z.abs().coerceIn(0.2, 2.5)
    for (i in 0..96) {
      val t = 2.0 * PI * i / 96.0
      val mapped = fn(Complex.fromPolar(r, t))
      if (mapped.isFinite && abs(mapped.re) < 12.0 && abs(mapped.im) < 12.0) {
        xs.add(mapped.re); ys.add(mapped.im)
      }
    }
    return MathEvalOutput(
      equationReadout = "w = $name   at z = ${MathFmt.complex(z.re, z.im, 2)}  ⇒  ${MathFmt.complex(fz.re, fz.im, 3)}",
      primaryMetrics = listOf(
        MathMetric("Re(w)", MathFmt.num(fz.re, 3)),
        MathMetric("Im(w)", MathFmt.num(fz.im, 3)),
        MathMetric("|w|", MathFmt.num(fz.abs(), 3)),
      ),
      detailMetrics = listOf(
        MathMetric("arg(w)", MathFmt.fixed(Math.toDegrees(fz.arg()), 1), "°"),
        MathMetric("Input |z|", MathFmt.num(r, 3)),
        MathMetric("Holomorphic?", "Yes (entire function)"),
      ),
      visual = MathVisualPayload.ArgandPlot(
        title = "Conformal Image of Circle |z| = ${MathFmt.fixed(r, 2)} under $name",
        vectors = listOf(
          NamedVector2D("z", 0.0, 0.0, z.re, z.im, MathColorRole.SECONDARY),
          NamedVector2D("w", 0.0, 0.0, fz.re, fz.im, MathColorRole.PRIMARY),
        ),
        curveXs = xs,
        curveYs = ys,
        showUnitCircle = true,
      ),
      theorySummary = "Holomorphic complex functions preserve local angles (conformal maps) and satisfy the Cauchy–Riemann equations; Euler's formula exp(iθ) = cos θ + i sin θ bridges exponentials and oscillations.",
      assumptions = "Reuses ComplexFunctions (exp, sin, product).",
    )
  }

  fun phasors(p: MathAdvancedToolsParams): MathEvalOutput {
    val conv = if (p.phasorEngConvention) HarmonicConvention.ENGINEERING_E_PLUS_J_OMEGA_T else HarmonicConvention.PHYSICS_E_MINUS_I_OMEGA_T
    val other = if (p.phasorEngConvention) HarmonicConvention.PHYSICS_E_MINUS_I_OMEGA_T else HarmonicConvention.ENGINEERING_E_PLUS_J_OMEGA_T
    val phaseRad = Math.toRadians(p.phasorPhaseDeg)
    val ph = Phasors.fromPolar(p.phasorAmp, phaseRad * conv.timeSign, conv)
    val converted = ph.convertConvention(other)
    val tEnd = 2.0 * PI / p.phasorOmega.coerceAtLeast(0.5) * 2.0
    val ts = List(101) { i -> tEnd * i / 100.0 }
    val sigA = ts.map { t -> ph.evaluateReal(p.phasorOmega, t) }
    val sigB = ts.map { t -> converted.evaluateReal(p.phasorOmega, t) }
    val maxDiff = ts.indices.maxOf { i -> abs(sigA[i] - sigB[i]) }
    return MathEvalOutput(
      equationReadout = "${if (p.phasorEngConvention) "e^{+jωt}" else "e^{−iωt}"}:  X = ${MathFmt.complex(ph.value.re, ph.value.im, 2)}",
      primaryMetrics = listOf(
        MathMetric("Amplitude |X|", MathFmt.num(ph.magnitude, 3)),
        MathMetric("RMS |X|/√2", MathFmt.num(ph.magnitude / sqrt(2.0), 3)),
        MathMetric("Conv Δmax", MathFmt.sci(maxDiff, 2)),
      ),
      detailMetrics = listOf(
        MathMetric("Active conv.", if (p.phasorEngConvention) "Engineering e^{+jωt}" else "Physics e^{−iωt}"),
        MathMetric("Opposite phasor", MathFmt.complex(converted.value.re, converted.value.im, 3)),
        MathMetric("Angular freq ω", MathFmt.fixed(p.phasorOmega, 2), "rad/s"),
      ),
      visual = MathVisualPayload.ArgandPlot(
        title = "Rotating Phasor X at t = 0 & Conjugate Under Opposite Convention",
        vectors = listOf(
          NamedVector2D("X", 0.0, 0.0, ph.value.re, ph.value.im, MathColorRole.PRIMARY),
          NamedVector2D("X*", 0.0, 0.0, converted.value.re, converted.value.im, MathColorRole.SECONDARY),
        ),
        showUnitCircle = true,
      ),
      theorySummary = "Phasors convert sinusoidal steady-state ODEs into algebraic complex equations. Switching between engineering (e^{+jωt}) and physics (e^{−iωt}) conventions conjugates the phasor while keeping the real signal identical.",
      assumptions = "Reuses Phasor, Phasors, and HarmonicConvention.",
    )
  }

  fun fourierSeries(p: MathAdvancedToolsParams): MathEvalOutput {
    val nMax = p.fourierHarmonics.coerceIn(1, 25)
    val ts = List(161) { i -> -PI + 2.0 * PI * i / 160.0 }
    val waveName: String
    val approx: (Double) -> Double
    val exact: (Double) -> Double
    when (p.fourierWaveKind.coerceIn(0, 2)) {
      0 -> {
        waveName = "Square"
        exact = { t -> if (sin(t) >= 0.0) 1.0 else -1.0 }
        approx = { t ->
          var s = 0.0
          for (k in 1..nMax) {
            val n = 2 * k - 1
            s += (4.0 / PI) * sin(n * t) / n
          }
          s
        }
      }
      1 -> {
        waveName = "Sawtooth"
        exact = { t -> t / PI }
        approx = { t ->
          var s = 0.0
          for (n in 1..nMax) {
            val sign = if (n % 2 == 1) 1.0 else -1.0
            s += (2.0 / PI) * sign * sin(n * t) / n
          }
          s
        }
      }
      else -> {
        waveName = "Triangle"
        exact = { t -> 1.0 - 2.0 * abs(t) / PI }
        approx = { t ->
          var s = 0.0
          for (k in 1..nMax) {
            val n = 2 * k - 1
            s += (8.0 / (PI * PI)) * cos(n * t) / (n * n)
          }
          s
        }
      }
    }
    val yApp = ts.map(approx)
    val yEx = ts.map(exact)
    val rmsErr = sqrt(ts.indices.sumOf { i -> (yApp[i] - yEx[i]).pow(2) } / ts.size)
    val peak = yApp.maxOfOrNull { abs(it) } ?: 0.0
    return MathEvalOutput(
      equationReadout = "$waveName Fourier Partial Sum  (N = $nMax harmonics)",
      primaryMetrics = listOf(
        MathMetric("Harmonics N", nMax.toString()),
        MathMetric("RMS error", MathFmt.num(rmsErr, 4)),
        MathMetric("Peak |S_N|", MathFmt.num(peak, 3)),
      ),
      detailMetrics = listOf(
        MathMetric("Gibbs note", if (p.fourierWaveKind != 2) "~9% overshoot persists near jumps" else "Continuous — smooth O(1/n²) decay"),
        MathMetric("Period T", "2π"),
        MathMetric("Parseval", "Energy converges monotonically"),
      ),
      visual = MathVisualPayload.LineChart(
        title = "$waveName Wave Partial Sum S_$nMax(t) vs Target",
        xLabel = "t (rad)",
        yLabel = "f(t)",
        series = listOf(
          MathSeries("S_$nMax(t)", ts, yApp, MathColorRole.PRIMARY),
          MathSeries("Target", ts, yEx, MathColorRole.SECONDARY, dashed = true),
        ),
      ),
      theorySummary = "Fourier series decompose periodic signals into orthogonal harmonic sinusoids. Smoothness controls coefficient decay rate; jump discontinuities produce the ~9% Gibbs overshoot.",
      assumptions = "2π-periodic canonical odd/even waveforms.",
    )
  }

  fun fourierTransforms(p: MathAdvancedToolsParams): MathEvalOutput {
    val n = 128
    val signal = DoubleArray(n) { i ->
      val t = i.toDouble() / n
      cos(2.0 * PI * p.fftFreq1 * t) + 0.6 * cos(2.0 * PI * p.fftFreq2 * t)
    }
    val fftRes = FourierTransform.fft(ComplexArray.fromReal(signal), FourierDirection.FORWARD, FourierNormalization.INVERSE_NORMALIZED)
    return when (fftRes) {
      is FourierResult.Ok -> {
        val spec = fftRes.value
        val half = n / 2
        val freqs = List(half) { k -> k.toDouble() }
        val mags = List(half) { k ->
          val re = spec.realAt(k); val im = spec.imagAt(k)
          2.0 * sqrt(re * re + im * im) / n
        }
        val peakIdx = mags.indices.maxByOrNull { mags[it] } ?: 0
        val energyTime = signal.sumOf { it * it }
        var energyFreq = 0.0
        for (k in 0 until n) {
          val re = spec.realAt(k); val im = spec.imagAt(k)
          energyFreq += (re * re + im * im) / n
        }
        MathEvalOutput(
          equationReadout = "x(t) = cos(2π·${MathFmt.fixed(p.fftFreq1, 1)}t) + 0.6 cos(2π·${MathFmt.fixed(p.fftFreq2, 1)}t)   (N=128 FFT)",
          primaryMetrics = listOf(
            MathMetric("Peak bin f₁", "${freqs[peakIdx].toInt()}", "Hz"),
            MathMetric("Peak mag", MathFmt.num(mags[peakIdx], 3)),
            MathMetric("Parseval err", MathFmt.sci(abs(energyTime - energyFreq), 2)),
          ),
          detailMetrics = listOf(
            MathMetric("Time energy", MathFmt.num(energyTime, 3)),
            MathMetric("Freq energy", MathFmt.num(energyFreq, 3)),
            MathMetric("Nyquist limit", "${half} Hz"),
          ),
          visual = MathVisualPayload.LineChart(
            title = "Single-Sided FFT Magnitude Spectrum |X(f)|",
            xLabel = "Frequency f (Hz)",
            yLabel = "Amplitude",
            series = listOf(MathSeries("|X(f)|", freqs, mags, MathColorRole.PRIMARY, fillToZero = true)),
          ),
          theorySummary = "The Fast Fourier Transform computes the discrete spectrum in O(N log N) operations and preserves total signal energy by Parseval's theorem.",
          assumptions = "Reuses FourierTransform.fft (radix-2 Cooley–Tukey, N = 128).",
        )
      }
      is FourierResult.Err -> MathEvalOutput("FFT failed", emptyList(), emptyList(), MathVisualPayload.BarChart("Error", "", "", emptyList()), errorMessage = fftRes.failure.toString(), theorySummary = "", assumptions = "")
    }
  }

  fun laplaceTransforms(p: MathAdvancedToolsParams): MathEvalOutput {
    val wn = p.laplaceOmegaN.coerceAtLeast(0.3)
    val zeta = p.laplaceZeta.coerceAtLeast(0.0)
    // H(s) = wn^2 / (s^2 + 2*zeta*wn*s + wn^2)
    val tf = LaplaceTransferEngine.transferFunction(
      numDescending = doubleArrayOf(wn * wn),
      denDescending = doubleArrayOf(1.0, 2.0 * zeta * wn, wn * wn),
    )
    val pz = tf.analyzePolesAndZeros()
    val dc = when (val d = tf.dcGain()) {
      is DcGainResult.Finite -> d.gain
      else -> Double.NaN
    }
    val step = tf.stepResponse(tEndS = 8.0, stepCount = 120)
    val ts = (step as? TimeResponseResult.Ok)?.data?.timeS?.toList() ?: emptyList()
    val ys = (step as? TimeResponseResult.Ok)?.data?.output?.toList() ?: emptyList()
    val poles = pz.poles.roots
      .filter { it.re.isFinite() && it.im.isFinite() }
      .map { MathMarker(it.re, it.im, "×", MathColorRole.ERROR) }
    val zeros = pz.zeros.roots
      .filter { it.re.isFinite() && it.im.isFinite() }
      .map { MathMarker(it.re, it.im, "○", MathColorRole.PRIMARY) }
    val status = pz.stability.name
    val stepPlot = if (ts.isNotEmpty() && ys.size == ts.size) {
      MathVisualPayload.LineChart(
        title = "Unit-Step Response y(t) (Time Domain)",
        xLabel = "Time t (s)",
        yLabel = "Amplitude y(t)",
        series = listOf(
          MathSeries("y(t)", ts, ys, MathColorRole.SECONDARY),
          MathSeries("Steady-state y=1", listOf(ts.first(), ts.last()), listOf(1.0, 1.0), MathColorRole.MUTED, dashed = true),
        ),
      )
    } else null
    val zeroReadout = if (pz.zeros.roots.isEmpty()) "None" else pz.zeros.roots.joinToString("; ") { MathFmt.complex(it.re, it.im, 2) }
    return MathEvalOutput(
      equationReadout = "H(s) = ω_n² / (s² + 2ζω_n s + ω_n²)   ($status)",
      primaryMetrics = listOf(
        MathMetric("Stability", status),
        MathMetric("DC gain", MathFmt.num(dc, 3)),
        MathMetric("Peak step", ys.maxOrNull()?.let { MathFmt.num(it, 3) } ?: "—"),
      ),
      detailMetrics = listOf(
        MathMetric("Poles (×)", pz.poles.roots.joinToString("; ") { MathFmt.complex(it.re, it.im, 2) }),
        MathMetric("Zeros (○)", zeroReadout),
        MathMetric("Overshoot", ys.maxOrNull()?.let { MathFmt.num(maxOf(0.0, (it - 1.0) * 100.0), 1) + "%" } ?: "—"),
        MathMetric("Step end y(8)", ys.lastOrNull()?.let { MathFmt.num(it, 3) } ?: "—"),
      ),
      visual = MathVisualPayload.ArgandPlot(
        title = "s-Plane Pole–Zero Map (Left-Half Plane = Stable)",
        poles = poles,
        zeros = zeros,
        showUnitCircle = false,
      ),
      secondaryVisual = stepPlot,
      note = "Red × markers plot Laplace poles and blue ○ markers plot finite zeros in the complex s-plane. The unit-step response y(t) is plotted separately on time-domain axes below.",
      theorySummary = "The Laplace transform maps linear ODEs into rational transfer functions H(s). System stability requires all poles strictly in the left half-plane (Re(s) < 0).",
      assumptions = "Reuses LaplaceTransferEngine.transferFunction, analyzePolesAndZeros, and stepResponse.",
    )
  }

  fun probabilityTheory(p: MathAdvancedToolsParams): MathEvalOutput {
    val mu = p.probMean
    val sig = p.probSigma.coerceAtLeast(0.2)
    val cdfLow = StochasticAndStatsEngine.normalCdf(mu - sig, mu, sig)
    val cdfHigh = StochasticAndStatsEngine.normalCdf(mu + sig, mu, sig)
    val p1 = cdfHigh - cdfLow
    val p2 = StochasticAndStatsEngine.normalCdf(mu + 2 * sig, mu, sig) - StochasticAndStatsEngine.normalCdf(mu - 2 * sig, mu, sig)
    val p3 = StochasticAndStatsEngine.normalCdf(mu + 3 * sig, mu, sig) - StochasticAndStatsEngine.normalCdf(mu - 3 * sig, mu, sig)
    val xs = List(121) { i -> mu - 4.0 * sig + 8.0 * sig * i / 120.0 }
    val cdfs = xs.map { x -> StochasticAndStatsEngine.normalCdf(x, mu, sig) }
    return MathEvalOutput(
      equationReadout = "P(a ≤ X ≤ b) = Φ(b) − Φ(a)   [μ=${MathFmt.fixed(mu, 1)}, σ=${MathFmt.fixed(sig, 2)}]",
      primaryMetrics = listOf(
        MathMetric("P(±1σ)", MathFmt.fixed(p1 * 100.0, 2), "%"),
        MathMetric("P(±2σ)", MathFmt.fixed(p2 * 100.0, 2), "%"),
        MathMetric("P(±3σ)", MathFmt.fixed(p3 * 100.0, 2), "%"),
      ),
      detailMetrics = listOf(
        MathMetric("Median", MathFmt.fixed(mu, 3)),
        MathMetric("95% quantile", MathFmt.num(mu + StochasticAndStatsEngine.standardNormalQuantile(0.95) * sig, 3)),
        MathMetric("Normalization", "∫_{−∞}^{+∞} p(x) dx = 1"),
      ),
      visual = MathVisualPayload.LineChart(
        title = "Cumulative Distribution Function F(x) = P(X ≤ x)",
        xLabel = "x",
        yLabel = "P(X ≤ x)",
        series = listOf(MathSeries("CDF", xs, cdfs, MathColorRole.PRIMARY, fillToZero = true)),
        markers = listOf(
          MathMarker(mu, 0.5, "μ"),
          MathMarker(mu + sig, cdfHigh, "+1σ", MathColorRole.SECONDARY),
        ),
      ),
      theorySummary = "Probability axioms enforce non-negativity, unit normalization, and additivity for disjoint events. The CDF monotonically maps outcomes into [0, 1].",
      assumptions = "Reuses StochasticAndStatsEngine.normalCdf & standardNormalQuantile.",
    )
  }

  fun statisticalDistributions(p: MathAdvancedToolsParams): MathEvalOutput {
    return when (p.probKind.coerceIn(0, 2)) {
      0 -> {
        val mu = p.probMean
        val sig = p.probSigma.coerceAtLeast(0.2)
        val xs = List(121) { i -> mu - 4.0 * sig + 8.0 * sig * i / 120.0 }
        val ys = xs.map { x -> StochasticAndStatsEngine.normalPdf(x, mu, sig) }
        MathEvalOutput(
          equationReadout = "Gaussian: p(x) = (σ√2π)⁻¹ exp(−(x−μ)²/(2σ²))",
          primaryMetrics = listOf(
            MathMetric("Mean μ", MathFmt.fixed(mu, 2)),
            MathMetric("Std dev σ", MathFmt.fixed(sig, 2)),
            MathMetric("Peak pdf", MathFmt.num(StochasticAndStatsEngine.normalPdf(mu, mu, sig), 3)),
          ),
          detailMetrics = listOf(
            MathMetric("Variance σ²", MathFmt.num(sig * sig, 3)),
            MathMetric("Skewness", "0.000"),
            MathMetric("FWHM", MathFmt.num(2.3548 * sig, 3)),
          ),
          visual = MathVisualPayload.LineChart("Normal Distribution PDF", "x", "p(x)", listOf(MathSeries("N(μ, σ²)", xs, ys, MathColorRole.PRIMARY, fillToZero = true))),
          theorySummary = "By the Central Limit Theorem, averages of many independent measurements converge to the Gaussian distribution.",
          assumptions = "Reuses StochasticAndStatsEngine.normalPdf.",
        )
      }
      1 -> {
        val n = 12
        val pr = p.probParam.coerceIn(0.05, 0.95)
        val bars = (0..n).map { k ->
          val pmf = SpecialFunctions.binomial(n, k) * pr.pow(k) * (1.0 - pr).pow(n - k)
          MathBar("$k", pmf, MathColorRole.PRIMARY)
        }
        val capturedMass = bars.sumOf { it.value }
        MathEvalOutput(
          equationReadout = "Binomial(n=$n, p=${MathFmt.fixed(pr, 2)}):  E[X] = np,  Var = np(1−p)",
          primaryMetrics = listOf(
            MathMetric("Mean np", MathFmt.num(n * pr, 3)),
            MathMetric("Std dev", MathFmt.num(sqrt(n * pr * (1.0 - pr)), 3)),
            MathMetric("Captured ΣP", MathFmt.fixed(capturedMass, 5)),
          ),
          detailMetrics = listOf(
            MathMetric("Trials n", "$n"),
            MathMetric("Success p", MathFmt.fixed(pr, 3)),
            MathMetric("Omitted tail", MathFmt.sci((1.0 - capturedMass).coerceAtLeast(0.0), 2)),
            MathMetric("Engine", "SpecialFunctions.binomial"),
          ),
          visual = MathVisualPayload.BarChart("Binomial PMF P(X = k) [k = 0..$n]", "Successes k", "P(X = k)", bars),
          theorySummary = "The Binomial distribution models k successes across n independent Bernoulli trials with probability p.",
          assumptions = "Exact finite support k ∈ [0, $n]; probabilities are never artificially renormalized.",
        )
      }
      else -> {
        val lam = (p.probParam * 8.0).coerceIn(0.5, 10.0)
        // Dynamically extend kMax until remaining tail probability <= 1e-4 (capped safely at 40).
        val targetTail = 1e-4
        val minK = ceil(lam + 4.0 * sqrt(lam)).toInt().coerceAtLeast(12)
        val bars = mutableListOf<MathBar>()
        var capturedMass = 0.0
        var k = 0
        while (k <= 40) {
          val pmf = exp(-lam + k * ln(lam) - SpecialFunctions.logFactorial(k))
          bars.add(MathBar("$k", pmf, MathColorRole.SECONDARY))
          capturedMass += pmf
          if (k >= minK && (1.0 - capturedMass) <= targetTail) break
          k++
        }
        val kMax = bars.lastIndex
        val omittedTail = (1.0 - capturedMass).coerceAtLeast(0.0)
        MathEvalOutput(
          equationReadout = "Poisson(λ=${MathFmt.fixed(lam, 2)}):  P(k) = λ^k e^{−λ} / k!",
          primaryMetrics = listOf(
            MathMetric("Mean λ", MathFmt.fixed(lam, 2)),
            MathMetric("Captured ΣP", MathFmt.fixed(capturedMass, 5)),
            MathMetric("Omitted tail", MathFmt.sci(omittedTail, 2)),
          ),
          detailMetrics = listOf(
            MathMetric("Std dev √λ", MathFmt.num(sqrt(lam), 3)),
            MathMetric("Mode", "${floor(lam).toInt()}"),
            MathMetric("Support shown", "k = 0..$kMax"),
            MathMetric("P(k=0)", MathFmt.num(exp(-lam), 4)),
          ),
          visual = MathVisualPayload.BarChart("Poisson PMF P(X = k) [k = 0..$kMax]", "Counts k", "P(k)", bars),
          note = "Range extended dynamically to k = $kMax (tail target ≤ 10⁻⁴); unnormalized captured mass = ${MathFmt.fixed(capturedMass, 5)}.",
          theorySummary = "The Poisson distribution describes rare independent events such as radioactive decays or photon counts per time interval.",
          assumptions = "Reuses SpecialFunctions.logFactorial to prevent overflow; no artificial renormalization is applied.",
        )
      }
    }
  }

  fun matricesAndLinearAlgebra(p: MathAdvancedToolsParams): MathEvalOutput {
    val a = (DenseMatrix.fromRows(arrayOf(doubleArrayOf(p.matA11, p.matA12), doubleArrayOf(p.matA12, p.matA22))) as? LinearAlgebraResult.Ok)?.value
      ?: return MathEvalOutput(
        equationReadout = "Invalid 2×2 matrix input",
        primaryMetrics = listOf(MathMetric("det(A)", "Invalid"), MathMetric("tr(A)", "Invalid"), MathMetric("Invertible?", "INVALID")),
        detailMetrics = listOf(MathMetric("Reason", "Matrix entries must be finite.")),
        visual = MathVisualPayload.MatrixView("Matrix A", "Invalid input", listOf("r₁", "r₂"), listOf("c₁", "c₂"), emptyList()),
        errorMessage = "Matrix entries must be finite.",
        theorySummary = "Matrices represent linear operators on vector spaces.",
        assumptions = "Reuses DenseMatrix, LuDecomposition, and DenseSvdSolver.",
      )
    val lu = LuDecomposition.factorize(a)
    val det = if (lu is LinearAlgebraResult.Ok) {
      when (val d = lu.value.determinant()) {
        is LinearAlgebraResult.Ok -> when (val dv = d.value) {
          is DeterminantResult.Finite -> dv.value
          is DeterminantResult.Zero -> 0.0
          else -> Double.NaN
        }
        else -> Double.NaN
      }
    } else 0.0
    val trace = (a.trace() as LinearAlgebraResult.Ok).value
    val frobNorm = (MatrixNorms.normFrobenius(a) as? LinearAlgebraResult.Ok)?.value ?: Double.NaN
    val svdDiag = when (val s = DenseSvdSolver.decompose(a)) {
      is SvdResult.Ok -> (s.value.conditionDiagnostics() as? SvdResult.Ok)?.value
      is SvdResult.Err -> null
    }
    val rank = svdDiag?.numericalRank ?: if (frobNorm == 0.0) 0 else if (lu is LinearAlgebraResult.Ok) 2 else 1
    val isZero = svdDiag?.isZeroMatrix ?: (frobNorm == 0.0)
    val isRankDeficient = svdDiag?.isRankDeficient ?: (lu !is LinearAlgebraResult.Ok)
    val cond2 = svdDiag?.cond2
    val isIllConditioned = !isRankDeficient && cond2 != null && cond2 > 1e10
    val inv = if (!isRankDeficient && lu is LinearAlgebraResult.Ok) {
      (lu.value.inverse() as? LinearAlgebraResult.Ok)?.value
    } else null
    val statusLabel = when {
      isZero -> "SINGULAR (zero)"
      inv == null || isRankDeficient -> "SINGULAR"
      isIllConditioned -> "ILL-CONDITIONED"
      else -> "YES"
    }
    val rankLabel = when (rank) {
      2 -> if (isIllConditioned) "2 (ill-cond.)" else "2 (full rank)"
      else -> "$rank"
    }
    return MathEvalOutput(
      equationReadout = "A = [[${MathFmt.num(p.matA11, 2)}, ${MathFmt.num(p.matA12, 2)}], [${MathFmt.num(p.matA12, 2)}, ${MathFmt.num(p.matA22, 2)}]]",
      primaryMetrics = listOf(
        MathMetric("det(A)", MathFmt.num(det, 3)),
        MathMetric("tr(A)", MathFmt.num(trace, 3)),
        MathMetric("Invertible?", statusLabel),
      ),
      detailMetrics = listOf(
        MathMetric("Numerical rank", rankLabel),
        MathMetric("κ₂ = σ_max/σ_min", cond2?.let { MathFmt.sci(it, 2) } ?: "∞ (rank-def.)"),
        MathMetric("‖A‖_F", MathFmt.num(frobNorm, 3)),
        MathMetric("Rel. tol (σ)", svdDiag?.let { MathFmt.sci(it.rankToleranceUsed, 2) } ?: "n·ε·σ_max"),
      ),
      visual = MathVisualPayload.MatrixView(
        title = "Matrix A",
        subtitle = "Symmetric 2 × 2 operator",
        rowLabels = listOf("r₁", "r₂"),
        colLabels = listOf("c₁", "c₂"),
        values = listOf(listOf(a[0, 0], a[0, 1]), listOf(a[1, 0], a[1, 1])),
        secondaryTitle = when {
          inv != null && isIllConditioned -> "Inverse A⁻¹ (high condition number κ₂ — sensitive)"
          inv != null -> "Inverse A⁻¹"
          else -> "A⁻¹ unavailable (numerically rank-deficient)"
        },
        secondaryRowLabels = listOf("r₁", "r₂"),
        secondaryColLabels = listOf("c₁", "c₂"),
        secondaryValues = inv?.let { listOf(listOf(it[0, 0], it[0, 1]), listOf(it[1, 0], it[1, 1])) } ?: emptyList(),
      ),
      note = if (isIllConditioned) "Matrix is full rank numerically but poorly conditioned (κ₂ > 10¹⁰); solutions lose precision." else null,
      theorySummary = "Matrices represent linear operators; determinant measures signed area scaling, while scale-invariant SVD singular values (σ_max/σ_min) govern true numerical rank and conditioning independently of matrix magnitude.",
      assumptions = "Reuses DenseMatrix, LuDecomposition (relative pivot tolerance), and DenseSvdSolver.conditionDiagnostics (relTol = max(m,n)·ε_double).",
    )
  }

  fun eigenvaluesAndEigenvectors(p: MathAdvancedToolsParams): MathEvalOutput {
    val a = (DenseMatrix.fromRows(arrayOf(doubleArrayOf(p.matA11, p.matA12), doubleArrayOf(p.matA12, p.matA22))) as LinearAlgebraResult.Ok).value
    val eig = SymmetricEigenSolver.solve(a)
    return when (eig) {
      is EigenResult.Ok -> {
        val l1 = eig.value.eigenvalueAt(0)
        val l2 = eig.value.eigenvalueAt(1)
        val v1 = eig.value.copyEigenvector(0)
        val v2 = eig.value.copyEigenvector(1)
        val trace = (a.trace() as LinearAlgebraResult.Ok).value
        MathEvalOutput(
          equationReadout = "A vᵢ = λᵢ vᵢ   (λ₁=${MathFmt.num(l1, 3)}, λ₂=${MathFmt.num(l2, 3)})",
          primaryMetrics = listOf(
            MathMetric("λ₁", MathFmt.num(l1, 3)),
            MathMetric("λ₂", MathFmt.num(l2, 3)),
            MathMetric("tr − Σλ", MathFmt.sci(abs(trace - (l1 + l2)), 2)),
          ),
          detailMetrics = listOf(
            MathMetric("v₁", "(${MathFmt.fixed(v1[0], 3)}, ${MathFmt.fixed(v1[1], 3)})"),
            MathMetric("v₂", "(${MathFmt.fixed(v2[0], 3)}, ${MathFmt.fixed(v2[1], 3)})"),
            MathMetric("v₁ · v₂", MathFmt.sci(v1[0] * v2[0] + v1[1] * v2[1], 2)),
          ),
          visual = MathVisualPayload.MatrixView(
            title = "Principal Eigenvector Matrix V (columns)",
            subtitle = "Spectral decomposition A = V Λ Vᵀ",
            rowLabels = listOf("x", "y"),
            colLabels = listOf("v₁", "v₂"),
            values = listOf(listOf(v1[0], v2[0]), listOf(v1[1], v2[1])),
            secondaryTitle = "Diagonal Eigenvalue Matrix Λ",
            secondaryRowLabels = listOf("1", "2"),
            secondaryColLabels = listOf("1", "2"),
            secondaryValues = listOf(listOf(l1, 0.0), listOf(0.0, l2)),
          ),
          theorySummary = "Real symmetric matrices always have real eigenvalues and mutually orthogonal eigenvectors — the backbone of normal modes, principal axes of inertia, and quantum observables.",
          assumptions = "Reuses SymmetricEigenSolver.solve (Jacobi rotations).",
        )
      }
      is EigenResult.Err -> MathEvalOutput("Eigen solver failed", emptyList(), emptyList(), MathVisualPayload.BarChart("Error", "", "", emptyList()), errorMessage = eig.failure.toString(), theorySummary = "", assumptions = "")
    }
  }

  fun tensorMathematics(p: MathAdvancedToolsParams): MathEvalOutput {
    val ixx = p.matA11.coerceAtLeast(0.5)
    val iyy = p.matA22.coerceAtLeast(0.5)
    val izz = (p.matA11 + p.matA22).coerceAtLeast(1.0) * 0.7
    val ixy = p.matA12 * 0.4
    val ixz = p.tensorIxz
    return evaluatePhysicalInertiaTensor(ixx, iyy, izz, ixy, ixz, 0.0)
  }

  /**
   * Evaluates and validates a symmetric 3×3 inertia tensor against rigid-body physical
   * admissibility: finiteness, positive-definiteness (via [CholeskyDecomposition]), and the
   * principal-moment triangle inequalities (`I₁ + I₂ ≥ I₃`, etc.).
   */
  internal fun evaluatePhysicalInertiaTensor(
    ixx: Double,
    iyy: Double,
    izz: Double,
    ixy: Double,
    ixz: Double,
    iyz: Double,
  ): MathEvalOutput {
    val entries = listOf(ixx, iyy, izz, ixy, ixz, iyz)
    if (entries.any { !it.isFinite() }) {
      return MathEvalOutput(
        equationReadout = "I = invalid (non-finite component)",
        primaryMetrics = listOf(MathMetric("Physical?", "INVALID"), MathMetric("PD check", "FAIL"), MathMetric("Triangle", "FAIL")),
        detailMetrics = listOf(MathMetric("Reason", "All tensor components must be finite.")),
        visual = MathVisualPayload.MatrixView("Inertia Tensor", "Invalid input", listOf("x", "y", "z"), listOf("x", "y", "z"), emptyList()),
        errorMessage = "Inertia tensor components must be finite.",
        theorySummary = "Physical rigid-body inertia tensors must be symmetric positive-definite and satisfy the principal-moment triangle inequalities.",
        assumptions = "Validated via CholeskyDecomposition and principal-moment inequalities.",
      )
    }
    val inertia = InertiaTensor.fromComponents(ixx, iyy, izz, ixy, ixz, iyz)
    val m = inertia.matrix
    val cholesky = CholeskyDecomposition.factorize(m, pdTol = 1e-12)
    val isPositiveDefinite = cholesky is LinearAlgebraResult.Ok
    val principal = inertia.principalMomentsAndAxes()
    val sorted = listOf(principal.momentsKgM2.x, principal.momentsKgM2.y, principal.momentsKgM2.z).sorted()
    val i1 = sorted[0]
    val i2 = sorted[1]
    val i3 = sorted[2]
    val scale = max(1.0, abs(i3))
    val triTol = 1e-9 * scale
    val triangleOk = isPositiveDefinite && (i1 + i2 >= i3 - triTol)
    val isAdmissible = isPositiveDefinite && triangleOk
    val failureReason = when {
      !isPositiveDefinite -> "Non-physical inertia tensor: fails positive-definiteness (Cholesky failed; min eigenvalue λ₁ = ${MathFmt.num(i1, 3)})."
      !triangleOk -> "Non-physical inertia tensor: violates triangle inequality I₁ + I₂ ≥ I₃ (${MathFmt.num(i1, 3)} + ${MathFmt.num(i2, 3)} < ${MathFmt.num(i3, 3)})."
      else -> null
    }
    return MathEvalOutput(
      equationReadout = if (isAdmissible) {
        "I = ∫(r²δ_ij − r_i r_j) dm   [Principal: I₁, I₂, I₃]"
      } else {
        "Symmetric 3×3 Tensor (NON-PHYSICAL as inertia)   [λ₁, λ₂, λ₃]"
      },
      primaryMetrics = if (isAdmissible) {
        listOf(
          MathMetric("I₁", MathFmt.num(i1, 3), "kg·m²"),
          MathMetric("I₂", MathFmt.num(i2, 3), "kg·m²"),
          MathMetric("I₃", MathFmt.num(i3, 3), "kg·m²"),
        )
      } else {
        listOf(
          MathMetric("Physical?", "INVALID"),
          MathMetric("λ₁ (min)", MathFmt.num(i1, 3)),
          MathMetric("λ₃ (max)", MathFmt.num(i3, 3)),
        )
      },
      detailMetrics = listOf(
        MathMetric("PD (Cholesky)", if (isPositiveDefinite) "PASS" else "FAIL"),
        MathMetric("Triangle ineq.", if (!isPositiveDefinite) "SKIP (not PD)" else if (triangleOk) "PASS" else "FAIL"),
        MathMetric("Trace invariant", MathFmt.num(inertia.trace(), 3)),
        MathMetric("Det invariant", MathFmt.num(inertia.determinant(), 3)),
        MathMetric("Eigenvalues (raw)", "${MathFmt.num(i1, 3)}, ${MathFmt.num(i2, 3)}, ${MathFmt.num(i3, 3)}"),
      ),
      visual = MathVisualPayload.MatrixView(
        title = if (isAdmissible) "Rank-2 Inertia Tensor I_ij (kg·m²)" else "Symmetric 3 × 3 Tensor (Non-Physical Inertia)",
        subtitle = if (isAdmissible) "Admissible positive-definite rigid-body tensor" else "Fails rigid-body inertia admissibility checks",
        rowLabels = listOf("x", "y", "z"),
        colLabels = listOf("x", "y", "z"),
        values = List(3) { r -> List(3) { c -> m[r, c] } },
        secondaryTitle = "Principal Axes Rotation Matrix R",
        secondaryRowLabels = listOf("x", "y", "z"),
        secondaryColLabels = listOf("e₁", "e₂", "e₃"),
        secondaryValues = List(3) { r -> List(3) { c -> principal.principalAxes[r, c] } },
      ),
      errorMessage = failureReason,
      theorySummary = "Physical rigid-body inertia tensors are symmetric rank-2 positive-definite operators whose principal moments satisfy I₁ + I₂ ≥ I₃ (plus cyclic permutations). Rotational invariants (trace, determinant, eigenvalues) remain constant under SO(3) rotations.",
      assumptions = "Reuses InertiaTensor, SymmetricEigenSolver, and CholeskyDecomposition (pdTol = 10⁻¹²). Shared InertiaTensor.fromMatrix contract is preserved for existing callers.",
    )
  }

  fun numericalDiffAndInt(p: MathAdvancedToolsParams): MathEvalOutput {
    val h = p.numStepH.coerceIn(0.01, 1.0)
    val f: (Double) -> Double = { x -> sin(x) }
    val x0 = 1.0
    val exactD = cos(x0)
    val d2 = FiniteDifference.firstDerivative(f, x0, h, DerivativeScheme.CENTRAL_2) ?: Double.NaN
    val d4 = FiniteDifference.firstDerivative(f, x0, h, DerivativeScheme.CENTRAL_4) ?: Double.NaN
    val exactI = 1.0 - cos(PI)
    val trap = (Quadrature.compositeTrapezoid(f, 0.0, PI, 8) as? QuadratureResult.Succeeded<Double>)?.value ?: Double.NaN
    val gl = (Quadrature.gaussLegendre(f, 0.0, PI, GaussLegendreOrder.N8, 1) as? QuadratureResult.Succeeded<Double>)?.value ?: Double.NaN
    return MathEvalOutput(
      equationReadout = "f(x) = sin(x):   d/dx at x=1 (h=${MathFmt.fixed(h, 2)}),  ∫₀^π sin(x) dx = 2",
      primaryMetrics = listOf(
        MathMetric("C2 diff err", MathFmt.sci(abs(d2 - exactD), 2)),
        MathMetric("C4 diff err", MathFmt.sci(abs(d4 - exactD), 2)),
        MathMetric("GL-8 int err", MathFmt.sci(abs(gl - exactI), 2)),
      ),
      detailMetrics = listOf(
        MathMetric("Trapezoid(8) err", MathFmt.sci(abs(trap - exactI), 2)),
        MathMetric("Central-2 val", MathFmt.num(d2, 6)),
        MathMetric("Central-4 val", MathFmt.num(d4, 6)),
      ),
      visual = MathVisualPayload.BarChart(
        title = "−log₁₀(|Absolute Error|): Higher Bar = More Accurate",
        xLabel = "Method",
        yLabel = "Digits of precision",
        bars = listOf(
          MathBar("Diff C2", (-kotlin.math.log10(abs(d2 - exactD) + 1e-16)).coerceAtLeast(0.0), MathColorRole.SECONDARY),
          MathBar("Diff C4", (-kotlin.math.log10(abs(d4 - exactD) + 1e-16)).coerceAtLeast(0.0), MathColorRole.PRIMARY),
          MathBar("Trap(8)", (-kotlin.math.log10(abs(trap - exactI) + 1e-16)).coerceAtLeast(0.0), MathColorRole.WARNING),
          MathBar("GL-8", (-kotlin.math.log10(abs(gl - exactI) + 1e-16)).coerceAtLeast(0.0), MathColorRole.TERTIARY),
        ),
      ),
      theorySummary = "Higher-order stencils and Gauss–Legendre quadrature dramatically reduce truncation error per evaluation, but overly tiny step sizes h amplify floating-point roundoff.",
      assumptions = "Reuses FiniteDifference & Quadrature.",
    )
  }

  fun numericalOdeSolutions(p: MathAdvancedToolsParams): MathEvalOutput {
    val k = p.odeDecayRate
    val tEnd = p.odeTEnd
    val nMax = p.odeMaxSteps.coerceIn(16, 256)
    if (!k.isFinite() || k <= 0.0 || !tEnd.isFinite() || tEnd <= 0.0) {
      return MathEvalOutput(
        equationReadout = "y′ = −k·y  (invalid parameters)",
        primaryMetrics = listOf(MathMetric("Status", "INVALID"), MathMetric("k", MathFmt.num(k, 2)), MathMetric("t_end", MathFmt.num(tEnd, 2))),
        detailMetrics = listOf(MathMetric("Requirement", "Require finite k > 0 and t_end > 0.")),
        visual = MathVisualPayload.LineChart("Invalid ODE Parameters", "ln(h)", "ln(|error|)", emptyList()),
        errorMessage = "Decay rate k and horizon t_end must be finite and strictly positive.",
        theorySummary = "Global truncation error scales as O(h^p) for stable explicit Runge–Kutta methods.",
        assumptions = "Reuses ExplicitRungeKutta & ConvergenceAnalysis.fitLogLogOrder.",
      )
    }
    // Compare Euler, Heun, RK4 on dy/dt = -k * y, y(0) = 1
    val sys = OdeSystem { _, y, dydt -> dydt[0] = -k * y[0] }
    val stepsList = listOf(nMax / 16, nMax / 8, nMax / 4, nMax / 2, nMax).map { it.coerceAtLeast(2) }.distinct().sorted()
    val exact = exp(-k * tEnd)
    fun solveErr(method: ExplicitRkMethod, n: Int): Double {
      return when (val r = ExplicitRungeKutta.solve(sys, 0.0, doubleArrayOf(1.0), tEnd, method, OdeStepConfig(n, false))) {
        is AnalysisResult.Ok -> abs(r.value.finalState[0] - exact)
        is AnalysisResult.Err -> Double.NaN
      }
    }
    val eulerErrs = stepsList.map { solveErr(ExplicitRkMethod.EULER, it) }
    val heunErrs = stepsList.map { solveErr(ExplicitRkMethod.HEUN, it) }
    val rk4Errs = stepsList.map { solveErr(ExplicitRkMethod.RK4, it) }
    val hVals = stepsList.map { tEnd / it }.toDoubleArray()
    val hs = hVals.map { ln(it) }
    val rk4OrderFit = if (rk4Errs.all { it.isFinite() && it > 0.0 }) {
      (ConvergenceAnalysis.fitLogLogOrder(hVals, rk4Errs.toDoubleArray()) as? AnalysisResult.Ok)?.value?.slope ?: Double.NaN
    } else Double.NaN
    val eulerOrderFit = if (eulerErrs.all { it.isFinite() && it > 0.0 }) {
      (ConvergenceAnalysis.fitLogLogOrder(hVals, eulerErrs.toDoubleArray()) as? AnalysisResult.Ok)?.value?.slope ?: Double.NaN
    } else Double.NaN
    return MathEvalOutput(
      equationReadout = "y′ = −${MathFmt.fixed(k, 2)}·y,  y(0)=1,  t ∈ [0, ${MathFmt.fixed(tEnd, 2)}] s  (max N=$nMax)",
      primaryMetrics = listOf(
        MathMetric("Euler($nMax) err", MathFmt.sci(eulerErrs.last(), 2)),
        MathMetric("Heun($nMax) err", MathFmt.sci(heunErrs.last(), 2)),
        MathMetric("RK4 slope p", MathFmt.fixed(rk4OrderFit, 2)),
      ),
      detailMetrics = listOf(
        MathMetric("RK4($nMax) err", MathFmt.sci(rk4Errs.last(), 2)),
        MathMetric("Euler slope p", MathFmt.fixed(eulerOrderFit, 2)),
        MathMetric("Exact y(${MathFmt.fixed(tEnd, 2)})", MathFmt.num(exact, 6)),
        MathMetric("Step ladder N", stepsList.joinToString(", ")),
      ),
      visual = MathVisualPayload.LineChart(
        title = "Log–Log Convergence: ln(|err|) vs ln(h)",
        xLabel = "ln(h)",
        yLabel = "ln(|error|)",
        series = listOf(
          MathSeries("Euler O(h)", hs, eulerErrs.map { if (it.isFinite()) ln(it + 1e-16) else Double.NaN }, MathColorRole.WARNING),
          MathSeries("Heun O(h²)", hs, heunErrs.map { if (it.isFinite()) ln(it + 1e-16) else Double.NaN }, MathColorRole.SECONDARY),
          MathSeries("RK4 O(h⁴)", hs, rk4Errs.map { if (it.isFinite()) ln(it + 1e-16) else Double.NaN }, MathColorRole.PRIMARY),
        ),
      ),
      theorySummary = "Global truncation error scales as O(h^p). On a log–log plot, the slope recovers each integrator's order p (1 for Euler, 2 for Heun, 4 for RK4) for the exact linear decay IVP y′ = −k·y.",
      assumptions = "Exact reference y(t) = e^{−k·t} compared via ExplicitRungeKutta & ConvergenceAnalysis.fitLogLogOrder.",
    )
  }

  fun errorPropagationMode(p: MathAdvancedToolsParams): MathEvalOutput {
    val base = UncertainValue(p.errBaseVal, abs(p.errSigma))
    val res = ErrorPropagation.power(base, p.errPower)
    if (res is AnalysisResult.Err) {
      return MathEvalOutput(
        equationReadout = "f(x) = x^${MathFmt.fixed(p.errPower, 2)}  (invalid input)",
        primaryMetrics = listOf(MathMetric("f(x)", "Error"), MathMetric("σ_f", "Error"), MathMetric("Cond. κ", "Undefined")),
        detailMetrics = listOf(MathMetric("Reason", res.failure.toString())),
        visual = MathVisualPayload.LineChart("Invalid Power-Law Domain", "Base value x", "σ_f / |f| (%)", emptyList()),
        errorMessage = res.failure.toString(),
        theorySummary = "The relative condition number κ = |x f′(x) / f(x)| measures how strongly input uncertainty amplifies into output uncertainty.",
        assumptions = "Reuses ErrorPropagation.power & conditionNumber1D.",
      )
    }
    val valRes = (res as AnalysisResult.Ok).value
    val y = valRes.value
    val sy = valRes.rssUncertainty
    val cond = ErrorPropagation.conditionNumber1D({ x -> x.pow(p.errPower) }, p.errBaseVal)
    val condText: String
    val condError: String?
    when (cond) {
      is AnalysisResult.Ok -> when (val cv = cond.value.conditionNumber) {
        is RatioValue.Defined -> if (cv.value.isFinite()) {
          condText = MathFmt.fixed(cv.value, 2)
          condError = null
        } else {
          condText = "Non-finite"
          condError = "Computed condition number is non-finite at x = ${MathFmt.num(p.errBaseVal, 3)}."
        }
        is RatioValue.Undefined -> {
          condText = "Undefined (${cv.reason.name})"
          condError = "Condition number is undefined at x = ${MathFmt.num(p.errBaseVal, 3)}: ${cv.reason.name}."
        }
      }
      is AnalysisResult.Err -> {
        condText = "Error"
        condError = "conditionNumber1D failed: ${cond.failure}"
      }
    }
    val xLo = if (p.errBaseVal.isFinite()) min(0.5, p.errBaseVal) else 0.5
    val xHi = if (p.errBaseVal.isFinite()) max(6.0, p.errBaseVal) else 6.0
    val sampleCount = 56
    val xs = List(sampleCount) { i -> xLo + (xHi - xLo) * i / (sampleCount - 1).toDouble() }
    val relOut = xs.map { x ->
      val r = (ErrorPropagation.power(UncertainValue(x, abs(p.errSigma)), p.errPower) as? AnalysisResult.Ok)?.value
      if (r != null && r.value.isFinite() && r.rssUncertainty.isFinite() && abs(r.value) > 1e-12) {
        100.0 * r.rssUncertainty / abs(r.value)
      } else {
        Double.NaN
      }
    }
    val markerY = if (y.isFinite() && sy.isFinite() && abs(y) > 1e-12) 100.0 * sy / abs(y) else Double.NaN
    val markers = if (p.errBaseVal.isFinite() && markerY.isFinite()) {
      listOf(MathMarker(p.errBaseVal, markerY, "x₀"))
    } else emptyList()
    return MathEvalOutput(
      equationReadout = "f(x) = x^${MathFmt.fixed(p.errPower, 2)}  ⇒  σ_f / |f| ≈ |p| · σ_x / |x|",
      primaryMetrics = listOf(
        MathMetric("f(x)", MathFmt.num(y, 3)),
        MathMetric("σ_f", MathFmt.num(sy, 3)),
        MathMetric("Cond. κ", condText),
      ),
      detailMetrics = listOf(
        MathMetric("Rel unc x", if (abs(base.value) > 1e-12) MathFmt.num(100.0 * base.uncertainty / abs(base.value), 2) + "%" else "Undefined"),
        MathMetric("Rel unc f", if (markerY.isFinite()) MathFmt.num(markerY, 2) + "%" else "Undefined"),
        MathMetric("Curve domain", "[${MathFmt.fixed(xLo, 2)}, ${MathFmt.fixed(xHi, 2)}]"),
      ),
      visual = MathVisualPayload.LineChart(
        title = "Output Relative Uncertainty (%) vs Base Value x",
        xLabel = "Base value x",
        yLabel = "σ_f / |f| (%)",
        series = listOf(MathSeries("σ_f/|f|%", xs, relOut, MathColorRole.PRIMARY, fillToZero = true)),
        markers = markers,
        xMinOverride = xLo,
        xMaxOverride = xHi,
      ),
      errorMessage = condError,
      theorySummary = "The relative condition number κ = |x f′(x) / f(x)| measures how strongly input uncertainty amplifies into output uncertainty; for power laws f(x) = x^p, κ = |p| wherever defined.",
      assumptions = "Reuses ErrorPropagation.power & conditionNumber1D; undefined condition numbers are reported explicitly without fallback.",
    )
  }

  fun stabilityAndConvergence(p: MathAdvancedToolsParams): MathEvalOutput {
    val cflRes = StabilityDiagnostics.courantNumber(p.cflSpeed, p.cflDt, p.cflDx)
    if (cflRes is AnalysisResult.Err) {
      return MathEvalOutput(
        equationReadout = "CFL = c·Δt/Δx  (INVALID INPUT)",
        primaryMetrics = listOf(
          MathMetric("Courant CFL", "Invalid"),
          MathMetric("Regime", "INVALID"),
          MathMetric("|G(π)|²⁰", "—"),
        ),
        detailMetrics = listOf(
          MathMetric("Wave speed c", MathFmt.num(p.cflSpeed, 2), "m/s"),
          MathMetric("Δt / Δx", "${MathFmt.num(p.cflDt, 3)} s / ${MathFmt.num(p.cflDx, 3)} m"),
          MathMetric("Reason", cflRes.failure.toString()),
        ),
        visual = MathVisualPayload.LineChart("Upwind Advection Stability (Invalid Input)", "Step n", "Amplitude |G(π)|ⁿ", emptyList()),
        errorMessage = "Invalid stability inputs (require finite c ≥ 0, Δt ≥ 0, Δx > 0): ${cflRes.failure}",
        theorySummary = "For the 1D first-order upwind advection scheme u_j^{n+1} = u_j^n − C(u_j^n − u_{j−1}^n) with C = c·Δt/Δx, von Neumann stability requires 0 ≤ C ≤ 1.",
        assumptions = "Reuses StabilityDiagnostics.courantNumber; non-finite or out-of-domain inputs are flagged INVALID rather than UNSTABLE.",
      )
    }
    val cfl = (cflRes as AnalysisResult.Ok).value
    val stable = cfl <= 1.0
    // Exact von Neumann amplification factor for 1D first-order upwind advection:
    // G(θ) = 1 - C*(1 - e^{-iθ}); at Nyquist mode θ = π, G(π) = 1 - 2C.
    val gNyquist = 1.0 - 2.0 * cfl
    val absG = abs(gNyquist)
    val amp = (StabilityDiagnostics.analyzeAmplification(gNyquist, steps = 20) as? AnalysisResult.Ok)?.value
    val steps = (0..25).toList()
    val rawGrowth = steps.map { n -> absG.pow(n.toDouble()) }
    val displayCap = 50.0
    val isCapped = rawGrowth.any { !it.isFinite() || it > displayCap }
    val growth = rawGrowth.map { if (it.isFinite()) it.coerceAtMost(displayCap) else displayCap }
    val status = if (stable) "STABLE (CFL ≤ 1)" else "UNSTABLE (CFL > 1)"
    val regimeText = if (stable) "STABLE" else "BLOW-UP"
    val ampAt20 = amp?.projectedMagnitudeAtN ?: absG.pow(20.0)
    return MathEvalOutput(
      equationReadout = "Upwind: G(π) = 1 − 2C = ${MathFmt.num(gNyquist, 3)}   (C = ${MathFmt.num(cfl, 3)})",
      primaryMetrics = listOf(
        MathMetric("Courant CFL", MathFmt.num(cfl, 3)),
        MathMetric("Regime", regimeText),
        MathMetric("|G(π)|²⁰", MathFmt.num(ampAt20, 3)),
      ),
      detailMetrics = listOf(
        MathMetric("Scheme", "1st-order upwind"),
        MathMetric("Nyquist |G(π)|", MathFmt.num(absG, 4)),
        MathMetric("Wave speed c", MathFmt.fixed(p.cflSpeed, 2), "m/s"),
        MathMetric("Δt / Δx", "${MathFmt.fixed(p.cflDt, 3)} s / ${MathFmt.fixed(p.cflDx, 3)} m"),
        MathMetric("Amp. regime", amp?.regime?.name ?: "—"),
      ),
      visual = MathVisualPayload.LineChart(
        title = "Upwind Nyquist Mode Amplification |G(π)|ⁿ = |1 − 2C|ⁿ",
        xLabel = "Step n",
        yLabel = "Amplitude |G(π)|ⁿ",
        series = listOf(
          MathSeries(
            label = if (stable) "|1−2C|ⁿ (stable)" else "|1−2C|ⁿ (unstable)",
            xs = steps.map { it.toDouble() },
            ys = growth,
            colorRole = if (stable) MathColorRole.SECONDARY else MathColorRole.ERROR,
            fillToZero = true,
          ),
        ),
      ),
      note = buildString {
        if (!stable) append("C > 1 gives |G(π)| = |1 − 2C| > 1, causing exponential Nyquist growth.")
        else append("0 ≤ C ≤ 1 guarantees |G(θ)|² = 1 − 4C(1−C)sin²(θ/2) ≤ 1 for all modes θ (exact annihilation of θ=π at C = 0.5).")
        if (isCapped) append(" Plot y-axis capped at 50 for display; metric |G(π)|²⁰ is uncapped.")
      },
      theorySummary = "For ∂u/∂t + c ∂u/∂x = 0 (c ≥ 0), the explicit first-order upwind scheme u_j^{n+1} = u_j^n − C(u_j^n − u_{j−1}^n) has von Neumann factor G(θ) = 1 − C(1 − e^{−iθ}). Stability requires |G(θ)| ≤ 1 ∀θ ⇔ 0 ≤ C ≤ 1. By the Lax Equivalence Theorem, consistency + stability ⇔ convergence.",
      assumptions = "1D linear advection, c ≥ 0, uniform grid Δx > 0, periodic boundaries. Metric and curve both evaluate G(π) = 1 − 2C via StabilityDiagnostics.",
    )
  }
}
