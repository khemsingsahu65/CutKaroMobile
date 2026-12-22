package com.khemsing.cutkaromobile

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import java.io.File
import java.nio.ByteBuffer

/**
 * INSTANT export: joins whole clips WITHOUT re-encoding (just copies the compressed video and sound, like "copy" in ffmpeg).
 * It is only used when nothing needs to be drawn on the video (no effects, titles, music, speed ...) and every clip has the same
 * codec / size. If anything does not match, run() returns false and the normal export is used.
 */
object FastConcat {
    private class Open(val ex: MediaExtractor, val v: Int, val a: Int)

    private fun open(ctx: Context, u: Uri): Open? {
        val ex = MediaExtractor()
        try { ex.setDataSource(ctx, u, null) } catch (e: Throwable) { ex.release(); return null }
        var v = -1; var a = -1
        for (i in 0 until ex.trackCount) {
            val m = ex.getTrackFormat(i).getString(MediaFormat.KEY_MIME) ?: continue
            if (m.startsWith("video/") && v < 0) v = i
            if (m.startsWith("audio/") && a < 0) a = i
        }
        if (v < 0) { ex.release(); return null }
        return Open(ex, v, a)
    }

    private fun csdSame(a: MediaFormat, b: MediaFormat): Boolean {
        for (k in listOf("csd-0", "csd-1")) {
            val x = if (a.containsKey(k)) a.getByteBuffer(k) else null
            val y = if (b.containsKey(k)) b.getByteBuffer(k) else null
            if ((x == null) != (y == null)) return false
            if (x != null && y != null) {
                val bx = ByteArray(x.remaining()); x.duplicate().get(bx)
                val by = ByteArray(y.remaining()); y.duplicate().get(by)
                if (!bx.contentEquals(by)) return false
            }
        }
        return true
    }

    private fun intOf(f: MediaFormat, k: String, d: Int) = if (f.containsKey(k)) f.getInteger(k) else d

    fun run(ctx: Context, uris: List<Uri>, out: File, onProgress: (Float) -> Unit): Boolean {
        if (uris.isEmpty()) return false
        val opened = ArrayList<Open>()
        var muxer: MediaMuxer? = null
        try {
            for (u in uris) { opened.add(open(ctx, u) ?: return false) }
            val f0 = opened[0]
            val vf0 = f0.ex.getTrackFormat(f0.v)
            val af0 = if (f0.a >= 0) f0.ex.getTrackFormat(f0.a) else null
            // every clip must look the same inside
            for (o in opened) {
                val vf = o.ex.getTrackFormat(o.v)
                if (vf.getString(MediaFormat.KEY_MIME) != vf0.getString(MediaFormat.KEY_MIME)) return false
                if (intOf(vf, MediaFormat.KEY_WIDTH, 0) != intOf(vf0, MediaFormat.KEY_WIDTH, 0)) return false
                if (intOf(vf, MediaFormat.KEY_HEIGHT, 0) != intOf(vf0, MediaFormat.KEY_HEIGHT, 0)) return false
                if (intOf(vf, MediaFormat.KEY_ROTATION, 0) != intOf(vf0, MediaFormat.KEY_ROTATION, 0)) return false
                if (!csdSame(vf, vf0)) return false
                if ((o.a >= 0) != (af0 != null)) return false
                if (af0 != null) {
                    val af = o.ex.getTrackFormat(o.a)
                    if (af.getString(MediaFormat.KEY_MIME) != af0.getString(MediaFormat.KEY_MIME)) return false
                    if (intOf(af, MediaFormat.KEY_SAMPLE_RATE, 0) != intOf(af0, MediaFormat.KEY_SAMPLE_RATE, 0)) return false
                    if (intOf(af, MediaFormat.KEY_CHANNEL_COUNT, 0) != intOf(af0, MediaFormat.KEY_CHANNEL_COUNT, 0)) return false
                    if (!csdSame(af, af0)) return false
                }
            }
            val mux = MediaMuxer(out.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            muxer = mux
            val rot = intOf(vf0, MediaFormat.KEY_ROTATION, 0)
            if (rot != 0) mux.setOrientationHint(rot)
            val vTrack = mux.addTrack(vf0)
            val aTrack = if (af0 != null) mux.addTrack(af0) else -1
            mux.start()
            val buf = ByteBuffer.allocateDirect(8 * 1024 * 1024)
            val info = MediaCodec.BufferInfo()
            var offset = 0L
            for ((ci, o) in opened.withIndex()) {
                val ex = o.ex
                // video first pass: find the real length of this clip's picture
                ex.selectTrack(o.v)
                ex.seekTo(0, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
                var base = -1L
                var maxPts = 0L
                var minPts = Long.MAX_VALUE
                var prev = -1L
                var minGap = Long.MAX_VALUE
                while (true) {
                    val t = ex.sampleTime
                    if (t < 0) break
                    if (base < 0) base = t
                    if (t < minPts) minPts = t
                    if (t > maxPts) maxPts = t
                    ex.advance()
                }
                if (base < 0) return false
                base = minOf(base, minPts)
                val fr = intOf(ex.getTrackFormat(o.v), MediaFormat.KEY_FRAME_RATE, 30).coerceIn(5, 120)
                val frameUs = 1_000_000L / fr
                val clipLen = (maxPts - base) + frameUs
                ex.unselectTrack(o.v)
                // second pass: copy video and sound together, in time order
                val vx = ex
                vx.selectTrack(o.v)
                vx.seekTo(0, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
                var ax: MediaExtractor? = null
                if (o.a >= 0) {
                    ax = MediaExtractor()
                    ax.setDataSource(ctx, uris[ci], null)
                    ax.selectTrack(o.a)
                    ax.seekTo(base.coerceAtLeast(0L), MediaExtractor.SEEK_TO_CLOSEST_SYNC)
                }
                try {
                    var vDone = false
                    var aDone = ax == null
                    while (!vDone || !aDone) {
                        val vt = if (vDone) Long.MAX_VALUE else vx.sampleTime
                        val at = if (aDone) Long.MAX_VALUE else ax!!.sampleTime
                        if (!vDone && vt < 0) { vDone = true; continue }
                        if (!aDone && at < 0) { aDone = true; continue }
                        val useV = !vDone && (aDone || (vt - base) <= (at - base))
                        val src = if (useV) vx else ax!!
                        val t = if (useV) vt else at
                        val rel = t - base
                        if (!useV && (rel >= clipLen || rel < 0)) {
                            // sound that sticks out beyond the picture (or before it) is dropped so clips stay in sync
                            if (rel >= clipLen) aDone = true else ax!!.advance()
                            continue
                        }
                        buf.clear()
                        val n = src.readSampleData(buf, 0)
                        if (n < 0) { if (useV) vDone = true else aDone = true; continue }
                        info.set(0, n, offset + rel,
                            if (src.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0)
                        mux.writeSampleData(if (useV) vTrack else aTrack, buf, info)
                        src.advance()
                    }
                } finally { try { ax?.release() } catch (_: Throwable) {} }
                offset += clipLen
                onProgress((ci + 1f) / opened.size)
            }
            mux.stop()
            mux.release()
            muxer = null
            return out.exists() && out.length() > 1000
        } catch (e: Throwable) {
            return false
        } finally {
            try { muxer?.release() } catch (_: Throwable) {}
            opened.forEach { try { it.ex.release() } catch (_: Throwable) {} }
        }
    }
}
