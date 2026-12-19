package com.example.engine

import kotlinx.coroutines.delay
import java.util.concurrent.ConcurrentHashMap

/**
 * Thread-safe token-bucket bandwidth limiter enforcing both a shared global download cap
 * and optional per-download cap across concurrent tasks and parallel segments.
 * A limit <= 0L means unlimited.
 */
class GlobalBandwidthLimiter(
  initialGlobalLimitBps: Long = 0L,
  initialPerDownloadLimitBps: Long = 0L
) {
  @Volatile
  var globalLimitBps: Long = initialGlobalLimitBps.coerceAtLeast(0L)
    private set

  @Volatile
  var perDownloadLimitBps: Long = initialPerDownloadLimitBps.coerceAtLeast(0L)
    private set

  private val globalBucket = TokenBucket()
  private val perTaskBuckets = ConcurrentHashMap<Long, TokenBucket>()

  fun updateLimits(globalBps: Long, perDownloadBps: Long = perDownloadLimitBps) {
    val cleanGlobal = globalBps.coerceAtLeast(0L)
    val cleanPerTask = perDownloadBps.coerceAtLeast(0L)
    if (cleanGlobal != globalLimitBps) {
      globalLimitBps = cleanGlobal
      globalBucket.reset()
    }
    if (cleanPerTask != perDownloadLimitBps) {
      perDownloadLimitBps = cleanPerTask
      perTaskBuckets.values.forEach { it.reset() }
    }
  }

  fun clearTask(taskId: Long) {
    perTaskBuckets.remove(taskId)
  }

  suspend fun acquire(taskId: Long, bytes: Int) {
    if (bytes <= 0) return
    val globalCap = globalLimitBps
    val taskCap = perDownloadLimitBps
    if (globalCap <= 0L && taskCap <= 0L) return

    var waitMs = 0L
    if (globalCap > 0L) {
      waitMs = maxOf(waitMs, globalBucket.reserveAndWaitMs(bytes, globalCap))
    }
    if (taskCap > 0L) {
      val bucket = perTaskBuckets.computeIfAbsent(taskId) { TokenBucket() }
      waitMs = maxOf(waitMs, bucket.reserveAndWaitMs(bytes, taskCap))
    }
    if (waitMs > 0L) {
      delay(waitMs)
    }
  }

  private class TokenBucket {
    private val lock = Any()
    private var availableTokens: Double = 0.0
    private var lastRefillNanos: Long = System.nanoTime()

    fun reset() {
      synchronized(lock) {
        availableTokens = 0.0
        lastRefillNanos = System.nanoTime()
      }
    }

    fun reserveAndWaitMs(bytes: Int, rateBytesPerSec: Long): Long {
      if (rateBytesPerSec <= 0L || bytes <= 0) return 0L
      synchronized(lock) {
        val now = System.nanoTime()
        val elapsedSec = ((now - lastRefillNanos).coerceAtLeast(0L)) / 1_000_000_000.0
        lastRefillNanos = now

        val maxBurst = maxOf(rateBytesPerSec * 0.25, 16384.0)
        availableTokens = minOf(maxBurst, availableTokens + elapsedSec * rateBytesPerSec)
        availableTokens -= bytes.toDouble()

        if (availableTokens >= 0.0) {
          return 0L
        }
        val deficit = -availableTokens
        val waitSeconds = deficit / rateBytesPerSec.toDouble()
        return (waitSeconds * 1000.0).toLong().coerceAtLeast(1L)
      }
    }
  }
}
