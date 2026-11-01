package com.example.data.api

import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

/** A cooldown never sleeps, retries, logs a key, or affects the local command engine. */
class ApiCooldown(private val nowMillis: () -> Long = System::currentTimeMillis) {
    private var retryAt = 0L
    @Synchronized fun remainingSeconds(): Long = (retryAt - nowMillis()).coerceAtLeast(0L).let { it / 1000L + if (it % 1000L > 0) 1 else 0 }
    @Synchronized fun record429(retryAfter: String?): Long {
        val now = nowMillis()
        val seconds = retryAfter?.trim()?.toLongOrNull()?.takeIf { it >= 0 }
        val date = if (seconds == null) try { ZonedDateTime.parse(retryAfter, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli() } catch (_: Exception) { null } else null
        val delay = if (seconds != null) seconds.coerceAtMost(Long.MAX_VALUE / 1000L - 1L) * 1000L else (date?.minus(now)?.coerceAtLeast(0L) ?: 60000L)
        retryAt = if (delay > Long.MAX_VALUE - now) Long.MAX_VALUE else now + delay
        return remainingSeconds()
    }
}

/** Shared quota metadata only; never stores an API key or conversation. */
object GeminiQuota { val cooldown = ApiCooldown() }
