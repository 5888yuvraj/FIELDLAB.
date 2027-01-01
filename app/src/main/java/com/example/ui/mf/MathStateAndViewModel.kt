package com.example.ui.mf

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import com.example.physics.mf.MathAdvancedToolsFacade
import com.example.physics.mf.MathAdvancedToolsParams
import com.example.physics.mf.MathCalculusFacade
import com.example.physics.mf.MathCalculusParams
import com.example.physics.mf.MathEvalOutput
import com.example.physics.mf.MathFoundationsFacade
import com.example.physics.mf.MathFoundationsParams
import com.example.physics.mf.MathVectorCalculusFacade
import com.example.physics.mf.MathVectorCalculusParams
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** Inspector tabs in the Precision Bench workspace. */
enum class MathInspectorTab(val label: String) {
  CONTROLS("Controls"),
  DATA("Data"),
  THEORY("Theory"),
}

/** Immutable state for the Mathematical Physics & Foundations (MF1–MF55) workspace. */
@Immutable
data class MathWorkspaceState(
  val activeGroup: MathModeGroup = MathModeGroup.MF_A,
  val activeMode: MathMode = MathMode.MF1_SCALARS_VECTORS,
  val searchQuery: String = "",
  val inspectorTab: MathInspectorTab = MathInspectorTab.CONTROLS,
  val foundations: MathFoundationsParams = MathFoundationsParams(),
  val calculus: MathCalculusParams = MathCalculusParams(),
  val vectorCalc: MathVectorCalculusParams = MathVectorCalculusParams(),
  val advanced: MathAdvancedToolsParams = MathAdvancedToolsParams(),
) {
  fun filteredModes(): List<MathMode> {
    val q = searchQuery.trim().lowercase()
    return if (q.isEmpty()) {
      MathMode.byGroup(activeGroup)
    } else {
      MathMode.entries.filter {
        it.conceptId.lowercase().contains(q) ||
          it.title.lowercase().contains(q) ||
          it.shortTitle.lowercase().contains(q) ||
          it.summary.lowercase().contains(q)
      }
    }
  }

  fun evaluate(): MathEvalOutput = when (activeMode) {
    // MF-A
    MathMode.MF1_SCALARS_VECTORS -> MathFoundationsFacade.scalarsAndVectors(foundations)
    MathMode.MF2_VECTOR_ADD_SUB -> MathFoundationsFacade.vectorAddSub(foundations)
    MathMode.MF3_VECTOR_COMPONENTS -> MathFoundationsFacade.vectorComponents(foundations)
    MathMode.MF4_DOT_PRODUCT -> MathFoundationsFacade.dotProduct(foundations)
    MathMode.MF5_CROSS_PRODUCT -> MathFoundationsFacade.crossProduct(foundations)
    MathMode.MF6_CARTESIAN_COORDS -> MathFoundationsFacade.cartesianCoords(foundations)
    MathMode.MF7_POLAR_COORDS -> MathFoundationsFacade.polarCoords(foundations)
    MathMode.MF8_CYLINDRICAL_COORDS -> MathFoundationsFacade.cylindricalCoords(foundations)
    MathMode.MF9_SPHERICAL_COORDS -> MathFoundationsFacade.sphericalCoords(foundations)
    MathMode.MF10_COORD_TRANSFORMS -> MathFoundationsFacade.coordinateTransforms(foundations)
    MathMode.MF11_GRAPHS_RELATIONS -> MathFoundationsFacade.graphsAndRelationships(foundations)
    MathMode.MF12_DIMENSIONAL_ANALYSIS -> MathFoundationsFacade.dimensionalAnalysis(foundations)
    MathMode.MF13_SI_UNITS -> MathFoundationsFacade.siUnitsAndConversions(foundations)
    MathMode.MF14_SIGNIFICANT_FIGURES -> MathFoundationsFacade.significantFigures(foundations)
    MathMode.MF15_MEASUREMENT_ERRORS -> MathFoundationsFacade.measurementErrors(foundations)
    // MF-B
    MathMode.MF16_LIMITS_CONTINUITY -> MathCalculusFacade.limitsAndContinuity(calculus)
    MathMode.MF17_DIFFERENTIATION -> MathCalculusFacade.differentiation(calculus)
    MathMode.MF18_PARTIAL_DIFF -> MathCalculusFacade.partialDifferentiation(calculus)
    MathMode.MF19_INTEGRATION -> MathCalculusFacade.integration(calculus)
    MathMode.MF20_MULTIPLE_INTEGRATION -> MathCalculusFacade.multipleIntegration(calculus)
    MathMode.MF21_LINE_INTEGRALS -> MathCalculusFacade.lineIntegrals(calculus)
    MathMode.MF22_SURFACE_INTEGRALS -> MathCalculusFacade.surfaceIntegrals(calculus)
    MathMode.MF23_VOLUME_INTEGRALS -> MathCalculusFacade.volumeIntegrals(calculus)
    MathMode.MF24_ODES -> MathCalculusFacade.ordinaryDifferentialEquations(calculus)
    MathMode.MF25_FIRST_ORDER_ODE -> MathCalculusFacade.firstOrderOde(calculus)
    MathMode.MF26_SECOND_ORDER_ODE -> MathCalculusFacade.secondOrderOde(calculus)
    MathMode.MF27_PDES -> MathCalculusFacade.partialDifferentialEquations(calculus)
    MathMode.MF28_BOUNDARY_CONDITIONS -> MathCalculusFacade.boundaryConditions(calculus)
    MathMode.MF29_IVPS -> MathCalculusFacade.initialValueProblems(calculus)
    // MF-C
    MathMode.MF30_SCALAR_FIELDS -> MathVectorCalculusFacade.scalarFields(vectorCalc)
    MathMode.MF31_VECTOR_FIELDS -> MathVectorCalculusFacade.vectorFields(vectorCalc)
    MathMode.MF32_GRADIENT -> MathVectorCalculusFacade.gradient(vectorCalc)
    MathMode.MF33_DIVERGENCE -> MathVectorCalculusFacade.divergence(vectorCalc)
    MathMode.MF34_CURL -> MathVectorCalculusFacade.curl(vectorCalc)
    MathMode.MF35_LAPLACIAN -> MathVectorCalculusFacade.laplacian(vectorCalc)
    MathMode.MF36_GAUSS_THEOREM -> MathVectorCalculusFacade.gaussDivergenceTheorem(vectorCalc)
    MathMode.MF37_STOKES_THEOREM -> MathVectorCalculusFacade.stokesTheorem(vectorCalc)
    MathMode.MF38_GREENS_THEOREM -> MathVectorCalculusFacade.greensTheorem(vectorCalc)
    MathMode.MF39_CONSERVATIVE_FIELDS -> MathVectorCalculusFacade.conservativeVectorFields(vectorCalc)
    MathMode.MF40_POTENTIAL_FUNCTIONS -> MathVectorCalculusFacade.potentialFunctions(vectorCalc)
    // MF-D
    MathMode.MF41_COMPLEX_NUMBERS -> MathAdvancedToolsFacade.complexNumbers(advanced)
    MathMode.MF42_COMPLEX_FUNCTIONS -> MathAdvancedToolsFacade.complexFunctions(advanced)
    MathMode.MF43_PHASORS -> MathAdvancedToolsFacade.phasors(advanced)
    MathMode.MF44_FOURIER_SERIES -> MathAdvancedToolsFacade.fourierSeries(advanced)
    MathMode.MF45_FOURIER_TRANSFORMS -> MathAdvancedToolsFacade.fourierTransforms(advanced)
    MathMode.MF46_LAPLACE_TRANSFORMS -> MathAdvancedToolsFacade.laplaceTransforms(advanced)
    MathMode.MF47_PROBABILITY_THEORY -> MathAdvancedToolsFacade.probabilityTheory(advanced)
    MathMode.MF48_STAT_DISTRIBUTIONS -> MathAdvancedToolsFacade.statisticalDistributions(advanced)
    MathMode.MF49_MATRICES -> MathAdvancedToolsFacade.matricesAndLinearAlgebra(advanced)
    MathMode.MF50_EIGENVALUES -> MathAdvancedToolsFacade.eigenvaluesAndEigenvectors(advanced)
    MathMode.MF51_TENSORS -> MathAdvancedToolsFacade.tensorMathematics(advanced)
    MathMode.MF52_NUMERICAL_DIFF_INT -> MathAdvancedToolsFacade.numericalDiffAndInt(advanced)
    MathMode.MF53_NUMERICAL_ODES -> MathAdvancedToolsFacade.numericalOdeSolutions(advanced)
    MathMode.MF54_ERROR_PROPAGATION -> MathAdvancedToolsFacade.errorPropagationMode(advanced)
    MathMode.MF55_STABILITY_CONVERGENCE -> MathAdvancedToolsFacade.stabilityAndConvergence(advanced)
  }
}

