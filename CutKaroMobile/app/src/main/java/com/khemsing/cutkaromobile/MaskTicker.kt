package com.khemsing.cutkaromobile

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.border
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.util.Size
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BitmapOverlay

// ===================== MASK =====================

val maskNames = listOf(
    "None", "Circle", "Wide oval", "Rounded box", "Vertical strip", "Horizontal strip",
    "Diagonal strip", "Star", "Heart", "Diamond", "Triangle", "Hexagon", "Text (video inside letters)"
)

class MaskState {
    var shape by mutableIntStateOf(0)
    var size by mutableFloatStateOf(0.8f)
    var text by mutableStateOf("CUTKARO")
    var outline by mutableStateOf(false)
}

fun maskPath(shape: Int, w: Float, h: Float, s: Float, text: String): Path {
    val p = Path()
    val cx = w / 2f
    val cy = h / 2f
    val m = minOf(w, h) * s
    when (shape) {
        1 -> p.addCircle(cx, cy, m / 2f, Path.Direction.CW)
        2 -> {
            val ow = w * s * 0.95f
            val oh = minOf(h * s, ow * 0.45f)
            p.addOval(RectF(cx - ow / 2f, cy - oh / 2f, cx + ow / 2f, cy + oh / 2f), Path.Direction.CW)
        }
        3 -> p.addRoundRect(RectF(cx - w * s / 2f, cy - h * s / 2f, cx + w * s / 2f, cy + h * s / 2f), m * 0.12f, m * 0.12f, Path.Direction.CW)
        4 -> { val sw = w * 0.5f * s; p.addRect(cx - sw / 2f, 0f, cx + sw / 2f, h, Path.Direction.CW) }
        5 -> { val sh = h * 0.5f * s; p.addRect(0f, cy - sh / 2f, w, cy + sh / 2f, Path.Direction.CW) }
        6 -> {
            val len = Math.hypot(w.toDouble(), h.toDouble()).toFloat()
            val th = minOf(w, h) * 0.6f * s
            p.addRect(cx - len / 2f, cy - th / 2f, cx + len / 2f, cy + th / 2f, Path.Direction.CW)
            val mt = Matrix()
            mt.postRotate(-30f, cx, cy)
            p.transform(mt)
        }
        7 -> {
            val big = m / 2f
            val small = big * 0.4f
            for (i in 0 until 10) {
                val a = -Math.PI / 2 + i * Math.PI / 5
                val r = if (i % 2 == 0) big else small
                val x = cx + (r * Math.cos(a)).toFloat()
                val y = cy + (r * Math.sin(a)).toFloat()
                if (i == 0) p.moveTo(x, y) else p.lineTo(x, y)
            }
            p.close()
        }
        8 -> {
            val k = m / 34f
            for (i in 0..120) {
                val t = i * 2.0 * Math.PI / 120.0
                val hx = 16.0 * Math.pow(Math.sin(t), 3.0)
                val hy = 13.0 * Math.cos(t) - 5.0 * Math.cos(2 * t) - 2.0 * Math.cos(3 * t) - Math.cos(4 * t)
                val x = cx + (hx * k).toFloat()
                val y = cy - ((hy + 2.5) * k).toFloat()
                if (i == 0) p.moveTo(x, y) else p.lineTo(x, y)
            }
            p.close()
        }
        9 -> {
            p.moveTo(cx, cy - m / 2f); p.lineTo(cx + m / 2f, cy); p.lineTo(cx, cy + m / 2f); p.lineTo(cx - m / 2f, cy); p.close()
        }
        10 -> {
            p.moveTo(cx, cy - m / 2f); p.lineTo(cx + m / 2f, cy + m * 0.4f); p.lineTo(cx - m / 2f, cy + m * 0.4f); p.close()
        }
        11 -> {
            for (i in 0 until 6) {
                val a = i * Math.PI / 3
                val x = cx + (m / 2f * Math.cos(a)).toFloat()
                val y = cy + (m / 2f * Math.sin(a)).toFloat()
                if (i == 0) p.moveTo(x, y) else p.lineTo(x, y)
            }
            p.close()
        }
        12 -> {
            val t = if (text.isBlank()) "CUTKARO" else text
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            paint.typeface = Typeface.DEFAULT_BOLD
            paint.textSize = 100f
            val tw0 = paint.measureText(t).coerceAtLeast(1f)
            var size = 100f * (w * 0.92f * s) / tw0
            size = minOf(size, h * 0.9f)
            paint.textSize = size
            val tw = paint.measureText(t)
            val fm = paint.fontMetrics
            paint.getTextPath(t, 0, t.length, cx - tw / 2f, cy - (fm.ascent + fm.descent) / 2f, p)
        }
        else -> {}
    }
    return p
}

