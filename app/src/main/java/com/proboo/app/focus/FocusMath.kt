package com.proboo.app.focus

internal object FocusMath {
    const val PASS = 5
    const val MIN = 60_000L

    fun duration(elapsed: Long, since: Long?, tick: Long, target: Long): Long {
        val active = if (since == null) 0 else (tick - since).coerceAtLeast(0)
        return (elapsed + active).coerceAtMost(if (target > 0) target else Long.MAX_VALUE)
    }

    fun tracking(selected: String?, foreground: String?, bonus: Boolean, paused: Boolean) =
        !paused && (selected == null || (!bonus && selected == foreground))

    fun award(elapsed: Long, block: Int, rate: Int, earned: Int, cap: Int): Int {
        require(block > 0 && rate > 0)
        val credit = elapsed.coerceAtLeast(0) / (block * MIN) * rate
        return minOf(credit, (cap - earned).coerceAtLeast(0).toLong()).toInt()
    }
}
