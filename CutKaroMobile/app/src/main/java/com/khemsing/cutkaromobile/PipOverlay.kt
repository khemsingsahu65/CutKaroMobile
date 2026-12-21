package com.khemsing.cutkaromobile

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import android.media.MediaMetadataRetriever
import androidx.annotation.OptIn
import androidx.media3.common.util.Size
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BitmapOverlay

object PipDiag {
    @Volatile var drawn = 0
    @Volatile var calls = 0
    @Volatile var stage = 0
    @Volatile var active = 0
    @Volatile var err = ""
}

/**
 * NEW video-over-video (PiP) for export. It does NOT use the Media3 compositor / gaps at all.
 * Every output frame, the overlay video's matching frame is read, cropped to the frame shape,
 * masked, rotated, made transparent and drawn at the chosen place — exactly like photos and titles.
 */
@OptIn(UnstableApi::class)
class PipOverlay(private val ctx: Context, private val pips: List<PipState>, private val outAspect: Float) : BitmapOverlay() {
    private class Src(val id: Int, val vw: Int, val vh: Int) {
        var lastQ = Long.MIN_VALUE
        var last: Bitmap? = null
    }

    private var w = 1280
    private var h = 720
    private val srcs = HashMap<PipState, Src?>()
    private var empty: Bitmap? = null
    private var lastKey = ""
    private var lastBmp: Bitmap? = null

    override fun configure(videoSize: Size) {
        w = videoSize.width.coerceAtLeast(2)
        h = videoSize.height.coerceAtLeast(2)
        lastKey = ""
        lastBmp = null
        empty = null
    }

    private fun src(p: PipState): Src? = srcs.getOrPut(p) {
        val id = PipCache.ids[p] ?: return@getOrPut null
        val f = PipCache.file(ctx, id, 0)
        if (!f.exists()) { PipDiag.err = "no cached frames"; return@getOrPut null }
        val o = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        android.graphics.BitmapFactory.decodeFile(f.path, o)
        Src(id, o.outWidth.coerceAtLeast(2), o.outHeight.coerceAtLeast(2))
    }

    /** Frames were cut out BEFORE the export started (see PipCache), so no second video decoder runs during export. */
    private fun frameOf(p: PipState, s: Src, relMs: Long, tw: Int): Bitmap? {
        val q = relMs / 50L
        if (q == s.lastQ && s.last != null) return s.last
        var f = PipCache.file(ctx, s.id, q.toInt())
        if (!f.exists()) {
            var k = q.toInt() - 1
            while (k >= 0 && !f.exists() && q - k < 40) { f = PipCache.file(ctx, s.id, k); k-- }
        }
        val b = if (f.exists()) android.graphics.BitmapFactory.decodeFile(f.path) else null
        if (b == null) { PipDiag.err = "frame file missing at " + relMs + "ms"; return s.last }
        s.lastQ = q; s.last = b
        return b
    }

    override fun getBitmap(presentationTimeUs: Long): Bitmap {
        PipDiag.calls++
        return try { build(presentationTimeUs) } catch (e: Throwable) {
            PipDiag.err = "draw: " + e.javaClass.simpleName + ": " + e.message
            empty ?: Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { empty = it }
        }
    }

