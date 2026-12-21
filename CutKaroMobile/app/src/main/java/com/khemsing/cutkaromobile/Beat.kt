package com.khemsing.cutkaromobile

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/** Finds the tempo of a music clip. Returns (beat period in ms, time of the first beat in ms) or null. */
fun detectBeat(p: Pcm): Pair<Double, Double>? {
    val hop = 512
    val ch = max(p.ch, 1)
    val frames = p.data.size / ch / hop
    if (frames < 300) return null
    val env = FloatArray(frames)
    for (f in 0 until frames) {
        var s = 0L
        for (i in 0 until hop) s += abs(p.data[(f * hop + i) * ch].toInt())
        env[f] = s.toFloat() / hop
    }
    val on = FloatArray(frames)
    for (f in 2 until frames) {
        val prev = (env[f - 1] + env[f - 2]) / 2f
        on[f] = max(0f, env[f] - prev)
    }
    val fps = p.rate.toDouble() / hop
    val minLag = (fps * 60.0 / 170.0).toInt().coerceAtLeast(4)
    val maxLag = (fps * 60.0 / 65.0).toInt()
    if (maxLag <= minLag + 2 || maxLag * 3 > frames) return null
    var bestLag = minLag
    var bestScore = -1.0
    for (lag in minLag..maxLag) {
        var s = 0.0
        var i = 0
        while (i + lag < frames) { s += on[i].toDouble() * on[i + lag]; i++ }
        s /= (frames - lag)
        // gently prefer 80..150 BPM so we do not lock on half or double speed
        val bpm = 60.0 * fps / lag
        val w = if (bpm in 80.0..150.0) 1.0 else 0.8
        if (s * w > bestScore) { bestScore = s * w; bestLag = lag }
    }
    // refine the period with fractions of a frame, and find the phase
    var bestP = bestLag.toDouble()
    var bestPh = 0.0
    var bs = -1.0
    var pf = bestLag - 1.0
    while (pf <= bestLag + 1.0) {
        val steps = ceilInt(pf)
        for (ph in 0 until steps) {
            var s = 0.0
            var k = 0
            while (true) {
                val idx = (ph + k * pf).roundToInt()
                if (idx >= frames) break
                s += on[idx]
                k++
            }
            s /= max(k, 1)
            if (s > bs) { bs = s; bestP = pf; bestPh = ph.toDouble() }
        }
        pf += 0.05
    }
    return Pair(bestP / fps * 1000.0, bestPh / fps * 1000.0)
}

private fun ceilInt(d: Double): Int = Math.ceil(d).toInt()

/** Trims every clip so each cut lands on the beat grid (every n beats). */
fun beatCut(clips: List<Clip>, periodMs: Double, firstMs: Double, n: Int): List<Clip> {
    val grid = periodMs * n
    var t = 0.0
    val out = ArrayList<Clip>()
    for (c in clips) {
        val len = lenOf(c).toDouble()
        // next grid point that is at least half a grid step after t
        var j = Math.ceil((t + grid * 0.5 - firstMs) / grid).toInt()
        if (j < 0) j = 0
        var target = firstMs + j * grid
        if (target <= t + 1) target += grid
        val newLen = target - t
        if (newLen < len - 1) {
            val srcEnd = c.startMs + (newLen * c.speed).toLong()
            out.add(c.copy(endMs = minOf(srcEnd, c.endMs)))
            t = target
        } else {
            out.add(c)
            t += len
        }
    }
    return out
}
