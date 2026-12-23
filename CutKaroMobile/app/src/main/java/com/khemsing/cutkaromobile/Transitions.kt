package com.khemsing.cutkaromobile

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AColor
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.util.Size
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BitmapOverlay
import androidx.media3.effect.OverlaySettings

val transNames = listOf("None", "⚫ Black dip (short)", "⚫ Black dip (long)", "⚪ White flash (fast)", "⚪ White flash (slow)", "🎭 Curtain", "◉ Iris circle", "▥ Blinds", "▶ Wipe", "🌓 Diagonal wipe", "⚡ Quick fade (smooth cut)", "💥 Flash burst", "🕐 Clock wipe", "⭕ Circle grow", "↕ Split open", "⚪ Quick white fade")
val transHalfMs = longArrayOf(0L, 250L, 600L, 150L, 450L, 500L, 650L, 600L, 500L, 550L, 120L, 300L, 550L, 500L, 500L, 140L)
val transColors = intArrayOf(0, 0xFF000000.toInt(), 0xFF000000.toInt(), 0xFFFFFFFF.toInt(), 0xFFFFFFFF.toInt(), 0xFF000000.toInt(), 0xFF000000.toInt(), 0xFF000000.toInt(), 0xFF000000.toInt(), 0xFF000000.toInt(), 0xFF000000.toInt(), 0xFFFFFFFF.toInt(), 0xFF000000.toInt(), 0xFF000000.toInt(), 0xFF000000.toInt(), 0xFFFFFFFF.toInt())

/** clips के जोड़ (cut points) का समय, ms में */
fun clipBoundaries(clips: List<Clip>): List<Long> {
    val r = mutableListOf<Long>()
    var acc = 0L
    for (i in 0 until clips.size - 1) { acc += lenOf(clips[i]); r.add(acc) }
    return r
}

/** पलक झपकने जैसा बदलाव: हर जोड़ पर परदा धीरे से गहरा होकर वापस साफ़ हो जाता है */
fun transAlpha(ms: Long, bounds: List<Long>, half: Long): Float {
    if (half <= 0L) return 0f
    var a = 0f
    for (t in bounds) {
        val d = kotlin.math.abs(ms - t)
        if (d < half) a = maxOf(a, 1f - d.toFloat() / half)
    }
    return a
}

/** आकार वाले transitions (5..9): c = 0..1 कितना परदा ढका है। preview और export दोनों यही इस्तेमाल करते हैं */
fun drawTransShape(cv: Canvas, w: Float, h: Float, kind: Int, c: Float, color: Int) {
    val pt = Paint(Paint.ANTI_ALIAS_FLAG)
    pt.color = color
    when (kind) {
        5 -> { cv.drawRect(0f, 0f, w / 2f * c, h, pt); cv.drawRect(w - w / 2f * c, 0f, w, h, pt) }
        6 -> {
            val full = Path().apply { addRect(0f, 0f, w, h, Path.Direction.CW) }
            val r = (1f - c) * kotlin.math.hypot(w, h) / 2f
            val hole = Path().apply { addCircle(w / 2f, h / 2f, r, Path.Direction.CW) }
            full.op(hole, Path.Op.DIFFERENCE)
            cv.drawPath(full, pt)
        }
        7 -> {
            val n = 8; val sw = w / n
            for (i in 0 until n) cv.drawRect(i * sw, 0f, i * sw + sw * c, h, pt)
        }
        8 -> cv.drawRect(0f, 0f, w * c, h, pt)
        9 -> {
            val path = Path()
            val d = (w + h) * c
            path.moveTo(0f, 0f); path.lineTo(d.coerceAtMost(w), 0f)
            if (d > w) { path.lineTo(w, (d - w).coerceAtMost(h)) }
            path.lineTo(0f, d.coerceAtMost(h)); path.close()
            cv.drawPath(path, pt)
        }
        10, 15 -> { pt.alpha = (c.coerceIn(0f, 1f) * 255).toInt(); cv.drawRect(0f, 0f, w, h, pt) }
        11 -> {
            val r = (c.coerceIn(0.02f, 1f)) * kotlin.math.hypot(w, h) * 0.8f
            pt.shader = android.graphics.RadialGradient(w / 2f, h / 2f, r, intArrayOf(color, color, color and 0x00FFFFFF), floatArrayOf(0f, 0.45f, 1f), android.graphics.Shader.TileMode.CLAMP)
            pt.alpha = (minOf(1f, c * 1.6f) * 255).toInt()
            cv.drawRect(0f, 0f, w, h, pt)
        }
        12 -> {
            val rr = kotlin.math.hypot(w, h) / 2f
            cv.drawArc(android.graphics.RectF(w / 2f - rr, h / 2f - rr, w / 2f + rr, h / 2f + rr), -90f, 360f * c.coerceIn(0f, 1f), true, pt)
        }
        13 -> cv.drawCircle(w / 2f, h / 2f, c.coerceIn(0f, 1f) * kotlin.math.hypot(w, h) / 2f, pt)
        14 -> { cv.drawRect(0f, 0f, w, h / 2f * c, pt); cv.drawRect(0f, h - h / 2f * c, w, h, pt) }
    }
}

fun transShapeBitmap(w: Int, h: Int, kind: Int, c: Float, color: Int): Bitmap {
    val b = Bitmap.createBitmap(w.coerceAtLeast(2), h.coerceAtLeast(2), Bitmap.Config.ARGB_8888)
    drawTransShape(Canvas(b), w.toFloat(), h.toFloat(), kind, c, color)
    return b
}