    private fun build(presentationTimeUs: Long): Bitmap {
        val ms = presentationTimeUs / 1000L
        val act = pips.filter { p ->
            val rel = ms - p.startMs
            p.uri != null && rel >= 0L && (p.durMs <= 0L || rel < p.durMs)
        }
        if (act.isEmpty()) {
            val e = empty ?: Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { empty = it }
            return e
        }
        PipDiag.active++
        // Same overlay frames as the last call (the overlay video has fewer frames than the output) -> hand back the SAME bitmap: no redraw, no GL re-upload.
        val key = act.joinToString("|") { ((ms - it.startMs) / 50L).toString() }
        val prevBmp = lastBmp
        if (prevBmp != null && key == lastKey) return prevBmp
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val cv = Canvas(bmp)
        val pt = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        for (p in act) {
            val s = src(p) ?: continue
            val dw = (w * p.size).coerceAtLeast(8f)
            val dh = dw / outAspect
            val f = frameOf(p, s, ms - p.startMs, dw.toInt().coerceAtLeast(8)) ?: continue
            // 1) the whole overlay view (frame centre-cropped to the output shape)
            val fwI = dw.toInt().coerceAtLeast(2)
            val fhI = dh.toInt().coerceAtLeast(2)
            val full = Bitmap.createBitmap(fwI, fhI, Bitmap.Config.ARGB_8888)
            val fc = Canvas(full)
            val fa = f.width.toFloat() / f.height
            val wa = fwI.toFloat() / fhI
            val srcR = if (fa > wa) {
                val cw = (f.height * wa).toInt(); Rect((f.width - cw) / 2, 0, (f.width + cw) / 2, f.height)
            } else {
                val ch = (f.width / wa).toInt(); Rect(0, (f.height - ch) / 2, f.width, (f.height + ch) / 2)
            }
            PipDiag.drawn++
            fc.drawBitmap(f, srcR, RectF(0f, 0f, fwI.toFloat(), fhI.toFloat()), pt)
            // 2) crop the sides
            val cx0 = (p.cl * fwI).toInt().coerceIn(0, fwI - 2)
            val cy0 = (p.ct * fhI).toInt().coerceIn(0, fhI - 2)
            val cx1 = (fwI - p.cr * fwI).toInt().coerceIn(cx0 + 2, fwI)
            val cy1 = (fhI - p.cb * fhI).toInt().coerceIn(cy0 + 2, fhI)
            val ww = cx1 - cx0
            val wh = cy1 - cy0
            val win = Bitmap.createBitmap(full, cx0, cy0, ww, wh)
            if (win !== full) full.recycle()
            // 3) shape mask on the (cropped) window
            if (p.mask > 0) {
                val wc = Canvas(win)
                val mp = Paint(Paint.ANTI_ALIAS_FLAG)
                mp.xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
                wc.drawBitmap(shapeAlphaBitmap(ww, wh, p.mask), 0f, 0f, mp)
            }
            // 4) place exactly like the preview: x/y = -1..1 slide the window edge-to-edge (window never leaves the frame)
            val left = (w - ww) * (1f + p.x) / 2f
            val top = (h - wh) * (1f + p.y) / 2f
            val cx = left + ww / 2f
            val cy = top + wh / 2f
            cv.save()
            if (p.rot != 0f) cv.rotate(p.rot, cx, cy)
            pt.alpha = (p.alpha.coerceIn(0f, 1f) * 255).toInt()
            cv.drawBitmap(win, left, top, pt)
            cv.restore()
            win.recycle()
        }
        lastKey = key
        lastBmp = bmp
        return bmp
    }
}

/** Temporary debug: burns the PiP counters into the top-left of the exported video, so the result is visible in the video itself. */
@OptIn(UnstableApi::class)
class PipDiagOverlay : BitmapOverlay() {
    private var w = 1280
    private var h = 720
    private var lastKey = ""
    private var lastBmp: Bitmap? = null
    override fun configure(videoSize: Size) {
        w = videoSize.width.coerceAtLeast(2); h = videoSize.height.coerceAtLeast(2); lastKey = ""; lastBmp = null
    }
    override fun getBitmap(presentationTimeUs: Long): Bitmap {
        val txt = "PIP stage=${PipDiag.stage} calls=${PipDiag.calls} active=${PipDiag.active} drawn=${PipDiag.drawn}"
        val txt2 = PipDiag.err.take(150)
        val key = (PipDiag.calls / 15).toString() + PipDiag.err.length + PipDiag.drawn.coerceAtMost(1) + PipDiag.stage
        val old = lastBmp
        if (old != null && key == lastKey) return old
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val cv = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.textSize = h / 28f
        p.color = 0xFF000000.toInt()
        cv.drawRect(0f, 0f, w.toFloat(), p.textSize * 3.4f, p)
        p.color = 0xFFFFEB3B.toInt()
        cv.drawText(txt, 8f, p.textSize * 1.15f, p)
        p.textSize = h / 42f
        p.color = 0xFFFF8A80.toInt()
        cv.drawText(txt2.take(75), 8f, p.textSize * 4.2f, p)
        cv.drawText(txt2.drop(75), 8f, p.textSize * 5.4f, p)
        lastKey = key; lastBmp = bmp
        return bmp
    }
}


/** Cuts the overlay videos into small JPEG frames BEFORE export (one decoder at a time — phones cannot run two). */
object PipCache {
    val ids = HashMap<PipState, Int>()
    fun file(ctx: Context, id: Int, n: Int) = java.io.File(ctx.cacheDir, "pip/${id}_$n.jpg")

