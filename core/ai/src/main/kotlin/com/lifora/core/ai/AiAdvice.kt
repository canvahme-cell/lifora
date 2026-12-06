package com.lifora.core.ai

/** How one model did for one job lately (from the usage history on this phone). */
data class StepStats(val connectionId: String, val model: String, val requests: Int, val ok: Int, val usdMicro: Long, val durationMs: Long) {
    val successRate: Double get() = if (requests == 0) 0.0 else ok.toDouble() / requests
    val avgMs: Long get() = if (requests == 0) 0 else durationMs / requests
    val usdPerOk: Double get() = if (ok == 0) Double.MAX_VALUE else usdMicro / 1_000_000.0 / ok
}

/**
 * Suggests a better order for a job's models from real use: models that answer reliably first, then the cheaper,
 * then the faster. Models with too little history keep their place relative to each other at the end.
 */
object AiAdvice {
    private const val MIN_REQUESTS = 5

    /** The suggested order, or null when the current one is already best (or there is too little history). */
    fun suggest(steps: List<RouteStep>, stats: List<StepStats>): List<RouteStep>? {
        if (steps.size < 2) return null
        val by = stats.associateBy { it.connectionId to it.model }
        val known = steps.filter { (by[it.connectionId to it.model]?.requests ?: 0) >= MIN_REQUESTS }
        if (known.size < 2) return null
        val sorted = known.sortedWith(
            compareByDescending<RouteStep> { s -> by[s.connectionId to s.model]!!.successRate.let { (it * 10).toInt() } } // 10% bands
                .thenBy { s -> by[s.connectionId to s.model]!!.usdPerOk }
                .thenBy { s -> by[s.connectionId to s.model]!!.avgMs },
        )
        val result = sorted + steps.filter { it !in known }
        return result.takeIf { it != steps }
    }
}
