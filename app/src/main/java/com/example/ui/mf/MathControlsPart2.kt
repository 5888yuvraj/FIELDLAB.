package com.example.ui.mf

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.physics.mf.MathAdvancedToolsParams
import com.example.physics.mf.MathVectorCalculusParams
import kotlin.math.roundToInt

/** Controls for Group MF-C (MF30–MF40) and Group MF-D (MF41–MF55). */
@Composable
fun MathControlsPart2(
  mode: MathMode,
  vectorCalc: MathVectorCalculusParams,
  advanced: MathAdvancedToolsParams,
  onUpdateVectorCalc: ((MathVectorCalculusParams) -> MathVectorCalculusParams) -> Unit,
  onUpdateAdvanced: ((MathAdvancedToolsParams) -> MathAdvancedToolsParams) -> Unit,
) {
  Column(
    modifier = Modifier.fillMaxWidth(),
    verticalArrangement = Arrangement.spacedBy(6.dp),
  ) {
    when (mode) {
      // --- MF-C: Vector calculus ---
      MathMode.MF30_SCALAR_FIELDS, MathMode.MF32_GRADIENT, MathMode.MF35_LAPLACIAN -> {
        MathChoiceRow("Scalar field", listOf("Gauss", "Saddle", "Wave"), vectorCalc.fieldKind) { i ->
          onUpdateVectorCalc { it.copy(fieldKind = i) }
        }
        MathSlider("Strength A", vectorCalc.strength, 0.2..3.0, { v -> onUpdateVectorCalc { it.copy(strength = v) } })
        MathSlider("Probe x₀", vectorCalc.probeX, -2.0..2.0, { v -> onUpdateVectorCalc { it.copy(probeX = v) } })
        MathSlider("Probe y₀", vectorCalc.probeY, -2.0..2.0, { v -> onUpdateVectorCalc { it.copy(probeY = v) } })
      }
      MathMode.MF31_VECTOR_FIELDS, MathMode.MF33_DIVERGENCE, MathMode.MF34_CURL,
      MathMode.MF38_GREENS_THEOREM, MathMode.MF39_CONSERVATIVE_FIELDS -> {
        MathChoiceRow("Vector field", listOf("Radial", "Vortex", "Shear"), vectorCalc.fieldKind) { i ->
          onUpdateVectorCalc { it.copy(fieldKind = i) }
        }
        MathSlider("Strength A", vectorCalc.strength, 0.2..3.0, { v -> onUpdateVectorCalc { it.copy(strength = v) } })
        if (mode == MathMode.MF38_GREENS_THEOREM) {
          MathSlider("Region size R", vectorCalc.regionRadius, 0.5..2.5, { v -> onUpdateVectorCalc { it.copy(regionRadius = v) } })
        } else {
          MathSlider("Probe x₀", vectorCalc.probeX, -2.0..2.0, { v -> onUpdateVectorCalc { it.copy(probeX = v) } })
          MathSlider("Probe y₀", vectorCalc.probeY, -2.0..2.0, { v -> onUpdateVectorCalc { it.copy(probeY = v) } })
        }
      }
      MathMode.MF36_GAUSS_THEOREM, MathMode.MF37_STOKES_THEOREM -> {
        MathSlider("Field strength A", vectorCalc.strength, 0.2..3.0, { v -> onUpdateVectorCalc { it.copy(strength = v) } })
        MathSlider("Region radius R", vectorCalc.regionRadius, 0.5..2.5, { v -> onUpdateVectorCalc { it.copy(regionRadius = v) } })
      }
      MathMode.MF40_POTENTIAL_FUNCTIONS -> {
        MathChoiceRow("Convention", listOf("F = −∇U", "F = +∇φ"), if (vectorCalc.useForceConvention) 0 else 1) { i ->
          onUpdateVectorCalc { it.copy(useForceConvention = i == 0) }
        }
        MathSlider("Strength A", vectorCalc.strength, 0.2..3.0, { v -> onUpdateVectorCalc { it.copy(strength = v) } })
        MathSlider("End x", vectorCalc.probeX, -2.0..2.0, { v -> onUpdateVectorCalc { it.copy(probeX = v) } })
        MathSlider("End y", vectorCalc.probeY, -2.0..2.0, { v -> onUpdateVectorCalc { it.copy(probeY = v) } })
      }
      // --- MF-D: Advanced mathematical tools ---
      MathMode.MF41_COMPLEX_NUMBERS -> {
        MathSlider("Re(z₁)", advanced.z1Re, -3.0..3.0, { v -> onUpdateAdvanced { it.copy(z1Re = v) } })
        MathSlider("Im(z₁)", advanced.z1Im, -3.0..3.0, { v -> onUpdateAdvanced { it.copy(z1Im = v) } })
        MathSlider("Re(z₂)", advanced.z2Re, -3.0..3.0, { v -> onUpdateAdvanced { it.copy(z2Re = v) } })
        MathSlider("Im(z₂)", advanced.z2Im, -3.0..3.0, { v -> onUpdateAdvanced { it.copy(z2Im = v) } })
      }
      MathMode.MF42_COMPLEX_FUNCTIONS -> {
        MathChoiceRow("Map w(z)", listOf("exp(z)", "sin(z)", "z²"), advanced.complexFuncKind) { i ->
          onUpdateAdvanced { it.copy(complexFuncKind = i) }
        }
        MathSlider("Re(z)", advanced.z1Re, -2.0..2.0, { v -> onUpdateAdvanced { it.copy(z1Re = v) } })
        MathSlider("Im(z)", advanced.z1Im, -2.0..2.0, { v -> onUpdateAdvanced { it.copy(z1Im = v) } })
      }
      MathMode.MF43_PHASORS -> {
        MathChoiceRow("Convention", listOf("e^{+jωt}", "e^{−iωt}"), if (advanced.phasorEngConvention) 0 else 1) { i ->
          onUpdateAdvanced { it.copy(phasorEngConvention = i == 0) }
        }
        MathSlider("Amplitude |X|", advanced.phasorAmp, 0.2..5.0, { v -> onUpdateAdvanced { it.copy(phasorAmp = v) } })
        MathSlider("Phase φ", advanced.phasorPhaseDeg, -180.0..180.0, { v -> onUpdateAdvanced { it.copy(phasorPhaseDeg = v) } }, "°", decimals = 0)
        MathSlider("Frequency ω", advanced.phasorOmega, 0.5..10.0, { v -> onUpdateAdvanced { it.copy(phasorOmega = v) } }, "rad/s")
      }
      MathMode.MF44_FOURIER_SERIES -> {
        MathChoiceRow("Waveform", listOf("Square", "Saw", "Triangle"), advanced.fourierWaveKind) { i ->
          onUpdateAdvanced { it.copy(fourierWaveKind = i) }
        }
        MathSlider("Harmonics N", advanced.fourierHarmonics.toDouble(), 1.0..25.0, { v -> onUpdateAdvanced { it.copy(fourierHarmonics = v.roundToInt()) } }, decimals = 0)
      }
      MathMode.MF45_FOURIER_TRANSFORMS -> {
        MathSlider("Tone f₁", advanced.fftFreq1, 1.0..25.0, { v -> onUpdateAdvanced { it.copy(fftFreq1 = v.roundToInt().toDouble()) } }, "Hz", decimals = 0)
        MathSlider("Tone f₂", advanced.fftFreq2, 2.0..40.0, { v -> onUpdateAdvanced { it.copy(fftFreq2 = v.roundToInt().toDouble()) } }, "Hz", decimals = 0)
      }
      MathMode.MF46_LAPLACE_TRANSFORMS -> {
        MathSlider("Natural ω_n", advanced.laplaceOmegaN, 0.5..5.0, { v -> onUpdateAdvanced { it.copy(laplaceOmegaN = v) } }, "rad/s")
        MathSlider("Damping ζ", advanced.laplaceZeta, 0.0..2.0, { v -> onUpdateAdvanced { it.copy(laplaceZeta = v) } })
      }
      MathMode.MF47_PROBABILITY_THEORY -> {
        MathSlider("Mean μ", advanced.probMean, -3.0..3.0, { v -> onUpdateAdvanced { it.copy(probMean = v) } })
        MathSlider("Std dev σ", advanced.probSigma, 0.3..2.5, { v -> onUpdateAdvanced { it.copy(probSigma = v) } })
      }
      MathMode.MF48_STAT_DISTRIBUTIONS -> {
        MathChoiceRow("Family", listOf("Normal", "Binomial", "Poisson"), advanced.probKind) { i ->
          onUpdateAdvanced { it.copy(probKind = i) }
        }
        if (advanced.probKind == 0) {
          MathSlider("Mean μ", advanced.probMean, -3.0..3.0, { v -> onUpdateAdvanced { it.copy(probMean = v) } })
          MathSlider("Std dev σ", advanced.probSigma, 0.3..2.5, { v -> onUpdateAdvanced { it.copy(probSigma = v) } })
        } else {
          MathSlider(if (advanced.probKind == 1) "Probability p" else "Rate scale (×8)", advanced.probParam, 0.1..0.9, { v -> onUpdateAdvanced { it.copy(probParam = v) } })
        }
      }
      MathMode.MF49_MATRICES, MathMode.MF50_EIGENVALUES -> {
        MathSlider("A₁₁", advanced.matA11, -4.0..5.0, { v -> onUpdateAdvanced { it.copy(matA11 = v) } })
        MathSlider("A₁₂ = A₂₁", advanced.matA12, -3.0..3.0, { v -> onUpdateAdvanced { it.copy(matA12 = v) } })
        MathSlider("A₂₂", advanced.matA22, -4.0..5.0, { v -> onUpdateAdvanced { it.copy(matA22 = v) } })
      }
      MathMode.MF51_TENSORS -> {
        MathSlider("I_xx", advanced.matA11.coerceAtLeast(0.5), 0.5..6.0, { v -> onUpdateAdvanced { it.copy(matA11 = v) } }, "kg·m²")
        MathSlider("I_yy", advanced.matA22.coerceAtLeast(0.5), 0.5..6.0, { v -> onUpdateAdvanced { it.copy(matA22 = v) } }, "kg·m²")
        MathSlider("Product I_xz", advanced.tensorIxz, -1.5..1.5, { v -> onUpdateAdvanced { it.copy(tensorIxz = v) } }, "kg·m²")
      }
      MathMode.MF52_NUMERICAL_DIFF_INT -> {
        MathSlider("Step size h", advanced.numStepH, 0.02..0.8, { v -> onUpdateAdvanced { it.copy(numStepH = v) } })
      }
      MathMode.MF53_NUMERICAL_ODES -> {
        val stepChoices = listOf(32, 64, 128)
        val selIdx = stepChoices.indexOf(advanced.odeMaxSteps).takeIf { it >= 0 } ?: 1
        MathChoiceRow("Max steps N", stepChoices.map { "$it" }, selIdx) { idx ->
          onUpdateAdvanced { it.copy(odeMaxSteps = stepChoices[idx]) }
        }
        MathSlider("Decay rate k", advanced.odeDecayRate, 0.2..3.0, { v -> onUpdateAdvanced { it.copy(odeDecayRate = v) } }, "s⁻¹")
        MathSlider("Horizon t_end", advanced.odeTEnd, 0.5..5.0, { v -> onUpdateAdvanced { it.copy(odeTEnd = v) } }, "s")
      }
      MathMode.MF54_ERROR_PROPAGATION -> {
        MathSlider("Base x", advanced.errBaseVal, 0.6..6.0, { v -> onUpdateAdvanced { it.copy(errBaseVal = v) } })
        MathSlider("Uncertainty σ_x", advanced.errSigma, 0.01..0.5, { v -> onUpdateAdvanced { it.copy(errSigma = v) } })
        MathSlider("Exponent p", advanced.errPower, -3.0..4.0, { v -> onUpdateAdvanced { it.copy(errPower = v) } })
      }
      MathMode.MF55_STABILITY_CONVERGENCE -> {
        MathSlider("Wave speed c", advanced.cflSpeed, 0.5..3.0, { v -> onUpdateAdvanced { it.copy(cflSpeed = v) } }, "m/s")
        MathSlider("Time step Δt", advanced.cflDt, 0.02..0.2, { v -> onUpdateAdvanced { it.copy(cflDt = v) } }, "s", decimals = 3)
        MathSlider("Grid Δx", advanced.cflDx, 0.05..0.3, { v -> onUpdateAdvanced { it.copy(cflDx = v) } }, "m", decimals = 3)
      }
      else -> Unit
    }
  }
}
