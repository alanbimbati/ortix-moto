package com.velocitrack.app.history

import kotlin.math.abs
import kotlin.math.max

/** One point of a chart series; value null = not recorded (below 10 km/h), drawn as a gap. */
data class ChartPoint(val tSeconds: Float, val value: Float?)

enum class CornerKind { MODERATE, SPORTY }

data class Corner(val startS: Float, val endS: Float, val peakDeg: Float, val kind: CornerKind) {
    val isRight get() = peakDeg > 0
}

object TelemetryAnalysis {
    const val CORNER_ENTRY_DEG = 15f
    const val SPORTY_DEG = 35f

    /**
     * Reduces a series to ~[maxPoints] for drawing while keeping every peak:
     * each bucket contributes its min and max, and gaps survive as nulls.
     */
    fun downsample(points: List<ChartPoint>, maxPoints: Int = 600): List<ChartPoint> {
        if (points.size <= maxPoints) return points
        val bucketSize = (points.size + maxPoints / 2 - 1) / (maxPoints / 2)
        val out = ArrayList<ChartPoint>(maxPoints + 2)
        for (bucket in points.chunked(bucketSize)) {
            val valued = bucket.filter { it.value != null }
            if (valued.isEmpty()) { out += ChartPoint(bucket.first().tSeconds, null); continue }
            val lo = valued.minBy { it.value!! }
            val hi = valued.maxBy { it.value!! }
            if (lo.tSeconds <= hi.tSeconds) { out += lo; if (hi !== lo) out += hi } else { out += hi; out += lo }
        }
        return out
    }

    /**
     * A corner is a stretch with |lean| above [CORNER_ENTRY_DEG]; SPORTY if its
     * peak reaches [SPORTY_DEG]. Gaps (not recorded) end a corner.
     */
    fun detectCorners(lean: List<ChartPoint>): List<Corner> {
        val corners = mutableListOf<Corner>()
        var start = -1f; var peak = 0f; var last = 0f
        fun close() {
            if (start >= 0f) {
                corners += Corner(start, last, peak, if (abs(peak) >= SPORTY_DEG) CornerKind.SPORTY else CornerKind.MODERATE)
            }
            start = -1f; peak = 0f
        }
        for (p in lean) {
            val v = p.value
            if (v == null || abs(v) < CORNER_ENTRY_DEG || (start >= 0f && v * peak < 0)) {
                close()
                if (v != null && abs(v) >= CORNER_ENTRY_DEG) { start = p.tSeconds; peak = v }
            } else {
                if (start < 0f) start = p.tSeconds
                if (abs(v) > abs(peak)) peak = v
            }
            last = p.tSeconds
        }
        close()
        return corners
    }

    fun niceMax(values: List<Float?>, floor: Float): Float = max(floor, values.filterNotNull().maxOfOrNull { abs(it) } ?: floor)
}
