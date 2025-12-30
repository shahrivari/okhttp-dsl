package io.github.okhttpdsl

import kotlin.math.pow

data class RetryPolicy(
    val maxAttempts: Int = 1,
    val backoffMillis: Long = 0,
    val retryOnStatuses: Set<Int> = setOf(500, 502, 503, 504)
) {
    init {
        require(maxAttempts in 1..<10) { "Retry attempts must be > 0 and < 10" }
    }
    fun shouldRetry(attempt: Int, status: Int?): Boolean =
        attempt < maxAttempts && (status == null || status in retryOnStatuses)

    fun backoff(attempt: Int) {
        if (backoffMillis <= 0) return
        Thread.sleep((backoffMillis * 2.0.pow(attempt - 1)).toLong())
    }
}

class RetryBuilder {
    private var attempts = 1
    private var backoff = 0L
    private val statuses = mutableSetOf(500, 502, 503, 504)

    fun attempts(value: Int) { attempts = value }
    fun backoffMillis(value: Long) { backoff = value }
    fun retryOn(vararg status: Int) {
        statuses.clear()
        statuses.addAll(status.toList())
    }

    fun build(): RetryPolicy = RetryPolicy(attempts, backoff, statuses)
}