/** ViewModel backing [MathScreen] with isolated per-group parameter updates. */
class MathWorkspaceViewModel : ViewModel() {
  private val _state = MutableStateFlow(MathWorkspaceState())
  val state: StateFlow<MathWorkspaceState> = _state.asStateFlow()

  private var lastLaunchKey: String? = null

  fun applyLaunch(mode: MathMode, launchKey: String?) {
    if (launchKey != null && launchKey == lastLaunchKey) return
    lastLaunchKey = launchKey
    _state.update { it.copy(activeGroup = mode.group, activeMode = mode, searchQuery = "") }
  }

  fun selectGroup(group: MathModeGroup) {
    val first = MathMode.byGroup(group).firstOrNull() ?: return
    _state.update {
      if (it.activeGroup == group && it.searchQuery.isEmpty()) it
      else it.copy(activeGroup = group, activeMode = first, searchQuery = "")
    }
  }

  fun selectMode(mode: MathMode) {
    _state.update { it.copy(activeGroup = mode.group, activeMode = mode) }
  }

  fun updateSearch(query: String) {
    _state.update { it.copy(searchQuery = query) }
  }

  fun selectTab(tab: MathInspectorTab) {
    _state.update { it.copy(inspectorTab = tab) }
  }

  fun updateFoundations(transform: (MathFoundationsParams) -> MathFoundationsParams) {
    _state.update { it.copy(foundations = transform(it.foundations)) }
  }

  fun updateCalculus(transform: (MathCalculusParams) -> MathCalculusParams) {
    _state.update { it.copy(calculus = transform(it.calculus)) }
  }

  fun updateVectorCalc(transform: (MathVectorCalculusParams) -> MathVectorCalculusParams) {
    _state.update { it.copy(vectorCalc = transform(it.vectorCalc)) }
  }

  fun updateAdvanced(transform: (MathAdvancedToolsParams) -> MathAdvancedToolsParams) {
    _state.update { it.copy(advanced = transform(it.advanced)) }
  }

  fun resetActiveGroup() {
    _state.update { s ->
      when (s.activeGroup) {
        MathModeGroup.MF_A -> s.copy(foundations = MathFoundationsParams())
        MathModeGroup.MF_B -> s.copy(calculus = MathCalculusParams())
        MathModeGroup.MF_C -> s.copy(vectorCalc = MathVectorCalculusParams())
        MathModeGroup.MF_D -> s.copy(advanced = MathAdvancedToolsParams())
      }
    }
  }
}
