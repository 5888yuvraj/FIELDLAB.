package com.example.ui.mf

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.physics.mf.MathCalculusParams
import com.example.physics.mf.MathFoundationsFacade
import com.example.physics.mf.MathFoundationsParams
import kotlin.math.roundToInt

/** Controls for Group MF-A (MF1–MF15) and Group MF-B (MF16–MF29). */
@Composable
fun MathControlsPart1(
  mode: MathMode,
  foundations: MathFoundationsParams,
  calculus: MathCalculusParams,
  onUpdateFoundations: ((MathFoundationsParams) -> MathFoundationsParams) -> Unit,
  onUpdateCalculus: ((MathCalculusParams) -> MathCalculusParams) -> Unit,
) {
  Column(
    modifier = Modifier.fillMaxWidth(),
    verticalArrangement = Arrangement.spacedBy(6.dp),
  ) {
    when (mode) {
      MathMode.MF1_SCALARS_VECTORS -> {
        MathSlider("v_x", foundations.ax, -5.0..5.0, { v -> onUpdateFoundations { it.copy(ax = v) } }, "m")
        MathSlider("v_y", foundations.ay, -5.0..5.0, { v -> onUpdateFoundations { it.copy(ay = v) } }, "m")
        MathSlider("v_z", foundations.az, -5.0..5.0, { v -> onUpdateFoundations { it.copy(az = v) } }, "m")
        MathSlider("Scalar factor k", foundations.scalarScale, -2.5..2.5, { v -> onUpdateFoundations { it.copy(scalarScale = v) } })
      }
      MathMode.MF2_VECTOR_ADD_SUB -> {
        MathChoiceRow("Operation", listOf("A + B", "A − B"), if (foundations.subtractVectors) 1 else 0) { i ->
          onUpdateFoundations { it.copy(subtractVectors = i == 1) }
        }
        MathSlider("A_x", foundations.ax, -5.0..5.0, { v -> onUpdateFoundations { it.copy(ax = v) } }, "m")
        MathSlider("A_y", foundations.ay, -5.0..5.0, { v -> onUpdateFoundations { it.copy(ay = v) } }, "m")
        MathSlider("B_x", foundations.bx, -5.0..5.0, { v -> onUpdateFoundations { it.copy(bx = v) } }, "m")
        MathSlider("B_y", foundations.by, -5.0..5.0, { v -> onUpdateFoundations { it.copy(by = v) } }, "m")
      }
      MathMode.MF3_VECTOR_COMPONENTS -> {
        MathSlider("A_x", foundations.ax, -5.0..5.0, { v -> onUpdateFoundations { it.copy(ax = v) } }, "m")
        MathSlider("A_y", foundations.ay, -5.0..5.0, { v -> onUpdateFoundations { it.copy(ay = v) } }, "m")
        MathSlider("A_z", foundations.az, -5.0..5.0, { v -> onUpdateFoundations { it.copy(az = v) } }, "m")
      }
      MathMode.MF4_DOT_PRODUCT, MathMode.MF5_CROSS_PRODUCT -> {
        MathSlider("A_x", foundations.ax, -5.0..5.0, { v -> onUpdateFoundations { it.copy(ax = v) } }, "m")
        MathSlider("A_y", foundations.ay, -5.0..5.0, { v -> onUpdateFoundations { it.copy(ay = v) } }, "m")
        MathSlider("A_z", foundations.az, -5.0..5.0, { v -> onUpdateFoundations { it.copy(az = v) } }, "m")
        MathSlider("B_x", foundations.bx, -5.0..5.0, { v -> onUpdateFoundations { it.copy(bx = v) } }, "m")
        MathSlider("B_y", foundations.by, -5.0..5.0, { v -> onUpdateFoundations { it.copy(by = v) } }, "m")
        MathSlider("B_z", foundations.bz, -5.0..5.0, { v -> onUpdateFoundations { it.copy(bz = v) } }, "m")
      }
      MathMode.MF6_CARTESIAN_COORDS, MathMode.MF7_POLAR_COORDS,
      MathMode.MF8_CYLINDRICAL_COORDS, MathMode.MF9_SPHERICAL_COORDS -> {
        MathSlider("x", foundations.coordX, -5.0..5.0, { v -> onUpdateFoundations { it.copy(coordX = v) } }, "m")
        MathSlider("y", foundations.coordY, -5.0..5.0, { v -> onUpdateFoundations { it.copy(coordY = v) } }, "m")
        if (mode != MathMode.MF7_POLAR_COORDS) {
          MathSlider("z", foundations.coordZ, -5.0..5.0, { v -> onUpdateFoundations { it.copy(coordZ = v) } }, "m")
        }
      }
      MathMode.MF10_COORD_TRANSFORMS -> {
        MathChoiceRow("Highlight", listOf("Sph", "Cyl", "Polar"), foundations.coordTransformMode) { i ->
          onUpdateFoundations { it.copy(coordTransformMode = i) }
        }
        MathSlider("x", foundations.coordX, -5.0..5.0, { v -> onUpdateFoundations { it.copy(coordX = v) } }, "m")
        MathSlider("y", foundations.coordY, -5.0..5.0, { v -> onUpdateFoundations { it.copy(coordY = v) } }, "m")
        MathSlider("z", foundations.coordZ, -5.0..5.0, { v -> onUpdateFoundations { it.copy(coordZ = v) } }, "m")
      }
      MathMode.MF11_GRAPHS_RELATIONS -> {
        MathChoiceRow("Curve", listOf("Lin", "Quad", "Inv", "Exp"), foundations.relKind) { i ->
          onUpdateFoundations { it.copy(relKind = i) }
        }
        MathSlider("Gain a", foundations.relGain, 0.2..5.0, { v -> onUpdateFoundations { it.copy(relGain = v) } })
        MathSlider("Parameter b", foundations.relParam, -3.0..3.0, { v -> onUpdateFoundations { it.copy(relParam = v) } })
      }
      MathMode.MF12_DIMENSIONAL_ANALYSIS -> {
        MathChoiceRow("Target", listOf("Force", "Energy", "Time", "Press"), foundations.dimPresetIndex) { i ->
          onUpdateFoundations { it.copy(dimPresetIndex = i) }
        }
        MathSlider("Mass exp (M)", foundations.dimMassExp.toDouble(), -3.0..3.0, { v -> onUpdateFoundations { it.copy(dimMassExp = v.roundToInt()) } }, decimals = 0)
        MathSlider("Length exp (L)", foundations.dimLengthExp.toDouble(), -3.0..3.0, { v -> onUpdateFoundations { it.copy(dimLengthExp = v.roundToInt()) } }, decimals = 0)
        MathSlider("Time exp (T)", foundations.dimTimeExp.toDouble(), -3.0..3.0, { v -> onUpdateFoundations { it.copy(dimTimeExp = v.roundToInt()) } }, decimals = 0)
      }
      MathMode.MF13_SI_UNITS -> {
        MathChoiceRow("Dim", listOf("Len", "Mass", "Energy", "Press", "Temp", "Speed").take(4), foundations.unitCategory.coerceIn(0, 3)) { i ->
          onUpdateFoundations { it.copy(unitCategory = i, unitFromIdx = 0, unitToIdx = 1) }
        }
        MathChoiceRow("More", listOf("Temp", "Speed"), (foundations.unitCategory - 4).takeIf { it in 0..1 } ?: -1) { i ->
          onUpdateFoundations { it.copy(unitCategory = i + 4, unitFromIdx = 0, unitToIdx = 1) }
        }
        val opts = MathFoundationsFacade.unitOptionsFor(foundations.unitCategory)
        val labels = opts.take(5).map { it.symbol }
        MathChoiceRow("From", labels, foundations.unitFromIdx.coerceIn(0, labels.lastIndex)) { i ->
          onUpdateFoundations { it.copy(unitFromIdx = i) }
        }
        MathChoiceRow("To", labels, foundations.unitToIdx.coerceIn(0, labels.lastIndex)) { i ->
          onUpdateFoundations { it.copy(unitToIdx = i) }
        }
        val range = if (foundations.unitCategory == 4) 0.0..500.0 else 0.1..100.0
        MathSlider("Input value", foundations.unitValue, range, { v -> onUpdateFoundations { it.copy(unitValue = v) } })
      }
      MathMode.MF14_SIGNIFICANT_FIGURES -> {
        MathSlider("Raw value", foundations.sigFigValue, 0.01..500.0, { v -> onUpdateFoundations { it.copy(sigFigValue = v) } }, decimals = 4)
        MathSlider("Significant figures", foundations.sigFigCount.toDouble(), 1.0..7.0, { v -> onUpdateFoundations { it.copy(sigFigCount = v.roundToInt()) } }, decimals = 0)
      }
      MathMode.MF15_MEASUREMENT_ERRORS -> {
        MathChoiceRow("Op", listOf("A+B", "A−B", "A×B", "A/B", "A^p"), foundations.uncOp) { i ->
          onUpdateFoundations { it.copy(uncOp = i) }
        }
        MathSlider("A", foundations.measA, 1.0..20.0, { v -> onUpdateFoundations { it.copy(measA = v) } })
        MathSlider("σ_A", foundations.uncA, 0.01..2.0, { v -> onUpdateFoundations { it.copy(uncA = v) } })
        if (foundations.uncOp < 4) {
          MathSlider("B", foundations.measB, 0.5..10.0, { v -> onUpdateFoundations { it.copy(measB = v) } })
          MathSlider("σ_B", foundations.uncB, 0.01..1.5, { v -> onUpdateFoundations { it.copy(uncB = v) } })
        } else {
          MathSlider("Exponent p", foundations.uncExponent, -3.0..4.0, { v -> onUpdateFoundations { it.copy(uncExponent = v) } })
        }
      }
      // --- MF-B: Calculus for physics ---
      MathMode.MF16_LIMITS_CONTINUITY -> {
        MathChoiceRow("Case", listOf("sin(x)/x", "(x²−1)/(x−1)", "Jump"), calculus.limitKind) { i ->
          onUpdateCalculus { it.copy(limitKind = i) }
        }
      }
      MathMode.MF17_DIFFERENTIATION -> {
        MathChoiceRow("f(x)", listOf("sin(kx)", "x³−kx", "exp"), calculus.diffKind) { i ->
          onUpdateCalculus { it.copy(diffKind = i) }
        }
        MathSlider("Probe x₀", calculus.x0, -1.8..2.6, { v -> onUpdateCalculus { it.copy(x0 = v) } })
        MathSlider("Parameter k", calculus.diffK, 0.3..3.0, { v -> onUpdateCalculus { it.copy(diffK = v) } })
      }
      MathMode.MF18_PARTIAL_DIFF -> {
        MathSlider("Probe x₀", calculus.x0, -2.0..2.0, { v -> onUpdateCalculus { it.copy(x0 = v) } })
        MathSlider("Probe y₀", calculus.y0, -2.0..2.0, { v -> onUpdateCalculus { it.copy(y0 = v) } })
      }
      MathMode.MF19_INTEGRATION -> {
        MathChoiceRow("Integrand", listOf("sin+1", "x²", "e^−x"), calculus.intFuncKind) { i ->
          onUpdateCalculus { it.copy(intFuncKind = i) }
        }
        MathSlider("Lower a", calculus.intLower, -1.0..2.0, { v -> onUpdateCalculus { it.copy(intLower = v) } })
        MathSlider("Upper b", calculus.intUpper, 0.5..5.0, { v -> onUpdateCalculus { it.copy(intUpper = v) } })
      }
      MathMode.MF20_MULTIPLE_INTEGRATION -> {
        MathSlider("Upper X", calculus.multIntUpperX, 0.5..4.0, { v -> onUpdateCalculus { it.copy(multIntUpperX = v) } })
        MathSlider("Upper Y", calculus.multIntUpperY, 0.5..4.0, { v -> onUpdateCalculus { it.copy(multIntUpperY = v) } })
      }
      MathMode.MF21_LINE_INTEGRALS -> {
        MathChoiceRow("Field", listOf("(−y, x)", "(x, y)"), if (calculus.lineNonConservative) 0 else 1) { i ->
          onUpdateCalculus { it.copy(lineNonConservative = i == 0) }
        }
        MathSlider("Loop radius R", calculus.lineRadius, 0.4..3.0, { v -> onUpdateCalculus { it.copy(lineRadius = v) } }, "m")
      }
      MathMode.MF22_SURFACE_INTEGRALS -> {
        MathSlider("Hemisphere R", calculus.surfRadius, 0.4..3.0, { v -> onUpdateCalculus { it.copy(surfRadius = v) } }, "m")
      }
      MathMode.MF23_VOLUME_INTEGRALS -> {
        MathSlider("Cube side L", calculus.volSide, 0.5..3.5, { v -> onUpdateCalculus { it.copy(volSide = v) } }, "m")
      }
      MathMode.MF24_ODES, MathMode.MF25_FIRST_ORDER_ODE, MathMode.MF29_IVPS -> {
        MathSlider("Decay rate k", calculus.odeRate, 0.1..2.0, { v -> onUpdateCalculus { it.copy(odeRate = v) } }, "s⁻¹")
        MathSlider("Initial y₀", calculus.odeInitY, -2.0..4.0, { v -> onUpdateCalculus { it.copy(odeInitY = v) } })
        MathSlider("End time T", calculus.odeTEnd, 2.0..12.0, { v -> onUpdateCalculus { it.copy(odeTEnd = v) } }, "s")
      }
      MathMode.MF26_SECOND_ORDER_ODE -> {
        MathSlider("Damping ζ", calculus.odeDamping, 0.0..2.0, { v -> onUpdateCalculus { it.copy(odeDamping = v) } })
        MathSlider("Natural ω_n", calculus.odeOmega, 0.5..5.0, { v -> onUpdateCalculus { it.copy(odeOmega = v) } }, "rad/s")
        MathSlider("Initial y₀", calculus.odeInitY, -2.0..3.0, { v -> onUpdateCalculus { it.copy(odeInitY = v) } })
        MathSlider("Initial v₀", calculus.odeInitV, -3.0..3.0, { v -> onUpdateCalculus { it.copy(odeInitV = v) } })
      }
      MathMode.MF27_PDES -> {
        MathChoiceRow("Equation", listOf("2D Heat", "2D Laplace"), calculus.pdeMode) { i ->
          onUpdateCalculus { it.copy(pdeMode = i) }
        }
        if (calculus.pdeMode == 0) {
          MathSlider("Diffusivity α", calculus.pdeDiffusivity, 0.03..0.4, { v -> onUpdateCalculus { it.copy(pdeDiffusivity = v) } }, "m²/s")
          MathSlider("Time steps", calculus.pdeTimeSteps.toDouble(), 2.0..50.0, { v -> onUpdateCalculus { it.copy(pdeTimeSteps = v.roundToInt()) } }, decimals = 0)
        }
      }
      MathMode.MF28_BOUNDARY_CONDITIONS -> {
        MathChoiceRow("Type", listOf("Dir–Dir", "Dir–Neu", "Rob–Dir"), calculus.bcKind) { i ->
          onUpdateCalculus { it.copy(bcKind = i) }
        }
        MathSlider("Left BC value", calculus.bcLeftVal, -2.0..2.0, { v -> onUpdateCalculus { it.copy(bcLeftVal = v) } })
        MathSlider("Right BC value", calculus.bcRightVal, -2.0..2.0, { v -> onUpdateCalculus { it.copy(bcRightVal = v) } })
      }
      else -> Unit
    }
  }
}
