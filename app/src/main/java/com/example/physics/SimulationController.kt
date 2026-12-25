package com.example.physics

/**
 * Deterministic fixed-timestep simulation controller.
 *
 * Uses a 1/240 s physics timestep accumulator, clamps incoming frame deltas to 50 ms,
 * enforces a maximum catch-up step limit to prevent spiral-of-death, and handles
 * visibility/pause transitions without particle teleportation.
 */
class SimulationController(
  val engine: PhysicsEngine,
  val fixedDt: Double = FIXED_DT,
  val maxFrameDeltaSeconds: Double = MAX_FRAME_DELTA_SECONDS,
  val maxCatchUpSteps: Int = MAX_CATCH_UP_STEPS,
) {
  var isRunning: Boolean = true
    private set

  var timeScale: Double = 1.0
    set(value) {
      field = if (value.isFinite()) value.coerceIn(MIN_TIME_SCALE, MAX_TIME_SCALE) else 1.0
    }

  var accumulator: Double = 0.0
    private set

  var lastFrameStepsExecuted: Int = 0
    private set

  var totalDroppedTimeSeconds: Double = 0.0
    private set

  var fps: Double = 0.0
    private set

  private var lastFrameNanos: Long? = null
  private var lastHudDispatchNanos: Long = 0L

  fun play() {
    if (!isRunning) {
      isRunning = true
      lastFrameNanos = null
    }
  }

  fun pause() {
    isRunning = false
    lastFrameNanos = null
  }

  fun togglePlayPause(): Boolean {
    if (isRunning) pause() else play()
    return isRunning
  }

  /**
   * Call when the app/activity loses visibility or enters background so the next frame
   * never causes a giant jump or teleportation.
   */
  fun onVisibilityLost() {
    lastFrameNanos = null
    accumulator = 0.0
  }

  /**
   * Advances simulation by a wall-clock frame timestamp (in nanoseconds, e.g. from Compose
   * `withFrameNanos`). Updates measured FPS even while paused.
   *
   * @return number of fixed physics substeps executed this frame.
   */
  fun onFrameNanos(frameTimeNanos: Long): Int {
    val prev = lastFrameNanos
    lastFrameNanos = frameTimeNanos
    if (prev == null) return 0
    val rawDelta = (frameTimeNanos - prev) * 1e-9
    if (rawDelta > 1e-5 && rawDelta.isFinite()) {
      val instantFps = 1.0 / rawDelta
      fps = if (fps <= 0.0) instantFps else fps * 0.85 + instantFps * 0.15
    }
    return advance(rawDelta)
  }

  /**
   * Deterministic frame advance using an explicit delta in seconds (ideal for unit tests).
   * Clamps [rawFrameDeltaSeconds] to [maxFrameDeltaSeconds] and accumulates scaled time.
   *
   * @return number of fixed physics substeps executed.
   */
  fun advance(rawFrameDeltaSeconds: Double): Int {
    if (!isRunning) {
      lastFrameStepsExecuted = 0
      return 0
    }
    if (!rawFrameDeltaSeconds.isFinite() || rawFrameDeltaSeconds <= 0.0) {
      lastFrameStepsExecuted = 0
      return 0
    }

    val clampedDelta = rawFrameDeltaSeconds.coerceAtMost(maxFrameDeltaSeconds)
    accumulator += clampedDelta * timeScale

    var steps = 0
    while (accumulator + 1e-12 >= fixedDt && steps < maxCatchUpSteps) {
      engine.step(fixedDt)
      accumulator = (accumulator - fixedDt).coerceAtLeast(0.0)
      steps++
    }

    // Prevent spiral-of-death by dropping excess backlog if catch-up cap was hit.
    if (steps >= maxCatchUpSteps && accumulator >= fixedDt) {
      val dropped = accumulator
      totalDroppedTimeSeconds += dropped
      accumulator = 0.0
    }

    lastFrameStepsExecuted = steps
    return steps
  }

  /** Advances exactly one fixed physics timestep regardless of pause state. */
  fun singleStep() {
    engine.step(fixedDt)
    lastFrameStepsExecuted = 1
  }

  /** Resets timing accumulator (call after loading/resetting a preset). */
  fun resetTiming() {
    accumulator = 0.0
    lastFrameNanos = null
    lastFrameStepsExecuted = 0
    totalDroppedTimeSeconds = 0.0
    lastHudDispatchNanos = 0L
  }

  /**
   * Throttles React/Compose HUD telemetry updates to ~12 Hz (every ~83 ms) so animation frames
   * never trigger per-frame UI recompositions.
   */
  fun shouldEmitHudUpdate(frameTimeNanos: Long, minIntervalNanos: Long = HUD_UPDATE_INTERVAL_NANOS): Boolean {
    if (lastHudDispatchNanos == 0L || (frameTimeNanos - lastHudDispatchNanos) >= minIntervalNanos) {
      lastHudDispatchNanos = frameTimeNanos
      return true
    }
    return false
  }

  companion object {
    const val MIN_TIME_SCALE = 0.1
    const val MAX_TIME_SCALE = 3.0
    const val MAX_FRAME_DELTA_SECONDS = 0.050 // 50 ms
    const val MAX_CATCH_UP_STEPS = 24
    const val HUD_UPDATE_INTERVAL_NANOS = 83_333_333L // ~12 Hz
  }
}
