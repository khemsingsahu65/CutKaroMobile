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
    private class Src(val r: MediaMetadataRetriever, val vw: Int, val vh: Int) {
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
        try {
            val r = MediaMetadataRetriever()
            r.setDataSource(ctx, p.uri!!)
            var vw = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
            var vh = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
            val rot = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
            if (rot == 90 || rot == 270) { val t = vw; vw = vh; vh = t }
            if (vw <= 0 || vh <= 0) { vw = 16; vh = 9 }
            Src(r, vw, vh)
        } catch (e: Throwable) { PipDiag.err = "open: " + e.javaClass.simpleName + ": " + e.message; null }
    }

    private fun frameOf(p: PipState, s: Src, relMs: Long, tw: Int): Bitmap? {
        val q = relMs / 50L   // 20 frames per second is enough for a small window
        if (q == s.lastQ && s.last != null) return s.last
        val th = (tw.toLong() * s.vh / s.vw).toInt().coerceAtLeast(2)
        var b: Bitmap? = try {
            if (android.os.Build.VERSION.SDK_INT >= 27)
                s.r.getScaledFrameAtTime(relMs * 1000L, MediaMetadataRetriever.OPTION_CLOSEST, tw, th)
            else s.r.getFrameAtTime(relMs * 1000L, MediaMetadataRetriever.OPTION_CLOSEST)
        } catch (e: Throwable) { PipDiag.err = "frame1: " + e.javaClass.simpleName + ": " + e.message; null }
        if (b == null) b = try { s.r.getFrameAtTime(relMs * 1000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC) } catch (e: Throwable) { PipDiag.err = "frame2: " + e.javaClass.simpleName + ": " + e.message; null }
        if (b == null) b = try { s.r.frameAtTime } catch (e: Throwable) { null }
        if (b == null) PipDiag.err = PipDiag.err + " | no frame at " + relMs + "ms"
        if (b != null) { s.lastQ = q; s.last = b }
        return b ?: s.last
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
        lastBmp?.let { /* previous frame is released by GC */ }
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
