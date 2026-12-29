package com.example.physics.optics

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan

/**
 * Pure Kotlin/JVM engines for eye, corrective optics, camera, and projector systems:
 * - **O34 — Human Eye** (reduced eye model with accommodation & pupil aperture)
 * - **O35 — Vision Defects & Correction** (myopia, hyperopia, presbyopia diopter prescriptions)
 * - **O36 — Camera Optics** (hyperfocal distance, DOF bounds, FOV)
 * - **O37 — Projectors** (slide distance, throw ratio, inverse-square illuminance)
 */
data class HumanEyeParams(
  val objectDistanceM: Double = 1.0,
  val pupilDiameterMm: Double = 4.0,
  val maxAccommodationD: Double = 4.0,
)

data class HumanEyeResult(
  val eyeballLengthMm: Double,
  val basePowerD: Double,
  val requiredPowerD: Double,
  val accommodationUsedD: Double,
  val isFocusedOnRetina: Boolean,
  val nearPointCm: Double,
  val diffractionSpotUm: Double,
  val imageHeightMm: Double,
)

object HumanEyeEngine {
  const val EYEBALL_LENGTH_M = 0.017 // Effective nodal-to-retina reduced eye distance (17 mm)
  private const val BASE_RELAXED_POWER_D = 1.0 / EYEBALL_LENGTH_M // ~58.82 D

  fun solve(params: HumanEyeParams): HumanEyeResult {
    val dO = params.objectDistanceM.coerceIn(0.10, 10.0)
    val pupilMm = params.pupilDiameterMm.coerceIn(2.0, 8.0)
    val maxAcc = params.maxAccommodationD.coerceIn(0.5, 12.0)

    val reqPower = (1.0 / dO) + BASE_RELAXED_POWER_D
    val accNeeded = (reqPower - BASE_RELAXED_POWER_D).coerceAtLeast(0.0)
    val isFocused = accNeeded <= maxAcc + 1e-3
    val nearPtCm = (1.0 / maxAcc) * 100.0
    val diffSpotUm = (2.44 * 0.55e-6 * EYEBALL_LENGTH_M / (pupilMm * 1e-3)) * 1e6
    val imgH = (0.10 * EYEBALL_LENGTH_M / dO) * 1000.0 // 10 cm tall object reference

    return HumanEyeResult(
      eyeballLengthMm = EYEBALL_LENGTH_M * 1000.0,
      basePowerD = BASE_RELAXED_POWER_D,
      requiredPowerD = reqPower,
      accommodationUsedD = accNeeded.coerceAtMost(maxAcc),
      isFocusedOnRetina = isFocused,
      nearPointCm = nearPtCm,
      diffractionSpotUm = diffSpotUm,
      imageHeightMm = imgH,
    )
  }
}

enum class VisionDefectType(val label: String) {
  MYOPIA("Myopia"),
  HYPEROPIA("Hyperopia"),
  PRESBYOPIA("Presbyopia"),
}

data class VisionDefectParams(
  val defect: VisionDefectType = VisionDefectType.MYOPIA,
  val farPointM: Double = 0.50,
  val nearPointM: Double = 0.75,
  val correctiveLensEnabled: Boolean = true,
)

data class VisionDefectResult(
  val defect: VisionDefectType,
  val requiredPrescriptionD: Double,
  val focalLengthCm: Double?,
  val focusErrorBeforeCorrectionMm: Double,
  val isRetinalFocusRestored: Boolean,
  val lensTypeLabel: String,
)

object VisionDefectEngine {
  private const val NORMAL_NEAR_M = 0.25

