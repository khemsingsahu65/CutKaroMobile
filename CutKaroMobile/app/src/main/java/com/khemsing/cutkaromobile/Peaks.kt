package com.khemsing.cutkaromobile

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import java.nio.ByteOrder
import java.util.concurrent.ConcurrentHashMap

/** Sound pictures (waveform): 20 bars for every second of sound, kept for the whole file. */
object PeakStore {
    const val PER_SEC = 20
    val map = ConcurrentHashMap<String, FloatArray>()
}

/**
 * Reads the sound of a video / audio file in a light way (no big memory) and measures how loud
 * every 50 ms is. Result 0..1. Empty array = this file has no sound.
 */
fun audioPeaks(ctx: Context, uri: Uri): FloatArray? {
    val key = uri.toString()
    PeakStore.map[key]?.let { return it }
    val ex = MediaExtractor()
    var codec: MediaCodec? = null
    try {
        ex.setDataSource(ctx, uri, null)
        var ti = -1
        var fmt: MediaFormat? = null
        for (i in 0 until ex.trackCount) {
            val f = ex.getTrackFormat(i)
            if ((f.getString(MediaFormat.KEY_MIME) ?: "").startsWith("audio/")) { ti = i; fmt = f; break }
        }
        if (ti < 0 || fmt == null) { val e = FloatArray(0); PeakStore.map[key] = e; return e }
        ex.selectTrack(ti)
        val mime = fmt.getString(MediaFormat.KEY_MIME)!!
        var rate = if (fmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE) else 44100
        var ch = if (fmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT) else 2
        codec = MediaCodec.createDecoderByType(mime)
        codec.configure(fmt, null, null, 0)
        codec.start()

        var out = FloatArray(1024)
        var n = 0
        fun push(v: Float) {
            if (n == out.size) out = out.copyOf(out.size * 2)
            out[n++] = v
        }
        var binFrames = maxOf(rate / PeakStore.PER_SEC, 1)
        var inBin = 0
        var binMax = 0
        val info = MediaCodec.BufferInfo()
        var inDone = false
        var outDone = false
        var idle = 0
        while (!outDone && idle < 400) {
            var did = false
            if (!inDone) {
                val ii = codec.dequeueInputBuffer(4000)
                if (ii >= 0) {
                    val b = codec.getInputBuffer(ii)!!
                    val sz = ex.readSampleData(b, 0)
                    if (sz < 0) { codec.queueInputBuffer(ii, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); inDone = true }
                    else { codec.queueInputBuffer(ii, 0, sz, ex.sampleTime, 0); ex.advance() }
                    did = true
                }
            }
            val oi = codec.dequeueOutputBuffer(info, 4000)
            if (oi >= 0) {
                did = true
                val ob = codec.getOutputBuffer(oi)
                if (ob != null && info.size > 0) {
                    ob.position(info.offset); ob.limit(info.offset + info.size)
                    val sb = ob.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                    val total = sb.remaining()
                    var p = 0
                    val c = maxOf(ch, 1)
                    while (p + c <= total) {
                        var m = 0
                        for (k in 0 until c) { val a = Math.abs(sb.get(p + k).toInt()); if (a > m) m = a }
                        if (m > binMax) binMax = m
                        p += c
                        if (++inBin >= binFrames) { push(binMax / 32768f); inBin = 0; binMax = 0 }
                    }
                }
                codec.releaseOutputBuffer(oi, false)
                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outDone = true
            } else if (oi == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                val of = codec.outputFormat
                if (of.containsKey(MediaFormat.KEY_SAMPLE_RATE)) rate = of.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                if (of.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) ch = of.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                binFrames = maxOf(rate / PeakStore.PER_SEC, 1)
                did = true
            }
            if (did) idle = 0 else idle++
        }
        if (inBin > 0) push(binMax / 32768f)
        // a little boost so quiet speech is still visible (like VideoPad)
        val res = FloatArray(n) { Math.pow(out[it].toDouble().coerceIn(0.0, 1.0), 0.6).toFloat() }
        PeakStore.map[key] = res
        return res
    } catch (e: Throwable) {
        return null
    } finally {
        try { codec?.stop() } catch (e: Throwable) {}
        try { codec?.release() } catch (e: Throwable) {}
        try { ex.release() } catch (e: Throwable) {}
    }
}

/**
 * Draws the sound bars. The whole width shows the sound from [fromMs] to [toMs] of the file.
 * Quiet = thin line, loud = tall bar, so you can see where the voice is and where it is silent.
 */
@Composable
fun WaveBars(pk: FloatArray?, fromMs: Long, toMs: Long, color: Color, modifier: Modifier) {
    Canvas(modifier) {
        val p = pk ?: return@Canvas
        if (p.isEmpty() || toMs <= fromMs) return@Canvas
        val w = size.width
        val h = size.height
        val barW = maxOf(3f * density, 3f)
        val bars = (w / barW).toInt().coerceAtLeast(1)
        val msPerBar = (toMs - fromMs).toDouble() / bars
        val perMs = PeakStore.PER_SEC / 1000.0
        for (b in 0 until bars) {
            val i0 = ((fromMs + b * msPerBar) * perMs).toInt()
            val i1 = maxOf(((fromMs + (b + 1) * msPerBar) * perMs).toInt(), i0 + 1)
            var m = 0f
            var i = maxOf(i0, 0)
            while (i < i1 && i < p.size) { if (p[i] > m) m = p[i]; i++ }
            val a = (m * h).coerceAtLeast(1.5f).coerceAtMost(h)
            val x = b * barW + barW / 2
            drawLine(color, Offset(x, (h - a) / 2), Offset(x, (h + a) / 2), strokeWidth = barW * 0.7f)
        }
    }
}
