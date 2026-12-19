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
        val ms = presentationTimeUs / 1000L
        val act = pips.filter { p ->
            val rel = ms - p.startMs
            p.uri != null && rel >= 0L && (p.durMs <= 0L || rel < p.durMs)
        }
        if (act.isEmpty()) {
            val e = empty ?: Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { empty = it }
            return e
        }
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val cv = Canvas(bmp)
        val pt = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        for (p in act) {
            val s = src(p) ?: continue
            val dw = (w * p.size).coerceAtLeast(8f)
            val dh = dw / outAspect
            val f = frameOf(p, s, ms - p.startMs, dw.toInt().coerceAtLeast(8)) ?: continue
            // window bitmap: centre-crop the frame to the window shape
            val ww = dw.toInt().coerceAtLeast(2)
            val wh = dh.toInt().coerceAtLeast(2)
            val win = Bitmap.createBitmap(ww, wh, Bitmap.Config.ARGB_8888)
            val wc = Canvas(win)
            val fa = f.width.toFloat() / f.height
            val wa = ww.toFloat() / wh
            val srcR = if (fa > wa) {
                val cw = (f.height * wa).toInt(); Rect((f.width - cw) / 2, 0, (f.width + cw) / 2, f.height)
            } else {
                val ch = (f.width / wa).toInt(); Rect(0, (f.height - ch) / 2, f.width, (f.height + ch) / 2)
            }
            PipDiag.drawn++
            wc.drawBitmap(f, srcR, RectF(0f, 0f, ww.toFloat(), wh.toFloat()), pt)
            if (p.mask > 0) {
                val mp = Paint(Paint.ANTI_ALIAS_FLAG)
                mp.xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
                wc.drawBitmap(shapeAlphaBitmap(ww, wh, p.mask), 0f, 0f, mp)
            }
            val cx = w * (1f + p.x) / 2f
            val cy = h * (1f + p.y) / 2f   // same convention as the preview: y = -1 top, +1 bottom
            cv.save()
            if (p.rot != 0f) cv.rotate(p.rot, cx, cy)
            pt.alpha = (p.alpha.coerceIn(0f, 1f) * 255).toInt()
            cv.drawBitmap(win, cx - ww / 2f, cy - wh / 2f, pt)
            cv.restore()
            win.recycle()
        }
        lastBmp?.let { /* previous frame is released by GC */ }
        lastBmp = bmp
        return bmp
    }
}