  fun solve(params: VisionDefectParams): VisionDefectResult {
    val (rxD, errMm, lensLabel) = when (params.defect) {
      VisionDefectType.MYOPIA -> {
        val fp = params.farPointM.coerceIn(0.15, 5.0)
        val rx = -1.0 / fp
        // Positive sign = focuses in front of retina
        Triple(rx, abs(rx) * 0.35, "Diverging (concave)")
      }
      VisionDefectType.HYPEROPIA -> {
        val np = params.nearPointM.coerceIn(0.35, 3.0)
        val rx = (1.0 / NORMAL_NEAR_M) - (1.0 / np)
        // Negative sign = focuses behind retina
        Triple(rx, -abs(rx) * 0.35, "Converging (convex)")
      }
      VisionDefectType.PRESBYOPIA -> {
        val np = params.nearPointM.coerceIn(0.40, 2.5)
        val rx = (1.0 / NORMAL_NEAR_M) - (1.0 / np)
        Triple(rx, -abs(rx) * 0.35, "Reading add (+D)")
      }
    }

    val fCm = if (abs(rxD) < 0.01) null else (1.0 / rxD) * 100.0
    return VisionDefectResult(
      defect = params.defect,
      requiredPrescriptionD = rxD,
      focalLengthCm = fCm,
      focusErrorBeforeCorrectionMm = errMm,
      isRetinalFocusRestored = params.correctiveLensEnabled,
      lensTypeLabel = lensLabel,
    )
  }
}

data class CameraOpticsParams(
  val focalLengthMm: Double = 50.0,
  val fNumber: Double = 2.8,
  val focusDistanceM: Double = 4.0,
)

data class CameraOpticsResult(
  val focalLengthMm: Double,
  val fNumber: Double,
  val apertureDiameterMm: Double,
  val hyperfocalDistanceM: Double,
  val nearDofM: Double,
  val farDofM: Double?,
  val horizontalFovDeg: Double,
  val totalDofM: Double?,
)

object CameraOpticsEngine {
  private const val FULL_FRAME_WIDTH_MM = 36.0
  private const val COC_MM = 0.030

  fun solve(params: CameraOpticsParams): CameraOpticsResult {
    val f = params.focalLengthMm.coerceIn(14.0, 200.0)
    val n = params.fNumber.coerceIn(1.4, 22.0)
    val sMm = params.focusDistanceM.coerceIn(0.5, 40.0) * 1000.0

    val dAperture = f / n
    val hMm = (f * f) / (n * COC_MM) + f
    val nearMm = (hMm * sMm) / (hMm + (sMm - f)).coerceAtLeast(1.0)
    val farDenom = hMm - (sMm - f)
    val farM = if (farDenom <= 0.0) null else (hMm * sMm / farDenom) * 0.001
    val fovDeg = 2.0 * atan(FULL_FRAME_WIDTH_MM / (2.0 * f)) * 180.0 / PI

    return CameraOpticsResult(
      focalLengthMm = f,
      fNumber = n,
      apertureDiameterMm = dAperture,
      hyperfocalDistanceM = hMm * 0.001,
      nearDofM = nearMm * 0.001,
      farDofM = farM,
      horizontalFovDeg = fovDeg,
      totalDofM = farM?.let { it - nearMm * 0.001 },
    )
  }
}

data class ProjectorParams(
  val focalLengthMm: Double = 90.0,
  val throwDistanceM: Double = 3.6,
  val slideWidthCm: Double = 3.6,
  val luminousFluxLm: Double = 2200.0,
)

data class ProjectorResult(
  val slideDistanceMm: Double,
  val magnification: Double,
  val screenWidthM: Double,
  val screenHeightM: Double,
  val screenAreaM2: Double,
  val throwRatio: Double,
  val illuminanceLux: Double,
)

object ProjectorEngine {
  fun solve(params: ProjectorParams): ProjectorResult {
    val fM = params.focalLengthMm.coerceIn(30.0, 200.0) * 1e-3
    val dIM = params.throwDistanceM.coerceIn(1.0, 12.0)
    val slideWM = params.slideWidthCm.coerceIn(1.5, 10.0) * 0.01
    val flux = params.luminousFluxLm.coerceIn(300.0, 8000.0)

    val dOM = 1.0 / ((1.0 / fM) - (1.0 / dIM))
    val mag = -dIM / dOM
    val screenW = slideWM * abs(mag)
    val screenH = screenW * (2.0 / 3.0) // 3:2 slide frame
    val area = screenW * screenH
    val lux = flux / area.coerceAtLeast(1e-4)

    return ProjectorResult(
      slideDistanceMm = dOM * 1000.0,
      magnification = mag,
      screenWidthM = screenW,
      screenHeightM = screenH,
      screenAreaM2 = area,
      throwRatio = dIM / screenW.coerceAtLeast(1e-4),
      illuminanceLux = lux,
    )
  }
}