@androidx.annotation.OptIn(UnstableApi::class)
class TransOverlay(private val bounds: List<Long>, private val half: Long, private val color: Int, private val kind: Int = 0) : BitmapOverlay() {
    private val shaped = kind >= 5
    private var flip = 0
    private val bufs = arrayOfNulls<Bitmap>(2)
    private var blank: Bitmap? = null
    private var w = 1280
    private var h = 720
    private var bmp: Bitmap? = null

    override fun configure(videoSize: Size) {
        w = videoSize.width.coerceAtLeast(2)
        h = videoSize.height.coerceAtLeast(2)
        bmp = null
    }

    override fun getBitmap(presentationTimeUs: Long): Bitmap {
        if (shaped) {
            val c = transAlpha(presentationTimeUs / 1000, bounds, half)
            if (c <= 0f) {
                var bl = blank
                if (bl == null) { bl = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); blank = bl }
                return bl!!
            }
            flip = 1 - flip
            var bb = bufs[flip]
            if (bb == null || bb.width != w || bb.height != h) { bb = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); bufs[flip] = bb }
            bb!!.eraseColor(0)
            drawTransShape(Canvas(bb), w.toFloat(), h.toFloat(), kind, c, color)
            return bb
        }
        var b = bmp
        if (b == null) {
            b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            b.eraseColor(color)
            bmp = b
        }
        return b!!
    }

    override fun getOverlaySettings(presentationTimeUs: Long): OverlaySettings =
        if (shaped) OverlaySettings.Builder().build() else
        OverlaySettings.Builder().setAlphaScale(transAlpha(presentationTimeUs / 1000, bounds, half).coerceIn(0f, 1f)).build()
}


/** Mix modes: 0 = one same effect for every join (the chip you pick), 1 = cycle through all effects, 2 = random (Shuffle changes it) */
val transMixNames = listOf("Same for all", "🔁 Different each (in order)", "🎲 Random each")

/** One effect number (1..9) for every join between clips. Same list is used by the preview and the export. */
fun mixKinds(joins: Int, mode: Int, seed: Int): List<Int> {
    if (joins <= 0) return emptyList()
    if (mode == 1) return List(joins) { (it % (transNames.size - 1)) + 1 }
    val rnd = java.util.Random(seed.toLong() * 7919L + joins)
    val out = ArrayList<Int>()
    var last = 0
    for (i in 0 until joins) {
        var k = rnd.nextInt(transNames.size - 1) + 1
        if (k == last) k = (k % (transNames.size - 1)) + 1
        out.add(k); last = k
    }
    return out
}

/** At time ms: which effect is showing and how much (0..1), or null when no join is near */
fun transAt(ms: Long, bounds: List<Long>, kinds: List<Int>): Pair<Int, Float>? {
    var best: Pair<Int, Float>? = null
    for (i in bounds.indices) {
        val k = kinds.getOrElse(i) { 0 }
        if (k <= 0) continue
        val half = transHalfMs[k]
        val d = kotlin.math.abs(ms - bounds[i])
        if (d < half) {
            val c = 1f - d.toFloat() / half
            val b = best
            if (b == null || c > b.second) best = Pair(k, c)
        }
    }
    return best
}

/** Export version that supports a different effect at every join */
@androidx.annotation.OptIn(UnstableApi::class)
class TransMixOverlay(private val bounds: List<Long>, private val kinds: List<Int>) : BitmapOverlay() {
    private var w = 1280
    private var h = 720
    private var blank: Bitmap? = null
    private val bufs = arrayOfNulls<Bitmap>(2)
    private var flip = 0

    override fun configure(videoSize: Size) {
        w = videoSize.width.coerceAtLeast(2); h = videoSize.height.coerceAtLeast(2); blank = null
    }

    override fun getBitmap(presentationTimeUs: Long): Bitmap {
        val a = transAt(presentationTimeUs / 1000, bounds, kinds)
        if (a == null) {
            var bl = blank
            if (bl == null) { bl = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); blank = bl }
            return bl!!
        }
        flip = 1 - flip
        var bb = bufs[flip]
        if (bb == null || bb.width != w || bb.height != h) { bb = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); bufs[flip] = bb }
        bb!!.eraseColor(0)
        val k = a.first
        val c = a.second
        if (k >= 5) drawTransShape(Canvas(bb), w.toFloat(), h.toFloat(), k, c, transColors[k])
        else bb.eraseColor((transColors[k] and 0x00FFFFFF) or ((c.coerceIn(0f, 1f) * 255).toInt() shl 24))
        return bb
    }
}

@Composable
fun TransPanel(sel: Int, clipCount: Int, mix: Int, onMix: (Int) -> Unit, onShuffle: () -> Unit, onSel: (Int) -> Unit) {
    Text("🎞 Transition (where two clips join)", style = MaterialTheme.typography.titleSmall)
    Text("Where one clip ends and the next begins there is no sudden jump — quick fade, dip to black/white, flash burst, curtain, iris, clock wipe, circle grow, split, blinds or wipe. Shown in the preview and in the export.", fontSize = 11.sp)
    Spacer(Modifier.height(6.dp))
    Text("How to use it", fontSize = 12.sp)
    ChipRow(transMixNames, mix, onMix)
    if (mix == 0) {
        Text("Pick one effect for every join:", fontSize = 12.sp)
        ChipRow(transNames, sel, onSel)
    } else {
        Text(
            if (mix == 1) "Every join gets the next effect in the list (Black dip, White flash, Curtain, Iris, Blinds, Wipe …), then it repeats. Good for 60 clips in one tap."
            else "Every join gets a random effect (never the same twice in a row). Tap Shuffle for a new random set.",
            fontSize = 11.sp
        )
        if (mix == 2) OutlinedButton(onClick = onShuffle) { Text("🎲 Shuffle again") }
    }
    if (clipCount < 2) Text("Note: a transition needs at least 2 clips.", fontSize = 11.sp)
}