/** पूरे frame जितना चित्र: आकार के अंदर पारदर्शी (video दिखेगा), बाहर रंग / gradient */
fun renderMask(w: Int, h: Int, shape: Int, s: Float, text: String, outline: Boolean, c1: Int, c2: Int, bg: Bitmap? = null): Bitmap {
    val bmp = Bitmap.createBitmap(w.coerceAtLeast(2), h.coerceAtLeast(2), Bitmap.Config.ARGB_8888)
    val cv = Canvas(bmp)
    val fill = Paint()
    fill.shader = LinearGradient(0f, 0f, 0f, h.toFloat(), c1, c2, Shader.TileMode.CLAMP)
    cv.drawRect(0f, 0f, w.toFloat(), h.toFloat(), fill)
    if (bg != null && bg.width > 0 && bg.height > 0) {
        val ia = bg.width.toFloat() / bg.height
        val fa = w.toFloat() / h
        val src = if (ia > fa) {
            val nw = (bg.height * fa).toInt().coerceAtLeast(1)
            android.graphics.Rect((bg.width - nw) / 2, 0, (bg.width + nw) / 2, bg.height)
        } else {
            val nh = (bg.width / fa).toInt().coerceAtLeast(1)
            android.graphics.Rect(0, (bg.height - nh) / 2, bg.width, (bg.height + nh) / 2)
        }
        cv.drawBitmap(bg, src, RectF(0f, 0f, w.toFloat(), h.toFloat()), Paint(Paint.FILTER_BITMAP_FLAG))
    }
    val path = maskPath(shape, w.toFloat(), h.toFloat(), s, text)
    val clear = Paint(Paint.ANTI_ALIAS_FLAG)
    clear.xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
    cv.drawPath(path, clear)
    if (outline) {
        val st = Paint(Paint.ANTI_ALIAS_FLAG)
        st.style = Paint.Style.STROKE
        st.color = 0xFFFFFFFF.toInt()
        st.strokeWidth = minOf(w, h) * 0.012f
        cv.drawPath(path, st)
    }
    return bmp
}

@androidx.annotation.OptIn(UnstableApi::class)
class MaskOverlay(
    private val ranges: List<Triple<Long, Long, Int>>, private val s: Float, private val text: String,
    private val outline: Boolean, private val c1: Int, private val c2: Int, private val bgBmp: Bitmap? = null
) : BitmapOverlay() {
    private var w = 1280
    private var h = 720
    private var bmp: Bitmap? = null
    private var bmpShape = -1
    private var blank: Bitmap? = null

    override fun configure(videoSize: Size) {
        w = videoSize.width.coerceAtLeast(2)
        h = videoSize.height.coerceAtLeast(2)
        bmp = null
        bmpShape = -1
        blank = null
    }

    override fun getBitmap(presentationTimeUs: Long): Bitmap {
        val ms = presentationTimeUs / 1000
        var shape = 0
        for (r in ranges) { if (ms >= r.first && ms < r.second) { shape = r.third; break } }
        if (shape <= 0) {
            var bl = blank
            if (bl == null) { bl = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); blank = bl }
            return bl!!
        }
        var b = bmp
        if (b == null || bmpShape != shape) {
            b = renderMask(w, h, shape, s, text, outline, c1, c2, bgBmp)
            bmp = b
            bmpShape = shape
        }
        return b!!
    }
}

@Composable
fun MaskPreview(shape: Int, m: MaskState, ar: Float, c1: Int, c2: Int, bg: Bitmap?, modifier: Modifier) {
    val bw = 480
    val bh = (bw / ar).toInt().coerceAtLeast(2)
    val bmp = remember(shape, m.size, m.text, m.outline, ar, c1, c2, bg) {
        renderMask(bw, bh, shape, m.size, m.text, m.outline, c1, c2, bg)
    }
    Image(bmp.asImageBitmap(), null, modifier, contentScale = ContentScale.FillBounds)
}

