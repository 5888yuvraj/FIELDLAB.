package com.example.ui.mf

/** Authoritative groups for Branch MF — Mathematical Physics & Foundations. */
enum class MathModeGroup(val code: String, val title: String, val shortLabel: String) {
  MF_A("MF-A", "Mathematical foundations", "MF-A Foundations"),
  MF_B("MF-B", "Calculus for physics", "MF-B Calculus"),
  MF_C("MF-C", "Vector calculus", "MF-C Vector Calc"),
  MF_D("MF-D", "Advanced mathematical tools", "MF-D Adv. Tools"),
}

/**
 * Exact 1-to-1 catalog of all 55 Branch MF concepts (`MF1–MF55`), preserving verbatim titles and
 * group boundaries from `curriculum/fieldlab-curriculum-v1.json`.
 */
enum class MathMode(
  val conceptId: String,
  val title: String,
  val shortTitle: String,
  val group: MathModeGroup,
  val engineName: String,
  val summary: String,
) {
  // --- Group MF-A: Mathematical foundations (15) ---
  MF1_SCALARS_VECTORS("MF1", "Scalars and vectors", "Scalars & Vec", MathModeGroup.MF_A, "MathFoundationsFacade + Vec3", "Magnitude, direction, scalar scaling k·v, and unit direction vectors."),
  MF2_VECTOR_ADD_SUB("MF2", "Vector addition and subtraction", "Vec Add/Sub", MathModeGroup.MF_A, "MathFoundationsFacade + Vec3", "Tip-to-tail resultant A ± B and triangle inequality slack."),
  MF3_VECTOR_COMPONENTS("MF3", "Vector components and resolution", "Components", MathModeGroup.MF_A, "MathFoundationsFacade + Vec3", "Cartesian resolution and direction cosines satisfying Σ cos² = 1."),
  MF4_DOT_PRODUCT("MF4", "Dot product", "Dot Product", MathModeGroup.MF_A, "MathFoundationsFacade + Vec3", "Inner product A·B, included angle θ, and orthogonal projection."),
  MF5_CROSS_PRODUCT("MF5", "Cross product", "Cross Product", MathModeGroup.MF_A, "MathFoundationsFacade + Vec3", "Cross product A×B, parallelogram area, and orthogonality checks."),
  MF6_CARTESIAN_COORDS("MF6", "Cartesian coordinate systems", "Cartesian", MathModeGroup.MF_A, "MathFoundationsFacade + Vec3", "Right-handed orthonormal frame, octants, and Euclidean distance."),
  MF7_POLAR_COORDS("MF7", "Polar coordinates", "Polar", MathModeGroup.MF_A, "MathFoundationsFacade + CoordinateTransforms", "Polar (r, θ), rotating basis (ê_r, ê_θ), and origin singularity."),
  MF8_CYLINDRICAL_COORDS("MF8", "Cylindrical coordinates", "Cylindrical", MathModeGroup.MF_A, "MathFoundationsFacade + CoordinateTransforms", "Cylindrical (ρ, φ, z), Jacobian ρ, and z-axis singularity."),
  MF9_SPHERICAL_COORDS("MF9", "Spherical coordinates", "Spherical", MathModeGroup.MF_A, "MathFoundationsFacade + CoordinateTransforms", "ISO 80000-2 spherical (r, θ, φ), polar basis, and Jacobian r² sin θ."),
  MF10_COORD_TRANSFORMS("MF10", "Coordinate transformations", "Transforms", MathModeGroup.MF_A, "MathFoundationsFacade + CoordinateTransforms", "Round-trip precision verification across polar, cylindrical, and spherical maps."),
  MF11_GRAPHS_RELATIONS("MF11", "Graphs and physical relationships", "Scaling Laws", MathModeGroup.MF_A, "MathFoundationsFacade", "Linear, quadratic, inverse, and exponential scaling laws with slope probes."),
  MF12_DIMENSIONAL_ANALYSIS("MF12", "Dimensional analysis", "Dimensions", MathModeGroup.MF_A, "MathFoundationsFacade + SiDimension", "Homogeneity checking of SI base exponent vectors (M, L, T)."),
  MF13_SI_UNITS("MF13", "SI units and conversions", "SI Units", MathModeGroup.MF_A, "MathFoundationsFacade + UnitsConverter", "Strict dimension-checked conversions routed through coherent SI units."),
  MF14_SIGNIFICANT_FIGURES("MF14", "Significant figures", "Sig Figs", MathModeGroup.MF_A, "MathFoundationsFacade", "Decimal significant-figure rounding and relative truncation error."),
  MF15_MEASUREMENT_ERRORS("MF15", "Measurement errors and uncertainty", "Errors", MathModeGroup.MF_A, "MathFoundationsFacade + ErrorPropagation", "Uncorrelated quadrature error propagation for arithmetic and power laws."),

  // --- Group MF-B: Calculus for physics (14) ---
  MF16_LIMITS_CONTINUITY("MF16", "Limits and continuity", "Limits", MathModeGroup.MF_B, "MathCalculusFacade", "One-sided approach probing removable holes and jump discontinuities."),
  MF17_DIFFERENTIATION("MF17", "Differentiation", "Derivatives", MathModeGroup.MF_B, "MathCalculusFacade + FiniteDifference", "4th-order central derivatives f′, f″, and tangent line overlay."),
  MF18_PARTIAL_DIFF("MF18", "Partial differentiation", "Partials", MathModeGroup.MF_B, "MathCalculusFacade + FiniteDifference", "∂f/∂x, ∂f/∂y, mixed partial ∂²f/∂x∂y, and 2D surface heatmap."),
  MF19_INTEGRATION("MF19", "Integration", "Integration", MathModeGroup.MF_B, "MathCalculusFacade + Quadrature", "Definite integrals via Gauss–Legendre N8 and Adaptive Simpson."),
  MF20_MULTIPLE_INTEGRATION("MF20", "Multiple integration", "2D Integral", MathModeGroup.MF_B, "MathCalculusFacade + Quadrature", "Tensor-product 2D Gauss–Legendre quadrature over rectangles."),
  MF21_LINE_INTEGRALS("MF21", "Line integrals", "Line Int.", MathModeGroup.MF_B, "MathCalculusFacade + VectorIntegrals", "Circulation ∮ F·dr and arc length comparing rotational vs conservative fields."),
  MF22_SURFACE_INTEGRALS("MF22", "Surface integrals", "Surface Int.", MathModeGroup.MF_B, "MathCalculusFacade + VectorIntegrals", "Hemisphere area ∬ dS and outward flux ∬ F·dS with density heatmap."),
  MF23_VOLUME_INTEGRALS("MF23", "Volume integrals", "Volume Int.", MathModeGroup.MF_B, "MathCalculusFacade + VectorIntegrals", "3D Cartesian volume mass integration over variable density fields."),
  MF24_ODES("MF24", "Ordinary differential equations", "ODE Slope", MathModeGroup.MF_B, "MathCalculusFacade + ExplicitRungeKutta", "Non-autonomous ODE direction field with RK4 integral trajectory."),
  MF25_FIRST_ORDER_ODE("MF25", "First-order differential equations", "1st-Order ODE", MathModeGroup.MF_B, "MathCalculusFacade + ExplicitRungeKutta", "Exponential relaxation y′ = −ky tracking time constant τ and half-life."),
  MF26_SECOND_ORDER_ODE("MF26", "Second-order differential equations", "2nd-Order ODE", MathModeGroup.MF_B, "MathCalculusFacade + ExplicitRungeKutta", "Damped harmonic oscillator across under-, critically, and overdamped regimes."),
  MF27_PDES("MF27", "Partial differential equations", "PDEs", MathModeGroup.MF_B, "MathCalculusFacade + Heat2DSolver/Poisson2DSolver", "2D Crank–Nicolson heat diffusion and Laplace steady-state heatmaps."),
  MF28_BOUNDARY_CONDITIONS("MF28", "Boundary conditions", "BCs / BVP", MathModeGroup.MF_B, "MathCalculusFacade + FdBvpSolver", "1D linear BVP comparing Dirichlet, Neumann, and Robin boundaries."),
  MF29_IVPS("MF29", "Initial-value problems", "IVPs", MathModeGroup.MF_B, "MathCalculusFacade + ExplicitRungeKutta", "Euler vs RK4 accuracy comparison for identical initial-value conditions."),

  // --- Group MF-C: Vector calculus (11) ---
  MF30_SCALAR_FIELDS("MF30", "Scalar fields", "Scalar Field", MathModeGroup.MF_C, "MathVectorCalculusFacade", "2D scalar field heatmaps (Gaussian, saddle, standing wave) with probe."),
  MF31_VECTOR_FIELDS("MF31", "Vector fields", "Vector Field", MathModeGroup.MF_C, "MathVectorCalculusFacade", "2D quiver plots for radial, rotational, and shear fields."),
  MF32_GRADIENT("MF32", "Gradient", "Gradient", MathModeGroup.MF_C, "MathVectorCalculusFacade + VectorDifferentialOperators", "Steepest-ascent gradient vector field ∇φ and local probe magnitude."),
  MF33_DIVERGENCE("MF33", "Divergence", "Divergence", MathModeGroup.MF_C, "MathVectorCalculusFacade + VectorDifferentialOperators", "Divergence source/sink density map ∇·F and solenoidal check."),
  MF34_CURL("MF34", "Curl", "Curl", MathModeGroup.MF_C, "MathVectorCalculusFacade + VectorDifferentialOperators", "Scalar curl circulation density map (∇×F)_z and irrotational check."),
  MF35_LAPLACIAN("MF35", "Laplacian operator", "Laplacian", MathModeGroup.MF_C, "MathVectorCalculusFacade + VectorDifferentialOperators", "Scalar Laplacian curvature map ∇²φ highlighting harmonic fields."),
  MF36_GAUSS_THEOREM("MF36", "Gauss divergence theorem", "Gauss Thm", MathModeGroup.MF_C, "MathVectorCalculusFacade + IntegralTheoremChecks", "Verifies ∯ F·dS = ∭ (∇·F) dV on a 3D Box3D with exact residual."),
  MF37_STOKES_THEOREM("MF37", "Stokes' theorem", "Stokes' Thm", MathModeGroup.MF_C, "MathVectorCalculusFacade + IntegralTheoremChecks", "Verifies ∮ F·dr = ∬ (∇×F)·dS over a paraboloid cap."),
  MF38_GREENS_THEOREM("MF38", "Green's theorem", "Green's Thm", MathModeGroup.MF_C, "MathVectorCalculusFacade + IntegralTheoremChecks", "Verifies ∮ P dx + Q dy = ∬ (Q_x − P_y) dA on Box2D and Disk2D."),
  MF39_CONSERVATIVE_FIELDS("MF39", "Conservative vector fields", "Conservative", MathModeGroup.MF_C, "MathVectorCalculusFacade + IntegralTheoremChecks", "Local curl screening and two-path line-integral independence test."),
  MF40_POTENTIAL_FUNCTIONS("MF40", "Potential functions", "Potentials", MathModeGroup.MF_C, "MathVectorCalculusFacade + IntegralTheoremChecks", "Recovers ΔU or Δφ via line integration with sign-convention toggle."),

  // --- Group MF-D: Advanced mathematical tools (15) ---
  MF41_COMPLEX_NUMBERS("MF41", "Complex numbers", "Complex", MathModeGroup.MF_D, "MathAdvancedToolsFacade + Complex", "Argand diagram and arithmetic (sum, product, quotient, conjugate)."),
  MF42_COMPLEX_FUNCTIONS("MF42", "Complex functions", "Complex Fn", MathModeGroup.MF_D, "MathAdvancedToolsFacade + ComplexFunctions", "Conformal mapping of circles under exp(z), sin(z), and z²."),
  MF43_PHASORS("MF43", "Phasors", "Phasors", MathModeGroup.MF_D, "MathAdvancedToolsFacade + Phasors", "Rotating phasors with explicit e^{+jωt} ↔ e^{−iωt} conjugation."),
  MF44_FOURIER_SERIES("MF44", "Fourier series", "Fourier Ser.", MathModeGroup.MF_D, "MathAdvancedToolsFacade", "Partial-sum synthesis for square, sawtooth, and triangle waves."),
  MF45_FOURIER_TRANSFORMS("MF45", "Fourier transforms", "FFT", MathModeGroup.MF_D, "MathAdvancedToolsFacade + FourierTransform", "Radix-2 FFT magnitude spectrum with Parseval energy verification."),
  MF46_LAPLACE_TRANSFORMS("MF46", "Laplace transforms", "Laplace", MathModeGroup.MF_D, "MathAdvancedToolsFacade + LaplaceTransferEngine", "Second-order s-plane poles, stability classification, and step response."),
  MF47_PROBABILITY_THEORY("MF47", "Probability theory", "Probability", MathModeGroup.MF_D, "MathAdvancedToolsFacade + StochasticAndStatsEngine", "Gaussian CDF, σ-intervals (68/95/99.7%), and quantile readout."),
  MF48_STAT_DISTRIBUTIONS("MF48", "Statistical distributions", "Distributions", MathModeGroup.MF_D, "MathAdvancedToolsFacade + SpecialFunctions", "Normal PDF, Binomial PMF, and Poisson counting statistics."),
  MF49_MATRICES("MF49", "Matrices and linear algebra", "Matrices", MathModeGroup.MF_D, "MathAdvancedToolsFacade + DenseMatrix/LuDecomposition", "2×2 determinant, trace, Frobenius norm, rank, and LU inverse."),
  MF50_EIGENVALUES("MF50", "Eigenvalues and eigenvectors", "Eigenvalues", MathModeGroup.MF_D, "MathAdvancedToolsFacade + SymmetricEigenSolver", "Jacobi symmetric eigendecomposition A = V Λ Vᵀ and orthogonality check."),
  MF51_TENSORS("MF51", "Tensor mathematics", "Tensors", MathModeGroup.MF_D, "MathAdvancedToolsFacade + InertiaTensor", "Rank-2 inertia tensor, rotational invariants, and principal axes."),
  MF52_NUMERICAL_DIFF_INT("MF52", "Numerical differentiation and integration", "Num Diff/Int", MathModeGroup.MF_D, "MathAdvancedToolsFacade + FiniteDifference/Quadrature", "Accuracy comparison of C2/C4 finite differences and Trap/GL-8 quadrature."),
  MF53_NUMERICAL_ODES("MF53", "Numerical solutions of differential equations", "Num ODEs", MathModeGroup.MF_D, "MathAdvancedToolsFacade + ExplicitRungeKutta/ConvergenceAnalysis", "Log–log error convergence recovering Euler (1), Heun (2), and RK4 (4) orders."),
  MF54_ERROR_PROPAGATION("MF54", "Error propagation", "Error Prop.", MathModeGroup.MF_D, "MathAdvancedToolsFacade + ErrorPropagation", "Power-law uncertainty propagation and relative condition number κ."),
  MF55_STABILITY_CONVERGENCE("MF55", "Stability and convergence analysis", "CFL Stability", MathModeGroup.MF_D, "MathAdvancedToolsFacade + StabilityDiagnostics", "Courant number CFL = cΔt/Δx and discrete amplification |G|ⁿ stability.");

  companion object {
    fun byGroup(group: MathModeGroup): List<MathMode> = entries.filter { it.group == group }
    fun fromConceptId(id: String): MathMode? = entries.firstOrNull { it.conceptId == id }
  }
}
