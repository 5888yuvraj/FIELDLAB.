package com.example.ui

import java.util.Locale
import kotlin.math.abs

object Formatters {
  fun formatScientific(value: Double, decimals: Int = 2): String {
    if (!value.isFinite()) return "—"
    if (value == 0.0) return "0.00"
    val absVal = abs(value)
    return if (absVal in 0.01..999.0) {
      String.format(Locale.US, "%.${decimals}f", value)
    } else {
      String.format(Locale.US, "%.${decimals}e", value)
    }
  }

  fun formatTime(seconds: Double): String {
    if (!seconds.isFinite()) return "0.00s"
    return String.format(Locale.US, "%.2fs", seconds)
  }

  fun formatScale(scale: Double): String =
    String.format(Locale.US, "%.1fx", scale)

  fun formatFps(fps: Double): String =
    if (fps > 0.0 && fps.isFinite()) String.format(Locale.US, "%.0f", fps) else "--"

  fun formatDistance(meters: Double): String {
    if (!meters.isFinite()) return "0 m"
    return when {
      abs(meters) >= 1.0 -> String.format(Locale.US, "%.2f m", meters)
      abs(meters) >= 0.01 -> String.format(Locale.US, "%.1f cm", meters * 100.0)
      else -> String.format(Locale.US, "%.1f mm", meters * 1000.0)
    }
  }

  fun formatCharge(coulombs: Double): String {
    val absC = abs(coulombs)
    val sign = if (coulombs >= 0.0) "+" else "−"
    return when {
      absC >= 1e-6 -> String.format(Locale.US, "%s%.1f µC", sign, absC * 1e6)
      absC >= 1e-9 -> String.format(Locale.US, "%s%.1f nC", sign, absC * 1e9)
      else -> String.format(Locale.US, "%s%.1f pC", sign, absC * 1e12)
    }
  }
}