/** Mask: जो layer चुनी है (टाइमलाइन में छुओ) उसी पर लगता है */
@Composable
fun LayerMaskPanel(m: MaskState, layer: String, label: String, cur: Int, onShape: (Int) -> Unit, onAllClips: (Int) -> Unit, bgNames: List<String>, bgCur: Int, onBg: (Int) -> Unit) {
    Text("🎭 Mask (cut a layer into a shape)", style = MaterialTheme.typography.titleSmall)
    Text("Selected: $label", fontSize = 13.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
    if (layer == "title" || layer == "ticker") {
        Text("Titles and the news bar cannot be masked. Select a video clip, photo or video overlay in the timeline.", fontSize = 12.sp)
        return
    }
    ChipRow(if (layer == "clip") maskNames else maskNames.take(12), cur) { onShape(it) }
    Text("Tap any layer in the timeline to select it — the mask goes on that layer only.", fontSize = 11.sp)
    if (layer == "clip") {
        if (cur > 0) {
            Spacer(Modifier.height(4.dp))
            Text("Background behind the shape (what shows outside it):", fontSize = 12.sp)
            ChipRow(bgNames, bgCur) { onBg(it) }
            Text("Size: ${(m.size * 100).toInt()}%", fontSize = 12.sp)
            Slider(value = m.size, valueRange = 0.3f..1f, onValueChange = { m.size = it })
            if (cur == 12) {
                OutlinedTextField(
                    value = m.text, onValueChange = { m.text = it.take(24) },
                    label = { Text("Text inside the mask") }, singleLine = true, modifier = Modifier.fillMaxWidth()
                )
                Text("Tip: use short, bold words (like MAHABHARAT or your channel name).", fontSize = 11.sp)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Switch(checked = m.outline, onCheckedChange = { m.outline = it })
                Spacer(Modifier.width(8.dp))
                Text("White outline around the shape", fontSize = 13.sp)
            }
            OutlinedButton(onClick = { onAllClips(cur) }) { Text("Apply this shape to ALL video clips", fontSize = 12.sp) }
        }
    }
}

@Composable
fun MaskPanel(m: MaskState) {
    Text("🎭 Mask (show the video inside a shape)", style = MaterialTheme.typography.titleSmall)
    Text("The video shows only inside the chosen shape. The outside area uses the 🌄 Background color or gradient (black if none). The Text mask shows the video inside the letters, like the Mahabharat title.", fontSize = 11.sp)
    Spacer(Modifier.height(6.dp))
    ChipRow(maskNames, m.shape) { m.shape = it }
    if (m.shape > 0) {
        Spacer(Modifier.height(4.dp))
        Text("Size: ${(m.size * 100).toInt()}%", fontSize = 12.sp)
        Slider(value = m.size, valueRange = 0.3f..1f, onValueChange = { m.size = it })
        if (m.shape == 12) {
            OutlinedTextField(
                value = m.text, onValueChange = { m.text = it.take(24) },
                label = { Text("Text inside the mask") }, singleLine = true, modifier = Modifier.fillMaxWidth()
            )
            Text("Tip: use short, bold words (like MAHABHARAT or your channel name).", fontSize = 11.sp)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Switch(checked = m.outline, onCheckedChange = { m.outline = it })
            Spacer(Modifier.width(8.dp))
            Text("White outline around the shape", fontSize = 13.sp)
        }
        Text("The mask applies to the whole main video, in preview and in export.", fontSize = 11.sp)
    }
}

// ===================== NEWS TICKER =====================

val tickerThemes = listOf("Red", "Blue", "Yellow", "Green")
val tickerPositions = listOf("Bottom", "Top")
val tickerSpeeds = listOf("Slow", "Medium", "Fast")
val tickerDurations = listOf("Until end", "5 sec", "10 sec", "30 sec")
private val tkBar = intArrayOf(0xF21A1A1A.toInt(), 0xF20D1B4C.toInt(), 0xF2FFD600.toInt(), 0xF2123D1E.toInt())
private val tkLabelBg = intArrayOf(0xFFD50000.toInt(), 0xFF1976D2.toInt(), 0xFF000000.toInt(), 0xFF2E7D32.toInt())
private val tkText = intArrayOf(0xFFFFFFFF.toInt(), 0xFFFFFFFF.toInt(), 0xFF000000.toInt(), 0xFFFFFFFF.toInt())

class TickerState {
    var on by mutableStateOf(false)
    var text by mutableStateOf("Type your breaking news headline here")
    var label by mutableStateOf("BREAKING")
    var theme by mutableIntStateOf(0)
    var y by mutableFloatStateOf(0.93f)
    var speed by mutableIntStateOf(1)
    var startMs by mutableLongStateOf(0L)
    var durSel by mutableIntStateOf(0)
    var durCustom by mutableLongStateOf(-1L)
    fun durMs(): Long = if (durCustom >= 0L) durCustom else longArrayOf(0L, 5000L, 10000L, 30000L)[durSel]
    fun cfg() = TickerCfg(text, label, theme, y, speed, startMs, durMs())
}

class TickerCfg(val text: String, val label: String, val theme: Int, val y: Float, val speed: Int, val startMs: Long, val durMs: Long) {
    fun active(ms: Long): Boolean = ms >= startMs && (durMs <= 0L || ms < startMs + durMs) && text.isNotBlank()
}

fun tickerBarH(w: Float, h: Float): Float = minOf(w, h) * 0.12f
fun tickerY(h: Float, barH: Float, y: Float): Float = y.coerceIn(0f, 1f) * (h - barH)

/** पट्टी बनाता है: (x0, y0) से w × barH की जगह में। preview और export दोनों यही इस्तेमाल करते हैं */
fun drawTicker(cv: Canvas, x0: Float, y0: Float, w: Float, barH: Float, elapsedMs: Long, c: TickerCfg) {
    val bp = Paint()
    bp.color = tkBar[c.theme]
    cv.drawRect(x0, y0, x0 + w, y0 + barH, bp)
    val tp = Paint(Paint.ANTI_ALIAS_FLAG)
    tp.typeface = Typeface.DEFAULT_BOLD
    tp.textSize = barH * 0.5f
    var lw = 0f
    if (c.label.isNotBlank()) {
        val lab = c.label.trim()
        lw = tp.measureText(lab) + barH * 0.7f
        val lp = Paint()
        lp.color = tkLabelBg[c.theme]
        cv.drawRect(x0, y0, x0 + lw, y0 + barH, lp)
        tp.color = 0xFFFFFFFF.toInt()
        val fm = tp.fontMetrics
        cv.drawText(lab, x0 + barH * 0.35f, y0 + barH / 2f - (fm.ascent + fm.descent) / 2f, tp)
    }
    tp.color = tkText[c.theme]
    val fm = tp.fontMetrics
    val msg = c.text.trim()
    val tw = tp.measureText(msg)
    val avail = w - lw
    val pxPerSec = barH * floatArrayOf(2.5f, 4.5f, 7.5f)[c.speed.coerceIn(0, 2)]
    val travel = tw + avail
    val off = ((elapsedMs.coerceAtLeast(0L) / 1000f) * pxPerSec) % travel
    cv.save()
    cv.clipRect(x0 + lw, y0, x0 + w, y0 + barH)
    cv.drawText(msg, x0 + w - off, y0 + barH / 2f - (fm.ascent + fm.descent) / 2f, tp)
    cv.restore()
}

@androidx.annotation.OptIn(UnstableApi::class)
class TickerOverlay(private val c: TickerCfg) : BitmapOverlay() {
    private var w = 1280
    private var h = 720
    private var b1: Bitmap? = null
    private var b2: Bitmap? = null
    private var flip = false

    override fun configure(videoSize: Size) {
        w = videoSize.width.coerceAtLeast(2)
        h = videoSize.height.coerceAtLeast(2)
        b1 = null
        b2 = null
    }

    override fun getBitmap(presentationTimeUs: Long): Bitmap {
        if (b1 == null) b1 = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        if (b2 == null) b2 = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        flip = !flip
        val b = if (flip) b1!! else b2!!
        b.eraseColor(0)
        val ms = presentationTimeUs / 1000L
        if (c.active(ms)) {
            val barH = tickerBarH(w.toFloat(), h.toFloat())
            drawTicker(Canvas(b), 0f, tickerY(h.toFloat(), barH, c.y), w.toFloat(), barH, ms - c.startMs, c)
        }
        return b
    }
}

@Composable
fun BoxScope.TickerPreview(t: TickerState, posMs: Long, bh: Dp, ar: Float, selected: Boolean, onSelect: () -> Unit) {
    if (!t.on) return
    val c = t.cfg()
    if (!c.active(posMs)) return
    val w = 540f
    val h = w / ar
    val barH = tickerBarH(w, h)
    val el = posMs - t.startMs
    val bmp = remember(el / 40L, t.text, t.label, t.theme, t.speed, ar) {
        val b = Bitmap.createBitmap(w.toInt(), barH.toInt().coerceAtLeast(2), Bitmap.Config.ARGB_8888)
        drawTicker(Canvas(b), 0f, 0f, w, barH, el, c)
        b
    }
    val barDp = bh * (barH / h)
    val offY = (bh - barDp) * t.y.coerceIn(0f, 1f)
    val dens = androidx.compose.ui.platform.LocalDensity.current
    val travelPx = with(dens) { (bh - barDp).toPx() }.coerceAtLeast(1f)
    Image(
        bmp.asImageBitmap(), null,
        Modifier.align(Alignment.TopCenter).offset(y = offY).fillMaxWidth().height(barDp)
            .then(if (selected) Modifier.border(2.dp, Color(0xFFFFEB3B)) else Modifier)
            .pointerInput(Unit) { detectTapGestures { onSelect() } }
            .pointerInput(Unit) {
                detectDragGestures(onDragStart = { onSelect() }) { ch, d ->
                    ch.consume()
                    t.y = (t.y + d.y / travelPx).coerceIn(0f, 1f)
                }
            },
        contentScale = ContentScale.FillBounds
    )
}

@Composable
fun TickerPanel(t: TickerState, posMs: Long) {
    Text("📰 News Ticker (scrolling news bar)", style = MaterialTheme.typography.titleSmall)
    Text("A TV-news style bar with a label box (like BREAKING) and a headline that keeps scrolling from right to left. Shown in preview and export.", fontSize = 11.sp)
    Spacer(Modifier.height(6.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        Switch(checked = t.on, onCheckedChange = { t.on = it; if (it) t.startMs = posMs })
        Spacer(Modifier.width(8.dp))
        Text(if (t.on) "News bar ON" else "News bar OFF", fontSize = 13.sp)
    }
    if (t.on) {
        OutlinedTextField(
            value = t.text, onValueChange = { t.text = it.take(200) },
            label = { Text("Headline (scrolls)") }, modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = t.label, onValueChange = { t.label = it.take(16) },
            label = { Text("Label box (leave empty for none)") }, singleLine = true, modifier = Modifier.fillMaxWidth()
        )
        Text("Color", fontSize = 12.sp)
        ChipRow(tickerThemes, t.theme) { t.theme = it }
        Text("Position (you can also drag the bar in the preview)", fontSize = 12.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedButton(onClick = { t.y = 0.03f }) { Text("⬆ Top", fontSize = 12.sp) }
            OutlinedButton(onClick = { t.y = 0.5f }) { Text("Middle", fontSize = 12.sp) }
            OutlinedButton(onClick = { t.y = 0.93f }) { Text("⬇ Bottom", fontSize = 12.sp) }
        }
        Slider(value = t.y, onValueChange = { t.y = it })
        Text("Speed", fontSize = 12.sp)
        ChipRow(tickerSpeeds, t.speed) { t.speed = it }
        Text("How long it stays", fontSize = 12.sp)
        ChipRow(tickerDurations, t.durSel) { t.durSel = it; t.durCustom = -1L }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { t.startMs = posMs }) { Text("▶ Start at yellow line", fontSize = 12.sp) }
            OutlinedButton(onClick = { t.startMs = 0L }) { Text("From 0:00", fontSize = 12.sp) }
        }
        Text("Starts at: ${fmt(t.startMs)}", fontSize = 11.sp)
    }
}