    /** Decodes the overlay video one time, in order, and saves a small JPEG every 50 ms. Returns true when frames were written. */
    private fun fastExtract(ctx: Context, p: PipState, id: Int, n: Int, tw: Int, th: Int, rot: Int, onFrames: (Int) -> Unit): Boolean {
        val ex = android.media.MediaExtractor()
        var codec: android.media.MediaCodec? = null
        try {
            ex.setDataSource(ctx, p.uri!!, null)
            var tr = -1
            for (i in 0 until ex.trackCount) {
                val mime = ex.getTrackFormat(i).getString(android.media.MediaFormat.KEY_MIME) ?: ""
                if (mime.startsWith("video/")) { tr = i; break }
            }
            if (tr < 0) return false
            ex.selectTrack(tr)
            val fmt = ex.getTrackFormat(tr)
            fmt.setInteger(android.media.MediaFormat.KEY_COLOR_FORMAT, android.media.MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
            val mime = fmt.getString(android.media.MediaFormat.KEY_MIME)!!
            val c = android.media.MediaCodec.createDecoderByType(mime)
            codec = c
            c.configure(fmt, null, null, 0)
            c.start()
            val info = android.media.MediaCodec.BufferInfo()
            var inDone = false
            var outDone = false
            var next = 0
            var written = 0
            val ints = IntArray(tw * th)
            val deadline = System.currentTimeMillis() + 120_000L
            while (!outDone && next < n) {
                if (System.currentTimeMillis() > deadline) return written > 0 && next >= n - 2
                if (!inDone) {
                    val ib = c.dequeueInputBuffer(5_000)
                    if (ib >= 0) {
                        val buf = c.getInputBuffer(ib)!!
                        val sz = ex.readSampleData(buf, 0)
                        if (sz < 0) { c.queueInputBuffer(ib, 0, 0, 0, android.media.MediaCodec.BUFFER_FLAG_END_OF_STREAM); inDone = true }
                        else { c.queueInputBuffer(ib, 0, sz, ex.sampleTime, 0); ex.advance() }
                    }
                }
                val ob = c.dequeueOutputBuffer(info, 5_000)
                if (ob >= 0) {
                    val pts = info.presentationTimeUs
                    if (info.size > 0 && pts >= next * 50_000L - 25_000L) {
                        val img = c.getOutputImage(ob)
                        if (img != null) {
                            yuvToInts(img, ints, tw, th, rot)
                            img.close()
                            val bmp = Bitmap.createBitmap(ints, tw, th, Bitmap.Config.ARGB_8888)
                            // same picture may cover several 50 ms slots (video is often 24-30 fps)
                            while (next < n && next * 50_000L <= pts + 25_000L) {
                                java.io.FileOutputStream(file(ctx, id, next)).use { bmp.compress(Bitmap.CompressFormat.JPEG, 85, it) }
                                next++; written++
                            }
                            bmp.recycle()
                            onFrames(next)
                        }
                    }
                    c.releaseOutputBuffer(ob, false)
                    if ((info.flags and android.media.MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) outDone = true
                }
            }
            // video shorter than requested: repeat the last frame
            if (written > 0) {
                var k = next
                while (k < n) { try { java.io.File(file(ctx, id, k - 1).path).copyTo(file(ctx, id, k), true) } catch (e: Throwable) {}; k++ }
            }
            return written > 0
        } finally {
            try { codec?.stop() } catch (e: Throwable) {}
            try { codec?.release() } catch (e: Throwable) {}
            try { ex.release() } catch (e: Throwable) {}
        }
    }

    /** YUV (any layout) -> ARGB ints at the small output size, with the video's rotation applied */
    private fun yuvToInts(img: android.media.Image, out: IntArray, ow: Int, oh: Int, rot: Int) {
        val pl = img.planes
        val yb = pl[0].buffer; val ub = pl[1].buffer; val vb = pl[2].buffer
        val ys = pl[0].rowStride; val us = pl[1].rowStride; val vs = pl[2].rowStride
        val yp = pl[0].pixelStride; val up = pl[1].pixelStride; val vp = pl[2].pixelStride
        val cr = img.cropRect
        val W = cr.width(); val H = cr.height()
        for (oy in 0 until oh) {
            for (ox in 0 until ow) {
                var sx: Int; var sy: Int
                when (rot) {
                    90 -> { sx = oy * W / oh; sy = H - 1 - ox * H / ow }
                    180 -> { sx = W - 1 - ox * W / ow; sy = H - 1 - oy * H / oh }
                    270 -> { sx = W - 1 - oy * W / oh; sy = ox * H / ow }
                    else -> { sx = ox * W / ow; sy = oy * H / oh }
                }
                sx = (sx + cr.left).coerceIn(0, cr.right - 1); sy = (sy + cr.top).coerceIn(0, cr.bottom - 1)
                val y = (yb.get(sy * ys + sx * yp).toInt() and 0xFF) - 16
                val u = (ub.get((sy / 2) * us + (sx / 2) * up).toInt() and 0xFF) - 128
                val v = (vb.get((sy / 2) * vs + (sx / 2) * vp).toInt() and 0xFF) - 128
                val yy = 1192 * y
                val r = ((yy + 1634 * v) shr 10).coerceIn(0, 255)
                val g = ((yy - 833 * v - 400 * u) shr 10).coerceIn(0, 255)
                val b = ((yy + 2066 * u) shr 10).coerceIn(0, 255)
                out[oy * ow + ox] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
    }

    fun prepare(ctx: Context, pips: List<PipState>, capMs: Long, onProgress: (Int, Int) -> Unit) {
        val dir = java.io.File(ctx.cacheDir, "pip")
        dir.deleteRecursively(); dir.mkdirs()
        ids.clear()
        var done = 0
        var total = 0
        val plans = ArrayList<Triple<PipState, MediaMetadataRetriever, Int>>()
        for (p in pips) {
            val u = p.uri ?: continue
            try {
                val r = MediaMetadataRetriever()
                r.setDataSource(ctx, u)
                val dur = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                var len = if (p.durMs > 0L) p.durMs else dur
                if (dur > 0L) len = minOf(len, dur)
                len = minOf(len, maxOf(capMs - p.startMs, 500L)).coerceAtLeast(500L)
                val n = (len / 50L).toInt().coerceIn(1, 900)
                plans.add(Triple(p, r, n)); total += n
            } catch (e: Throwable) { PipDiag.err = "prep open: " + e.javaClass.simpleName + ": " + e.message }
        }
        for ((p, r, n) in plans) {
            val id = System.identityHashCode(p)
            var vw = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 16
            var vh = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 9
            val rot = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
            if (rot == 90 || rot == 270) { val t = vw; vw = vh; vh = t }
            if (vw <= 0 || vh <= 0) { vw = 16; vh = 9 }
            val tw = (1280 * p.size).toInt().coerceIn(160, 720)
            val th = (tw.toLong() * vh / vw).toInt().coerceAtLeast(2)
            // FAST path: read the video ONCE from start to end with MediaCodec (no seeking). Falls back to the slow way if anything fails.
            val fastOk = try { fastExtract(ctx, p, id, n, tw, th, rot) { d -> onProgress(done + d, total) } } catch (e: Throwable) { PipDiag.err = "fast: " + e.javaClass.simpleName + ": " + e.message; false }
            if (fastOk) {
                done += n
                onProgress(minOf(done, total), total)
                try { r.release() } catch (e: Throwable) {}
                ids[p] = id
                continue
            }
            val stride = ((n + 89) / 90).coerceIn(2, 5)   // about 90 frames per overlay: fast, still smooth enough
            val idx = (0 until n step stride).toList()
            val lock = Any()
            val workers = 3
            val ths = (0 until workers).map { wk ->
                Thread {
                    val rr = if (wk == 0) r else try { MediaMetadataRetriever().also { it.setDataSource(ctx, p.uri!!) } } catch (e: Throwable) { null }
                    if (rr != null) {
                        var q = wk
                        while (q < idx.size) {
                            val i = idx[q]
                            val us = i * 50_000L
                            var b: Bitmap? = try {
                                if (android.os.Build.VERSION.SDK_INT >= 27) rr.getScaledFrameAtTime(us, MediaMetadataRetriever.OPTION_CLOSEST, tw, th)
                                else rr.getFrameAtTime(us, MediaMetadataRetriever.OPTION_CLOSEST)
                            } catch (e: Throwable) { null }
                            if (b == null) b = try { rr.getFrameAtTime(us, MediaMetadataRetriever.OPTION_CLOSEST_SYNC) } catch (e: Throwable) { null }
                            if (b != null) {
                                try {
                                    java.io.FileOutputStream(file(ctx, id, i)).use { b.compress(Bitmap.CompressFormat.JPEG, 85, it) }
                                    synchronized(lock) { ids[p] = id }
                                } catch (e: Throwable) { PipDiag.err = "prep save: " + e.message }
                                b.recycle()
                            } else PipDiag.err = "prep: no frame at " + (us / 1000) + "ms"
                            synchronized(lock) { done += stride; onProgress(minOf(done, total), total) }
                            q += workers
                        }
                        if (wk != 0) try { rr.release() } catch (e: Throwable) {}
                    }
                }.also { it.start() }
            }
            ths.forEach { it.join() }
            try { r.release() } catch (e: Throwable) {}
        }
    }
}
