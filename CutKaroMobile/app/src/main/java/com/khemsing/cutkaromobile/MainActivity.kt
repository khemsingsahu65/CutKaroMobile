package com.khemsing.cutkaromobile

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.speech.tts.TextToSpeech
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.ChannelMixingAudioProcessor
import androidx.media3.common.audio.ChannelMixingMatrix
import androidx.media3.common.util.Size
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BitmapOverlay
import androidx.media3.effect.Brightness
import androidx.media3.effect.Contrast
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.OverlaySettings
import androidx.media3.effect.Presentation
import androidx.media3.effect.RgbAdjustment
import androidx.media3.effect.RgbFilter
import androidx.media3.effect.SpeedChangeEffect
import androidx.media3.effect.ScaleAndRotateTransformation
import androidx.media3.effect.BaseGlShaderProgram
import androidx.media3.effect.GlEffect
import androidx.media3.effect.GlShaderProgram
import androidx.media3.common.util.GlProgram
import androidx.media3.common.util.GlUtil
import androidx.media3.common.VideoFrameProcessingException
import androidx.media3.common.audio.SonicAudioProcessor
import androidx.media3.effect.TextureOverlay
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.transformer.*
import androidx.media3.transformer.Composition
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.google.common.collect.ImmutableList
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.withPermit
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import android.Manifest
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/** "Natural" क्रम: 1, 2, 10 (न कि 1, 10, 2) */
fun natCompare(a: String, b: String): Int {
    var i = 0; var j = 0
    while (i < a.length && j < b.length) {
        if (a[i].isDigit() && b[j].isDigit()) {
            var i2 = i; while (i2 < a.length && a[i2].isDigit()) i2++
            var j2 = j; while (j2 < b.length && b[j2].isDigit()) j2++
            val na = a.substring(i, i2).trimStart('0')
            val nb = b.substring(j, j2).trimStart('0')
            if (na.length != nb.length) return na.length - nb.length
            val c = na.compareTo(nb)
            if (c != 0) return c
            i = i2; j = j2
        } else {
            val c = a[i].lowercaseChar().compareTo(b[j].lowercaseChar())
            if (c != 0) return c
            i++; j++
        }
    }
    return (a.length - i) - (b.length - j)
}

data class Clip(val uri: Uri, val name: String, val durMs: Long, val startMs: Long = 0, val endMs: Long = durMs, val mute: Boolean = false, val speed: Float = 1f, val vol: Float = 1f, val zoom: Float = 1f, val rot: Int = 0, val flip: Boolean = false, val mask: Int = 0, val toEnd: Boolean = false, val look: Int = 0, val lookK: Float = 1f)
data class Title(val text: String, val startMs: Long, val durMs: Long, val style: Int, val px: Float = -2f, val py: Float = -2f)
/** वीडियो के ऊपर लगने वाली फोटो / लोगो। x, y: -1..1 (बीच = 0), size: चौड़ाई का हिस्सा */
data class Pic(val uri: Uri, val name: String, val startMs: Long, val durMs: Long, val x: Float, val y: Float, val size: Float, val rot: Float = 0f, val flip: Boolean = false, val alpha: Float = 1f, val anim: Int = 0, val mask: Int = 0, val toEnd: Boolean = false)
data class Snap(val clips: List<Clip>, val titles: List<Title>, val pics: List<Pic>)

/** pos: 0 नीचे-बीच, 1 ऊपर-बीच, 2 नीचे-बायाँ (लोअर थर्ड), 3 बीच */
class TStyle(val name: String, val fg: Int, val bg: Int, val sizePx: Int, val bold: Boolean, val pos: Int, val outline: Boolean = false)

val styles = listOf(
    TStyle("Subtitle", 0xFFFFFFFF.toInt(), 0xAA000000.toInt(), 54, false, 0),
    TStyle("YouTube Yellow", 0xFFFFEB3B.toInt(), 0xCC000000.toInt(), 60, true, 0),
    TStyle("Big Headline", 0xFFFFFFFF.toInt(), 0xDDD50000.toInt(), 84, true, 1),
    TStyle("Lower Third", 0xFFFFFFFF.toInt(), 0xDDFF6F00.toInt(), 52, true, 2),
    TStyle("Golden", 0xFFFFD54F.toInt(), 0x99000000.toInt(), 76, true, 3),
    TStyle("Outline", 0xFFFFFFFF.toInt(), 0x00000000, 64, true, 0, true),
    TStyle("Big Emoji", 0xFFFFFFFF.toInt(), 0x00000000, 220, false, 3)
)
val emojis = listOf("👍", "🔔", "❤️", "🔥", "🙏", "🕉️", "😍", "⭐", "🎉", "🚩")
val voicePitchLabels = listOf("Very Deep", "Deep Voice", "Normal", "Thin Voice", "Very Thin", "Chipmunk")
val voicePitchValues = listOf(0.65f, 0.8f, 1f, 1.25f, 1.5f, 1.8f)
val echoLabels = listOf("Light Echo", "Room", "Hall (Reverb)", "Deep Echo")
val fadeOpts = listOf("Off", "0.5 sec", "1 sec", "2 sec")
val fadeMs = listOf(0L, 500L, 1000L, 2000L)
val looks = looks13
val formats = listOf("Original", "16:9 YouTube", "9:16 Shorts", "1:1 Square")

fun srcLen(c: Clip): Long = c.endMs - c.startMs
fun lenOf(c: Clip): Long = (srcLen(c) / c.speed).toLong()

/** clip को उँगली से dxDp खिसकाने पर वह किस जगह (index) पर पहुँचेगा */
fun reorderTarget(lens: List<Long>, from: Int, dxDp: Float): Int {
    var start = 0f
    for (j in 0 until from) start += lens[j] / 1000f * 30f
    val center = start + lens[from] / 1000f * 30f / 2f + dxDp
    var cum = 0f
    for (j in lens.indices) {
        cum += lens[j] / 1000f * 30f
        if (center < cum) return j
    }
    return lens.lastIndex
}
val speedOpts = listOf("0.25x", "0.5x", "0.75x", "1x", "1.5x", "2x", "3x")
val speedVals = listOf(0.25f, 0.5f, 0.75f, 1f, 1.5f, 2f, 3f)
fun startIn(list: List<Clip>, i: Int): Long = list.take(i).sumOf { lenOf(it) }

fun nameOf(ctx: Context, uri: Uri): String =
    ctx.contentResolver.query(uri, null, null, null, null)?.use { c ->
        val i = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
        if (i >= 0 && c.moveToFirst()) c.getString(i) else null
    } ?: (uri.lastPathSegment ?: "file")

fun durOf(ctx: Context, uri: Uri): Long = try {
    val r = MediaMetadataRetriever()
    r.setDataSource(ctx, uri)
    val d = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLong() ?: 0L
    r.release(); d
} catch (e: Exception) { 0L }

fun aspectOf(ctx: Context, uri: Uri): Float = try {
    val r = MediaMetadataRetriever()
    r.setDataSource(ctx, uri)
    var w = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toFloat() ?: 16f
    var h = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toFloat() ?: 9f
    val rot = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
    r.release()
    if (rot == 90 || rot == 270) { val t = w; w = h; h = t }
    if (w > 0 && h > 0) w / h else 16f / 9f
} catch (e: Exception) { 16f / 9f }

fun fmt(ms: Long): String { val s = ms / 1000; return "%d:%02d".format(s / 60, s % 60) }

/** Small picture cache with a size limit (about 1/10 of the memory the app may use). Old pictures are dropped automatically, so the app never runs out of memory. */
val thumbCache = object : android.util.LruCache<String, Bitmap>(
    (Runtime.getRuntime().maxMemory() / 10L).coerceIn(8L * 1024 * 1024, 48L * 1024 * 1024).toInt()
) {
    override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
}
val thumbGate = kotlinx.coroutines.sync.Semaphore(3)

fun loadThumb(ctx: Context, uri: Uri, atMs: Long): Bitmap? = try {
    val r = MediaMetadataRetriever()
    r.setDataSource(ctx, uri)
    val f = r.getFrameAtTime(atMs * 1000, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
    r.release()
    if (f == null) null else {
        val w = 160
        val h = (f.height * w / f.width.toFloat()).toInt().coerceAtLeast(1)
        val sm = Bitmap.createScaledBitmap(f, w, h, true)
        if (sm !== f) f.recycle()
        sm
    }
} catch (e: Throwable) { null }

fun decodeBitmap(ctx: Context, uri: Uri, maxDim: Int): Bitmap? = try {
    val o = BitmapFactory.Options()
    o.inJustDecodeBounds = true
    ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, o) }
    var s = 1
    while (maxOf(o.outWidth, o.outHeight) / s > maxDim) s *= 2
    val o2 = BitmapFactory.Options()
    o2.inSampleSize = s
    ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, o2) }
} catch (e: Exception) { null }

@Composable
fun Thumb(uri: Uri, atMs: Long, modifier: Modifier) {
    val ctx = LocalContext.current
    val key = uri.toString() + "@" + (atMs / 1000)
    val bmp by produceState<Bitmap?>(thumbCache[key], key) {
        if (value == null) {
            value = withContext(Dispatchers.IO) { thumbGate.withPermit { loadThumb(ctx, uri, atMs) } }?.also { thumbCache.put(key, it) }
        }
    }
    val b = bmp
    if (b != null) Image(b.asImageBitmap(), null, modifier, contentScale = ContentScale.Crop)
    else Box(modifier.background(Color(0xFF223344)))
}

/** पूरे फ्रेम जितना एक पारदर्शी चित्र: उसी पर टाइटल और फोटो/लोगो बनते हैं (Export के लिए) */
@androidx.annotation.OptIn(UnstableApi::class)
class FrameOverlay(private val titles: List<Title>, private val pics: List<Pair<Pic, Bitmap>>) : BitmapOverlay() {
    private var w = 1280
    private var h = 720
    private var lastKey = ""
    private var lastBmp: Bitmap? = null

    override fun configure(videoSize: Size) {
        w = videoSize.width.coerceAtLeast(2)
        h = videoSize.height.coerceAtLeast(2)
        lastKey = ""
        lastBmp = null
    }

    override fun getBitmap(presentationTimeUs: Long): Bitmap {
        val ms = presentationTimeUs / 1000
        val at = titles.indices.filter { ms >= titles[it].startMs && ms < titles[it].startMs + titles[it].durMs }
        val ai = pics.indices.filter { ms >= pics[it].first.startMs && ms < pics[it].first.startMs + pics[it].first.durMs }
        val key = at.joinToString(",") + "|" + ai.joinToString(",") + "|" + ai.joinToString(",") { i ->
            val q = pics[i].first
            if (q.anim == 0) "0" else picAnim(q.anim, ms, q.startMs, q.durMs).let { a -> "" + (a[0] * 24).toInt() + "/" + (a[1] * 24).toInt() + "/" + (a[2] * 24).toInt() + "/" + (a[3] * 24).toInt() }
        }
        val old = lastBmp
        if (old != null && key == lastKey) return old
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val cv = Canvas(bmp)
        val pp = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        for (i in ai) {
            val (p, b) = pics[i]
            val dw = w * p.size
            val dh = dw * b.height / b.width.toFloat()
            val an = if (p.anim == 0) floatArrayOf(1f, 1f, 0f, 0f) else picAnim(p.anim, ms, p.startMs, p.durMs)
            val cx = w * (1f + p.x) / 2f + an[2] * w
            val cy = h * (1f - p.y) / 2f + an[3] * h
            cv.save()
            if (p.rot != 0f) cv.rotate(p.rot, cx, cy)
            if (p.flip) cv.scale(-1f, 1f, cx, cy)
            pp.alpha = (p.alpha.coerceIn(0f, 1f) * an[0].coerceIn(0f, 1f) * 255).toInt()
            val sw = dw * an[1] / 2f
            val sh = dh * an[1] / 2f
            cv.drawBitmap(b, null, RectF(cx - sw, cy - sh, cx + sw, cy + sh), pp)
            cv.restore()
        }
        for (i in at) drawTitle(cv, titles[i])
        lastKey = key
        lastBmp = bmp
        return bmp
    }

    private fun drawTitle(cv: Canvas, t: Title) {
        val st = styles[t.style]
        val base = if (w < h) w * 16f / 9f else h.toFloat()
        val tp = TextPaint(Paint.ANTI_ALIAS_FLAG)
        tp.textSize = base * st.sizePx / 1080f
        tp.color = st.fg
        tp.typeface = if (st.bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        val maxW = (w * 0.9f).toInt().coerceAtLeast(10)
        val custom = t.px > -1.5f
        val left = st.pos == 2 && !custom
        val layout = StaticLayout.Builder.obtain(t.text, 0, t.text.length, tp, maxW)
            .setAlignment(if (left) Layout.Alignment.ALIGN_NORMAL else Layout.Alignment.ALIGN_CENTER)
            .build()
        var mw = 0f
        for (i in 0 until layout.lineCount) mw = maxOf(mw, layout.getLineWidth(i))
        val pad = tp.textSize * 0.25f
        val lh = layout.height.toFloat()
        val ox = if (custom) w * (1f + t.px) / 2f - maxW / 2f else if (left) w * 0.04f + pad else (w - maxW) / 2f
        val oy = if (custom) h * (1f - t.py) / 2f - lh / 2f else when (st.pos) {
            1 -> h * 0.08f + pad
            2 -> h * 0.80f - lh
            3 -> (h - lh) / 2f
            else -> h * 0.90f - lh - pad
        }
        cv.save()
        cv.translate(ox, oy)
        if (((st.bg shr 24) and 0xFF) > 0) {
            val bp = Paint()
            bp.color = st.bg
            val bl = if (left) -pad else (maxW - mw) / 2f - pad
            val br = if (left) mw + pad else (maxW + mw) / 2f + pad
            cv.drawRect(bl, -pad * 0.6f, br, lh + pad * 0.6f, bp)
        }
        if (st.outline) {
            tp.style = Paint.Style.STROKE
            tp.strokeWidth = tp.textSize * 0.14f
            tp.color = 0xFF000000.toInt()
            layout.draw(cv)
            tp.style = Paint.Style.FILL
            tp.color = st.fg
        }
        layout.draw(cv)
        cv.restore()
    }
}

/** शुरू/आख़िर में काले में फेड: पूरे फ्रेम जितना काला चित्र, जिसकी पारदर्शिता समय के साथ बदलती है */
@androidx.annotation.OptIn(UnstableApi::class)
class FadeOverlay(private val totalMs: Long, private val inMs: Long, private val outMs: Long) : BitmapOverlay() {
    private var w = 1280
    private var h = 720
    private var bmp: Bitmap? = null

    override fun configure(videoSize: Size) {
        w = videoSize.width.coerceAtLeast(2)
        h = videoSize.height.coerceAtLeast(2)
        bmp = null
    }

    override fun getBitmap(presentationTimeUs: Long): Bitmap {
        var b = bmp
        if (b == null) {
            b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            b.eraseColor(0xFF000000.toInt())
            bmp = b
        }
        return b!!
    }

    override fun getOverlaySettings(presentationTimeUs: Long): OverlaySettings {
        val ms = presentationTimeUs / 1000
        var a = 0f
        if (inMs > 0 && ms < inMs) a = 1f - ms.toFloat() / inMs
        if (outMs > 0 && ms > totalMs - outMs) a = maxOf(a, (ms - (totalMs - outMs)).toFloat() / outMs)
        return OverlaySettings.Builder().setAlphaScale(a.coerceIn(0f, 1f)).build()
    }
}

/** माइक से आवाज़ रिकॉर्ड (PCM) और उसे WAV बनाना, शुरू में चुप्पी जोड़कर ताकि वो टाइमलाइन पर सही जगह बजे */
class VoiceRec {
    val sr = 16000
    @Volatile private var running = false
    private var th: Thread? = null
    private var rec: AudioRecord? = null

    @Suppress("MissingPermission")
    fun start(pcm: File) {
        val min = AudioRecord.getMinBufferSize(sr, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val r = AudioRecord(MediaRecorder.AudioSource.MIC, sr, AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT, maxOf(min, sr))
        r.startRecording()
        rec = r
        running = true
        th = Thread {
            val buf = ByteArray(4096)
            FileOutputStream(pcm).use { o ->
                while (running) {
                    val n = r.read(buf, 0, buf.size)
                    if (n > 0) o.write(buf, 0, n)
                }
            }
        }.also { it.start() }
    }

    fun stop() {
        running = false
        try { th?.join() } catch (_: Exception) {}
        try { rec?.stop() } catch (_: Exception) {}
        try { rec?.release() } catch (_: Exception) {}
        rec = null
    }

    fun writeWav(pcm: File, out: File, silenceMs: Long) {
        val silence = (sr.toLong() * silenceMs / 1000) * 2
        val data = silence + pcm.length()
        val h = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        h.put("RIFF".toByteArray()); h.putInt((36 + data).toInt()); h.put("WAVE".toByteArray())
        h.put("fmt ".toByteArray()); h.putInt(16); h.putShort(1); h.putShort(1)
        h.putInt(sr); h.putInt(sr * 2); h.putShort(2); h.putShort(16)
        h.put("data".toByteArray()); h.putInt(data.toInt())
        FileOutputStream(out).use { o ->
            o.write(h.array())
            val z = ByteArray(8192)
            var left = silence
            while (left > 0) { val n = minOf(left, z.size.toLong()).toInt(); o.write(z, 0, n); left -= n }
            pcm.inputStream().use { it.copyTo(o) }
        }
    }
}


/** Makes sure the export always has a continuous sound track (silence where a clip has no sound), so sound and picture stay together. Works with whichever name this Media3 version uses. */
fun forceAudioTrackOn(builder: Any) {
    for (n in listOf("setForceAudioTrack", "experimentalSetForceAudioTrack")) {
        try {
            builder.javaClass.getMethod(n, java.lang.Boolean.TYPE).invoke(builder, true)
            return
        } catch (e: Throwable) { }
    }
}

// ===================== ऑटो कैप्शन (Vosk, बिना इंटरनेट के पहचान) =====================
data class W(val t: String, val s: Long, val e: Long)

val voskNames = listOf("vosk-model-small-hi-0.22", "vosk-model-small-en-in-0.4")
val voskLabels = listOf("Hindi (42 MB)", "English India (36 MB)")

fun voskDir(ctx: Context, name: String) = File(ctx.filesDir, "vosk/$name")
fun voskReady(ctx: Context, name: String) = File(voskDir(ctx, name), ".done").exists()

/** model डाउनलोड + unzip (सिर्फ़ पहली बार, इंटरनेट चाहिए) */
fun downloadVosk(ctx: Context, name: String, onProg: (Int) -> Unit) {
    val root = File(ctx.filesDir, "vosk").also { it.mkdirs() }
    val zip = File(root, "$name.zip")
    val url = java.net.URL("https://alphacephei.com/vosk/models/$name.zip")
    val con = url.openConnection() as java.net.HttpURLConnection
    con.connectTimeout = 20000
    con.readTimeout = 30000
    val total = con.contentLength.toLong()
    con.inputStream.use { ins ->
        FileOutputStream(zip).use { out ->
            val buf = ByteArray(32768)
            var got = 0L
            while (true) {
                val n = ins.read(buf)
                if (n < 0) break
                out.write(buf, 0, n)
                got += n
                if (total > 0) onProg((got * 100 / total).toInt())
            }
        }
    }
    onProg(100)
    java.util.zip.ZipInputStream(zip.inputStream()).use { zin ->
        while (true) {
            val e = zin.nextEntry ?: break
            val f = File(root, e.name)
            if (!f.canonicalPath.startsWith(root.canonicalPath)) continue
            if (e.isDirectory) f.mkdirs()
            else {
                f.parentFile?.mkdirs()
                FileOutputStream(f).use { zin.copyTo(it) }
            }
        }
    }
    zip.delete()
    File(voskDir(ctx, name), ".done").writeText("ok")
}

fun collectWords(json: String, baseMs: Long, out: MutableList<W>) {
    val o = JSONObject(json)
    val arr = o.optJSONArray("result") ?: return
    for (i in 0 until arr.length()) {
        val w = arr.getJSONObject(i)
        out.add(W(w.getString("word"), baseMs + (w.getDouble("start") * 1000).toLong(), baseMs + (w.getDouble("end") * 1000).toLong()))
    }
}

/** अपनी रिकॉर्ड की हुई आवाज़ (16 kHz WAV) से शब्द + समय */
fun transcribeWav(model: org.vosk.Model, wav: File): List<W> {
    val out = mutableListOf<W>()
    val rec = org.vosk.Recognizer(model, 16000f)
    rec.setWords(true)
    wav.inputStream().use { ins ->
        ins.skip(44)
        val buf = ByteArray(8000)
        while (true) {
            val n = ins.read(buf)
            if (n <= 0) break
            if (rec.acceptWaveForm(buf, n)) collectWords(rec.result, 0, out)
        }
    }
    collectWords(rec.finalResult, 0, out)
    rec.close()
    return out
}

/** video clip की आवाज़ को decode करके शब्द + समय (समय clip के मूल video के हिसाब से, ms) */
fun transcribeClip(ctx: Context, model: org.vosk.Model, c: Clip): List<W> {
    val out = mutableListOf<W>()
    val ex = android.media.MediaExtractor()
    ex.setDataSource(ctx, c.uri, null)
    var track = -1
    for (i in 0 until ex.trackCount) {
        val m = ex.getTrackFormat(i).getString(android.media.MediaFormat.KEY_MIME) ?: ""
        if (m.startsWith("audio/")) { track = i; break }
    }
    if (track < 0) { ex.release(); return out }
    ex.selectTrack(track)
    val fmt = ex.getTrackFormat(track)
    var rate = fmt.getInteger(android.media.MediaFormat.KEY_SAMPLE_RATE)
    var ch = fmt.getInteger(android.media.MediaFormat.KEY_CHANNEL_COUNT)
    val codec = android.media.MediaCodec.createDecoderByType(fmt.getString(android.media.MediaFormat.KEY_MIME)!!)
    codec.configure(fmt, null, null, 0)
    codec.start()
    ex.seekTo(c.startMs * 1000, android.media.MediaExtractor.SEEK_TO_CLOSEST_SYNC)
    val endUs = c.endMs * 1000
    val rec = org.vosk.Recognizer(model, 16000f)
    rec.setWords(true)
    val info = android.media.MediaCodec.BufferInfo()
    var inDone = false
    var outDone = false
    var originMs = -1L
    var totalIn = 0L
    var nextPos = 0.0
    val pend = java.io.ByteArrayOutputStream()
    fun flush(force: Boolean) {
        if (pend.size() >= 8000 || (force && pend.size() > 0)) {
            val b = pend.toByteArray()
            pend.reset()
            if (rec.acceptWaveForm(b, b.size)) collectWords(rec.result, originMs, out)
        }
    }
    while (!outDone) {
        if (!inDone) {
            val ii = codec.dequeueInputBuffer(10000)
            if (ii >= 0) {
                val ib = codec.getInputBuffer(ii)!!
                val n = ex.readSampleData(ib, 0)
                val t = ex.sampleTime
                if (n < 0 || t > endUs) {
                    codec.queueInputBuffer(ii, 0, 0, 0, android.media.MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                    inDone = true
                } else {
                    codec.queueInputBuffer(ii, 0, n, t, 0)
                    ex.advance()
                }
            }
        }
        val oi = codec.dequeueOutputBuffer(info, 10000)
        if (oi >= 0) {
            if (info.size > 0) {
                if (originMs < 0) originMs = info.presentationTimeUs / 1000
                val ob = codec.getOutputBuffer(oi)!!
                ob.position(info.offset)
                ob.limit(info.offset + info.size)
                val sb = ob.order(java.nio.ByteOrder.nativeOrder()).asShortBuffer()
                val frames = sb.remaining() / maxOf(ch, 1)
                val step = rate / 16000.0
                while (nextPos < totalIn + frames) {
                    val fi = (nextPos - totalIn).toInt().coerceIn(0, frames - 1)
                    var sum = 0
                    for (k in 0 until ch) sum += sb.get(fi * ch + k).toInt()
                    val v = (sum / maxOf(ch, 1)).toShort()
                    pend.write(v.toInt() and 0xFF)
                    pend.write((v.toInt() shr 8) and 0xFF)
                    nextPos += step
                }
                totalIn += frames
                flush(false)
            }
            codec.releaseOutputBuffer(oi, false)
            if (info.flags and android.media.MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outDone = true
        } else if (oi == android.media.MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
            val f = codec.outputFormat
            rate = f.getInteger(android.media.MediaFormat.KEY_SAMPLE_RATE)
            ch = f.getInteger(android.media.MediaFormat.KEY_CHANNEL_COUNT)
        }
    }
    flush(true)
    collectWords(rec.finalResult, originMs, out)
    rec.close()
    codec.stop(); codec.release(); ex.release()
    return out
}

/** शब्दों को कैप्शन के टुकड़ों में बाँटना. mode 0 = पूरी लाइन (रुकने पर), 1 = 4 शब्द, 2 = 2 शब्द */
fun chunkWords(words: List<W>, mode: Int): List<W> {
    val res = mutableListOf<W>()
    if (words.isEmpty()) return res
    val per = when (mode) { 1 -> 4; 2 -> 2; else -> 9 }
    var cur = mutableListOf<W>()
    fun emit() {
        if (cur.isEmpty()) return
        res.add(W(cur.joinToString(" ") { it.t }, cur.first().s, cur.last().e))
        cur = mutableListOf()
    }
    for (w in words) {
        if (cur.isNotEmpty() && (cur.size >= per || (mode == 0 && w.s - cur.last().e > 700))) emit()
        cur.add(w)
    }
    emit()
    return res
}


fun srtTime(ms: Long): String {
    val t = maxOf(ms, 0L)
    return String.format("%02d:%02d:%02d,%03d", t / 3600000, (t / 60000) % 60, (t / 1000) % 60, t % 1000)
}

fun buildSrt(list: List<Title>): String {
    val sb = StringBuilder()
    list.sortedBy { it.startMs }.forEachIndexed { i, t ->
        sb.append(i + 1).append("\n")
        sb.append(srtTime(t.startMs)).append(" --> ").append(srtTime(t.startMs + t.durMs)).append("\n")
        sb.append(t.text).append("\n\n")
    }
    return sb.toString()
}

fun saveSrt(ctx: Context, text: String): Boolean = try {
    val name = "CutKaro_" + System.currentTimeMillis() + ".srt"
    if (Build.VERSION.SDK_INT >= 29) {
        val v = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, "application/x-subrip")
            put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/CutKaro")
        }
        val u = ctx.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v)!!
        ctx.contentResolver.openOutputStream(u)!!.use { it.write(text.toByteArray(Charsets.UTF_8)) }
        true
    } else false
} catch (e: Exception) { false }

fun saveFrameJpg(ctx: Context, bmp: Bitmap): Boolean = try {
    val name = "CutKaro_thumb_" + System.currentTimeMillis() + ".jpg"
    if (Build.VERSION.SDK_INT >= 29) {
        val v = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, name)
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/CutKaro")
        }
        val u = ctx.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v)!!
        ctx.contentResolver.openOutputStream(u)!!.use { bmp.compress(Bitmap.CompressFormat.JPEG, 95, it) }
        true
    } else {
        val d = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), "CutKaro")
        d.mkdirs()
        FileOutputStream(File(d, name)).use { bmp.compress(Bitmap.CompressFormat.JPEG, 95, it) }
        true
    }
} catch (e: Exception) { false }


/** आवाज़ वाले हिस्से ढूँढो: clip के मूल समय (ms) में (शुरू, अंत) की सूची. चुप्पी minSilMs से लंबी हो तो काट दी जाती है */
fun speechRanges(ctx: Context, c: Clip, minSilMs: Long): List<Pair<Long, Long>> {
    val ex = android.media.MediaExtractor()
    ex.setDataSource(ctx, c.uri, null)
    var track = -1
    for (i in 0 until ex.trackCount) {
        val m = ex.getTrackFormat(i).getString(android.media.MediaFormat.KEY_MIME) ?: ""
        if (m.startsWith("audio/")) { track = i; break }
    }
    if (track < 0) { ex.release(); return emptyList() }
    ex.selectTrack(track)
    val fmt = ex.getTrackFormat(track)
    var rate = fmt.getInteger(android.media.MediaFormat.KEY_SAMPLE_RATE)
    var ch = fmt.getInteger(android.media.MediaFormat.KEY_CHANNEL_COUNT)
    val codec = android.media.MediaCodec.createDecoderByType(fmt.getString(android.media.MediaFormat.KEY_MIME)!!)
    codec.configure(fmt, null, null, 0)
    codec.start()
    ex.seekTo(c.startMs * 1000, android.media.MediaExtractor.SEEK_TO_CLOSEST_SYNC)
    val endUs = c.endMs * 1000
    val info = android.media.MediaCodec.BufferInfo()
    var inDone = false
    var outDone = false
    var originMs = -1L
    var totalIn = 0L
    var nextPos = 0.0
    val rms = ArrayList<Double>()
    var sumSq = 0.0
    var cnt = 0
    while (!outDone) {
        if (!inDone) {
            val ii = codec.dequeueInputBuffer(10000)
            if (ii >= 0) {
                val ib = codec.getInputBuffer(ii)!!
                val n = ex.readSampleData(ib, 0)
                val t = ex.sampleTime
                if (n < 0 || t > endUs) {
                    codec.queueInputBuffer(ii, 0, 0, 0, android.media.MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                    inDone = true
                } else {
                    codec.queueInputBuffer(ii, 0, n, t, 0)
                    ex.advance()
                }
            }
        }
        val oi = codec.dequeueOutputBuffer(info, 10000)
        if (oi >= 0) {
            if (info.size > 0) {
                if (originMs < 0) originMs = info.presentationTimeUs / 1000
                val ob = codec.getOutputBuffer(oi)!!
                ob.position(info.offset)
                ob.limit(info.offset + info.size)
                val sb = ob.order(java.nio.ByteOrder.nativeOrder()).asShortBuffer()
                val frames = sb.remaining() / maxOf(ch, 1)
                val step = rate / 16000.0
                while (nextPos < totalIn + frames) {
                    val fi = (nextPos - totalIn).toInt().coerceIn(0, frames - 1)
                    var sum = 0
                    for (k in 0 until ch) sum += sb.get(fi * ch + k).toInt()
                    val v = (sum / maxOf(ch, 1)).toDouble()
                    sumSq += v * v
                    cnt++
                    if (cnt >= 320) { rms.add(Math.sqrt(sumSq / cnt)); sumSq = 0.0; cnt = 0 }
                    nextPos += step
                }
                totalIn += frames
            }
            codec.releaseOutputBuffer(oi, false)
            if (info.flags and android.media.MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outDone = true
        } else if (oi == android.media.MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
            val f = codec.outputFormat
            rate = f.getInteger(android.media.MediaFormat.KEY_SAMPLE_RATE)
            ch = f.getInteger(android.media.MediaFormat.KEY_CHANNEL_COUNT)
        }
    }
    codec.stop(); codec.release(); ex.release()
    if (rms.isEmpty()) return emptyList()
    val sorted = rms.sorted()
    val floor = sorted[(sorted.size * 0.2).toInt().coerceIn(0, sorted.size - 1)]
    val loud = sorted[(sorted.size * 0.9).toInt().coerceIn(0, sorted.size - 1)]
    val thr = minOf(maxOf(floor * 2.5, 250.0), maxOf(loud * 0.5, 250.0))
    val base = if (originMs >= 0) originMs else c.startMs
    val winMs = 20L
    val minGap = (minSilMs / winMs).toInt().coerceAtLeast(1)
    val pad = 120L
    val out = mutableListOf<Pair<Long, Long>>()
    var i = 0
    var segStart = -1
    var lastVoiced = -1
    while (i < rms.size) {
        if (rms[i] > thr) {
            if (segStart < 0) segStart = i
            lastVoiced = i
        } else if (segStart >= 0 && i - lastVoiced >= minGap) {
            out.add(Pair(base + segStart * winMs, base + (lastVoiced + 1) * winMs))
            segStart = -1
        }
        i++
    }
    if (segStart >= 0) out.add(Pair(base + segStart * winMs, base + (lastVoiced + 1) * winMs))
    return out
        .map { Pair(maxOf(it.first - pad, c.startMs), minOf(it.second + pad, c.endMs)) }
        .filter { it.second - it.first >= 400 }
}


// ===================== ऑडियो स्टूडियो =====================
class Pcm(val data: ShortArray, val rate: Int, val ch: Int)

/** किसी भी ऑडियो/वीडियो फ़ाइल की आवाज़ को PCM में बदलो (startMs से endMs तक) */
fun decodePcm(ctx: Context, uri: Uri, startMs: Long, endMs: Long): Pcm? {
    val ex = android.media.MediaExtractor()
    ex.setDataSource(ctx, uri, null)
    var track = -1
    for (i in 0 until ex.trackCount) {
        val m = ex.getTrackFormat(i).getString(android.media.MediaFormat.KEY_MIME) ?: ""
        if (m.startsWith("audio/")) { track = i; break }
    }
    if (track < 0) { ex.release(); return null }
    ex.selectTrack(track)
    val fmt = ex.getTrackFormat(track)
    var rate = fmt.getInteger(android.media.MediaFormat.KEY_SAMPLE_RATE)
    var ch = fmt.getInteger(android.media.MediaFormat.KEY_CHANNEL_COUNT)
    val codec = android.media.MediaCodec.createDecoderByType(fmt.getString(android.media.MediaFormat.KEY_MIME)!!)
    codec.configure(fmt, null, null, 0)
    codec.start()
    if (startMs > 0) ex.seekTo(startMs * 1000, android.media.MediaExtractor.SEEK_TO_CLOSEST_SYNC)
    val endUs = if (endMs > 0) endMs * 1000 else Long.MAX_VALUE
    val info = android.media.MediaCodec.BufferInfo()
    val bos = java.io.ByteArrayOutputStream()
    var inDone = false
    var outDone = false
    while (!outDone) {
        if (!inDone) {
            val ii = codec.dequeueInputBuffer(10000)
            if (ii >= 0) {
                val ib = codec.getInputBuffer(ii)!!
                val n = ex.readSampleData(ib, 0)
                val t = ex.sampleTime
                if (n < 0 || t > endUs) {
                    codec.queueInputBuffer(ii, 0, 0, 0, android.media.MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                    inDone = true
                } else {
                    codec.queueInputBuffer(ii, 0, n, t, 0)
                    ex.advance()
                }
            }
        }
        val oi = codec.dequeueOutputBuffer(info, 10000)
        if (oi >= 0) {
            if (info.size > 0) {
                val ob = codec.getOutputBuffer(oi)!!
                ob.position(info.offset)
                ob.limit(info.offset + info.size)
                val tmp = ByteArray(info.size)
                ob.get(tmp)
                bos.write(tmp)
            }
            codec.releaseOutputBuffer(oi, false)
            if (info.flags and android.media.MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outDone = true
        } else if (oi == android.media.MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
            val f = codec.outputFormat
            rate = f.getInteger(android.media.MediaFormat.KEY_SAMPLE_RATE)
            ch = f.getInteger(android.media.MediaFormat.KEY_CHANNEL_COUNT)
        }
    }
    codec.stop(); codec.release(); ex.release()
    val bytes = bos.toByteArray()
    val sh = ShortArray(bytes.size / 2)
    java.nio.ByteBuffer.wrap(bytes).order(java.nio.ByteOrder.nativeOrder()).asShortBuffer().get(sh)
    return Pcm(sh, rate, maxOf(ch, 1))
}

fun wavHeader(dataBytes: Long, rate: Int, ch: Int): ByteArray {
    val h = java.nio.ByteBuffer.allocate(44).order(java.nio.ByteOrder.LITTLE_ENDIAN)
    h.put("RIFF".toByteArray()); h.putInt((36 + dataBytes).toInt()); h.put("WAVE".toByteArray())
    h.put("fmt ".toByteArray()); h.putInt(16); h.putShort(1); h.putShort(ch.toShort())
    h.putInt(rate); h.putInt(rate * ch * 2); h.putShort((ch * 2).toShort()); h.putShort(16)
    h.put("data".toByteArray()); h.putInt(dataBytes.toInt())
    return h.array()
}

fun writeWav(out: File, sh: ShortArray, rate: Int, ch: Int) {
    FileOutputStream(out).use { o ->
        o.write(wavHeader(sh.size * 2L, rate, ch))
        val bb = java.nio.ByteBuffer.allocate(16384).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        var i = 0
        while (i < sh.size) {
            bb.clear()
            val n = minOf(8192, sh.size - i)
            for (k in 0 until n) bb.putShort(sh[i + k])
            o.write(bb.array(), 0, n * 2)
            i += n
        }
    }
}

/** WAV फ़ाइल (हमारी ही बनाई, 44 बाइट header) को पढ़ो */
fun readWav(f: File): Pcm {
    val all = f.readBytes()
    val bb = java.nio.ByteBuffer.wrap(all).order(java.nio.ByteOrder.LITTLE_ENDIAN)
    val ch = bb.getShort(22).toInt()
    val rate = bb.getInt(24)
    val n = (all.size - 44) / 2
    val sh = ShortArray(n)
    bb.position(44)
    bb.asShortBuffer().get(sh)
    return Pcm(sh, rate, maxOf(ch, 1))
}

/** संगीत को तैयार करो: टुकड़ा काटना, फेड-इन/आउट, बोलते समय आवाज़ कम (ducking), आवाज़ बराबर (normalize). लंबाई = video की लंबाई */
fun renderMusic(
    ctx: Context, src: Uri, trimStartMs: Long, trimEndMs: Long, totalMs: Long,
    fadeInMs: Long, fadeOutMs: Long, duck: List<Pair<Long, Long>>?, normalize: Boolean, out: File
): Boolean {
    val pcm = decodePcm(ctx, src, trimStartMs, trimEndMs) ?: return false
    val ch = pcm.ch
    val rate = pcm.rate
    val srcFrames = pcm.data.size / ch
    if (srcFrames <= 0) return false
    val outFrames = (totalMs * rate / 1000).coerceAtLeast(1)
    var scale = 1f
    if (normalize) {
        var peak = 1
        for (v in pcm.data) { val a = Math.abs(v.toInt()); if (a > peak) peak = a }
        scale = minOf(0.89f * 32767f / peak, 4f)
    }
    val fiF = fadeInMs * rate / 1000
    val foF = fadeOutMs * rate / 1000
    val blockMs = 10L
    val blockFrames = (rate * blockMs / 1000).toInt().coerceAtLeast(1)
    var g = 1f
    FileOutputStream(out).use { o ->
        o.write(wavHeader(outFrames * ch * 2, rate, ch))
        val bb = java.nio.ByteBuffer.allocate(blockFrames * ch * 2).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        var f = 0L
        while (f < outFrames) {
            val n = minOf(blockFrames.toLong(), outFrames - f).toInt()
            val tMs = f * 1000 / rate
            var speech = false
            if (duck != null) for (r in duck) if (tMs >= r.first && tMs < r.second) { speech = true; break }
            val target = if (speech) 0.22f else 1f
            g += (target - g) * (if (target < g) 0.35f else 0.06f)
            bb.clear()
            for (k in 0 until n) {
                val fr = f + k
                var gain = g * scale
                if (fiF > 0 && fr < fiF) gain *= fr.toFloat() / fiF
                if (foF > 0 && fr > outFrames - foF) gain *= (outFrames - fr).toFloat() / foF
                val sf = (fr % srcFrames).toInt()
                for (c in 0 until ch) {
                    val v = (pcm.data[sf * ch + c] * gain).toInt().coerceIn(-32768, 32767)
                    bb.putShort(v.toShort())
                }
            }
            o.write(bb.array(), 0, n * ch * 2)
            f += n
        }
    }
    return true
}

/** आवाज़ साफ़ करो: low-rumble हटाओ, शोर कम (noise gate), आवाज़ बराबर */
fun cleanVoice(src: File, dst: File) {
    val p = readWav(src)
    val x = p.data
    val y = ShortArray(x.size)
    val a = 0.969
    var py = 0.0
    var px = 0.0
    for (i in x.indices) {
        val xi = x[i].toDouble()
        val yi = a * (py + xi - px)
        px = xi; py = yi
        y[i] = yi.toInt().coerceIn(-32768, 32767).toShort()
    }
    val win = (p.rate / 50).coerceAtLeast(1)
    val nw = y.size / win
    if (nw > 2) {
        val rms = DoubleArray(nw)
        for (w in 0 until nw) {
            var sq = 0.0
            for (k in 0 until win) { val v = y[w * win + k].toDouble(); sq += v * v }
            rms[w] = Math.sqrt(sq / win)
        }
        val sorted = rms.sorted()
        val floor = sorted[(nw * 0.2).toInt().coerceIn(0, nw - 1)]
        val thr = maxOf(floor * 2.0, 80.0)
        var g = 1.0
        for (w in 0 until nw) {
            val target = if (rms[w] < thr) 0.12 else 1.0
            g += (target - g) * (if (target < g) 0.3 else 0.6)
            for (k in 0 until win) y[w * win + k] = (y[w * win + k] * g).toInt().coerceIn(-32768, 32767).toShort()
        }
    }
    var peak = 1
    for (v in y) { val q = Math.abs(v.toInt()); if (q > peak) peak = q }
    val sc = minOf(0.9 * 32767.0 / peak, 8.0)
    for (i in y.indices) y[i] = (y[i] * sc).toInt().coerceIn(-32768, 32767).toShort()
    writeWav(dst, y, p.rate, p.ch)
}

/** WAV में जहाँ आवाज़ है वे हिस्से (ms) */
fun wavSpeechRanges(f: File): List<Pair<Long, Long>> {
    val p = readWav(f)
    val win = (p.rate / 50).coerceAtLeast(1) * p.ch
    val nw = p.data.size / win
    if (nw < 3) return emptyList()
    val rms = DoubleArray(nw)
    for (w in 0 until nw) {
        var sq = 0.0
        for (k in 0 until win) { val v = p.data[w * win + k].toDouble(); sq += v * v }
        rms[w] = Math.sqrt(sq / win)
    }
    val sorted = rms.sorted()
    val floor = sorted[(nw * 0.2).toInt().coerceIn(0, nw - 1)]
    val thr = maxOf(floor * 2.5, 200.0)
    val out = mutableListOf<Pair<Long, Long>>()
    var st = -1
    var last = -1
    for (w in 0 until nw) {
        if (rms[w] > thr) { if (st < 0) st = w; last = w }
        else if (st >= 0 && w - last > 15) { out.add(Pair(st * 20L - 100, (last + 1) * 20L + 100)); st = -1 }
    }
    if (st >= 0) out.add(Pair(st * 20L - 100, (last + 1) * 20L + 100))
    return out
}

/** waveform के लिए ऊँचाइयाँ (0..1) */
fun wavPeaks(f: File, n: Int): FloatArray {
    val res = FloatArray(n)
    try {
        val p = readWav(f)
        val frames = p.data.size / p.ch
        if (frames <= 0) return res
        val per = maxOf(frames / n, 1)
        for (b in 0 until n) {
            var m = 0
            val st = b * per
            val en = minOf(st + per, frames)
            var i = st
            while (i < en) {
                val a = Math.abs(p.data[i * p.ch].toInt())
                if (a > m) m = a
                i += maxOf(per / 40, 1)
            }
            res[b] = m / 32768f
        }
    } catch (e: Exception) {}
    return res
}

// ---- साउंड इफ़ेक्ट (कोड से बनी आवाज़ें, 22050 Hz mono) ----
val sfxNames = listOf("Whoosh", "Ding", "Pop", "Boom", "Click")
const val SFX_RATE = 22050

fun synthSfx(kind: Int): ShortArray {
    val rnd = java.util.Random(7)
    val dur = when (kind) { 0 -> 0.9; 1 -> 1.0; 2 -> 0.15; 3 -> 1.3; else -> 0.05 }
    val n = (dur * SFX_RATE).toInt()
    val out = ShortArray(n)
    var lp = 0.0
    var ph = 0.0
    for (i in 0 until n) {
        val t = i.toDouble() / SFX_RATE
        val v: Double = when (kind) {
            0 -> {
                val env = Math.sin(Math.PI * t / dur)
                val a = 0.02 + 0.5 * env
                lp += a * ((rnd.nextDouble() * 2 - 1) - lp)
                lp * env * 2.2
            }
            1 -> (Math.sin(2 * Math.PI * 880 * t) + 0.5 * Math.sin(2 * Math.PI * 1760 * t) + 0.25 * Math.sin(2 * Math.PI * 2640 * t)) * Math.exp(-5 * t) * 0.45
            2 -> {
                ph += 2 * Math.PI * (600 - 3000 * t) / SFX_RATE
                Math.sin(ph) * Math.exp(-28 * t) * 0.8
            }
            3 -> {
                ph += 2 * Math.PI * (110 - 55 * t) / SFX_RATE
                lp += 0.05 * ((rnd.nextDouble() * 2 - 1) - lp)
                (Math.sin(ph) * 0.9 + lp * 1.5) * Math.exp(-3.2 * t)
            }
            else -> (rnd.nextDouble() * 2 - 1) * Math.exp(-120 * t) * 0.7
        }
        out[i] = (v * 30000).toInt().coerceIn(-32768, 32767).toShort()
    }
    return out
}

fun renderSfxTrack(list: List<Pair<Int, Long>>, totalMs: Long, out: File) {
    val len = (maxOf(totalMs, (list.maxOfOrNull { it.second } ?: 0L) + 2000) * SFX_RATE / 1000).toInt()
    val mix = IntArray(len)
    val cache = HashMap<Int, ShortArray>()
    for ((kind, at) in list) {
        val snd = cache.getOrPut(kind) { synthSfx(kind) }
        val st = (at * SFX_RATE / 1000).toInt()
        for (i in snd.indices) {
            val j = st + i
            if (j in 0 until len) mix[j] += snd[i].toInt()
        }
    }
    val sh = ShortArray(len) { mix[it].coerceIn(-32768, 32767).toShort() }
    writeWav(out, sh, SFX_RATE, 1)
}

@Composable
fun Wave(pk: FloatArray?, color: Color, modifier: Modifier) {
    androidx.compose.foundation.Canvas(modifier) {
        val p = pk ?: return@Canvas
        if (p.isEmpty()) return@Canvas
        val w = size.width
        val h = size.height
        val step = w / p.size
        for (i in p.indices) {
            val x = i * step + step / 2
            val a = (p[i] * h).coerceAtLeast(1f)
            drawLine(color, androidx.compose.ui.geometry.Offset(x, (h - a) / 2), androidx.compose.ui.geometry.Offset(x, (h + a) / 2), strokeWidth = maxOf(step * 0.7f, 1f))
        }
    }
}

/** आवाज़ में गूंज / reverb: kind 0..3 */
fun addEcho(src: File, dst: File, kind: Int) {
    val p = readWav(src)
    val x = p.data
    val delays: IntArray
    val gains: FloatArray
    when (kind) {
        0 -> { delays = intArrayOf(180); gains = floatArrayOf(0.35f) }
        1 -> { delays = intArrayOf(23, 41, 59, 77); gains = floatArrayOf(0.3f, 0.25f, 0.2f, 0.15f) }
        2 -> { delays = intArrayOf(37, 53, 79, 97, 131, 163); gains = floatArrayOf(0.35f, 0.32f, 0.28f, 0.24f, 0.2f, 0.16f) }
        else -> { delays = intArrayOf(300, 600, 900); gains = floatArrayOf(0.5f, 0.35f, 0.22f) }
    }
    val tail = if (kind == 3) p.rate * 2 else p.rate / 2
    val n = x.size + tail
    val y = FloatArray(n)
    for (i in x.indices) y[i] += x[i].toFloat()
    for (d in delays.indices) {
        val off = delays[d] * p.rate / 1000
        val g = gains[d]
        for (i in x.indices) { val j = i + off; if (j < n) y[j] += x[i] * g }
        if (kind == 2) for (i in x.indices) { val j = i + off * 2; if (j < n) y[j] += x[i] * g * g }
    }
    var peak = 1f
    for (v in y) { val a = Math.abs(v); if (a > peak) peak = a }
    val sc = minOf(0.9f * 32767f / peak, 1.5f)
    val out = ShortArray(n) { (y[it] * sc).toInt().coerceIn(-32768, 32767).toShort() }
    writeWav(dst, out, p.rate, p.ch)
}

/** TTS की बनाई WAV को सुरक्षित तरीके से पढ़ो (header की लंबाई अलग हो सकती है) */
fun readWavAny(f: File): Pcm? {
    val all = f.readBytes()
    if (all.size < 44) return null
    val bb = java.nio.ByteBuffer.wrap(all).order(java.nio.ByteOrder.LITTLE_ENDIAN)
    var pos = 12
    var ch = 1
    var rate = 22050
    var bits = 16
    while (pos + 8 <= all.size) {
        val id = String(all, pos, 4)
        var sz = bb.getInt(pos + 4)
        if (id == "fmt ") {
            ch = bb.getShort(pos + 10).toInt()
            rate = bb.getInt(pos + 12)
            bits = bb.getShort(pos + 22).toInt()
        } else if (id == "data") {
            if (sz <= 0 || pos + 8 + sz > all.size) sz = all.size - pos - 8
            if (bits != 16) return null
            val n = sz / 2
            val sh = ShortArray(n)
            bb.position(pos + 8)
            bb.asShortBuffer().get(sh)
            return Pcm(sh, rate, maxOf(ch, 1))
        }
        pos += 8 + sz + (sz and 1)
    }
    return null
}


// ===================== भाषा (हिंदी / English) =====================
var appEnglish by mutableStateOf(false)

val enDict: List<Pair<String, String>> = listOf(
    Pair("बनने के बाद video Movies/CutKaro में मिलेगा और आवाज़ आएगी।", "After export, the video will be in Movies/CutKaro."),
    Pair("हो गया! Movies/CutKaro में सेव है", "Done! Saved in Movies/CutKaro"),
    Pair("पीली लाइन को clip के बीच में रखो", "Put the yellow line inside the clip"),
    Pair("फेड (काले में धीरे से आना-जाना)", "Fade (soft in/out of black)"),
    Pair("पहले आवाज़ की रिकॉर्डिंग रोको", "Stop voice recording first"),
    Pair("रंग / Look (Export में लगेगा)", "Color / Look (applies in Export)"),
    Pair("चुने clip की आवाज़ चालू करो", "Unmute selected clip"),
    Pair("चुप्पी हटाओ (Auto Jump-cut)", "Remove silence (Auto Jump-cut)"),
    Pair("चुने clip की आवाज़ बंद करो", "Mute selected clip"),
    Pair("क्लिप: आवाज़, ज़ूम, घुमाना", "Clip: volume, zoom, rotate"),
    Pair("पहले 🎙 आवाज़ रिकॉर्ड करो", "First record a 🎙 voice"),
    Pair("टुकड़े बचे, चुप्पी कट गई", "pieces left, silence cut"),
    Pair("सबका स्टाइल एक साथ बदलो", "Change style of all"),
    Pair("फेड-आउट (धीरे से खत्म)", "Fade-out (soft end)"),
    Pair("हर लाइन कितनी देर दिखे", "How long each line shows"),
    Pair("लाइव: बोलते-बोलते लिखो", "Live: type while speaking"),
    Pair("टाइटल / कैप्शन की सूची", "Titles / captions list"),
    Pair("जो बुलवाना है वो लिखो", "Type what to speak"),
    Pair("पीली लाइन से शुरू करो", "Start from yellow line"),
    Pair("कितनी लंबी चुप्पी कटे", "How long a silence to cut"),
    Pair("फेड-इन (धीरे से शुरू)", "Fade-in (soft start)"),
    Pair("अभी कोई संगीत नहीं है", "No music yet"),
    Pair("संगीत तैयार हो रहा है", "Preparing music"),
    Pair("आवाज़ साफ़ हो रही है", "Cleaning voice"),
    Pair("किससे कैप्शन बनाएँ", "Captions from"),
    Pair("पहले कोई clip चुनो", "Select a clip first"),
    Pair("को सब्सक्राइब करें", "- Subscribe"),
    Pair("आवाज़ नहीं बन पाई", "Could not make voice"),
    Pair("परत (कौन ऊपर रहे)", "Layer (who stays on top)"),
    Pair("आख़िर में फेड-आउट", "Fade-out at end"),
    Pair("पहले वीडियो जोड़ो", "Add a video first"),
    Pair("कोई टाइटल नहीं है", "No titles"),
    Pair("सेव नहीं हो पाया", "Could not save"),
    Pair("गूंज / Echo लगाओ", "Add Echo / Reverb"),
    Pair("Export चल रहा है", "Exporting"),
    Pair("पहले संगीत जोड़ो", "Add music first"),
    Pair("बोलकर आवाज़ बनाओ", "Make voice by speaking"),
    Pair("वीडियो के अंत तक", "Till end of video"),
    Pair("साइज़ / फ़ॉर्मेट", "Size / Format"),
    Pair("सेकंड से ज़्यादा", "sec or more"),
    Pair("एक बटन में तैयार", "Ready in one tap"),
    Pair("इस clip की आवाज़", "This clip's volume"),
    Pair("शुरू में फेड-इन", "Fade-in at start"),
    Pair("2-2 शब्द (तेज़)", "2-2 words (fast)"),
    Pair("यहाँ टाइटल लिखो", "Type title here"),
    Pair("आवाज़ बन रही है", "Making voice"),
    Pair("संगीत तैयार करो", "Prepare music"),
    Pair("सारे टाइटल हटाओ", "Remove all titles"),
    Pair("आवाज़ बराबर करो", "Normalize volume"),
    Pair("सब्सक्राइब करें", "Subscribe"),
    Pair("भाषा / Language", "Language"),
    Pair("गूंज लग रही है", "Applying echo"),
    Pair("आवाज़ साफ़ करो", "Clean voice"),
    Pair("सबटाइटल एक साथ", "Bulk subtitles"),
    Pair("ऑडियो स्टूडियो", "Audio Studio"),
    Pair("क्या जोड़ना है", "What to add"),
    Pair("कितनी देर दिखे", "How long shown"),
    Pair("इमोजी / स्टिकर", "Emoji / Sticker"),
    Pair("वीडियो के नीचे", "under video"),
    Pair("संगीत की आवाज़", "Music volume"),
    Pair("आवाज़ की तेज़ी", "Voice volume"),
    Pair("चुना हुआ clip", "Selected clip"),
    Pair("वीडियो का नाम", "Video name"),
    Pair("सारे clips से", "From all clips"),
    Pair("संगीत / आवाज़", "Music / Voice"),
    Pair("साउंड इफ़ेक्ट", "Sound effects"),
    Pair("उलटा (mirror)", "Mirror"),
    Pair("पूरे video पर", "Whole video"),
    Pair("वीडियो के ऊपर", "over video"),
    Pair("आवाज़ जुड़ गई", "Voice added"),
    Pair("बोलने की गति", "Speaking speed"),
    Pair("बड़ी हेडलाइन", "Big headline"),
    Pair("वीडियो जोड़ो", "Add video"),
    Pair("ब्लैक-व्हाइट", "Black & white"),
    Pair("रिकॉर्ड शुरू", "Start recording"),
    Pair("चुनी clip से", "From selected clip"),
    Pair("गूंज वापस लो", "Undo echo"),
    Pair("रिकॉर्ड रोको", "Stop recording"),
    Pair("संगीत सुधारो", "Improve music"),
    Pair("पीछे का हटाओ", "Trim end"),
    Pair("चुप्पी हटाओ", "Remove silence"),
    Pair("कॉन्ट्रास्ट", "Contrast"),
    Pair("संगीत/आवाज़", "Music/Voice"),
    Pair("Auto कैप्शन", "Auto Caption"),
    Pair("चैनल का नाम", "Channel name"),
    Pair("कैप्शन बनाओ", "Make captions"),
    Pair("समय से लगाओ", "Place by time"),
    Pair("टाइटल जोड़ो", "Add title"),
    Pair("फोटो / लोगो", "Photo / Logo"),
    Pair("संगीत जोड़ो", "Add music"),
    Pair("आगे का हटाओ", "Trim start"),
    Pair("सुन रहा हूँ", "Listening"),
    Pair("वीडियो बनाओ", "Make video"),
    Pair("पतली आवाज़", "Thin voice"),
    Pair("हल्की गूंज", "Light echo"),
    Pair("आवाज़/ज़ूम", "Volume/Zoom"),
    Pair("सारा video", "Whole video"),
    Pair("इमोजी बड़ा", "Big emoji"),
    Pair("कैसे दिखें", "How to show"),
    Pair("भारी आवाज़", "Deep voice"),
    Pair("उलटा: चालू", "Mirror: ON"),
    Pair("बोलना शुरू", "Start speaking"),
    Pair("आवाज़ चालू", "Unmute"),
    Pair("मेरी आवाज़", "My voice"),
    Pair("अपनी आवाज़", "Your voice"),
    Pair("आवाज़ बदलो", "Change voice"),
    Pair("यहाँ जोड़ो", "Add here"),
    Pair("बैकग्राउंड", "Background"),
    Pair("बहुत तेज़", "Very fast"),
    Pair("गहरी गूंज", "Deep echo"),
    Pair("यहाँ लिखो", "Write here"),
    Pair("फोटो/लोगो", "Photo/Logo"),
    Pair("बहुत पतली", "Very thin"),
    Pair("लोअर थर्ड", "Lower third"),
    Pair("लिखो→बोलो", "Text→Voice"),
    Pair("बहुत भारी", "Very deep"),
    Pair("पूरी लाइन", "Full line"),
    Pair("▲ ऊपर लाओ", "▲ Bring up"),
    Pair("बाएँ-दाएँ", "Left-Right"),
    Pair("दो टुकड़े", "Split"),
    Pair("पीछे भेजो", "Send back"),
    Pair("आवाज़ बंद", "Mute"),
    Pair("वॉटरमार्क", "Watermark"),
    Pair("प्रोसेस्ड", "processed"),
    Pair("बन रहा है", "processing"),
    Pair("चल रहा है", "running"),
    Pair("कई लाइनें", "many lines"),
    Pair("लाइक करें", "Like"),
    Pair("पीली लाइन", "yellow line"),
    Pair("ऊपर-नीचे", "Up-Down"),
    Pair("स्टूडियो", "Studio"),
    Pair("साउंड FX", "Sound FX"),
    Pair("गर्म रंग", "Warm"),
    Pair("आगे भेजो", "Send forward"),
    Pair("4-4 शब्द", "4-4 words"),
    Pair("तैयार है", "is ready"),
    Pair("जुड़ गया", "added"),
    Pair("चुना हुआ", "Selected"),
    Pair("चुनी हुई", "Selected"),
    Pair("प्रीसेट", "Preset"),
    Pair("टेक्स्ट", "Text"),
    Pair("इफ़ेक्ट", "Effects"),
    Pair("आउटलाइन", "Outline"),
    Pair("सामान्य", "Normal"),
    Pair("सबटाइटल", "Subtitle"),
    Pair("बीच में", "Middle"),
    Pair("संगीत ✓", "music ✓"),
    Pair("चमकीला", "Bright"),
    Pair("ठीक है", "OK"),
    Pair("सुनहरा", "Golden"),
    Pair("स्टाइल", "Style"),
    Pair("चिपमंक", "Chipmunk"),
    Pair("थंबनेल", "Thumbnail"),
    Pair("साफ़ ✅", "cleaned ✅"),
    Pair("संगीत:", "Music:"),
    Pair("गड़बड़", "Error"),
    Pair("साइज़:", "Size:"),
    Pair("कैप्शन", "Caption"),
    Pair("वीडियो", "Video"),
    Pair("सेटिंग", "Settings"),
    Pair("स्पीड", "Speed"),
    Pair("साइज़", "Size"),
    Pair("ओवरले", "Overlay"),
    Pair("व्हूश", "Whoosh"),
    Pair("ऑडियो", "Audio"),
    Pair("क्लिक", "Click"),
    Pair("सफ़ेद", "White"),
    Pair("टाइटल", "Title"),
    Pair("जोड़ो", "Add"),
    Pair("हिंदी", "Hindi"),
    Pair("सेकंड", "sec"),
    Pair("आवाज़", "Voice"),
    Pair("चौकोर", "Square"),
    Pair("घुमाओ", "Rotate"),
    Pair("सेकंड", "sec"),
    Pair("टाइटल", "Title"),
    Pair("संगीत", "Music"),
    Pair("पीला", "Yellow"),
    Pair("रद्द", "Cancel"),
    Pair("डिंग", "Ding"),
    Pair("कटाई", "Cut"),
    Pair("भाषा", "Language"),
    Pair("धीमी", "Slow"),
    Pair("एडिट", "Edit"),
    Pair("लगाओ", "Apply"),
    Pair("सूची", "List"),
    Pair("नीचे", "Bottom"),
    Pair("तेज़", "Fast"),
    Pair("शुरू", "Start"),
    Pair("हटाओ", "Remove"),
    Pair("रोको", "Stop"),
    Pair("कॉपी", "Copy"),
    Pair("रुको", "Wait"),
    Pair("शब्द", "words"),
    Pair("कमरा", "Room"),
    Pair("उलटा", "Mirror"),
    Pair("बनाओ", "Make"),
    Pair("गूंज", "Echo"),
    Pair("मॉडल", "model"),
    Pair("फोटो", "Photo"),
    Pair("रंग:", "Color:"),
    Pair("लाल", "Red"),
    Pair("फेड", "Fade"),
    Pair("बूम", "Boom"),
    Pair("बंद", "Off"),
    Pair("मूल", "Original"),
    Pair("पॉप", "Pop"),
    Pair("जगह", "Position"),
    Pair("अंत", "End"),
    Pair("रंग", "Color"),
    Pair("ऊपर", "Top"),
    Pair("परत", "Layer"),
    Pair("अभी", "now")
)

fun tr(s: String): String {
    if (!appEnglish) return s
    var o = s
    for ((a, b) in enDict) if (o.contains(a)) o = o.replace(a, b)
    return o
}

/** हर Text यहीं से गुज़रता है — English चालू हो तो अपने आप अनुवाद */
@Composable
fun Text(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    fontSize: androidx.compose.ui.unit.TextUnit = androidx.compose.ui.unit.TextUnit.Unspecified,
    fontStyle: androidx.compose.ui.text.font.FontStyle? = null,
    fontWeight: androidx.compose.ui.text.font.FontWeight? = null,
    fontFamily: androidx.compose.ui.text.font.FontFamily? = null,
    letterSpacing: androidx.compose.ui.unit.TextUnit = androidx.compose.ui.unit.TextUnit.Unspecified,
    textDecoration: androidx.compose.ui.text.style.TextDecoration? = null,
    textAlign: androidx.compose.ui.text.style.TextAlign? = null,
    lineHeight: androidx.compose.ui.unit.TextUnit = androidx.compose.ui.unit.TextUnit.Unspecified,
    overflow: androidx.compose.ui.text.style.TextOverflow = androidx.compose.ui.text.style.TextOverflow.Clip,
    softWrap: Boolean = true,
    maxLines: Int = Int.MAX_VALUE,
    minLines: Int = 1,
    onTextLayout: (androidx.compose.ui.text.TextLayoutResult) -> Unit = {},
    style: androidx.compose.ui.text.TextStyle = androidx.compose.material3.LocalTextStyle.current
) {
    androidx.compose.material3.Text(
        tr(text), modifier, color, fontSize, fontStyle, fontWeight, fontFamily, letterSpacing,
        textDecoration, textAlign, lineHeight, overflow, softWrap, maxLines, minLines, onTextLayout, style
    )
}

// ===================== बैकग्राउंड =====================
class BgPreset(val name: String, val c1: Int, val c2: Int)
val bgPresets = listOf(
    BgPreset("Black", 0xFF000000.toInt(), 0xFF000000.toInt()),
    BgPreset("White", 0xFFFFFFFF.toInt(), 0xFFFFFFFF.toInt()),
    BgPreset("Green", 0xFF00B140.toInt(), 0xFF00B140.toInt()),
    BgPreset("Blue", 0xFF1565C0.toInt(), 0xFF1565C0.toInt()),
    BgPreset("Red", 0xFFC62828.toInt(), 0xFFC62828.toInt()),
    BgPreset("Yellow", 0xFFFDD835.toInt(), 0xFFFDD835.toInt()),
    BgPreset("Saffron", 0xFFFF6F00.toInt(), 0xFFFF6F00.toInt()),
    BgPreset("Grey", 0xFF455A64.toInt(), 0xFF455A64.toInt()),
    BgPreset("Sunset", 0xFFFF5F6D.toInt(), 0xFFFFC371.toInt()),
    BgPreset("Ocean", 0xFF2193B0.toInt(), 0xFF6DD5ED.toInt()),
    BgPreset("Purple", 0xFF8E2DE2.toInt(), 0xFF4A00E0.toInt()),
    BgPreset("Neon", 0xFFFF00CC.toInt(), 0xFF333399.toInt()),
    BgPreset("Night", 0xFF0F2027.toInt(), 0xFF2C5364.toInt()),
    BgPreset("Forest", 0xFF134E5E.toInt(), 0xFF71B280.toInt()),
    BgPreset("Gold", 0xFFF7971E.toInt(), 0xFFFFD200.toInt()),
    BgPreset("Pink", 0xFFEE9CA7.toInt(), 0xFFFFDDE1.toInt())
)
val resOpts = listOf("Original (as is)", "480p", "720p HD", "1080p Full HD", "1440p 2K", "2160p 4K")
val resVals = listOf(0, 480, 720, 1080, 1440, 2160)

/** video की जगह (hole) frame के अंदर: [l,t,r,b] */
fun holeRect(w: Float, h: Float, srcAspect: Float, fitMode: Boolean, z: Float): FloatArray {
    var fw = w
    var fh = h
    if (fitMode) {
        val ao = w / h
        if (srcAspect > ao) { fw = w; fh = w / srcAspect } else { fh = h; fw = h * srcAspect }
    }
    val k = minOf(z, 1f)
    val hw = fw * k
    val hh = fh * k
    return floatArrayOf((w - hw) / 2f, (h - hh) / 2f, (w + hw) / 2f, (h + hh) / 2f)
}

/** video के पीछे का background: video वाली जगह खाली (पारदर्शी), बाक़ी हिस्से में रंग/फोटो */
class BgOverlay(
    private val c1: Int, private val c2: Int, private val img: Bitmap?,
    private val srcAspect: Float, private val fitMode: Boolean,
    private val ranges: List<Triple<Long, Long, Float>>
) : BitmapOverlay() {
    private var w = 1280
    private var h = 720
    private var lastZ = -1f
    private var lastBmp: Bitmap? = null

    override fun configure(videoSize: Size) {
        w = videoSize.width.coerceAtLeast(2)
        h = videoSize.height.coerceAtLeast(2)
        lastZ = -1f
        lastBmp = null
    }

    override fun getBitmap(presentationTimeUs: Long): Bitmap {
        val ms = presentationTimeUs / 1000
        val z = ranges.firstOrNull { ms >= it.first && ms < it.second }?.third ?: 1f
        val zk = minOf(z, 1f)
        val old = lastBmp
        if (old != null && zk == lastZ) return old
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val cv = Canvas(bmp)
        val pt = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        if (img != null) {
            val ia = img.width.toFloat() / img.height
            val fa = w.toFloat() / h
            val src = if (ia > fa) {
                val nw = (img.height * fa).toInt()
                android.graphics.Rect((img.width - nw) / 2, 0, (img.width + nw) / 2, img.height)
            } else {
                val nh = (img.width / fa).toInt()
                android.graphics.Rect(0, (img.height - nh) / 2, img.width, (img.height + nh) / 2)
            }
            cv.drawBitmap(img, src, android.graphics.Rect(0, 0, w, h), pt)
        } else {
            if (c1 != c2) pt.shader = android.graphics.LinearGradient(0f, 0f, 0f, h.toFloat(), c1, c2, android.graphics.Shader.TileMode.CLAMP)
            else pt.color = c1
            cv.drawRect(0f, 0f, w.toFloat(), h.toFloat(), pt)
        }
        val hr = holeRect(w.toFloat(), h.toFloat(), srcAspect, fitMode, zk)
        val clr = Paint()
        clr.xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.CLEAR)
        cv.drawRect(hr[0], hr[1], hr[2], hr[3], clr)
        lastZ = zk
        lastBmp = bmp
        return bmp
    }
}

/** video की छोटी side (px) और portrait है या नहीं */
fun videoSide(ctx: Context, uri: Uri): Pair<Int, Boolean> = try {
    val r = MediaMetadataRetriever()
    r.setDataSource(ctx, uri)
    var w = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toInt() ?: 0
    var h = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toInt() ?: 0
    val rot = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
    r.release()
    if (rot == 90 || rot == 270) { val t = w; w = h; h = t }
    Pair(minOf(w, h), h > w)
} catch (e: Exception) { Pair(0, false) }

// ===================== ग्रीन स्क्रीन (Chroma key) =====================
private const val CHROMA_VS = """
attribute vec4 aFramePosition;
varying vec2 vTexSamplingCoord;
void main() {
  gl_Position = aFramePosition;
  vTexSamplingCoord = aFramePosition.xy * 0.5 + 0.5;
}
"""

private const val CHROMA_FS = """
precision mediump float;
uniform sampler2D uTexSampler;
varying vec2 vTexSamplingCoord;
uniform vec3 uKey;
uniform float uSim;
uniform float uSmooth;
uniform vec3 uBgTop;
uniform vec3 uBgBot;
vec2 cbcr(vec3 c) {
  return vec2(-0.169 * c.r - 0.331 * c.g + 0.5 * c.b, 0.5 * c.r - 0.419 * c.g - 0.081 * c.b);
}
void main() {
  vec4 c = texture2D(uTexSampler, vTexSamplingCoord);
  float d = distance(cbcr(c.rgb), cbcr(uKey));
  float a = smoothstep(uSim, uSim + uSmooth, d);
  vec3 col = c.rgb;
  if (uKey.g > uKey.b) { col.g = min(col.g, max(col.r, col.b) + 0.02); }
  else { col.b = min(col.b, max(col.r, col.g) + 0.02); }
  vec3 bg = mix(uBgBot, uBgTop, vTexSamplingCoord.y);
  gl_FragColor = vec4(mix(bg, col, a), 1.0);
}
"""

@androidx.annotation.OptIn(UnstableApi::class)
class ChromaKeyEffect(
    private val key: FloatArray, private val sim: Float, private val smooth: Float,
    private val top: FloatArray, private val bot: FloatArray
) : GlEffect {
    override fun toGlShaderProgram(context: Context, useHdr: Boolean): GlShaderProgram =
        ChromaShader(useHdr, key, sim, smooth, top, bot)
}

@androidx.annotation.OptIn(UnstableApi::class)
class ChromaShader(
    useHdr: Boolean, private val key: FloatArray, private val sim: Float, private val smooth: Float,
    private val top: FloatArray, private val bot: FloatArray
) : BaseGlShaderProgram(useHdr, 1) {
    private val prog: GlProgram = try {
        GlProgram(CHROMA_VS, CHROMA_FS)
    } catch (e: Exception) {
        throw VideoFrameProcessingException(e)
    }

    init {
        try {
            prog.setBufferAttribute("aFramePosition", GlUtil.getNormalizedCoordinateBounds(), GlUtil.HOMOGENEOUS_COORDINATE_VECTOR_SIZE)
        } catch (e: Exception) {
            throw VideoFrameProcessingException(e)
        }
    }

    override fun configure(inputWidth: Int, inputHeight: Int): Size = Size(inputWidth, inputHeight)

    override fun drawFrame(inputTexId: Int, presentationTimeUs: Long) {
        try {
            prog.use()
            prog.setSamplerTexIdUniform("uTexSampler", inputTexId, 0)
            prog.setFloatsUniform("uKey", key)
            prog.setFloatUniform("uSim", sim)
            prog.setFloatUniform("uSmooth", smooth)
            prog.setFloatsUniform("uBgTop", top)
            prog.setFloatsUniform("uBgBot", bot)
            prog.bindAttributesAndUniforms()
            android.opengl.GLES20.glDrawArrays(android.opengl.GLES20.GL_TRIANGLE_STRIP, 0, 4)
        } catch (e: Exception) {
            throw VideoFrameProcessingException(e)
        }
    }

    override fun release() {
        super.release()
        try { prog.delete() } catch (_: Exception) {}
    }
}

/** बहुत बड़े Editor को कई छोटे हिस्सों में बाँटने के लिए (JVM का 64KB method सीमा पार न हो)। */
@Composable
fun Part(content: @Composable () -> Unit) {
    content()
}

class Saved(
    val clips: List<Clip>, val titles: List<Title>, val pics: List<Pic>, val music: Uri?, val musicName: String,
    val vol: Float, val fmt: Int, val look: Int, val pips: List<PipState> = listOf()
)

fun stateJson(
    clips: List<Clip>, titles: List<Title>, pics: List<Pic>,
    music: Uri?, musicName: String, vol: Float, fmt: Int, look: Int, pips: List<PipState> = listOf()
): String {
    try {
        val o = JSONObject()
        val ca = JSONArray()
        clips.forEach {
            ca.put(JSONObject().put("u", it.uri.toString()).put("n", it.name).put("d", it.durMs)
                .put("s", it.startMs).put("e", it.endMs).put("m", it.mute).put("v", it.speed.toDouble()).put("g", it.vol.toDouble()).put("z", it.zoom.toDouble()).put("r", it.rot).put("f", it.flip).put("mk", it.mask).put("lk", it.look).put("lq", it.lookK.toDouble()))
        }
        val ta = JSONArray()
        titles.forEach {
            ta.put(JSONObject().put("t", it.text).put("s", it.startMs).put("d", it.durMs).put("y", it.style).put("px", it.px.toDouble()).put("py", it.py.toDouble()))
        }
        val pa = JSONArray()
        pics.forEach {
            pa.put(JSONObject().put("u", it.uri.toString()).put("n", it.name).put("s", it.startMs).put("d", it.durMs)
                .put("x", it.x.toDouble()).put("y", it.y.toDouble()).put("z", it.size.toDouble()).put("te", it.toEnd))
        }
        o.put("clips", ca).put("titles", ta).put("pics", pa).put("music", music?.toString() ?: "")
            .put("musicName", musicName).put("vol", vol.toDouble()).put("fmt", fmt).put("look", look).put("pips", pipsToJson(pips))
        return o.toString()
    } catch (e: Exception) { return "" }
}

fun saveState(
    ctx: Context, clips: List<Clip>, titles: List<Title>, pics: List<Pic>,
    music: Uri?, musicName: String, vol: Float, fmt: Int, look: Int, pips: List<PipState> = listOf()
) {
    val j = stateJson(clips, titles, pics, music, musicName, vol, fmt, look, pips)
    if (j.isNotEmpty()) ctx.getSharedPreferences("cutkaro", Context.MODE_PRIVATE).edit().putString("auto", j).apply()
}

fun projDir(ctx: Context): File = File(ctx.filesDir, "projects").also { it.mkdirs() }
fun projFile(ctx: Context, name: String): File =
    File(projDir(ctx), name.trim().replace(Regex("[^\\p{L}\\p{M}\\p{N} _-]"), "_").take(40).ifBlank { "Project" } + ".json")
fun listProjects(ctx: Context): List<File> =
    (projDir(ctx).listFiles { f -> f.name.endsWith(".json") } ?: arrayOf()).sortedByDescending { it.lastModified() }

fun canOpen(ctx: Context, u: Uri): Boolean = try {
    ctx.contentResolver.openInputStream(u)?.close(); true
} catch (e: Exception) { false }

fun loadState(ctx: Context): Saved? =
    parseState(ctx, ctx.getSharedPreferences("cutkaro", Context.MODE_PRIVATE).getString("auto", null))

fun parseState(ctx: Context, txt: String?): Saved? = try {
    if (txt == null) null else {
        val o = JSONObject(txt)
        val ca = o.getJSONArray("clips")
        val clips = mutableListOf<Clip>()
        for (i in 0 until ca.length()) {
            val c = ca.getJSONObject(i)
            val u = Uri.parse(c.getString("u"))
            if (canOpen(ctx, u)) clips.add(Clip(u, c.getString("n"), c.getLong("d"), c.getLong("s"), c.getLong("e"), c.getBoolean("m"), c.optDouble("v", 1.0).toFloat(), c.optDouble("g", 1.0).toFloat(), c.optDouble("z", 1.0).toFloat(), c.optInt("r", 0), c.optBoolean("f", false), c.optInt("mk", 0), false, c.optInt("lk", 0), c.optDouble("lq", 1.0).toFloat()))
        }
        val ta = o.getJSONArray("titles")
        val titles = mutableListOf<Title>()
        for (i in 0 until ta.length()) {
            val t = ta.getJSONObject(i)
            titles.add(Title(t.getString("t"), t.getLong("s"), t.getLong("d"), t.getInt("y").coerceIn(0, styles.size - 1),
                t.optDouble("px", -2.0).toFloat(), t.optDouble("py", -2.0).toFloat()))
        }
        val pics = mutableListOf<Pic>()
        val pa = o.optJSONArray("pics")
        if (pa != null) for (i in 0 until pa.length()) {
            val p = pa.getJSONObject(i)
            val u = Uri.parse(p.getString("u"))
            if (canOpen(ctx, u)) pics.add(
                Pic(u, p.getString("n"), p.getLong("s"), p.getLong("d"),
                    p.getDouble("x").toFloat(), p.getDouble("y").toFloat(), p.getDouble("z").toFloat(), toEnd = p.optBoolean("te", false))
            )
        }
        val ms = o.optString("music", "")
        val mu = if (ms.isNotEmpty()) Uri.parse(ms).takeIf { canOpen(ctx, it) } else null
        Saved(clips, titles, pics, mu, if (mu != null) o.optString("musicName", "") else "",
            o.optDouble("vol", 0.5).toFloat(), o.optInt("fmt", 0), o.optInt("look", 0), pipsFromJson(ctx, o.optJSONArray("pips")))
    }
} catch (e: Exception) { null }

fun keepAccess(ctx: Context, u: Uri) {
    try { ctx.contentResolver.takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (e: Exception) { }
}

class MainActivity : ComponentActivity() {
    private var tts: TextToSpeech? = null
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val oldH = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { th, ex ->
            try { File(filesDir, "last_crash.txt").writeText(android.util.Log.getStackTraceString(ex)) } catch (_: Throwable) {}
            oldH?.uncaughtException(th, ex)
        }
        tts = TextToSpeech(this) { st -> if (st == TextToSpeech.SUCCESS) tts?.language = Locale("hi", "IN") }
        setContent { MaterialTheme(colorScheme = darkColorScheme()) { Surface(Modifier.fillMaxSize()) { Editor { speak(it) } } } }
    }
    private fun speak(t: String) { tts?.speak(t, TextToSpeech.QUEUE_FLUSH, null, "done") }
    override fun onDestroy() { tts?.shutdown(); super.onDestroy() }
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        // phone is low on memory: free the picture cache first so the app is not killed
        if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) thumbCache.evictAll()
    }
    override fun onLowMemory() { thumbCache.evictAll(); super.onLowMemory() }
}

private const val DP_PER_SEC = 30f

@Composable
fun ChipRow(options: List<String>, selected: Int, onSel: (Int) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        options.forEachIndexed { i, s ->
            if (i == selected) Button(onClick = { onSel(i) }) { Text(s, fontSize = 12.sp) }
            else OutlinedButton(onClick = { onSel(i) }) { Text(s, fontSize = 12.sp) }
        }
    }
}

@Composable
fun ToolBtn(icon: String, label: String, on: Boolean, onClick: () -> Unit) {
    Column(
        Modifier.clip(RoundedCornerShape(10.dp))
            .background(if (on) Color(0xFF3F3A6B) else Color.Transparent)
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(icon, fontSize = 20.sp)
        Text(label, fontSize = 11.sp, maxLines = 1)
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun Editor(speak: (String) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val dpx = density.density
    var tlZoom by remember { mutableFloatStateOf(1f) }
    val dpSecS = rememberUpdatedState(DP_PER_SEC * tlZoom)
    val pxPerMs = density.density * dpSecS.value / 1000f

    val saved = remember { loadState(ctx) }
    var clips by remember { mutableStateOf(saved?.clips ?: listOf()) }
    val clipsNow by rememberUpdatedState(clips)
    var titles by remember { mutableStateOf(saved?.titles ?: listOf()) }
    var pics by remember { mutableStateOf(saved?.pics ?: listOf()) }
    var picSel by remember { mutableIntStateOf(if (saved?.pics?.isNotEmpty() == true) 0 else -1) }
    var status by remember { mutableStateOf("") }
    var exporting by remember { mutableStateOf(false) }
    var exportOpen by remember { mutableStateOf(false) }
    var exportName by remember { mutableStateOf("") }
    val trHolder = remember { arrayOfNulls<Transformer>(1) }
    var doneDlg by remember { mutableStateOf(false) }
    var pipReport by remember { mutableStateOf("") }
    var expStart by remember { mutableStateOf(0L) }
    var expNow by remember { mutableStateOf(0L) }
    LaunchedEffect(exporting) {
        while (exporting) { expNow = System.currentTimeMillis(); delay(500) }
    }
    val errHolder = remember { arrayOfNulls<String>(1) }
    var crashTxt by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        try {
            val cf = File(ctx.filesDir, "last_crash.txt")
            if (cf.exists()) { crashTxt = cf.readText().take(3500); cf.delete() }
            else if (Build.VERSION.SDK_INT >= 30) {
                // Android keeps a note of WHY the app was closed last time (low memory, native crash...). Show it on screen.
                val am = ctx.getSystemService(android.app.ActivityManager::class.java)
                val last = am.getHistoricalProcessExitReasons(ctx.packageName, 0, 5)
                val sp = ctx.getSharedPreferences("cutkaro_prefs", Context.MODE_PRIVATE)
                val seen = sp.getLong("lastExitTs", 0L)
                val bad = setOf(2, 3, 4, 5, 6, 7, 9)   // signaled, low memory, crash, native crash, ANR, init failure, too many resources
                val r = last.firstOrNull { it.timestamp > seen && it.reason in bad }
                if (last.isNotEmpty()) sp.edit().putLong("lastExitTs", last.maxOf { it.timestamp }).apply()
                if (r != null) {
                    val name = when (r.reason) { 3 -> "LOW MEMORY (phone ran out of memory)"; 5 -> "NATIVE CRASH (inside the video/audio engine)"; 4 -> "APP CRASH"; 6 -> "NOT RESPONDING (ANR)"; 9 -> "TOO MANY RESOURCES"; 2 -> "KILLED BY SYSTEM"; else -> "START FAILED" }
                    crashTxt = "Last time the app was closed by Android.\nReason: $name\n${r.description ?: ""}\nMemory used then: ${r.pss / 1024} MB\n\nPlease send a screenshot of this to Claude."
                }
            }
        } catch (_: Throwable) {}
    }
    var progress by remember { mutableFloatStateOf(0f) }
    var playing by remember { mutableStateOf(false) }
    var lockedSel by remember { mutableStateOf<Int?>(null) }
    var music by remember { mutableStateOf(saved?.music) }
    var musicName by remember { mutableStateOf(saved?.musicName ?: "") }
    var musicVol by remember { mutableFloatStateOf(saved?.vol ?: 0.5f) }
    var fmtSel by remember { mutableIntStateOf(saved?.fmt ?: 0) }
    var lookSel by remember { mutableIntStateOf((saved?.look ?: 0).coerceIn(0, looks13.lastIndex)) }
    var lookK by remember { mutableFloatStateOf(1f) }
    var pvLook by remember { mutableIntStateOf(0) }
    var pvK by remember { mutableFloatStateOf(1f) }
    var hist by remember { mutableStateOf(listOf(Snap(clips, titles, pics))) }
    var redoStack by remember { mutableStateOf(listOf<Snap>()) }
    var cat by remember { mutableStateOf("") }
    var menuOpen by remember { mutableStateOf(false) }
    var silSel by remember { mutableStateOf(1) }
    var silBusy by remember { mutableStateOf(false) }
    var voicePitchSel by remember { mutableStateOf(2) }
    var thumbText by remember { mutableStateOf("") }
    var thumbColor by remember { mutableStateOf(0) }
    var thumbPos by remember { mutableStateOf(0) }
    var thumbBusy by remember { mutableStateOf(false) }
    var dlg by remember { mutableStateOf<Title?>(null) }
    var dlgIdx by remember { mutableIntStateOf(-1) }
    var panel by remember { mutableStateOf("") }
    var subDlg by remember { mutableStateOf(false) }
    var autoDlg by remember { mutableStateOf(false) }
    var capOn by remember { mutableStateOf(false) }
    var autoModel by remember { mutableStateOf(0) }
    var autoSrc by remember { mutableStateOf(0) }
    var autoBusy by remember { mutableStateOf(false) }
    var modelTick by remember { mutableStateOf(0) }
    var capLive by remember { mutableStateOf("") }
    var capChunk by remember { mutableStateOf(1) }
    var capLang by remember { mutableStateOf(0) }
    var capStyle by remember { mutableStateOf(0) }
    var capBegin by remember { mutableStateOf(-1L) }
    var capEnd by remember { mutableStateOf(-1L) }
    var autoName by remember { mutableStateOf("") }
    var autoChan by remember { mutableStateOf("") }
    var subText by remember { mutableStateOf("") }
    var subSecSel by remember { mutableStateOf(1) }
    var voice by remember { mutableStateOf<File?>(null) }
    var voiceStart by remember { mutableStateOf(0L) }
    var voiceDur by remember { mutableStateOf(0L) }
    var voiceVol by remember { mutableStateOf(1f) }
    var voiceVer by remember { mutableStateOf(0) }
    var recording by remember { mutableStateOf(false) }
    var musicOrig by remember { mutableStateOf<Uri?>(null) }
    var mSrcDur by remember { mutableStateOf(0L) }
    var mTrimS by remember { mutableFloatStateOf(0f) }
    var mTrimE by remember { mutableFloatStateOf(1f) }
    var mFadeIn by remember { mutableIntStateOf(0) }
    var mFadeOut by remember { mutableIntStateOf(0) }
    var mDuck by remember { mutableStateOf(true) }
    var mNorm by remember { mutableStateOf(true) }
    var audioBusy by remember { mutableStateOf(false) }
    var sfxList by remember { mutableStateOf<List<Pair<Int, Long>>>(emptyList()) }
    var sfxFile by remember { mutableStateOf<File?>(null) }
    var sfxVer by remember { mutableStateOf(0) }
    var sfxSel by remember { mutableIntStateOf(0) }
    var musicPk by remember { mutableStateOf<FloatArray?>(null) }
    var ttsText by remember { mutableStateOf("") }
    var ttsLang by remember { mutableIntStateOf(0) }
    var ttsSpeed by remember { mutableIntStateOf(1) }
    var ttsAddTitle by remember { mutableStateOf(true) }
    var ttsOk by remember { mutableStateOf(false) }
    val tts = remember { android.speech.tts.TextToSpeech(ctx) { st -> ttsOk = (st == android.speech.tts.TextToSpeech.SUCCESS) } }
    val prefs = remember { ctx.getSharedPreferences("cutkaro_prefs", Context.MODE_PRIVATE).also { appEnglish = it.getBoolean("en", false) } }
    var expRes by remember { mutableIntStateOf(prefs.getInt("expRes", 0)) }
    var expQ by remember { mutableIntStateOf(prefs.getInt("expQ", 0).coerceIn(0, 4)) }
    var shareTick by remember { mutableIntStateOf(0) }
    var bgSel by remember { mutableIntStateOf(0) }
    var bgFit by remember { mutableStateOf(true) }
    var bgImg by remember { mutableStateOf<Bitmap?>(null) }
    var chromaOn by remember { mutableStateOf(false) }
    var chromaKeySel by remember { mutableIntStateOf(0) }
    var chromaSim by remember { mutableFloatStateOf(0.28f) }
    fun chromaEffect(): ChromaKeyEffect {
        val k = if (chromaKeySel == 0) floatArrayOf(0.05f, 0.75f, 0.25f) else floatArrayOf(0.05f, 0.25f, 0.85f)
        val pr = if (bgSel > 0) bgPresets[bgSel - 1] else null
        fun rgb(c: Int) = floatArrayOf(((c shr 16) and 255) / 255f, ((c shr 8) and 255) / 255f, (c and 255) / 255f)
        val top = if (pr != null) rgb(pr.c2) else floatArrayOf(0f, 0f, 0f)
        val bot = if (pr != null) rgb(pr.c1) else floatArrayOf(0f, 0f, 0f)
        return ChromaKeyEffect(k, chromaSim, 0.12f, top, bot)
    }
    var smoothOn by remember { mutableStateOf(prefs.getBoolean("smooth", true)) }
    val proxies = remember { mutableStateMapOf<String, Uri>() }
    val proxyTried = remember { mutableSetOf<String>() }
    var voiceBackup by remember { mutableStateOf<File?>(null) }
    var voicePk by remember { mutableStateOf<FloatArray?>(null) }
    var recStartMs by remember { mutableStateOf(0L) }
    val recorder = remember { VoiceRec() }
    var fadeInSel by remember { mutableIntStateOf(0) }
    var transSel by remember { mutableIntStateOf(0) }
    var transMix by remember { mutableIntStateOf(0) }
    var transSeed by remember { mutableIntStateOf(1) }
    var decoLetter by remember { mutableIntStateOf(0) }
    val maskS = remember { MaskState() }
    var layer by remember { mutableStateOf("clip") }
    val tick = remember { TickerState() }
    var drawOpen by remember { mutableStateOf(false) }
    var drawFrame by remember { mutableStateOf<Bitmap?>(null) }
    var decoVig by remember { mutableIntStateOf(0) }
    var decoBorder by remember { mutableIntStateOf(0) }
    var fadeOutSel by remember { mutableIntStateOf(0) }
    var srcAspect by remember { mutableFloatStateOf(16f / 9f) }
    val previewBmps = remember { mutableStateMapOf<String, Bitmap>() }
    val scroll = rememberScrollState()

    val player = remember { ExoPlayer.Builder(ctx).build() }
    var studio by remember { mutableStateOf(studioFromJson(ctx.getSharedPreferences("cutkaro", 0).getString("studio", null))) }
    val studioPv = remember { StudioPreview() }
    DisposableEffect(Unit) {
        val l = object : Player.Listener { override fun onAudioSessionIdChanged(audioSessionId: Int) { studioPv.attach(audioSessionId) } }
        player.addListener(l)
        studioPv.attach(player.audioSessionId)
        onDispose { player.removeListener(l); studioPv.release() }
    }
    LaunchedEffect(studio) {
        studioPv.apply(studio)
        try { ctx.getSharedPreferences("cutkaro", 0).edit().putString("studio", studioToJson(studio)).apply() } catch (e: Throwable) {}
    }
    var effUsed by remember { mutableStateOf(false) }
    var effDiag by remember { mutableStateOf("") }
    LaunchedEffect(chromaOn, chromaKeySel, chromaSim, bgSel, lookSel, lookK, pvLook, pvK) {
        try {
            delay(250)
            val pe = (if (chromaOn) listOf<Effect>(chromaEffect()) else listOf<Effect>()) 
            var changed = false
            if (pe.isNotEmpty()) { player.setVideoEffects(pe); effUsed = true; changed = true }
            else if (effUsed) { player.setVideoEffects(listOf<Effect>()); effUsed = false; changed = true }
            effDiag = "Preview colour filter: ${pe.size} other effect(s) • global look=${looks13[lookSel]} • clip look=${looks13[pvLook.coerceIn(0, looks13.lastIndex)]}"
            if (changed && player.mediaItemCount > 0) {
                // ExoPlayer नए effects तभी लगाता है जब video दोबारा लोड हो
                val idx = player.currentMediaItemIndex
                val pos = player.currentPosition
                val was = player.playWhenReady
                val items = (0 until player.mediaItemCount).map { player.getMediaItemAt(it) }
                player.setMediaItems(items, idx, pos)
                player.prepare()
                player.playWhenReady = was
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Throwable) {
            status = "Preview effect failed: ${e.javaClass.simpleName}"
            effDiag = "Preview effect FAILED: " + causeChain(e).take(300)
        }
    }
    val musicPlayer = remember { ExoPlayer.Builder(ctx).build() }
    val voicePlayer = remember { ExoPlayer.Builder(ctx).build() }
    val sfxPlayer = remember { ExoPlayer.Builder(ctx).build() }
    val pips = remember { mutableStateListOf<PipState>().also { l -> l.addAll(saved?.pips ?: listOf()) } }
    var pipSel by remember { mutableIntStateOf(-1) }
    var dragI by remember { mutableIntStateOf(-1) }
    var dragDx by remember { mutableFloatStateOf(0f) }
    DisposableEffect(Unit) {
        val l = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) { playing = isPlaying }
            override fun onPlayerError(error: androidx.media3.common.PlaybackException) { effDiag = "Preview player error: ${error.errorCodeName} " + (error.cause?.message ?: "").take(200) }
        }
        player.addListener(l)
        onDispose { player.removeListener(l); player.release(); musicPlayer.release(); voicePlayer.release(); sfxPlayer.release(); recorder.stop(); tts.shutdown() }
    }

    fun idxAt(ms: Long): Int {
        var acc = 0L
        val list = clipsNow
        for (i in list.indices) {
            val l = lenOf(list[i])
            if (ms < acc + l) return i
            acc += l
        }
        return list.lastIndex
    }
    fun seekGlobal(ms: Long) {
        if (clipsNow.isEmpty()) return
        val i = idxAt(ms).coerceAtLeast(0)
        player.seekTo(i, ((ms - startIn(clipsNow, i)) * clipsNow[i].speed).toLong().coerceAtLeast(0))
    }
    fun globalPos(): Long {
        val ci = player.currentMediaItemIndex
        val sp = clipsNow.getOrNull(ci)?.speed ?: 1f
        return startIn(clipsNow, ci) + (player.currentPosition / sp).toLong()
    }

    val posMs = (scroll.value / pxPerMs).toLong()
    val posNow by rememberUpdatedState(posMs)
    val totalMs = clips.sumOf { lenOf(it) }
    LaunchedEffect(totalMs) { if (pics.any { it.toEnd }) pics = pics.map { if (it.toEnd) it.copy(durMs = maxOf(totalMs - it.startMs, 1000L)) else it } }
    val derivedSelForLook = if (clips.isEmpty()) -1 else idxAt(posMs)
    LaunchedEffect(lockedSel, derivedSelForLook, clips) {
        val c = clips.getOrNull((lockedSel ?: derivedSelForLook))
        if (pvLook != (c?.look ?: 0)) pvLook = c?.look ?: 0
        if (pvK != (c?.lookK ?: 1f)) pvK = c?.lookK ?: 1f
    }
    val derivedSel = if (clips.isEmpty()) -1 else idxAt(posMs)
    val sel = (lockedSel ?: derivedSel).let { if (it in clips.indices) it else -1 }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        uris.forEach { keepAccess(ctx, it) }
        status = "Adding ${uris.size} videos…"
        scope.launch {
            val add = withContext(Dispatchers.IO) {
                uris.map { Pair(it, nameOf(ctx, it)) }
                    .sortedWith { x, y -> natCompare(x.second, y.second) }
                    .map { Clip(it.first, it.second, durOf(ctx, it.first)) }
                    .filter { it.durMs > 0 }
            }
            clips = clips + add
            status = "${add.size} videos added"
        }
    }
    var folderVids by remember { mutableStateOf<List<FolderVideo>?>(null) }
    var addMenu by remember { mutableStateOf(false) }
    // ＋ at the yellow line: insert anywhere, not only at the end
    var insAt by remember { mutableStateOf(0L) }
    var insIdx by remember { mutableIntStateOf(0) }
    var insMenu by remember { mutableStateOf(false) }
    val insertPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        uris.forEach { keepAccess(ctx, it) }
        if (uris.isNotEmpty()) {
            status = "Adding ${uris.size} videos…"
            scope.launch {
                val add = withContext(Dispatchers.IO) {
                    uris.map { Pair(it, nameOf(ctx, it)) }
                        .sortedWith { x, y -> natCompare(x.second, y.second) }
                        .map { Clip(it.first, it.second, durOf(ctx, it.first)) }
                        .filter { it.durMs > 0 }
                }
                if (add.isEmpty()) { status = "Could not read those videos"; return@launch }
                // never cut a clip: the new videos go AFTER the whole clip that the yellow line is in
                val cur = clips
                val l = cur.toMutableList()
                val idx = insIdx.coerceIn(0, cur.size)
                l.addAll(idx, add)
                clips = l
                status = "${add.size} video(s) added as clip ${insIdx + 1}${if (add.size > 1) "…" else ""} ✅"
            }
        }
    }
    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree ->
        if (tree != null) {
            folderVids = listFolderVideos(ctx, tree)
            try { ctx.getSharedPreferences("cutkaro", 0).edit().putString("lastTree", tree.toString()).apply() } catch (e: Throwable) {}
        }
    }
    folderVids?.let { fv ->
        FolderVideoDialog(fv, { sel ->
            folderVids = null
            status = "Adding ${sel.size} videos…"
            scope.launch {
                val add = withContext(Dispatchers.IO) {
                    sel.map { Clip(it.uri, it.name, durOf(ctx, it.uri)) }.filter { it.durMs > 0 }
                }
                clips = clips + add
                status = "${add.size} videos added"
            }
        }, { folderVids = null })
    }
    if (addMenu) {
        AlertDialog(
            onDismissRequest = { addMenu = false },
            title = { Text("Add videos") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { addMenu = false; picker.launch(arrayOf("video/*")) }, modifier = Modifier.fillMaxWidth()) { Text("🎬 Pick videos (phone gallery)") }
                    val lastTree = try { ctx.getSharedPreferences("cutkaro", 0).getString("lastTree", null) } catch (e: Throwable) { null }
                    if (lastTree != null) Button(onClick = {
                        addMenu = false
                        scope.launch {
                            val l = withContext(Dispatchers.IO) { try { listFolderVideos(ctx, Uri.parse(lastTree)) } catch (e: Throwable) { emptyList() } }
                            if (l.isEmpty()) folderPicker.launch(null) else folderVids = l
                        }
                    }, modifier = Modifier.fillMaxWidth()) { Text("📁 Same folder as last time (1, 2, 3… in order)") }
                    Button(onClick = { addMenu = false; folderPicker.launch(null) }, modifier = Modifier.fillMaxWidth()) { Text("📁 Choose a folder (list in 1, 2, 3… order)") }
                }
            },
            confirmButton = {},
            dismissButton = { OutlinedButton(onClick = { addMenu = false }) { Text("Cancel") } }
        )
    }
    val picPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        uris.forEach { keepAccess(ctx, it) }
        if (uris.isNotEmpty()) {
            val add = uris.map { Pic(it, nameOf(ctx, it), posNow, 4000, 0.65f, 0.6f, 0.25f) }
            pics = pics + add
            picSel = pics.size - 1; layer = "pic"
            panel = "ovl"
        }
    }
    val wmPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u ->
        if (u != null) {
            keepAccess(ctx, u)
            pics = pics + Pic(u, nameOf(ctx, u), 0L, maxOf(totalMs, 1000L), 0.82f, -0.82f, 0.14f, toEnd = true)
            picSel = pics.size - 1; layer = "pic"
        }
    }
    val bgPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u ->
        if (u != null) {
            keepAccess(ctx, u)
            scope.launch {
                val b = withContext(Dispatchers.Default) { decodeBitmap(ctx, u, 1080) }
                if (b != null) { bgImg = b; bgSel = -1 } else status = "Could not open the photo"
            }
        }
    }
    val musicPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u ->
        if (u != null) { keepAccess(ctx, u); music = u; musicName = nameOf(ctx, u); musicOrig = u; musicPk = null }
    }

    LaunchedEffect(clips, proxies.size) {
        delay(250)
        val items = clips.map { c ->
            MediaItem.Builder().setUri(proxies[c.uri.toString()] ?: c.uri).setClippingConfiguration(
                MediaItem.ClippingConfiguration.Builder()
                    .setStartPositionMs(c.startMs).setEndPositionMs(c.endMs).build()
            ).build()
        }
        val pos = (scroll.value / pxPerMs).toLong()
        if (items.isEmpty()) player.clearMediaItems()
        else {
            player.setMediaItems(items)
            player.prepare()
            seekGlobal(pos)
        }
    }
    // बड़े (1080p / 2K / 4K) video का हल्का 720p copy बनाओ ताकि preview और edit स्मूथ चले। Export असली video से ही होगा।
    LaunchedEffect(clips.map { it.uri.toString() }, smoothOn) {
        if (!smoothOn) return@LaunchedEffect
        for (c in clips) {
            val key = c.uri.toString()
            if (proxies.containsKey(key) || proxyTried.contains(key)) continue
            proxyTried.add(key)
            val (side, portrait) = withContext(Dispatchers.IO) { videoSide(ctx, c.uri) }
            if (side <= 740) continue
            val outF = File(ctx.cacheDir, "proxy_${key.hashCode()}_${c.durMs}.mp4")
            if (outF.exists() && outF.length() > 10000) { proxies[key] = Uri.fromFile(outF); continue }
            status = "⚡ Big video (${side}p) found — making a light copy for smooth editing… (Export will still use the original quality)"
            val done = kotlinx.coroutines.CompletableDeferred<Boolean>()
            val tmp = File(ctx.cacheDir, "proxy_tmp.mp4").also { it.delete() }
            val trf = Transformer.Builder(ctx).addListener(object : Transformer.Listener {
                override fun onCompleted(composition: Composition, exportResult: ExportResult) { done.complete(true) }
                override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) { done.complete(false) }
            }).build()
            try {
                val ei = EditedMediaItem.Builder(MediaItem.fromUri(c.uri))
                    .setRemoveAudio(false)
                    .setEffects(Effects(listOf<AudioProcessor>(), listOf<Effect>(Presentation.createForHeight(if (portrait) 1280 else 720)))).build()
                trf.start(ei, tmp.absolutePath)
                val ok = done.await()
                if (ok && tmp.exists() && tmp.length() > 10000) {
                    tmp.renameTo(outF)
                    proxies[key] = Uri.fromFile(outF)
                    status = "✅ Smooth copy ready — editing will be fast now"
                } else status = "Could not make a smooth copy, using the original video"
            } catch (e: kotlinx.coroutines.CancellationException) {
                trf.cancel(); throw e
            } catch (e: Throwable) {
                status = "Could not make a smooth copy: ${e.javaClass.simpleName}"
            }
        }
    }
    LaunchedEffect(clips.firstOrNull()?.uri) {
        val u = clips.firstOrNull()?.uri
        if (u != null) srcAspect = withContext(Dispatchers.Default) { aspectOf(ctx, u) }
    }
    LaunchedEffect(status) {
        if (status.isNotEmpty()) { delay(5000); status = "" }
    }
    LaunchedEffect(voicePitchSel) {
        voicePlayer.playbackParameters = PlaybackParameters(1f, voicePitchValues[voicePitchSel])
    }
    LaunchedEffect(pics) {
        for (p in pics) {
            val k = p.uri.toString()
            if (!previewBmps.containsKey(k)) {
                val b = withContext(Dispatchers.Default) { decodeBitmap(ctx, p.uri, 600) }
                if (b != null) previewBmps[k] = b
            }
        }
    }
    LaunchedEffect(Unit) {
        while (true) {
            delay(40)
            val spd = clipsNow.getOrNull(player.currentMediaItemIndex)?.speed ?: 1f
            if (player.playbackParameters.speed != spd) player.setPlaybackSpeed(spd)
            val cv = clipsNow.getOrNull(player.currentMediaItemIndex)?.vol ?: 1f
            if (player.volume != cv) player.volume = cv
            if (clipsNow.isNotEmpty() && player.isPlaying && !scroll.isScrollInProgress) {
                scroll.scrollTo((globalPos() * pxPerMs).toInt())
            }
        }
    }
    LaunchedEffect(Unit) {
        snapshotFlow { scroll.value }.collect { v ->
            if (scroll.isScrollInProgress) seekGlobal((v / pxPerMs).toLong())
        }
    }
    LaunchedEffect(music) {
        val m = music
        if (m != null) {
            musicPlayer.setMediaItem(MediaItem.fromUri(m))
            musicPlayer.repeatMode = Player.REPEAT_MODE_ALL
            musicPlayer.prepare()
        } else musicPlayer.clearMediaItems()
    }
    LaunchedEffect(musicVol) { musicPlayer.volume = musicVol }
    LaunchedEffect(playing, music) {
        if (music != null) {
            if (playing) {
                val d = musicPlayer.duration
                if (d > 0) musicPlayer.seekTo(posNow % d) else musicPlayer.seekTo(0)
                musicPlayer.play()
            } else musicPlayer.pause()
        }
    }
    val pipSig = pipsToJson(pips.toList()).toString()
    LaunchedEffect(clips, titles, pics, music, musicName, musicVol, fmtSel, lookSel, pipSig) {
        delay(700)
        saveState(ctx, clips, titles, pics, music, musicName, musicVol, fmtSel, lookSel, pips.toList())
    }
    LaunchedEffect(clips, titles, pics) {
        delay(500)
        val cur = Snap(clips, titles, pics)
        if (hist.lastOrNull() != cur) { hist = (hist + cur).takeLast(30); redoStack = emptyList() }
    }

    fun gotoMs(ms: Long) { scope.launch { scroll.scrollTo((ms * pxPerMs).toInt()) } }
    // sound pictures for every clip (2 at a time, in the background)
    var pkVer by remember { mutableIntStateOf(0) }
    val clipUris = clips.map { it.uri }.distinct()
    LaunchedEffect(clipUris) {
        kotlinx.coroutines.delay(1500)   // let the editor open first, then draw the sound pictures quietly, one by one
        for (u in clipUris) {
            if (PeakStore.map[u.toString()] != null) continue
            while (exporting) kotlinx.coroutines.delay(1000)
            withContext(Dispatchers.IO) { try { audioPeaks(ctx, u) } catch (e: Throwable) {} }
            pkVer++
        }
    }
    // after zooming the timeline, keep the yellow line on the same moment
    var lastZoom by remember { mutableFloatStateOf(1f) }
    LaunchedEffect(tlZoom) {
        if (tlZoom != lastZoom) { lastZoom = tlZoom; scroll.scrollTo((globalPos() * pxPerMs).toInt()) }
    }
    val tlWdp = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp.toFloat()
    fun openInsert() {
        player.pause(); insAt = posNow
        // which clip is the yellow line in? the new video goes right after that whole clip
        val ci = if (clips.isEmpty()) -1 else (lockedSel?.takeIf { it in clips.indices } ?: idxAt(posNow))
        insIdx = if (ci < 0) 0 else {
            val off = posNow - startIn(clips, ci)
            if (ci > 0 && off < 150L) ci else ci + 1
        }
        insMenu = true
    }
    fun zoomFitAll() { if (totalMs > 0) tlZoom = (tlWdp / (totalMs / 1000f * DP_PER_SEC)).coerceIn(0.05f, 8f) }
    fun zoomFocusClip() {
        val cc = clips.getOrNull(sel)
        if (cc != null && lenOf(cc) > 0) {
            seekGlobal(startIn(clips, sel) + lenOf(cc) / 2)
            tlZoom = (tlWdp * 0.9f / (lenOf(cc) / 1000f * DP_PER_SEC)).coerceIn(0.05f, 8f)
        }
    }
    fun gotoClip(i: Int, list: List<Clip>) { gotoMs(startIn(list, i) + 1) }

    LaunchedEffect(voiceVer) {
        val v = voice
        if (v != null) {
            voicePlayer.setMediaItem(MediaItem.fromUri(Uri.fromFile(v)))
            voicePlayer.prepare()
        } else voicePlayer.clearMediaItems()
    }
    LaunchedEffect(voiceVol) { voicePlayer.volume = voiceVol }
    LaunchedEffect(musicOrig) {
        val u = musicOrig
        mSrcDur = if (u != null) withContext(Dispatchers.IO) { durOf(ctx, u) } else 0L
    }
    LaunchedEffect(music) {
        val m = music
        musicPk = if (m != null) withContext(Dispatchers.IO) { audioPeaks(ctx, m) } else null
    }
    LaunchedEffect(voiceVer) {
        val v = voice
        voicePk = if (v != null) withContext(Dispatchers.IO) { audioPeaks(ctx, Uri.fromFile(v)) } else null
    }
    LaunchedEffect(sfxVer) {
        val f = sfxFile
        if (f != null) { sfxPlayer.setMediaItem(MediaItem.fromUri(Uri.fromFile(f))); sfxPlayer.prepare() }
        else sfxPlayer.clearMediaItems()
    }
    LaunchedEffect(playing, sfxVer) {
        if (sfxFile != null) {
            if (playing) { sfxPlayer.seekTo(posNow); sfxPlayer.play() } else sfxPlayer.pause()
        } else sfxPlayer.pause()
    }
    LaunchedEffect(playing, voiceVer, recording) {
        if (voice != null && !recording) {
            if (playing) { voicePlayer.seekTo(posNow); voicePlayer.play() } else voicePlayer.pause()
        } else voicePlayer.pause()
    }

    fun startRec() {
        if (clips.isEmpty()) { status = "Add a video first"; return }
        try {
            recStartMs = posNow
            recorder.start(File(ctx.cacheDir, "voice.pcm"))
            recording = true
            player.play()
            status = "🎙 Recording… speak now"
        } catch (e: Exception) {
            status = "Could not start the mic: ${e.message}"
        }
    }
    fun stopRec() {
        recorder.stop()
        player.pause()
        recording = false
        val startAt = recStartMs
        scope.launch {
            val f = File(ctx.filesDir, "voice_${System.currentTimeMillis()}.wav")
            val dur = withContext(Dispatchers.IO) {
                val pcm = File(ctx.cacheDir, "voice.pcm")
                recorder.writeWav(pcm, f, startAt)
                pcm.length() / 2 * 1000 / recorder.sr
            }
            voice?.delete()
            voice = f; voiceStart = startAt; voiceDur = dur; voiceVer++
            status = "Voice added ✓ (${dur / 1000} sec)"
        }
    }
    val recognizer = remember {
        if (android.speech.SpeechRecognizer.isRecognitionAvailable(ctx)) android.speech.SpeechRecognizer.createSpeechRecognizer(ctx) else null
    }
    val capHandler = remember { android.os.Handler(android.os.Looper.getMainLooper()) }
    val capLangCodes = listOf("hi-IN", "en-IN", "en-US")
    fun capIntent(): android.content.Intent =
        android.content.Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE, capLangCodes[capLang])
            .putExtra(android.speech.RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            .putExtra(android.speech.RecognizerIntent.EXTRA_CALLING_PACKAGE, ctx.packageName)
    fun capListen() {
        if (!capOn) return
        try { recognizer?.cancel(); recognizer?.startListening(capIntent()) } catch (_: Exception) {}
    }
    fun capAdd(text: String, b0: Long, e0: Long) {
        val words = text.trim().split(" ").filter { it.isNotEmpty() }
        if (words.isEmpty()) return
        val e = if (e0 > 0) e0 else posNow
        val b = if (b0 >= 0) b0 else maxOf(0L, e - 2000)
        val end = maxOf(e, b + 1200)
        val per = when (capChunk) { 1 -> 4; 2 -> 2; else -> words.size }.coerceAtLeast(1)
        val chunks = words.chunked(per).map { it.joinToString(" ") }
        val each = maxOf((end - b) / chunks.size, 600L)
        val add = chunks.mapIndexed { i, t -> Title(t, b + i * each, each, capStyle) }
        titles = titles + add
    }
    DisposableEffect(recognizer) {
        recognizer?.setRecognitionListener(object : android.speech.RecognitionListener {
            override fun onReadyForSpeech(params: android.os.Bundle?) {}
            override fun onBeginningOfSpeech() { capBegin = posNow; capEnd = -1L }
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() { capEnd = posNow }
            override fun onError(error: Int) {
                if (capOn) capHandler.postDelayed({ capListen() }, 300)
            }
            override fun onResults(results: android.os.Bundle?) {
                val t = results?.getStringArrayList(android.speech.SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                if (t != null) capAdd(t, capBegin, capEnd)
                capBegin = -1L; capEnd = -1L; capLive = ""
                if (capOn) capHandler.postDelayed({ capListen() }, 150)
            }
            override fun onPartialResults(partialResults: android.os.Bundle?) {
                capLive = partialResults?.getStringArrayList(android.speech.SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull() ?: ""
            }
            override fun onEvent(eventType: Int, params: android.os.Bundle?) {}
        })
        onDispose { capOn = false; try { recognizer?.destroy() } catch (_: Exception) {} }
    }
    fun startCap() {
        if (recognizer == null) { status = "Google speech service not found on this phone"; return }
        if (clips.isEmpty()) { status = "Add a video first"; return }
        if (recording) { status = "Stop the voice recording first"; return }
        capOn = true; capLive = ""; capBegin = -1L; capEnd = -1L
        player.play()
        capListen()
        status = "🗣 Listening… speak now"
    }
    fun stopCap() {
        capOn = false
        try { recognizer?.stopListening(); recognizer?.cancel() } catch (_: Exception) {}
        player.pause()
        capLive = ""
        status = "Captions added to the timeline ✓"
    }
    if (insMenu) {
        AlertDialog(
            onDismissRequest = { insMenu = false },
            title = { Text("Add here (${fmt(insAt)})") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { insMenu = false; insertPicker.launch(arrayOf("video/*")) }, modifier = Modifier.fillMaxWidth()) { Text(if (clips.isEmpty()) "🎬 Video" else "🎬 Video — after clip $insIdx") }
                    Button(onClick = { insMenu = false; picPicker.launch(arrayOf("image/*")) }, modifier = Modifier.fillMaxWidth()) { Text("🖼 Photo / logo here") }
                    Button(onClick = { insMenu = false; panel = "title"; cat = "" }, modifier = Modifier.fillMaxWidth()) { Text("🅣 Text here") }
                    Button(onClick = { insMenu = false; panel = "stk"; cat = "" }, modifier = Modifier.fillMaxWidth()) { Text("😀 Sticker here") }
                    Button(onClick = { insMenu = false; musicPicker.launch(arrayOf("audio/*")) }, modifier = Modifier.fillMaxWidth()) { Text("🎵 Music") }
                    OutlinedButton(onClick = { insMenu = false; panel = "add"; cat = "" }, modifier = Modifier.fillMaxWidth()) { Text("More…") }
                }
            },
            confirmButton = {},
            dismissButton = { OutlinedButton(onClick = { insMenu = false }) { Text("Cancel") } }
        )
    }
    val capPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) startCap() else status = "Allow the mic permission, then captions can be made"
    }
    fun downloadModelNow() {
        if (autoBusy) return
        autoBusy = true
        val nm = voskNames[autoModel]
        scope.launch {
            try {
                withContext(Dispatchers.IO) { downloadVosk(ctx, nm) { pc -> status = "Downloading model… $pc%" } }
                status = "Model ready ✓ (works offline from now on)"
            } catch (e: Exception) {
                status = "Download failed (check internet): ${e.message}"
            }
            modelTick++
            autoBusy = false
        }
    }
    var projDlg by remember { mutableStateOf(false) }
    var projName by remember { mutableStateOf("") }
    var projTick by remember { mutableIntStateOf(0) }
    fun curJson() = stateJson(clips, titles, pics, music, musicName, musicVol, fmtSel, lookSel, pips.toList())
    fun applySaved(sv: Saved?) {
        try { trHolder[0]?.cancel() } catch (_: Throwable) {}
        clips = sv?.clips ?: listOf()
        titles = sv?.titles ?: listOf()
        pics = sv?.pics ?: listOf()
        picSel = if (pics.isNotEmpty()) 0 else -1
        music = sv?.music
        musicName = sv?.musicName ?: ""
        musicVol = sv?.vol ?: 0.5f
        fmtSel = sv?.fmt ?: 0
        lookSel = (sv?.look ?: 0).coerceIn(0, looks13.lastIndex)
        pips.clear(); pips.addAll(sv?.pips ?: listOf())
        voice = null
        lockedSel = null
        transSel = 0
        panel = ""; cat = ""; layer = "clip"
        scope.launch { scroll.scrollTo(0) }
    }
    fun saveCurrentAs(name: String): String {
        val f = projFile(ctx, name)
        f.writeText(curJson())
        return f.nameWithoutExtension
    }
    fun newProject() {
        if (clips.isNotEmpty() || titles.isNotEmpty() || pics.isNotEmpty()) {
            val nm = if (projName.isNotBlank()) projName else "Project " + java.text.SimpleDateFormat("dd-MMM HH:mm", Locale.US).format(java.util.Date())
            saveCurrentAs(nm)
        }
        applySaved(null)
        projName = ""
        projTick++
        projDlg = false
        status = "🆕 New empty project. The old one is saved in 📁 Projects"
    }
    var beatN by remember { mutableIntStateOf(1) }
    var beatInfo by remember { mutableStateOf("") }
    var beatBusy by remember { mutableStateOf(false) }
    fun beatSyncNow() {
        val mu = music
        if (mu == null) { status = "Add music first (🎵 Audio → Music)"; return }
        if (clips.isEmpty()) { status = "Add videos first"; return }
        if (beatBusy) return
        beatBusy = true
        status = "🥁 Listening to the music beat…"
        val nBeats = intArrayOf(1, 2, 4, 8)[beatN]
        scope.launch {
            try {
                val res = withContext(Dispatchers.Default) {
                    val p = decodePcm(ctx, mu, 0L, 60000L)
                    if (p == null) null else detectBeat(p)
                }
                if (res == null) status = "Could not find the beat in this music (too short or no clear rhythm)"
                else {
                    val bpm = 60000.0 / res.first
                    val before = clips.size
                    clips = beatCut(clips, res.first, res.second, nBeats)
                    beatInfo = "Tempo ≈ ${bpm.toInt()} BPM • each cut = $nBeats beat(s) = ${"%.2f".format(res.first * nBeats / 1000)} s"
                    status = "✅ $before clips cut on the beat (${bpm.toInt()} BPM). Press play to check; use Undo if you do not like it"
                }
            } catch (e: Throwable) { status = "Beat sync failed: ${e.message}" }
            beatBusy = false
        }
    }
    var volBusy by remember { mutableStateOf(false) }
    fun autoVolumeNow() {
        if (volBusy) return
        if (clips.size < 2) { status = "Add at least 2 clips first"; return }
        val snap = clips
        volBusy = true
        status = "🔊 Measuring loudness of ${snap.size} clips…"
        scope.launch {
            try {
                val done = java.util.concurrent.atomic.AtomicInteger(0)
                val rms = withContext(Dispatchers.Default) {
                    snap.chunked(3).flatMap { grp ->
                        grp.map { c ->
                            async {
                                val r = try {
                                    val st = minOf(c.startMs + 1000L, maxOf(c.endMs - 3000L, c.startMs))
                                    val p = decodePcm(ctx, c.uri, st, minOf(c.endMs, st + 6000L))
                                    if (p == null || p.data.isEmpty()) -1.0 else {
                                        var sum = 0.0; var n = 0L
                                        for (v in p.data) { val a = Math.abs(v.toInt()); if (a > 300) { sum += a.toDouble() * a; n++ } }
                                        if (n < 1000) -1.0 else Math.sqrt(sum / n)
                                    }
                                } catch (e: Throwable) { -1.0 }
                                status = "🔊 Measuring loudness… ${done.incrementAndGet()} / ${snap.size}"
                                r
                            }
                        }.awaitAll()
                    }
                }
                val valid = rms.filter { it > 0 }.sorted()
                if (valid.isEmpty()) status = "Could not measure the sound (clips have no audio?)"
                else {
                    val target = valid[valid.size / 4]
                    clips = clips.mapIndexed { i, c ->
                        val r = rms.getOrNull(i) ?: -1.0
                        if (r > 0 && i < snap.size && c.uri == snap[i].uri) c.copy(vol = (target / r).toFloat().coerceIn(0.1f, 1f)) else c
                    }
                    status = "✅ Volume balanced on ${valid.size} clips (louder clips were lowered). Fine-tune any clip in 🎚 Clip"
                }
            } catch (e: Throwable) { status = "Could not balance volume: ${e.message}" }
            volBusy = false
        }
    }
    fun autoCaptionNow() {
        if (autoBusy) return
        val nm = voskNames[autoModel]
        if (!voskReady(ctx, nm)) { status = "Download the model first"; return }
        if (clips.isEmpty()) { status = "Add a video first"; return }
        if (autoSrc == 0 && (voice == null || recording)) { status = "Record your 🎙 voice first"; return }
        val clipsSnap = clips
        val selSnap = sel
        val voiceSnap = voice
        val chunkMode = capChunk
        val styleSnap = capStyle
        autoBusy = true
        status = "🤖 Recognizing speech… please wait (long videos can take a few minutes)"
        scope.launch {
            try {
                val made = withContext(Dispatchers.Default) {
                    val model = org.vosk.Model(voskDir(ctx, nm).absolutePath)
                    val res = mutableListOf<W>()
                    try {
                        if (autoSrc == 0) {
                            res.addAll(chunkWords(transcribeWav(model, voiceSnap!!), chunkMode))
                        } else {
                            val idxs = if (autoSrc == 1) listOf(selSnap).filter { it >= 0 } else clipsSnap.indices.toList()
                            for (ci in idxs) {
                                val c = clipsSnap[ci]
                                val base = startIn(clipsSnap, ci)
                                val words = transcribeClip(ctx, model, c)
                                for (ch in chunkWords(words, chunkMode)) {
                                    val gs = base + ((ch.s - c.startMs) / c.speed).toLong()
                                    val ge = base + ((ch.e - c.startMs) / c.speed).toLong()
                                    res.add(W(ch.t, maxOf(gs, 0L), maxOf(ge, 0L)))
                                }
                            }
                        }
                    } finally { model.close() }
                    res
                }
                if (made.isEmpty()) status = "No speech recognized (is the audio clear? right language selected?)"
                else {
                    val add = made.mapIndexed { i, w ->
                        val nextS = made.getOrNull(i + 1)?.s ?: Long.MAX_VALUE
                        val end = minOf(maxOf(w.e, w.s + 700), nextS)
                        Title(w.t, w.s, maxOf(end - w.s, 400L), styleSnap)
                    }
                    titles = titles + add
                    status = "✅ ${add.size} captions created. Check / fix them in 🅣 Text"
                }
            } catch (e: Throwable) {
                status = "Could not make captions: ${e.message}"
            }
            autoBusy = false
        }
    }
    val micPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) startRec() else status = "Allow the mic permission, then recording can start"
    }

    fun cancelExport() {
        try { trHolder[0]?.cancel() } catch (_: Throwable) {}
        trHolder[0] = null
        exporting = false
        status = "Export cancelled"
        try { File(ctx.cacheDir, "cutkaro_out.mp4").delete() } catch (_: Throwable) {}
    }

    fun doExport(stage: Int = 0) {
        if (clips.isEmpty() || exporting) return
        if (stage == 0) { expStart = System.currentTimeMillis(); expNow = expStart; pipReport = "" }
        player.pause()
        musicPlayer.pause(); voicePlayer.pause(); sfxPlayer.pause()
        exporting = true; progress = 0f; status = "Exporting…"
        scope.launch {
            try {
                val instantOn = ctx.getSharedPreferences("cutkaro", Context.MODE_PRIVATE).getBoolean("instant", true)
                val plainJoin = stage == 0 && !studio.on && instantOn && expQ == 0 && expRes == 0 && fmtSel == 0 && bgSel == 0 && lookSel == 0 && !chromaOn &&
                    titles.isEmpty() && pics.isEmpty() && pips.isEmpty() && decoLetter == 0 && decoVig == 0 && decoBorder == 0 &&
                    !(tick.on && tick.text.isNotBlank()) && transSel == 0 && transMix == 0 && fadeInSel == 0 && fadeOutSel == 0 &&
                    music == null && voice == null && sfxFile == null &&
                    clips.all { it.speed == 1f && it.vol == 1f && !it.mute && it.zoom == 1f && it.rot == 0 && !it.flip && it.mask == 0 && it.look == 0 && it.startMs == 0L && it.endMs >= it.durMs - 100L }
                if (plainJoin) {
                    status = "⚡ Instant export: joining clips without re-encoding…"
                    val outI = File(ctx.cacheDir, "cutkaro_out.mp4").also { it.delete() }
                    val uris = clips.map { it.uri }
                    val okI = withContext(Dispatchers.IO) { try { FastConcat.run(ctx, uris, outI) { progress = it } } catch (e: Throwable) { false } }
                    if (okI) {
                        exporting = false
                        val saved = saveToMovies(ctx, outI, exportName); if (saved) exportName = ""
                        shareTick++
                        status = if (saved) "Done! Saved in Movies/CutKaro (⚡ instant export, no re-encode)" else "Could not save"
                        if (saved) { doneDlg = true; playLast(ctx) }
                        speak("Khemsing Sahu ji, your video has been exported")
                        return@launch
                    }
                    status = "Instant export is not possible for these clips — exporting the normal way…"
                    progress = 0f
                }
                if (stage == 0 && pips.isNotEmpty()) {
                    status = "Preparing video-overlay frames…"
                    val capMs = clips.sumOf { lenOf(it) }
                    withContext(Dispatchers.Default) {
                        PipCache.prepare(ctx, pips.toList(), capMs) { d, t -> status = "Preparing video-overlay frames… ${d * 100 / maxOf(t, 1)}%" }
                    }
                    status = "Exporting…"
                }
                val imgs = withContext(Dispatchers.Default) {
                    pics.mapNotNull { p -> decodeBitmap(ctx, p.uri, 1280)?.let { Pair(p, maskedBmp(it, p.mask)) } }
                }
                val items = clips.map { c ->
                    EditedMediaItem.Builder(
                        MediaItem.Builder().setUri(c.uri).setClippingConfiguration(
                            MediaItem.ClippingConfiguration.Builder()
                                .setStartPositionMs(c.startMs).setEndPositionMs(c.endMs).build()
                        ).build()
                    ).setRemoveAudio(c.mute).apply {
                        val ap = mutableListOf<AudioProcessor>()
                        val vf = mutableListOf<Effect>()
                        if (chromaOn) vf.add(chromaEffect())
                        if (c.speed != 1f) {
                            val sn = SonicAudioProcessor()
                            sn.setSpeed(c.speed)
                            sn.setPitch(1f)
                            ap.add(sn)
                            vf.add(SpeedChangeEffect(c.speed))
                        }
                        if (c.vol != 1f) {
                            val cm = ChannelMixingAudioProcessor()
                            cm.putChannelMixingMatrix(ChannelMixingMatrix.create(1, 1).scaleBy(c.vol))
                            cm.putChannelMixingMatrix(ChannelMixingMatrix.create(2, 2).scaleBy(c.vol))
                            ap.add(cm)
                        }
                        if (c.zoom != 1f || c.rot != 0 || c.flip) {
                            vf.add(
                                ScaleAndRotateTransformation.Builder()
                                    .setScale(if (c.flip) -c.zoom else c.zoom, c.zoom)
                                    .setRotationDegrees(c.rot.toFloat()).build()
                            )
                        }
                        if (c.look > 0) vf.addAll(lookEffects(c.look, c.lookK))
                        if (ap.isNotEmpty() || vf.isNotEmpty()) setEffects(Effects(ap, vf))
                    }.build()
                }
                val seqB = EditedMediaItemSequence.Builder().apply { items.forEach { addItem(it) } }
                forceAudioTrackOn(seqB)
                val seq = seqB.build()
                val seqs = mutableListOf(seq)
                PipDiag.stage = stage; if (stage == 0) { PipDiag.drawn = 0; PipDiag.calls = 0; PipDiag.active = 0; PipDiag.err = "" }
                val pipOutAspect = when (fmtSel) { 1 -> 16f / 9f; 2 -> 9f / 16f; 3 -> 1f; else -> srcAspect }
                // NEW PiP: drawn as an overlay (PipOverlay) — no compositor, no gaps. Only its sound (if on) is a separate audio sequence.
                if (stage < 2) pips.forEach { pv ->
                    if (!pv.mute && pv.uri != null) {
                        val st = pv.startMs.coerceIn(0L, maxOf(totalMs - 500L, 0L))
                        val room = maxOf(totalMs - st, 500L)
                        val en = if (pv.durMs > 0) minOf(pv.durMs, room) else room
                        val ai2 = EditedMediaItem.Builder(
                            MediaItem.Builder().setUri(pv.uri!!).setClippingConfiguration(
                                MediaItem.ClippingConfiguration.Builder().setStartPositionMs(0).setEndPositionMs(en).build()
                            ).build()
                        ).setRemoveVideo(true).build()
                        val sb = EditedMediaItemSequence.Builder()
                        if (st > 0L) sb.addGap(st * 1000L)
                        sb.addItem(ai2)
                        seqs.add(sb.build())
                    }
                }
                music?.let { mu ->
                    val vp = ChannelMixingAudioProcessor()
                    vp.putChannelMixingMatrix(ChannelMixingMatrix.create(1, 1).scaleBy(musicVol))
                    vp.putChannelMixingMatrix(ChannelMixingMatrix.create(2, 2).scaleBy(musicVol))
                    val ai = EditedMediaItem.Builder(MediaItem.fromUri(mu))
                        .setEffects(Effects(listOf<AudioProcessor>(vp), listOf<Effect>())).build()
                    seqs.add(EditedMediaItemSequence.Builder().addItem(ai).setIsLooping(true).build())
                }
                voice?.let { vf ->
                    val vp2 = ChannelMixingAudioProcessor()
                    vp2.putChannelMixingMatrix(ChannelMixingMatrix.create(1, 1).scaleBy(voiceVol))
                    vp2.putChannelMixingMatrix(ChannelMixingMatrix.create(2, 2).scaleBy(voiceVol))
                    val vps = mutableListOf<AudioProcessor>()
                    if (voicePitchValues[voicePitchSel] != 1f) {
                        val sp = SonicAudioProcessor()
                        sp.setSpeed(1f)
                        sp.setPitch(voicePitchValues[voicePitchSel])
                        vps.add(sp)
                    }
                    vps.add(vp2)
                    val vi = EditedMediaItem.Builder(MediaItem.fromUri(Uri.fromFile(vf)))
                        .setEffects(Effects(vps, listOf<Effect>())).build()
                    seqs.add(EditedMediaItemSequence.Builder().addItem(vi).build())
                }
                sfxFile?.let { sf ->
                    val si = EditedMediaItem.Builder(MediaItem.fromUri(Uri.fromFile(sf))).build()
                    seqs.add(EditedMediaItemSequence.Builder().addItem(si).build())
                }
                val vfx = mutableListOf<Effect>()
                val lay = if (bgSel != 0 && bgFit) Presentation.LAYOUT_SCALE_TO_FIT else Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP
                when (fmtSel) {
                    1 -> vfx.add(Presentation.createForAspectRatio(16f / 9f, lay))
                    2 -> vfx.add(Presentation.createForAspectRatio(9f / 16f, lay))
                    3 -> vfx.add(Presentation.createForAspectRatio(1f, lay))
                }
                if (expRes > 0) {
                    val portrait = fmtSel == 2 || (fmtSel == 0 && srcAspect < 1f)
                    val hh = if (portrait) (expRes * 16 / 9) else expRes
                    vfx.add(Presentation.createForHeight(hh - (hh % 2)))
                }
                vfx.addAll(lookEffects(lookSel, lookK))
                val ovs = mutableListOf<TextureOverlay>()
                if (bgSel != 0) {
                    val rg = mutableListOf<Triple<Long, Long, Float>>()
                    var acc = 0L
                    for (c in clips) { val l = lenOf(c); rg.add(Triple(acc, acc + l, c.zoom)); acc += l }
                    val pr = if (bgSel > 0) bgPresets[bgSel - 1] else null
                    ovs.add(BgOverlay(pr?.c1 ?: 0, pr?.c2 ?: 0, if (bgSel < 0) bgImg else null, srcAspect, fmtSel == 0 || bgFit, rg))
                }
                if (clips.any { it.mask > 0 }) {
                    val mpr = if (bgSel > 0) bgPresets[bgSel - 1] else null
                    val mr = mutableListOf<Triple<Long, Long, Int>>()
                    var macc = 0L
                    for (c in clips) { val l = lenOf(c); mr.add(Triple(macc, macc + l, c.mask)); macc += l }
                    ovs.add(MaskOverlay(mr, maskS.size, maskS.text, maskS.outline, mpr?.c1 ?: 0xFF000000.toInt(), mpr?.c2 ?: 0xFF000000.toInt(), if (bgSel < 0) bgImg else null))
                }
                if (stage < 2 && pips.isNotEmpty()) ovs.add(PipOverlay(ctx, pips.toList(), pipOutAspect))
                if (decoLetter > 0 || decoVig > 0 || decoBorder > 0) ovs.add(DecoOverlay(decoLetter, decoVig, decoBorder))
                if (titles.isNotEmpty() || imgs.isNotEmpty()) ovs.add(FrameOverlay(titles, imgs))
                if (tick.on && tick.text.isNotBlank()) ovs.add(TickerOverlay(tick.cfg()))
                if ((transSel > 0 || transMix > 0) && clips.size > 1) ovs.add(TransMixOverlay(clipBoundaries(clips), if (transMix == 0) List(clips.size - 1) { transSel } else mixKinds(clips.size - 1, transMix, transSeed)))
                if (fadeInSel > 0 || fadeOutSel > 0) ovs.add(FadeOverlay(totalMs, fadeMs[fadeInSel], fadeMs[fadeOutSel]))
                if (stage < 3 && ovs.isNotEmpty()) vfx.add(OverlayEffect(ImmutableList.copyOf(ovs)))
                val compB = Composition.Builder(seqs).setEffects(Effects(if (studio.on && stage <= 1) listOf<AudioProcessor>(StudioAudioProcessor(studio)) else listOf<AudioProcessor>(), vfx))
                forceAudioTrackOn(compB)
                val comp = compB.build()
                val out = File(ctx.cacheDir, "cutkaro_out.mp4").also { it.delete() }
                val tr = transformerBuilder(ctx, expQ).addListener(object : Transformer.Listener {
                    override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                        exporting = false
                        val ok = saveToMovies(ctx, out, exportName); if (ok) exportName = ""
                        shareTick++
                        pipReport = pipReport + if (pips.isNotEmpty()) "\nDONE stage $stage: calls=${PipDiag.calls} active=${PipDiag.active} drawn=${PipDiag.drawn} ${PipDiag.err.take(160)}" else ""
                        val pipInfo = if (pips.isNotEmpty()) " [PiP calls=${PipDiag.calls} active=${PipDiag.active} drawn=${PipDiag.drawn} ${PipDiag.err.take(90)}]" else ""
                        status = if (ok) "Done! Saved in Movies/CutKaro" + (when (stage) { 1 -> " (video overlay mask was skipped)"; 2 -> " (video overlays were skipped)"; 3 -> " (all overlays were skipped)"; else -> "" } + pipInfo) else "Could not save"
                        if (stage == 0 && pips.isNotEmpty() && PipDiag.drawn == 0) crashTxt = "Video overlay was NOT drawn. Please send this text to Claude:\n\n" + PipDiag.err
                        if (stage > 0) crashTxt = "The video was made only after removing some effects (step $stage). Please send this text to Claude:\n\n" + (errHolder[0] ?: "")
                        trHolder[0] = null
                        if (ok) { doneDlg = true; playLast(ctx) }
                        speak("Khemsing Sahu ji, your video has been exported")
                    }
                    override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                        PipDiag.err = PipDiag.err + " E$stage:" + exportException.errorCodeName + " " + (exportException.cause?.toString() ?: exportException.message ?: "").take(140)
                        pipReport = pipReport + "\nERROR stage $stage: ${exportException.errorCodeName} | PiP calls=${PipDiag.calls} active=${PipDiag.active} drawn=${PipDiag.drawn} ${PipDiag.err.take(120)} | " + (exportException.cause?.toString() ?: "").take(160)
                        if (stage == 0) errHolder[0] = "Progress at failure: ${(progress * 100).toInt()}%\nCode: ${exportException.errorCodeName}\nCauses:\n" + causeChain(exportException) + "\n" + android.util.Log.getStackTraceString(exportException).take(1500)
                        exporting = false
                        if (stage < 3) {
                            status = "Export error ${exportException.errorCodeName} — trying a simpler way (step ${stage + 1})…"
                            doExport(stage + 1)
                        } else {
                            status = "Export error: ${exportException.errorCodeName}"
                            crashTxt = "Export failed even without overlays. Please send this text to Claude:\n\n" + (errHolder[0] ?: "")
                        }
                    }
                }).build()
                trHolder[0] = tr
                tr.start(comp, out.absolutePath)
                val h = Handler(Looper.getMainLooper())
                val ph = ProgressHolder()
                h.post(object : Runnable {
                    override fun run() {
                        if (!exporting) return
                        if (tr.getProgress(ph) != Transformer.PROGRESS_STATE_NOT_STARTED) progress = ph.progress / 100f
                        h.postDelayed(this, 500)
                    }
                })
            } catch (e: Throwable) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                exporting = false
                status = "Could not start export: ${e.javaClass.simpleName}: ${e.message}"
                try { File(ctx.filesDir, "last_crash.txt").writeText(android.util.Log.getStackTraceString(e)) } catch (_: Throwable) {}
            }
        }
    }

    if (exporting) {
        AlertDialog(
            onDismissRequest = {},
            title = { Text("Exporting your video…") },
            text = {
                Column {
                    fun hms(ms: Long): String { val t = maxOf(ms, 0L) / 1000; return "%d:%02d:%02d".format(t / 3600, (t / 60) % 60, t % 60) }
                    val el = maxOf(expNow - expStart, 0L)
                    val pr = progress.coerceIn(0f, 1f)
                    val rem = if (pr > 0.03f) (el * (1f - pr) / pr).toLong() else -1L
                    val spd = if (el > 2000L) (pr * totalMs) / el.toFloat() else 0f
                    LinearProgressIndicator(progress = { pr }, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(4.dp))
                    Text("${(pr * 100).toInt()}%", fontSize = 20.sp)
                    Spacer(Modifier.height(6.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Column(Modifier.weight(1f)) { Text("Time elapsed", fontSize = 11.sp); Text(hms(el), fontSize = 16.sp) }
                        Column(Modifier.weight(1f)) { Text("Time left (estimate)", fontSize = 11.sp); Text(if (rem >= 0) hms(rem) else "· · ·", fontSize = 16.sp) }
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Column(Modifier.weight(1f)) { Text("Video length", fontSize = 11.sp); Text(hms(totalMs), fontSize = 16.sp) }
                        Column(Modifier.weight(1f)) { Text("Speed", fontSize = 11.sp); Text(if (spd > 0f) "%.1f×".format(spd) else "· · ·", fontSize = 16.sp) }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(status, fontSize = 11.sp, maxLines = 2)
                    Text("Please keep the app open", fontSize = 11.sp)
                }
            },
            confirmButton = { OutlinedButton(onClick = { cancelExport() }) { Text("✖ Cancel") } }
        )
    }
    if (exportOpen) {
        androidx.compose.ui.window.Dialog(
            onDismissRequest = { exportOpen = false },
            properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false)
        ) {
            Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                Column(Modifier.fillMaxSize()) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = { exportOpen = false }) { Text("← Back", fontSize = 16.sp) }
                        Spacer(Modifier.weight(1f))
                        Text("⬇ Export video", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.weight(1f))
                        Spacer(Modifier.width(72.dp))
                    }
                    Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("📝 Video name", style = MaterialTheme.typography.titleSmall)
                        OutlinedTextField(
                            value = exportName, onValueChange = { exportName = it.take(80) }, singleLine = true,
                            placeholder = { Text("Type a name (empty = CutKaro_date-number)") },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text("Will be saved as: ${cleanVideoName(exportName).ifEmpty { "CutKaro_…" }}.mp4  →  Movies/CutKaro", fontSize = 12.sp)
                        Text("🎞 ${clips.size} clips • ${fmt(totalMs)} • Size: ${formats[fmtSel]} • Color: ${looks[lookSel]} • Titles: ${titles.size} • Photos: ${pics.size}" +
                            (if (music != null) " • Music ✓" else "") + (if (studio.on) " • Master Sound ✓" else ""), fontSize = 12.sp)
                        Button(
                            onClick = { exportOpen = false; doExport() },
                            enabled = clips.isNotEmpty() && !exporting,
                            modifier = Modifier.fillMaxWidth().height(52.dp)
                        ) { Text(if (exporting) "Exporting…" else "⬇ Make video (Export)", fontSize = 16.sp) }
                        if (clips.isEmpty()) Text("Add a video first.", fontSize = 12.sp)
                        if (exporting) {
                            OutlinedButton(onClick = { cancelExport() }, modifier = Modifier.fillMaxWidth()) { Text("✖ Cancel export") }
                            LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                        }
                        Text("After it is made, the video will be in Movies/CutKaro and a voice will announce it.", fontSize = 11.sp)
                        if (pipReport.isNotEmpty()) Text(pipReport, fontSize = 12.sp, color = Color(0xFFFFEB3B))
                        ExportExtras(expQ, { expQ = it; prefs.edit().putInt("expQ", it).apply() }, ctx, shareTick >= 0 && lastSavedUri != null, { status = "First export a video" })
                        Spacer(Modifier.height(24.dp))
                    }
                }
            }
        }
    }
    if (doneDlg) {
        AlertDialog(
            onDismissRequest = { doneDlg = false },
            title = { Text("✅ Video is ready!") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Saved in Movies/CutKaro. Tap Play to watch it, or Open folder to see it." + (if (pips.isNotEmpty()) "\n\nPiP report: calls=${PipDiag.calls}  active=${PipDiag.active}  drawn=${PipDiag.drawn}\n${PipDiag.err.take(200)}" else ""))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { shareLast(ctx) }) { Text("📤 Share", maxLines = 1, softWrap = false) }
                        OutlinedButton(onClick = { openFolder(ctx) }) { Text("📁 Folder", maxLines = 1, softWrap = false) }
                    }
                }
            },
            confirmButton = { Button(onClick = { playLast(ctx) }) { Text("▶ Play", maxLines = 1, softWrap = false) } },
            dismissButton = { OutlinedButton(onClick = { doneDlg = false }) { Text("OK", maxLines = 1, softWrap = false) } }
        )
    }
    crashTxt?.let { ct ->
        AlertDialog(
            onDismissRequest = { crashTxt = null },
            title = { Text("Details — please send to Claude") },
            text = { Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) { Text(ct, fontSize = 10.sp) } },
            confirmButton = {
                Button(onClick = {
                    (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager)
                        .setPrimaryClip(android.content.ClipData.newPlainText("crash", ct))
                    crashTxt = null
                }) { Text("Copy and close") }
            },
            dismissButton = { OutlinedButton(onClick = { crashTxt = null }) { Text("Close") } }
        )
    }
    if (autoDlg) {
        AlertDialog(
            onDismissRequest = { autoDlg = false },
            title = { Text("⚡ Auto YouTube Titles") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text("Just type two names and the other three titles are added automatically:\n• Big headline at the start (video name)\n• Channel name at 4 seconds\n• 👍 Like and 🔔 Subscribe at the end", fontSize = 12.sp)
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(value = autoName, onValueChange = { autoName = it },
                        label = { Text("Video name") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = autoChan, onValueChange = { autoChan = it },
                        label = { Text("Channel name") }, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val nm = autoName.trim().ifEmpty { "Video name" }
                    val ch = autoChan.trim().ifEmpty { "Channel name" }
                    val l = mutableListOf<Title>()
                    l.add(Title(nm, 0, 3000, 2))
                    l.add(Title(ch, minOf(4000L, maxOf(totalMs - 1000, 0)), 4000, 3))
                    l.add(Title("👍 Like  🔔 Subscribe to $ch", maxOf(totalMs - 5000, 0), 4500, 1))
                    titles = titles + l
                    autoDlg = false
                }) { Text("Apply") }
            },
            dismissButton = { TextButton(onClick = { autoDlg = false }) { Text("Cancel") } }
        )
    }
    if (projDlg) {
        AlertDialog(
            onDismissRequest = { projDlg = false },
            title = { Text("📁 Projects") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text("Your work is saved automatically. Here you can start a NEW project, or save/open different projects.", fontSize = 12.sp)
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(value = projName, onValueChange = { projName = it },
                        label = { Text("Project name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { newProject() }) { Text("➕ New project") }
                        OutlinedButton(onClick = {
                            val n = saveCurrentAs(if (projName.isBlank()) "Project " + java.text.SimpleDateFormat("dd-MMM HH:mm", Locale.US).format(java.util.Date()) else projName)
                            projTick++; status = "💾 Saved as \"$n\""
                        }) { Text("💾 Save") }
                    }
                    Text("➕ New project first saves the current one (with the name above, or the date), then gives you an empty editor.", fontSize = 11.sp)
                    Spacer(Modifier.height(10.dp))
                    Text("Saved projects", style = MaterialTheme.typography.titleSmall)
                    val files = remember(projTick, projDlg) { listProjects(ctx) }
                    if (files.isEmpty()) Text("No saved projects yet.", fontSize = 12.sp)
                    files.forEach { f ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(f.nameWithoutExtension, Modifier.weight(1f), fontSize = 13.sp)
                            TextButton(onClick = {
                                if (clips.isNotEmpty() || titles.isNotEmpty() || pics.isNotEmpty()) {
                                    val cur = curJson()
                                    if (cur.isNotEmpty()) File(projDir(ctx), "Previous work.json").writeText(cur)
                                }
                                val sv = parseState(ctx, f.readText())
                                if (sv == null) status = "Could not open this project"
                                else { applySaved(sv); status = "📂 Opened \"${f.nameWithoutExtension}\" (previous work kept as \"Previous work\")"; projName = f.nameWithoutExtension }
                                projTick++; projDlg = false
                            }) { Text("Open") }
                            TextButton(onClick = { f.delete(); projTick++ }) { Text("🗑") }
                        }
                    }
                    Text("Note: if a video was deleted from the phone, it is skipped when opening. Video overlays (PiP) are saved too.", fontSize = 11.sp)
                }
            },
            confirmButton = { TextButton(onClick = { projDlg = false }) { Text("Close") } }
        )
    }
    if (subDlg) {
        AlertDialog(
            onDismissRequest = { subDlg = false },
            title = { Text("📝 Many subtitles at once") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text("Each line becomes one subtitle, placed one after another from the yellow line.", fontSize = 12.sp)
                    OutlinedTextField(
                        value = subText, onValueChange = { subText = it },
                        label = { Text("Type / paste lines here") },
                        modifier = Modifier.fillMaxWidth().height(180.dp)
                    )
                    Spacer(Modifier.height(6.dp))
                    Text("How long each line stays", fontSize = 12.sp)
                    ChipRow(listOf("2 sec", "3 sec", "4 sec", "5 sec"), subSecSel) { subSecSel = it }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val d = (subSecSel + 2) * 1000L
                    var t = posMs
                    val add = mutableListOf<Title>()
                    subText.split("\n").map { it.trim() }.filter { it.isNotEmpty() }.forEach { line ->
                        add.add(Title(line, t, d, 0))
                        t += d
                    }
                    if (add.isNotEmpty()) titles = titles + add
                    subText = ""; subDlg = false
                }) { Text("Add") }
            },
            dismissButton = { TextButton(onClick = { subDlg = false }) { Text("Cancel") } }
        )
    }
    // ---- टाइटल का dialog ----
    val dl = dlg
    if (dl != null) {
        AlertDialog(
            onDismissRequest = { dlg = null },
            title = { Text("Title") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    OutlinedTextField(
                        value = dl.text, onValueChange = { dlg = dl.copy(text = it) },
                        label = { Text("Type here") }, modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    Text("Style")
                    ChipRow(styles.map { it.name }, dl.style) { dlg = dl.copy(style = it) }
                    Spacer(Modifier.height(8.dp))
                    Text("Start: ${fmt(dl.startMs)}")
                    Slider(
                        value = dl.startMs.toFloat(), valueRange = 0f..maxOf(totalMs, 1000L).toFloat(),
                        onValueChange = { dlg = dl.copy(startMs = it.toLong()) }
                    )
                    Text("Shown for: ${dl.durMs / 1000} sec")
                    Slider(
                        value = dl.durMs.toFloat().coerceAtMost(maxOf(totalMs, 2000L).toFloat()),
                        valueRange = 1000f..maxOf(totalMs, 2000L).toFloat(),
                        onValueChange = { dlg = dl.copy(durMs = it.toLong()) }
                    )
                    OutlinedButton(onClick = { dlg = dl.copy(durMs = maxOf(totalMs - dl.startMs, 1000L)) }) { Text("⇥ Until end of video") }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val l = titles.toMutableList()
                    if (dlgIdx < 0) l.add(dl) else l[dlgIdx] = dl
                    titles = l; dlg = null
                }) { Text("OK") }
            },
            dismissButton = {
                Row {
                    if (dlgIdx >= 0) TextButton(onClick = {
                        titles = titles.toMutableList().also { it.removeAt(dlgIdx) }; dlg = null
                    }) { Text("🗑 Delete") }
                    TextButton(onClick = { dlg = null }) { Text("Cancel") }
                }
            }
        )
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 6.dp)) {
        // ======== ऊपर का टिका हुआ हिस्सा: नाम, preview, play, timeline ========
        var moreMenu by remember { mutableStateOf(false) }
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color(0xFF1B1B1F)).padding(horizontal = 6.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            // Home = Projects (new / save / open)
            Row(Modifier.clip(RoundedCornerShape(8.dp)).clickable { projDlg = true }.padding(horizontal = 6.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Image(painterResource(R.drawable.ic_logo), null, Modifier.size(24.dp).clip(RoundedCornerShape(7.dp)))
                Spacer(Modifier.width(6.dp))
                Text("Projects", color = Color.White, fontSize = 13.sp, maxLines = 1, softWrap = false)
            }
            Spacer(Modifier.weight(1f))
            val canUndo = hist.size > 1
            Box(Modifier.size(40.dp).clip(RoundedCornerShape(20.dp)).clickable(enabled = canUndo) {
                redoStack = redoStack + hist.last()
                val l = hist.dropLast(1)
                hist = l
                clips = l.last().clips; titles = l.last().titles; pics = l.last().pics
                lockedSel = null; picSel = -1
            }, contentAlignment = Alignment.Center) { Text("↶", fontSize = 24.sp, color = if (canUndo) Color.White else Color.Gray) }
            val canRedo = redoStack.isNotEmpty()
            Box(Modifier.size(40.dp).clip(RoundedCornerShape(20.dp)).clickable(enabled = canRedo) {
                val sn = redoStack.last()
                redoStack = redoStack.dropLast(1)
                hist = hist + sn
                clips = sn.clips; titles = sn.titles; pics = sn.pics
                lockedSel = null; picSel = -1
            }, contentAlignment = Alignment.Center) { Text("↷", fontSize = 24.sp, color = if (canRedo) Color.White else Color.Gray) }
            Box {
                Box(Modifier.size(40.dp).clip(RoundedCornerShape(20.dp)).clickable { moreMenu = true }, contentAlignment = Alignment.Center) { Text("⋯", fontSize = 24.sp, color = Color.White) }
                DropdownMenu(expanded = moreMenu, onDismissRequest = { moreMenu = false }) {
                    DropdownMenuItem(text = { Text("⚙ Settings") }, onClick = { moreMenu = false; panel = if (panel == "set") "" else "set"; cat = "" })
                    DropdownMenuItem(text = { Text("📁 Projects") }, onClick = { moreMenu = false; projDlg = true })
                }
            }
            Spacer(Modifier.width(4.dp))
            Button(
                onClick = { exportOpen = true; menuOpen = false },
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1E88E5), contentColor = Color.White),
                shape = RoundedCornerShape(20.dp),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp)
            ) { Text("Export", maxLines = 1, softWrap = false) }
        }
        Spacer(Modifier.height(4.dp))

        val ar = when (fmtSel) { 1 -> 16f / 9f; 2 -> 9f / 16f; 3 -> 1f; else -> srcAspect }
        if (drawOpen) DrawDialog(drawFrame, ar) { f ->
            drawOpen = false
            if (f != null) {
                pics = pics + Pic(Uri.fromFile(f), "✏ Drawing", posMs, 3000L, 0f, 0f, 1f)
                picSel = pics.size - 1; layer = "pic"
                status = "Drawing added — change its time and length from the 🖼 bar"
            }
        }
        Part {
        Box(Modifier.fillMaxWidth().height(if (panel.isEmpty()) 250.dp else 180.dp).background(Color.Black).clickable { if (player.isPlaying) player.pause() else player.play() }, contentAlignment = Alignment.Center) {
            BoxWithConstraints(Modifier.fillMaxHeight().aspectRatio(ar).clip(RoundedCornerShape(2.dp))) {
                val bw = maxWidth
                val bh = maxHeight
                AndroidView(
                    factory = { c ->
                        // own TextureView (not PlayerView/SurfaceView) so the Color look can be shown on it in the preview
                        val root = android.widget.FrameLayout(c)
                        val fl = AspectRatioFrameLayout(c)
                        val tv = android.view.TextureView(c)
                        val sv = android.view.SurfaceView(c)
                        // SurfaceView = smooth (video does not wait for the app UI). TextureView only while a Color look is active.
                        fl.addView(sv, android.widget.FrameLayout.LayoutParams(-1, -1))
                        fl.addView(tv, android.widget.FrameLayout.LayoutParams(-1, -1))
                        tv.visibility = android.view.View.GONE
                        root.addView(fl, android.widget.FrameLayout.LayoutParams(-1, -1, android.view.Gravity.CENTER))
                        player.setVideoSurfaceView(sv)
                        player.addListener(object : Player.Listener {
                            override fun onVideoSizeChanged(vs: androidx.media3.common.VideoSize) {
                                if (vs.height > 0 && vs.width > 0) fl.setAspectRatio(vs.width * vs.pixelWidthHeightRatio / vs.height)
                            }
                        })
                        root.tag = fl
                        fl.tag = Pair(sv, tv)
                        root
                    },
                    update = { root ->
                        val fl = root.tag as AspectRatioFrameLayout
                        fl.resizeMode = if (fmtSel == 0 || (bgSel != 0 && bgFit)) AspectRatioFrameLayout.RESIZE_MODE_FIT else AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                        // this block runs on EVERY frame (the play position changes). Touch the view only when the look really changed, otherwise the preview stutters.
                        val pr = fl.tag as Pair<*, *>
                        val sv = pr.first as android.view.SurfaceView
                        val tv = pr.second as android.view.TextureView
                        val lk = "$lookSel|$lookK|$pvLook|$pvK"
                        if (tv.tag != lk) {
                            tv.tag = lk
                            val m1 = lookColorMatrix(lookSel, lookK)
                            val m2 = lookColorMatrix(pvLook, pvK)
                            if (m1 == null && m2 == null) {
                                tv.setLayerType(android.view.View.LAYER_TYPE_NONE, null)
                                tv.visibility = android.view.View.GONE
                                sv.visibility = android.view.View.VISIBLE
                                player.setVideoSurfaceView(sv)
                            } else {
                                val cm = android.graphics.ColorMatrix()
                                m1?.let { cm.postConcat(it) }
                                m2?.let { cm.postConcat(it) }
                                val pt = android.graphics.Paint()
                                pt.colorFilter = android.graphics.ColorMatrixColorFilter(cm)
                                tv.setLayerType(android.view.View.LAYER_TYPE_HARDWARE, pt)
                                sv.visibility = android.view.View.GONE
                                tv.visibility = android.view.View.VISIBLE
                                player.setVideoTextureView(tv)
                            }
                        }
                    },
                    modifier = Modifier.fillMaxSize().graphicsLayer {
                        val z = clips.getOrNull(sel)?.zoom ?: 1f
                        val fl = if (clips.getOrNull(sel)?.flip == true) -1f else 1f
                        scaleX = z * fl; scaleY = z
                        rotationZ = -(clips.getOrNull(sel)?.rot ?: 0).toFloat()
                    }
                )
                pips.forEachIndexed { pk, pv ->
                    key(pv) { PipPreview(pv, layer == "pip" && pk == pipSel, { pipSel = pk; layer = "pip"; if (panel != "mask") panel = "pip" }, bw, bh, ar, { playing }, { globalPos() }) }
                }
                if (bgSel != 0) {
                    val bgp = if (bgSel > 0) bgPresets[bgSel - 1] else null
                    val bgi = bgImg?.asImageBitmap()
                    val zz = clips.getOrNull(sel)?.zoom ?: 1f
                    androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
                        val hr = holeRect(size.width, size.height, srcAspect, fmtSel == 0 || bgFit, zz)
                        clipRect(hr[0], hr[1], hr[2], hr[3], ClipOp.Difference) {
                            if (bgp != null) {
                                if (bgp.c1 != bgp.c2) drawRect(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color(bgp.c1), Color(bgp.c2))))
                                else drawRect(Color(bgp.c1))
                            } else if (bgi != null) {
                                val ia = bgi.width.toFloat() / bgi.height
                                val fa = size.width / size.height
                                val sw: Int; val sh: Int
                                if (ia > fa) { sh = bgi.height; sw = (bgi.height * fa).toInt() } else { sw = bgi.width; sh = (bgi.width / fa).toInt() }
                                drawImage(
                                    bgi,
                                    srcOffset = androidx.compose.ui.unit.IntOffset((bgi.width - sw) / 2, (bgi.height - sh) / 2),
                                    srcSize = androidx.compose.ui.unit.IntSize(sw, sh),
                                    dstSize = androidx.compose.ui.unit.IntSize(size.width.toInt(), size.height.toInt())
                                )
                            }
                        }
                    }
                }
                val cmask = clips.getOrNull(sel)?.mask ?: 0
                if (cmask > 0) { val mpr = if (bgSel > 0) bgPresets[bgSel - 1] else null; MaskPreview(cmask, maskS, ar, mpr?.c1 ?: 0xFF000000.toInt(), mpr?.c2 ?: 0xFF000000.toInt(), if (bgSel < 0) bgImg else null, Modifier.fillMaxSize()) }
                if (decoLetter > 0 || decoVig > 0 || decoBorder > 0) DecoPreview(decoLetter, decoVig, decoBorder, Modifier.fillMaxSize())
                if (layer == "clip" && clips.isNotEmpty()) {
                    Box(Modifier.fillMaxSize().border(3.dp, Color(0xFFFFEB3B)))
                    Text("🎞 Video clip ${sel + 1} selected", Modifier.align(Alignment.TopStart).background(Color(0xCCFFEB3B)).padding(horizontal = 6.dp, vertical = 2.dp), fontSize = 10.sp, color = Color.Black)
                }
                // फोटो / लोगो
                val bwPx = with(density) { bw.toPx() }
                val bhPx = with(density) { bh.toPx() }
                pics.forEachIndexed { pi, p ->
                    if (posMs >= p.startMs && posMs < p.startMs + p.durMs) {
                        val b0 = previewBmps[p.uri.toString()]
                        val b = if (b0 == null) null else remember(b0, p.mask) { maskedBmp(b0, p.mask) }
                        if (b != null) {
                            PicBox(p, b, bw, bh, layer == "pic" && pi == picSel, { picSel = pi; layer = "pic" }, if (playing) posMs else -1L) { n ->
                                pics = pics.toMutableList().also { l -> if (pi in l.indices) l[pi] = n }
                            }
                        }
                    }
                }
                pics.getOrNull(picSel)?.let { sp ->
                    if (layer == "pic" && posMs >= sp.startMs && posMs < sp.startMs + sp.durMs) {
                        PicToolbar(
                            Modifier.align(Alignment.TopCenter).padding(top = 4.dp),
                            onDup = {
                                pics = pics + sp.copy(x = (sp.x + 0.1f).coerceAtMost(1f), y = (sp.y - 0.1f).coerceAtLeast(-1f))
                                picSel = pics.size - 1; layer = "pic"
                            },
                            onFlip = { pics = pics.toMutableList().also { it[picSel] = sp.copy(flip = !sp.flip) } },
                            onDelete = {
                                pics = pics.toMutableList().also { it.removeAt(picSel) }
                                picSel = if (pics.isEmpty()) -1 else minOf(picSel, pics.lastIndex)
                            }
                        )
                    }
                }
                // टाइटल
                val activeT = titles.firstOrNull { posMs >= it.startMs && posMs < it.startMs + it.durMs }
                if (activeT != null) {
                    val st = styles[activeT.style]
                    val base = if (ar < 1f) bw.value * 16f / 9f else bh.value
                    val al = when (st.pos) {
                        1 -> Alignment.TopCenter
                        2 -> Alignment.BottomStart
                        3 -> Alignment.Center
                        else -> Alignment.BottomCenter
                    }
                    val ti = titles.indexOfFirst { it === activeT }
                    val custom = activeT.px > -1.5f
                    val tmod = if (custom) Modifier.align(Alignment.Center).offset(x = bw * activeT.px / 2f, y = -bh * activeT.py / 2f)
                    else Modifier.align(al).padding(horizontal = 6.dp, vertical = bh * 0.06f)
                    Text(
                        activeT.text,
                        tmod.pointerInput(ti) {
                            detectDragGestures { _, d ->
                                val cur = titles.getOrNull(ti) ?: return@detectDragGestures
                                val sx = if (cur.px > -1.5f) cur.px else 0f
                                val sy = if (cur.py > -1.5f) cur.py else when (styles[cur.style].pos) { 1 -> 0.84f; 2 -> -0.6f; 3 -> 0f; else -> -0.8f }
                                titles = titles.toMutableList().also {
                                    it[ti] = cur.copy(
                                        px = (sx + d.x / bwPx * 2f).coerceIn(-1f, 1f),
                                        py = (sy - d.y / bhPx * 2f).coerceIn(-1f, 1f)
                                    )
                                }
                            }
                        }.background(Color(st.bg)).padding(horizontal = 4.dp),
                        color = Color(st.fg), fontSize = (base * st.sizePx / 1080f).sp, textAlign = TextAlign.Center,
                        fontWeight = if (st.bold) FontWeight.Bold else FontWeight.Normal,
                        style = if (st.outline) TextStyle(shadow = Shadow(Color.Black, blurRadius = 8f)) else TextStyle.Default
                    )
                }
                TickerPreview(tick, posMs, bh, ar, layer == "ticker") { layer = "ticker"; if (panel != "mask") { panel = "ticker"; cat = "text" } }
                // फेड (live)
                val fi = fadeMs[fadeInSel]
                val fo = fadeMs[fadeOutSel]
                var fa = 0f
                if (fi > 0 && posMs < fi) fa = 1f - posMs.toFloat() / fi
                if (fo > 0 && posMs > totalMs - fo) fa = maxOf(fa, (posMs - (totalMs - fo)).toFloat() / fo)
                if (fa > 0f) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = fa.coerceIn(0f, 1f))))
                if ((transSel > 0 || transMix > 0) && clips.size > 1) {
                    val tks = if (transMix == 0) List(clips.size - 1) { transSel } else mixKinds(clips.size - 1, transMix, transSeed)
                    val tAt = transAt(posMs, clipBoundaries(clips), tks)
                    if (tAt != null) {
                        val tk = tAt.first
                        val ta = tAt.second
                        if (tk >= 5) {
                            val tq = (ta * 40f).toInt()
                            val tb = remember(tq, tk, ar) { transShapeBitmap(360, (360f / ar).toInt(), tk, tq / 40f, transColors[tk]) }
                            androidx.compose.foundation.Image(tb.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.FillBounds)
                        } else Box(Modifier.fillMaxSize().background(Color(transColors[tk]).copy(alpha = ta.coerceIn(0f, 1f))))
                    }
                }
            }
        }
        }
        Spacer(Modifier.height(2.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Text("${fmt(posMs)}/${fmt(totalMs)}", fontSize = 14.sp, modifier = Modifier.weight(1f))
            Button(
                onClick = {
                    if (clips.isEmpty()) return@Button
                    if (player.isPlaying) player.pause()
                    else {
                        if (player.playbackState == Player.STATE_ENDED || posMs >= totalMs - 100) {
                            scope.launch { scroll.scrollTo(0) }; seekGlobal(0)
                        }
                        player.play()
                    }
                },
                shape = androidx.compose.foundation.shape.CircleShape,
                contentPadding = PaddingValues(0.dp),
                modifier = Modifier.size(46.dp)
            ) { Text(if (playing) "⏸" else "▶", fontSize = 20.sp) }
            Text(formats[fmtSel], fontSize = 12.sp, textAlign = TextAlign.End,
                modifier = Modifier.weight(1f).clickable { cat = "fx"; panel = "fmt" })
        }
        Spacer(Modifier.height(4.dp))

        // ---- Multi Timeline ----
        val tickRow = tick.on && tick.text.isNotBlank()
        val tlV = rememberScrollState()
        val tlH = minOf(112 + ((pics.size + pips.size + titles.size + (if (tickRow) 1 else 0)) * 28) + (if (music != null) 28 else 0) + (if (voice != null) 28 else 0) + (if (sfxList.isNotEmpty()) 28 else 0), 236)
        Part {
        BoxWithConstraints(Modifier.fillMaxWidth().height(tlH.dp).background(Color(0xFF0D1B2A))) {
            val half = maxWidth / 2
            Column(Modifier.verticalScroll(tlV).horizontalScroll(scroll).padding(start = half, end = half)) {
                // ऊपर: फोटो / लोगो की पट्टी
                pics.forEachIndexed { i, p ->
                    if (true) {
                    Box(Modifier.width((totalMs / 1000f * dpSecS.value).dp).height(28.dp)) {
                        run {
                            Box(
                                Modifier.offset(x = (p.startMs / 1000f * dpSecS.value).dp)
                                    .width((p.durMs / 1000f * dpSecS.value).dp)
                                    .fillMaxHeight().padding(2.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(if (layer == "pic" && i == picSel) Color(0xFFFFA000) else Color(0xFFEF6C00))
                                    .clickable { picSel = i; layer = "pic"; if (panel != "mask") panel = "ovl" }
                                    .pointerInput(i) {
                                        detectHorizontalDragGestures { ch, d ->
                                            ch.consume()
                                            picSel = i; layer = "pic"
                                            val cur = pics.getOrNull(i) ?: return@detectHorizontalDragGestures
                                            val dMs = (d / dpx / dpSecS.value * 1000f).toLong()
                                            pics = pics.toMutableList().also {
                                                it[i] = cur.copy(startMs = (cur.startMs + dMs).coerceIn(0L, maxOf(totalMs - cur.durMs, 0L)))
                                            }
                                        }
                                    }
                            ) {
                                Text("🖼 ${p.name}", Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
                                    fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Clip, color = Color.White)
                                Box(
                                    Modifier.align(Alignment.CenterEnd).width(18.dp).fillMaxHeight()
                                        .background(Color(0x88FFFFFF))
                                        .pointerInput(i) {
                                            detectHorizontalDragGestures { ch, d ->
                                                ch.consume()
                                                val cur = pics.getOrNull(i) ?: return@detectHorizontalDragGestures
                                                val dMs = (d / dpx / dpSecS.value * 1000f).toLong()
                                                pics = pics.toMutableList().also {
                                                    it[i] = cur.copy(durMs = (cur.durMs + dMs).coerceIn(500L, maxOf(totalMs - cur.startMs, 500L)), toEnd = false)
                                                }
                                            }
                                        },
                                    contentAlignment = Alignment.Center
                                ) { Text("⋮", fontSize = 12.sp, color = Color.Black) }
                            }
                        }
                    }
                    }
                }
                pips.forEachIndexed { pk, pv ->
                    if (true) {
                        Box(Modifier.width((totalMs / 1000f * dpSecS.value).dp).height(28.dp)) {
                            Box(
                                Modifier.offset(x = (pv.startMs / 1000f * dpSecS.value).dp)
                                    .width((minOf(pv.durMs, maxOf(totalMs - pv.startMs, 500L)) / 1000f * dpSecS.value).dp)
                                    .fillMaxHeight().padding(2.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(if (layer == "pip" && pk == pipSel) Color(0xFF00BFA5) else Color(0xFF00897B))
                                    .clickable { pipSel = pk; layer = "pip"; if (panel != "mask") panel = "pip" }
                                    .pointerInput(pv) {
                                        detectHorizontalDragGestures { ch, d ->
                                            ch.consume()
                                            pipSel = pk; layer = "pip"
                                            val dMs = (d / dpx / dpSecS.value * 1000f).toLong()
                                            pv.startMs = (pv.startMs + dMs).coerceIn(0L, maxOf(totalMs - 500L, 0L))
                                        }
                                    }
                            ) {
                                Text("🪟 ${pv.name}", Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
                                    fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Clip, color = Color.White)
                            }
                        }
                    }
                }
                Row(Modifier.height(108.dp)) {
                    val pkTouch = pkVer
                    clips.forEachIndexed { i, c ->
                        val wDp = (lenOf(c) / 1000f * dpSecS.value).dp
                        val n = Math.ceil((wDp.value / 54f).toDouble()).toInt().coerceIn(1, if (clips.size > 12) 2 else 8)
                        Box(
                            Modifier.width(wDp).fillMaxHeight().padding(2.dp)
                                .graphicsLayer { if (dragI == i) { translationX = dragDx; alpha = 0.75f; scaleY = 1.08f } }
                                .clip(RoundedCornerShape(6.dp))
                                .border(
                                    if (i == sel) 3.dp else 1.dp,
                                    if (i == sel) Color.White else Color(0xFF556677),
                                    RoundedCornerShape(6.dp)
                                )
                                .clickable {
                                    layer = "clip"
                                    lockedSel = null
                                    gotoClip(i, clipsNow)
                                    seekGlobal(startIn(clipsNow, i) + 1)
                                }
                                .pointerInput(i) {
                                    detectDragGesturesAfterLongPress(
                                        onDragStart = { dragI = i; dragDx = 0f },
                                        onDrag = { ch, d -> ch.consume(); dragDx += d.x },
                                        onDragEnd = {
                                            val from = dragI
                                            val to = if (from in clipsNow.indices) reorderTarget(clipsNow.map { lenOf(it) }, from, dragDx / dpx) else from
                                            dragI = -1; dragDx = 0f
                                            if (from in clipsNow.indices && to != from) {
                                                val l = clipsNow.toMutableList(); l.add(to, l.removeAt(from)); clips = l
                                                gotoClip(to, l)
                                                status = "Clip ${from + 1} is now at position ${to + 1}"
                                            }
                                        },
                                        onDragCancel = { dragI = -1; dragDx = 0f }
                                    )
                                }
                        ) {
                            Row(Modifier.fillMaxSize().padding(bottom = 40.dp)) {
                                for (t in 0 until n) {
                                    Thumb(
                                        c.uri,
                                        c.startMs + (srcLen(c) * (2 * t + 1)) / (2 * n),
                                        Modifier.weight(1f).fillMaxHeight()
                                    )
                                }
                            }
                            // sound picture under the pictures: where the voice is and where it is silent
                            Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(40.dp).background(Color(0xFF0B2E1B))) {
                                if (c.mute) Text("🔇 muted", Modifier.align(Alignment.Center), fontSize = 10.sp, color = Color(0xFF9E9E9E))
                                else WaveBars(PeakStore.map[c.uri.toString()], c.startMs, c.endMs, Color(0xFF4CAF50), Modifier.fillMaxSize().padding(vertical = 2.dp))
                            }
                            Text(
                                "${i + 1}. ${c.name}  ${fmt(lenOf(c))}${if (c.mute) " 🔇" else ""}",
                                Modifier.align(Alignment.TopStart).background(Color(0x99000000)).padding(horizontal = 4.dp),
                                fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Clip
                            )
                            if (i == sel) {
                                Box(
                                    Modifier.align(Alignment.CenterStart).width(20.dp).fillMaxHeight().background(Color(0xBBFFFFFF))
                                        .pointerInput(i) {
                                            detectHorizontalDragGestures(
                                                onDragStart = { if (lockedSel == null) lockedSel = i },
                                                onDragEnd = { lockedSel = null },
                                                onDragCancel = { lockedSel = null }
                                            ) { ch, d ->
                                                ch.consume()
                                                val cur = clipsNow.getOrNull(i) ?: return@detectHorizontalDragGestures
                                                val dMs = (d / dpx / dpSecS.value * 1000f * cur.speed).toLong()
                                                val ns = (cur.startMs + dMs).coerceIn(0L, cur.endMs - 500L)
                                                clips = clipsNow.toMutableList().also { it[i] = cur.copy(startMs = ns) }
                                            }
                                        },
                                    contentAlignment = Alignment.Center
                                ) { Text("‹", fontSize = 18.sp, color = Color.Black) }
                                Box(
                                    Modifier.align(Alignment.CenterEnd).width(20.dp).fillMaxHeight().background(Color(0xBBFFFFFF))
                                        .pointerInput(i) {
                                            detectHorizontalDragGestures(
                                                onDragStart = { if (lockedSel == null) lockedSel = i },
                                                onDragEnd = { lockedSel = null },
                                                onDragCancel = { lockedSel = null }
                                            ) { ch, d ->
                                                ch.consume()
                                                val cur = clipsNow.getOrNull(i) ?: return@detectHorizontalDragGestures
                                                val dMs = (d / dpx / dpSecS.value * 1000f * cur.speed).toLong()
                                                val ne = (cur.endMs + dMs).coerceIn(cur.startMs + 500L, cur.durMs)
                                                clips = clipsNow.toMutableList().also { it[i] = cur.copy(endMs = ne) }
                                            }
                                        },
                                    contentAlignment = Alignment.Center
                                ) { Text("›", fontSize = 18.sp, color = Color.Black) }
                            }
                        }
                    }
                    Box(
                        Modifier.width(56.dp).fillMaxHeight().padding(2.dp)
                            .clip(RoundedCornerShape(6.dp)).background(Color(0xFF1E88E5))
                            .clickable { addMenu = true },
                        contentAlignment = Alignment.Center
                    ) { Text("＋", fontSize = 26.sp, color = Color.White) }
                }
                titles.forEachIndexed { i, t ->
                    Box(Modifier.width((totalMs / 1000f * dpSecS.value).dp).height(28.dp)) {
                        run {
                            Box(
                                Modifier.offset(x = (t.startMs / 1000f * dpSecS.value).dp)
                                    .width((t.durMs / 1000f * dpSecS.value).dp)
                                    .fillMaxHeight().padding(2.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(Color(0xFF8E24AA))
                                    .clickable { layer = "title"; dlgIdx = i; dlg = titles.getOrNull(i) ?: t }
                                    .pointerInput(i) {
                                        detectHorizontalDragGestures { ch, d ->
                                            ch.consume()
                                            val cur = titles.getOrNull(i) ?: return@detectHorizontalDragGestures
                                            val dMs = (d / dpx / dpSecS.value * 1000f).toLong()
                                            titles = titles.toMutableList().also {
                                                it[i] = cur.copy(startMs = (cur.startMs + dMs).coerceIn(0L, maxOf(totalMs - cur.durMs, 0L)))
                                            }
                                        }
                                    }
                            ) {
                                Text("T ${t.text}", Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
                                    fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Clip, color = Color.White)
                                Box(
                                    Modifier.align(Alignment.CenterEnd).width(18.dp).fillMaxHeight()
                                        .background(Color(0x88FFFFFF))
                                        .pointerInput(i) {
                                            detectHorizontalDragGestures { ch, d ->
                                                ch.consume()
                                                val cur = titles.getOrNull(i) ?: return@detectHorizontalDragGestures
                                                val dMs = (d / dpx / dpSecS.value * 1000f).toLong()
                                                titles = titles.toMutableList().also {
                                                    it[i] = cur.copy(durMs = (cur.durMs + dMs).coerceIn(500L, maxOf(totalMs - cur.startMs, 500L)))
                                                }
                                            }
                                        },
                                    contentAlignment = Alignment.Center
                                ) { Text("⋮", fontSize = 12.sp, color = Color.Black) }
                            }
                        }
                    }
                }
                if (tick.on && tick.text.isNotBlank()) {
                    val tEnd = if (tick.durMs() <= 0L) totalMs else minOf(tick.startMs + tick.durMs(), totalMs)
                    Box(Modifier.width((totalMs / 1000f * dpSecS.value).dp).height(28.dp)) {
                        Box(
                            Modifier.offset(x = (tick.startMs / 1000f * dpSecS.value).dp)
                                .width((maxOf(tEnd - tick.startMs, 500L) / 1000f * dpSecS.value).dp)
                                .fillMaxHeight().padding(2.dp).clip(RoundedCornerShape(6.dp))
                                .background(if (panel == "ticker") Color(0xFFE53935) else Color(0xFFB71C1C))
                                .clickable { layer = "ticker"; if (panel != "mask") { panel = "ticker"; cat = "text" } }
                                .pointerInput(Unit) {
                                    detectHorizontalDragGestures { ch, d ->
                                        ch.consume(); layer = "ticker"; if (panel != "mask") { panel = "ticker"; cat = "text" }
                                        val dMs = (d / dpx / dpSecS.value * 1000f).toLong()
                                        tick.startMs = (tick.startMs + dMs).coerceIn(0L, maxOf(totalMs - 500L, 0L))
                                    }
                                }
                        ) {
                            Text("📰 ${tick.label} ${tick.text}", Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
                                fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Clip, color = Color.White)
                            Box(
                                Modifier.align(Alignment.CenterEnd).width(18.dp).fillMaxHeight()
                                    .background(Color(0x88FFFFFF))
                                    .pointerInput(Unit) {
                                        detectHorizontalDragGestures { ch, d ->
                                            ch.consume()
                                            val curEnd = if (tick.durMs() <= 0L) totalMs else minOf(tick.startMs + tick.durMs(), totalMs)
                                            val dMs = (d / dpx / dpSecS.value * 1000f).toLong()
                                            tick.durCustom = (curEnd - tick.startMs + dMs).coerceIn(500L, maxOf(totalMs - tick.startMs, 500L))
                                        }
                                    },
                                contentAlignment = Alignment.Center
                            ) { Text("⋮", fontSize = 12.sp, color = Color.Black) }
                        }
                    }
                }
                if (music != null) {
                    Box(Modifier.width((totalMs / 1000f * dpSecS.value).dp).height(28.dp)) {
                        Box(Modifier.fillMaxSize().padding(2.dp).clip(RoundedCornerShape(6.dp)).background(Color(0xFF2E7D32)).clickable { panel = "audio" }) {
                            WaveBars(musicPk, 0L, totalMs, Color(0xCCFFFFFF), Modifier.fillMaxSize().padding(vertical = 2.dp))
                            Text("🎵 $musicName", Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
                                fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Clip, color = Color.White)
                        }
                    }
                }
                if (voice != null) {
                    Box(Modifier.width((totalMs / 1000f * dpSecS.value).dp).height(28.dp)) {
                        Box(
                            Modifier.offset(x = (voiceStart / 1000f * dpSecS.value).dp)
                                .width((voiceDur / 1000f * dpSecS.value).dp)
                                .fillMaxHeight().padding(2.dp).clip(RoundedCornerShape(6.dp)).background(Color(0xFF1565C0)).clickable { panel = "audio" }
                        ) {
                            WaveBars(voicePk, 0L, voiceDur, Color(0xCCFFFFFF), Modifier.fillMaxSize().padding(vertical = 2.dp))
                            Text("🎙 Voice", Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
                                fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Clip, color = Color.White)
                        }
                    }
                }
                if (sfxList.isNotEmpty()) {
                    Box(Modifier.width((totalMs / 1000f * dpSecS.value).dp).height(28.dp)) {
                        for ((k, at) in sfxList) {
                            Box(
                                Modifier.offset(x = (at / 1000f * dpSecS.value).dp).padding(vertical = 3.dp).width(26.dp).fillMaxHeight()
                                    .clip(RoundedCornerShape(6.dp)).background(Color(0xFFD84315)),
                                contentAlignment = Alignment.Center
                            ) { Text("🔊", fontSize = 11.sp) }
                        }
                    }
                }
            }
            Column(Modifier.align(Alignment.TopStart).width(30.dp).verticalScroll(tlV).background(Color(0xE60D1B2A))) {
                repeat(pics.size) { Box(Modifier.height(28.dp).fillMaxWidth(), contentAlignment = Alignment.Center) { Text("🖼", fontSize = 14.sp) } }
                repeat(pips.size) { Box(Modifier.height(28.dp).fillMaxWidth(), contentAlignment = Alignment.Center) { Text("🪟", fontSize = 14.sp) } }
                Box(Modifier.height(80.dp).fillMaxWidth(), contentAlignment = Alignment.Center) { Text("🎞", fontSize = 16.sp) }
                repeat(titles.size) { Box(Modifier.height(28.dp).fillMaxWidth(), contentAlignment = Alignment.Center) { Text("🅣", fontSize = 14.sp) } }
                if (tickRow) Box(Modifier.height(28.dp).fillMaxWidth(), contentAlignment = Alignment.Center) { Text("📰", fontSize = 14.sp) }
                if (music != null) Box(Modifier.height(28.dp).fillMaxWidth(), contentAlignment = Alignment.Center) { Text("🎵", fontSize = 14.sp) }
                if (voice != null) Box(Modifier.height(28.dp).fillMaxWidth(), contentAlignment = Alignment.Center) { Text("🎙", fontSize = 14.sp) }
                if (sfxList.isNotEmpty()) Box(Modifier.height(28.dp).fillMaxWidth(), contentAlignment = Alignment.Center) { Text("🔊", fontSize = 14.sp) }
            }
            Box(Modifier.align(Alignment.Center).width(2.dp).fillMaxHeight().background(Color(0xFFFFEB3B)))
        }
        }

        clips.getOrNull(sel)?.let { qc ->
            val qoff = posMs - startIn(clips, sel)
            ClipBar(
                c = qc, number = sel + 1,
                canSplit = true, hasLeft = sel > 0, hasRight = sel < clips.size - 1,
                onSplit = {
                    if (qoff > 500 && lenOf(qc) - qoff > 500) {
                        val cut = qc.startMs + (qoff * qc.speed).toLong()
                        val l = clips.toMutableList()
                        l[sel] = qc.copy(endMs = cut)
                        l.add(sel + 1, qc.copy(startMs = cut))
                        clips = l
                    } else status = "Place the yellow line in the middle of the clip to cut"
                },
                onCutLeft = {
                    if (qoff > 150 && lenOf(qc) - qoff > 150) {
                        val l = clips.toMutableList()
                        l[sel] = qc.copy(startMs = qc.startMs + (qoff * qc.speed).toLong())
                        clips = l
                        gotoClip(sel, l)
                        status = "Deleted everything LEFT of the yellow line"
                    } else status = "Put the yellow line inside the clip first"
                },
                onCutRight = {
                    if (qoff > 150 && lenOf(qc) - qoff > 150) {
                        val l = clips.toMutableList()
                        l[sel] = qc.copy(endMs = qc.startMs + (qoff * qc.speed).toLong())
                        clips = l
                        gotoMs(startIn(l, sel) + lenOf(l[sel]) - 1)
                        status = "Deleted everything RIGHT of the yellow line"
                    } else status = "Put the yellow line inside the clip first"
                },
                onDelete = {
                    val l = clips.toMutableList(); l.removeAt(sel); clips = l
                    if (l.isNotEmpty()) gotoClip(minOf(sel, l.lastIndex), l)
                    status = "Clip deleted"
                },
                onCopy = {
                    val l = clips.toMutableList(); l.add(sel + 1, qc.copy()); clips = l
                    gotoClip(sel + 1, l)
                },
                onChange = { nc -> clips = clips.toMutableList().also { it[sel] = nc } },
                onLeft = { val l = clips.toMutableList(); l.add(sel - 1, l.removeAt(sel)); clips = l; gotoClip(sel - 1, l) },
                onRight = { val l = clips.toMutableList(); l.add(sel + 1, l.removeAt(sel)); clips = l; gotoClip(sel + 1, l) },
                onMore = { cat = "edit"; panel = "cut" }
            )
        }

        // ======== बीच का हिस्सा: चुने हुए बटन का पैनल (यही स्क्रॉल होता है) ========
        Box(Modifier.weight(1f).fillMaxWidth()) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = 6.dp)) {
                when (panel) {
                    "add" -> Part {
                        Text("✚ What do you want to add?", style = MaterialTheme.typography.titleSmall)
                        Spacer(Modifier.height(6.dp))
                        Button(onClick = { addMenu = true }, modifier = Modifier.fillMaxWidth()) { Text("🎬 Add video (main timeline)") }
                        Spacer(Modifier.height(6.dp))
                        Button(onClick = { picPicker.launch(arrayOf("image/*")) }, modifier = Modifier.fillMaxWidth()) { Text("🖼 Add photo / logo (on top of video)") }
                        Spacer(Modifier.height(6.dp))
                        Button(onClick = { musicPicker.launch(arrayOf("audio/*")) }, modifier = Modifier.fillMaxWidth()) { Text("🎵 Add background music (under the video)") }
                        Spacer(Modifier.height(6.dp))
                        OutlinedButton(onClick = {
                            player.pause(); clips = emptyList(); titles = emptyList(); pics = emptyList(); picSel = -1; lockedSel = null
                        }, modifier = Modifier.fillMaxWidth()) { Text("🗑 Clear — remove everything") }
                        Spacer(Modifier.height(6.dp))
                        Text("Video over video (PiP) will come in the next version.", fontSize = 11.sp)
                    }
                    "cut" -> Part {
                        val c = clips.getOrNull(sel)
                        Text("✂ Cut", style = MaterialTheme.typography.titleSmall)
                        if (c == null) Text("First tap a video clip in the timeline to select it.")
                        else {
                            Text("Selected: ${sel + 1}. ${c.name}  •  Start ${fmt(c.startMs)}  End ${fmt(c.endMs)}", fontSize = 12.sp)
                            val off = posMs - startIn(clips, sel)
                            Spacer(Modifier.height(4.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(onClick = {
                                    if (off > 300 && lenOf(c) - off > 300) {
                                        val l = clips.toMutableList()
                                        l[sel] = c.copy(startMs = c.startMs + (off * c.speed).toLong())
                                        clips = l
                                        gotoClip(sel, l)
                                    } else status = "Place the yellow line in the middle of the clip"
                                }) { Text("◀✂ Cut off the front", fontSize = 12.sp) }
                                OutlinedButton(onClick = {
                                    if (off > 300 && lenOf(c) - off > 300) {
                                        val l = clips.toMutableList()
                                        l[sel] = c.copy(endMs = c.startMs + (off * c.speed).toLong())
                                        clips = l
                                        gotoMs(startIn(l, sel) + lenOf(l[sel]) - 1)
                                    } else status = "Place the yellow line in the middle of the clip"
                                }) { Text("✂▶ Cut off the back", fontSize = 12.sp) }
                            }
                            Text("Everything before / after the yellow line will be cut.", fontSize = 11.sp)
                            Text("Start (Trim) — cut from the front", fontSize = 12.sp)
                            Slider(
                                value = c.startMs.toFloat(), valueRange = 0f..c.durMs.toFloat(),
                                onValueChange = { v ->
                                    if (lockedSel == null) lockedSel = sel
                                    val s = minOf(v.toLong(), c.endMs - 500).coerceAtLeast(0)
                                    val d = s - c.startMs
                                    clips = clips.toMutableList().also { it[sel] = c.copy(startMs = s) }
                                    scope.launch { scroll.scrollBy(-(d / c.speed) * pxPerMs) }
                                },
                                onValueChangeFinished = { lockedSel = null }
                            )
                            Text("End (Trim) — cut from the back", fontSize = 12.sp)
                            Slider(
                                value = c.endMs.toFloat(), valueRange = 0f..c.durMs.toFloat(),
                                onValueChange = { v ->
                                    if (lockedSel == null) lockedSel = sel
                                    val e = maxOf(v.toLong(), c.startMs + 500).coerceAtMost(c.durMs)
                                    clips = clips.toMutableList().also { it[sel] = c.copy(endMs = e) }
                                },
                                onValueChangeFinished = { lockedSel = null }
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(onClick = {
                                    if (off > 500 && lenOf(c) - off > 500) {
                                        val cut = c.startMs + (off * c.speed).toLong()
                                        val l = clips.toMutableList()
                                        l[sel] = c.copy(endMs = cut)
                                        l.add(sel + 1, c.copy(startMs = cut))
                                        clips = l
                                    } else status = "Place the yellow line in the middle of the clip to cut"
                                }) { Text("✂ Split in two", fontSize = 12.sp) }
                                OutlinedButton(onClick = {
                                    val l = clips.toMutableList()
                                    l.add(sel + 1, c.copy())
                                    clips = l
                                    gotoClip(sel + 1, l)
                                }) { Text("⧉ Copy", fontSize = 12.sp) }
                                OutlinedButton(onClick = {
                                    val l = clips.toMutableList(); l.removeAt(sel); clips = l
                                    if (l.isNotEmpty()) gotoClip(minOf(sel, l.lastIndex), l)
                                }) { Text("🗑 Delete", fontSize = 12.sp) }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(onClick = {
                                    if (sel > 0) {
                                        val l = clips.toMutableList(); l.add(sel - 1, l.removeAt(sel)); clips = l
                                        gotoClip(sel - 1, l)
                                    }
                                }) { Text("◀ Move earlier", fontSize = 12.sp) }
                                OutlinedButton(onClick = {
                                    if (sel < clips.size - 1) {
                                        val l = clips.toMutableList(); l.add(sel + 1, l.removeAt(sel)); clips = l
                                        gotoClip(sel + 1, l)
                                    }
                                }) { Text("Move later ▶", fontSize = 12.sp) }
                                OutlinedButton(onClick = {
                                    clips = clips.toMutableList().also { it[sel] = c.copy(mute = !c.mute) }
                                }) { Text(if (c.mute) "🔊 Sound on" else "🔇 Sound off", fontSize = 12.sp) }
                            }
                        }
                    }
                    "title" -> Part {
                        Text("🅣 Title", style = MaterialTheme.typography.titleSmall)
                        Spacer(Modifier.height(4.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = {
                                dlgIdx = -1
                                dlg = Title("Type your title here", posMs, 3000, 0)
                            }) { Text("✚ Add title") }
                            OutlinedButton(onClick = {
                                if (clips.isNotEmpty()) autoDlg = true else status = "Add a video first"
                            }) { Text("⚡ Auto YouTube") }
                        }
                        Spacer(Modifier.height(4.dp))
                        OutlinedButton(onClick = { subDlg = true }) { Text("📝 Many subtitles (several lines)") }
                        Spacer(Modifier.height(4.dp))
                        Text("Emoji / stickers (tap — it is placed at the yellow line)", fontSize = 12.sp)
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            emojis.forEach { e ->
                                OutlinedButton(onClick = {
                                    titles = titles + Title(e, posMs, 3000, 6)
                                }) { Text(e, fontSize = 20.sp) }
                            }
                        }
                        Text("Hold a title in the preview and drag it anywhere. To change its time, tap the title in the list below and use the start slider. Auto YouTube asks for the video and channel name, then adds the headline, channel name and subscribe text automatically.", fontSize = 11.sp)
                        Spacer(Modifier.height(6.dp))
                        titles.forEachIndexed { i, t ->
                            OutlinedButton(
                                onClick = { dlgIdx = i; dlg = t },
                                modifier = Modifier.fillMaxWidth()
                            ) { Text("✎ ${fmt(t.startMs)} • ${t.text}", maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 12.sp) }
                        }
                    }
                    "ovl" -> Part {
                        Text("🖼 Photo / logo (on top of video)", style = MaterialTheme.typography.titleSmall)
                        Spacer(Modifier.height(4.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { picPicker.launch(arrayOf("image/*")) }) { Text("✚ Photo / logo") }
                            OutlinedButton(onClick = { wmPicker.launch(arrayOf("image/*")) }) { Text("🏷 Watermark", fontSize = 12.sp) }
                        }
                        Text("🏷 Watermark = your logo is placed small in the bottom-right corner of the whole video.", fontSize = 11.sp)
                        val p = pics.getOrNull(picSel)
                        if (p == null) Text("No photo selected. Tap an orange bar in the timeline above, or add a new photo.", fontSize = 12.sp)
                        else {
                            fun upd(n: Pic) { pics = pics.toMutableList().also { it[picSel] = n } }
                            Spacer(Modifier.height(4.dp))
                            Text("Selected: ${picSel + 1}. ${p.name}", fontSize = 12.sp)
                            Text("Animation (when it appears / disappears)", fontSize = 12.sp)
                            ChipRow(picAnimNames, p.anim) { upd(p.copy(anim = it)) }
                            Text("Shape (mask) — cuts this photo into a shape", fontSize = 12.sp)
                            ChipRow(maskNames.take(12), p.mask) { upd(p.copy(mask = it)) }
                            Text("Position: drag in the preview with your finger, or tap here.", fontSize = 12.sp)
                            val gx = listOf(-0.65f, 0f, 0.65f)
                            val gy = listOf(0.65f, 0f, -0.65f)
                            val arrows = listOf(listOf("↖", "⬆", "↗"), listOf("⬅", "●", "➡"), listOf("↙", "⬇", "↘"))
                            for (r in 0..2) {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    for (cc in 0..2) {
                                        OutlinedButton(onClick = { upd(p.copy(x = gx[cc], y = gy[r])) }) { Text(arrows[r][cc]) }
                                    }
                                }
                            }
                            NudgePad(
                                onMove = { dx, dy -> pics.getOrNull(picSel)?.let { c -> upd(c.copy(x = (c.x + dx * 2f).coerceIn(-1.5f, 1.5f), y = (c.y + dy * 2f).coerceIn(-1.5f, 1.5f))) } },
                                onSize = { f -> pics.getOrNull(picSel)?.let { c -> upd(c.copy(size = (c.size * f).coerceIn(0.05f, 1.5f))) } },
                                onRot = { d -> pics.getOrNull(picSel)?.let { c -> upd(c.copy(rot = c.rot + d)) } }
                            )
                            Text("Size: ${(p.size * 100).toInt()}%", fontSize = 12.sp)
                            Slider(value = p.size, valueRange = 0.05f..1.5f, onValueChange = { upd(p.copy(size = it)) })
                            Text("Transparency: ${(p.alpha * 100).toInt()}%", fontSize = 12.sp)
                            Slider(value = p.alpha, valueRange = 0.1f..1f, onValueChange = { upd(p.copy(alpha = it)) })
                            Text("Left-Right", fontSize = 12.sp)
                            Slider(value = p.x, valueRange = -1f..1f, onValueChange = { upd(p.copy(x = it)) })
                            Text("Up-Down", fontSize = 12.sp)
                            Slider(value = p.y, valueRange = -1f..1f, onValueChange = { upd(p.copy(y = it)) })
                            Text("Start: ${fmt(p.startMs)}", fontSize = 12.sp)
                            Slider(
                                value = p.startMs.toFloat(), valueRange = 0f..maxOf(totalMs, 1000L).toFloat(),
                                onValueChange = { upd(p.copy(startMs = it.toLong())) }
                            )
                            OutlinedButton(onClick = { upd(p.copy(startMs = posMs)) }) { Text("Start at the yellow line", fontSize = 12.sp) }
                            Text("Shown for: ${p.durMs / 1000} sec", fontSize = 12.sp)
                            Slider(
                                value = p.durMs.toFloat().coerceAtMost(maxOf(totalMs, 2000L).toFloat()),
                                valueRange = 1000f..maxOf(totalMs, 2000L).toFloat(),
                                onValueChange = { upd(p.copy(durMs = it.toLong(), toEnd = false)) }
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(onClick = { upd(p.copy(durMs = maxOf(totalMs - p.startMs, 1000L), toEnd = true)) }) { Text("⇥ Until end of video", fontSize = 12.sp) }
                                OutlinedButton(onClick = { upd(p.copy(startMs = 0L, durMs = maxOf(totalMs, 1000L), toEnd = true)) }) { Text("↔ Whole video", fontSize = 12.sp) }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                                OutlinedButton(onClick = { upd(p.copy(durMs = 10_000L, toEnd = false)) }) { Text("⏱ 10 sec", fontSize = 12.sp) }
                                OutlinedButton(onClick = { upd(p.copy(durMs = 30_000L, toEnd = false)) }) { Text("⏱ 30 sec", fontSize = 12.sp) }
                                OutlinedButton(onClick = { upd(p.copy(durMs = 60_000L, toEnd = false)) }) { Text("⏱ 1 min", fontSize = 12.sp) }
                                OutlinedButton(onClick = { upd(p.copy(durMs = 120_000L, toEnd = false)) }) { Text("⏱ 2 min", fontSize = 12.sp) }
                            }
                            OutlinedButton(onClick = {
                                pics = pics.map { q -> q.copy(durMs = maxOf(totalMs - q.startMs, 1000L), toEnd = true) }
                                status = "All ${pics.size} photos/logos now stay until the end of the video"
                            }) { Text("⇥ ALL photos/logos → until end", fontSize = 12.sp) }
                            OutlinedButton(onClick = {
                                pics = pics.map { q -> q.copy(startMs = 0L, durMs = maxOf(totalMs, 1000L), toEnd = true) }
                                status = "All ${pics.size} photos/logos now cover the whole video"
                            }) { Text("↔ ALL photos/logos → whole video", fontSize = 12.sp) }
                            Text("You can also drag the ⋮ handle at the right end of the orange bar in the timeline to make it longer or shorter.", fontSize = 11.sp)
                            Text("Layer (which one stays on top)", fontSize = 12.sp)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(onClick = {
                                    if (picSel < pics.size - 1) {
                                        val l = pics.toMutableList(); l.add(picSel + 1, l.removeAt(picSel)); pics = l; picSel++
                                    }
                                }) { Text("▲ Bring forward", fontSize = 12.sp) }
                                OutlinedButton(onClick = {
                                    if (picSel > 0) {
                                        val l = pics.toMutableList(); l.add(picSel - 1, l.removeAt(picSel)); pics = l; picSel--
                                    }
                                }) { Text("▼ Send back", fontSize = 12.sp) }
                                OutlinedButton(onClick = {
                                    pics = pics.toMutableList().also { it.removeAt(picSel) }
                                    picSel = if (pics.isEmpty()) -1 else minOf(picSel, pics.size - 1)
                                }) { Text("🗑 Delete", fontSize = 12.sp) }
                            }
                        }
                    }
                    "studio" -> Part { StudioPanel(studio) { studio = it } }
                    "beat" -> Part {
                        Text("🥁 Beat Sync: cut clips on the music beat", style = MaterialTheme.typography.titleSmall)
                        Text("First add music in 🎵 Music/Voice. This finds the beat of your music and trims every clip so each cut falls exactly on a beat. Music plays from the start of the video.", fontSize = 11.sp)
                        Spacer(Modifier.height(6.dp))
                        Text("One clip lasts…", fontSize = 12.sp)
                        ChipRow(listOf("1 beat", "2 beats", "4 beats", "8 beats"), beatN) { beatN = it }
                        Spacer(Modifier.height(6.dp))
                        Button(onClick = { beatSyncNow() }, enabled = !beatBusy) { Text(if (beatBusy) "⏳ Listening…" else "🥁 Detect beat & cut all clips") }
                        if (beatInfo.isNotEmpty()) Text(beatInfo, fontSize = 12.sp)
                        Text("Tip: use 🎞 Transition → Different each, so every beat gets a new effect. If the cuts feel at half or double speed, try 2 beats or 1 beat. Undo (top) brings the old lengths back.", fontSize = 11.sp)
                    }
                    "look" -> Part {
                        LookPanel(lookSel, lookK, { lookSel = it }) { lookK = it }
                        if (effDiag.isNotEmpty()) Text(effDiag, fontSize = 11.sp, color = Color(0xFFFFEB3B))
                        Spacer(Modifier.height(10.dp))
                        Text("🎞 Different look for each clip", style = MaterialTheme.typography.titleSmall)
                        Text("Tip: set the look above to Normal when you use per-clip looks, otherwise both are added together. The preview shows the look of the selected clip; the export gives every clip its own look.", fontSize = 11.sp)
                        Spacer(Modifier.height(4.dp))
                        val lc = clips.getOrNull(sel)
                        if (lc == null) Text("Tap a clip in the timeline to give it its own look.", fontSize = 12.sp)
                        else {
                            Text("Clip ${sel + 1}: ${looks13[lc.look]}", fontSize = 12.sp)
                            ChipRow(looks13, lc.look) { v -> clips = clips.toMutableList().also { it[sel] = lc.copy(look = v) } }
                            if (lc.look != 0) {
                                Text("Strength: ${(lc.lookK * 100).toInt()}%", fontSize = 12.sp)
                                Slider(value = lc.lookK, valueRange = 0.1f..1f, onValueChange = { v -> clips = clips.toMutableList().also { it[sel] = lc.copy(lookK = v) } })
                            }
                            Button(onClick = {
                                clips = clips.map { it.copy(look = lc.look, lookK = lc.lookK) }
                                status = "✅ Look \"${looks13[lc.look]}\" applied to ALL ${clips.size} clips"
                            }) { Text("▶ Use this look on ALL clips") }
                        }
                        Spacer(Modifier.height(4.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedButton(onClick = {
                                clips = clips.mapIndexed { i, c -> c.copy(look = 1 + i % 12, lookK = 1f) }
                                status = "🔁 Looks given to ${clips.size} clips, one after another"
                            }) { Text("🔁 Cycle in order", fontSize = 12.sp) }
                            OutlinedButton(onClick = {
                                var prev = 0
                                clips = clips.map { c ->
                                    var n = 1 + kotlin.random.Random.nextInt(12)
                                    if (n == prev) n = 1 + n % 12
                                    prev = n; c.copy(look = n, lookK = 1f)
                                }
                                status = "🎲 Random looks given to ${clips.size} clips"
                            }) { Text("🎲 Random each", fontSize = 12.sp) }
                            OutlinedButton(onClick = { clips = clips.map { it.copy(look = 0) }; status = "Clip looks cleared" }) { Text("Clear", fontSize = 12.sp) }
                        }
                    }
                    "cap" -> Part {
                        Text("🤖 Auto Caption (from recording / video, automatically)", style = MaterialTheme.typography.titleSmall)
                        Text("Record your voice (🎵 Music → 🎙) or use speech already in the video, then one button turns everything said into timed titles. It runs on the phone itself; the model downloads once.", fontSize = 11.sp)
                        Spacer(Modifier.height(6.dp))
                        Text("Language", fontSize = 12.sp)
                        ChipRow(voskLabels, autoModel) { autoModel = it }
                        val ready = voskReady(ctx, voskNames[autoModel]) && modelTick >= 0
                        Spacer(Modifier.height(4.dp))
                        if (!ready) {
                            Button(onClick = { downloadModelNow() }, enabled = !autoBusy) { Text("⬇ Download model (one time)") }
                        } else {
                            Text("✓ Model ready", fontSize = 12.sp)
                            Spacer(Modifier.height(4.dp))
                            Text("Make captions from", fontSize = 12.sp)
                            ChipRow(listOf("🎙 My voice", "Selected clip", "Whole video"), autoSrc) { autoSrc = it }
                        }
                        Spacer(Modifier.height(4.dp))
                        Text("How to show", fontSize = 12.sp)
                        ChipRow(listOf("Full line", "4 words at a time", "2 words at a time (fast)"), capChunk) { capChunk = it }
                        Spacer(Modifier.height(4.dp))
                        Text("Style", fontSize = 12.sp)
                        ChipRow(styles.map { it.name }, capStyle) { capStyle = it }
                        Spacer(Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Button(onClick = { autoCaptionNow() }, enabled = ready && !autoBusy) { Text(if (autoBusy) "⏳ Working…" else "✨ Make captions") }
                            OutlinedButton(onClick = { titles = emptyList() }) { Text("🗑 Delete all titles", fontSize = 11.sp) }
                        }
                        Text("For good results the voice should be clear with no loud music behind it. Later you can fix each caption by tapping it in the title list.", fontSize = 11.sp)
                        Spacer(Modifier.height(12.dp))
                        Text("🗣 Live: write while you speak", style = MaterialTheme.typography.titleSmall)
                        Text("The video plays when you press the button, and whatever is spoken (your voice, or the video's sound coming from the speaker) becomes a title and is added to the timeline at the right time.", fontSize = 11.sp)
                        Spacer(Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (!capOn) Button(onClick = {
                                if (ctx.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED) startCap()
                                else capPerm.launch(Manifest.permission.RECORD_AUDIO)
                            }) { Text("🎤 Start speaking") }
                            else Button(onClick = { stopCap() }) { Text("⏹ Stop") }
                        }
                        if (capOn) Text("Listening: $capLive", fontSize = 13.sp)
                        Spacer(Modifier.height(6.dp))
                        Text("Language", fontSize = 12.sp)
                        ChipRow(listOf("Hindi", "English (India)", "English (US)"), capLang) { capLang = it }
                        Spacer(Modifier.height(4.dp))
                        Text("Important: internet must be on. Speak in a quiet place with the phone mic close to your mouth. Captions will not be made from video sound in earphones. Later you can fix each caption by tapping it in the title list.", fontSize = 11.sp)
                    }
                    "clipfx" -> Part {
                        val c = clips.getOrNull(sel)
                        Text("🎚 Clip: volume, zoom, rotate", style = MaterialTheme.typography.titleSmall)
                        Button(onClick = { autoVolumeNow() }, enabled = !volBusy) { Text(if (volBusy) "⏳ Measuring…" else "🔊 Auto volume: make ALL clips equally loud") }
                        Text("Loud clips are lowered to match the quieter ones. Works on all clips at once.", fontSize = 11.sp)
                        Spacer(Modifier.height(6.dp))
                        Text("⚙ Change ALL ${clips.size} clips at once", style = MaterialTheme.typography.titleSmall)
                        Text("Speed for all", fontSize = 12.sp)
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f).forEach { sp ->
                                OutlinedButton(onClick = { clips = clips.map { it.copy(speed = sp) }; status = "✅ All clips: speed ${sp}x" }) { Text("${sp}x", fontSize = 12.sp) }
                            }
                        }
                        Text("Volume for all", fontSize = 12.sp)
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(1f, 0.7f, 0.5f, 0.3f).forEach { v ->
                                OutlinedButton(onClick = { clips = clips.map { it.copy(vol = v) }; status = "✅ All clips: volume ${(v * 100).toInt()}%" }) { Text("${(v * 100).toInt()}%", fontSize = 12.sp) }
                            }
                            OutlinedButton(onClick = { clips = clips.map { it.copy(mute = true) }; status = "🔇 All clips muted" }) { Text("🔇 Mute all", fontSize = 12.sp) }
                            OutlinedButton(onClick = { clips = clips.map { it.copy(mute = false) }; status = "🔊 Sound on for all clips" }) { Text("🔊 Sound all", fontSize = 12.sp) }
                        }
                        Text("Zoom for all", fontSize = 12.sp)
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(1f, 1.1f, 1.25f, 1.5f).forEach { z ->
                                OutlinedButton(onClick = { clips = clips.map { it.copy(zoom = z) }; status = "✅ All clips: zoom ${z}x" }) { Text("${z}x", fontSize = 12.sp) }
                            }
                            OutlinedButton(onClick = { clips = clips.map { it.copy(rot = (it.rot + 90) % 360) } }) { Text("⟳ Rotate all", fontSize = 12.sp) }
                            OutlinedButton(onClick = { clips = clips.map { it.copy(flip = !it.flip) } }) { Text("⇋ Mirror all", fontSize = 12.sp) }
                        }
                        Text("Undo (top) brings the old values back.", fontSize = 11.sp)
                        Spacer(Modifier.height(8.dp))
                        if (c == null) Text("First tap a video clip in the timeline to select it.", fontSize = 12.sp)
                        else {
                            Text("Selected: ${sel + 1}. ${c.name}", fontSize = 12.sp)
                            Spacer(Modifier.height(6.dp))
                            Text("This clip's volume: ${(c.vol * 100).toInt()}%", fontSize = 12.sp)
                            Slider(value = c.vol, valueRange = 0f..1f, onValueChange = { v ->
                                clips = clips.toMutableList().also { it[sel] = c.copy(vol = v) }
                            })
                            Text("Zoom: ${"%.2f".format(c.zoom)}x", fontSize = 12.sp)
                            Slider(value = c.zoom, valueRange = 1f..3f, onValueChange = { v ->
                                clips = clips.toMutableList().also { it[sel] = c.copy(zoom = v) }
                            })
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf(1f, 1.25f, 1.5f, 2f).forEach { z ->
                                    OutlinedButton(onClick = {
                                        clips = clips.toMutableList().also { it[sel] = c.copy(zoom = z) }
                                    }) { Text("${z}x", fontSize = 12.sp) }
                                }
                            }
                            Spacer(Modifier.height(6.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(onClick = {
                                    clips = clips.toMutableList().also { it[sel] = c.copy(rot = (c.rot + 90) % 360) }
                                }) { Text("⟳ Rotate (${c.rot}°)", fontSize = 12.sp) }
                                OutlinedButton(onClick = {
                                    clips = clips.toMutableList().also { it[sel] = c.copy(flip = !c.flip) }
                                }) { Text(if (c.flip) "⇋ Mirror: on" else "⇋ Mirror (flip)", fontSize = 12.sp) }
                            }
                            Text("After rotating, choose 16:9 or 9:16 in 📐 Size so the export shape is correct.", fontSize = 11.sp)
                            Text("Zoom enlarges the video from the center and the edges are cut. It applies only to the selected clip. Volume changes can be heard when you play the preview.", fontSize = 11.sp)
                        }
                    }
                    "spd" -> Part {
                        val c = clips.getOrNull(sel)
                        Text("⏩ Speed", style = MaterialTheme.typography.titleSmall)
                        if (c == null) Text("First tap a video clip in the timeline to select it.", fontSize = 12.sp)
                        else {
                            Text("Selected: ${sel + 1}. ${c.name} • now ${c.speed}x", fontSize = 12.sp)
                            Spacer(Modifier.height(6.dp))
                            ChipRow(speedOpts, speedVals.indexOfFirst { it == c.speed }.coerceAtLeast(3)) { i ->
                                clips = clips.toMutableList().also { it[sel] = c.copy(speed = speedVals[i]) }
                            }
                            Spacer(Modifier.height(4.dp))
                            Text("0.25x–0.75x = slow motion, 1.5x–3x = fast. The voice pitch does not change. It applies only to the selected clip; other clips stay as they are.", fontSize = 11.sp)
                        }
                    }
                    "fx" -> Part {
                        Text("✨ Fade (slowly in and out of black)", style = MaterialTheme.typography.titleSmall)
                        Spacer(Modifier.height(6.dp))
                        Text("Fade-in at the start", fontSize = 12.sp)
                        ChipRow(fadeOpts, fadeInSel) { fadeInSel = it }
                        Spacer(Modifier.height(6.dp))
                        Text("Fade-out at the end", fontSize = 12.sp)
                        ChipRow(fadeOpts, fadeOutSel) { fadeOutSel = it }
                        Text("Fade is applied only in Export, not shown in the preview.", fontSize = 11.sp)
                    }
                    "trans" -> Part { TransPanel(transSel, clips.size, transMix, { transMix = it }, { transSeed++ }) { transSel = it } }
                    "draw" -> Part {
                        Text("✏ Drawing (draw with your finger)", style = MaterialTheme.typography.titleSmall)
                        Text("Draw arrows, circles, outlines or write by hand on the frame at the yellow line. When done it is placed like a photo that you can drag, rotate, resize or delete.", fontSize = 11.sp)
                        Spacer(Modifier.height(6.dp))
                        Button(enabled = sel >= 0, onClick = {
                            val dc = clips[sel]
                            val dOff = posMs - startIn(clips, sel)
                            scope.launch {
                                val fb = withContext(Dispatchers.Default) { frameForDraw(ctx, dc.uri, dc.startMs + (dOff * dc.speed).toLong()) }
                                drawFrame = fb
                                drawOpen = true
                            }
                        }) { Text("✏ Start drawing here") }
                        if (sel < 0) Text("Add a video first.", fontSize = 11.sp)
                    }
                    "mask" -> Part {
                        val lbl = when (layer) {
                            "pic" -> pics.getOrNull(picSel)?.let { "Photo: " + it.name } ?: "none"
                            "pip" -> pips.getOrNull(pipSel)?.let { "Video overlay: " + it.name } ?: "none"
                            "title" -> "Title"
                            "ticker" -> "News ticker"
                            else -> if (sel >= 0) "Video clip " + (sel + 1) else "none"
                        }
                        val curM = when (layer) {
                            "pic" -> pics.getOrNull(picSel)?.mask ?: 0
                            "pip" -> pips.getOrNull(pipSel)?.mask ?: 0
                            "clip" -> clips.getOrNull(sel)?.mask ?: 0
                            else -> 0
                        }
                        LayerMaskPanel(maskS, layer, lbl, curM, { v ->
                            if (layer == "pic") { pics.getOrNull(picSel)?.let { q -> pics = pics.toMutableList().also { it[picSel] = q.copy(mask = v) } } }
                            else if (layer == "pip") { pips.getOrNull(pipSel)?.mask = v }
                            else if (layer == "clip") { clips.getOrNull(sel)?.let { q -> clips = clips.toMutableList().also { it[sel] = q.copy(mask = v) } } }
                        }, { v -> clips = clips.map { it.copy(mask = v) } },
                            listOf("Black") + bgPresets.map { it.name } + listOf("Own photo"),
                            if (bgSel >= 0) bgSel else bgPresets.size + 1,
                            { i -> if (i == bgPresets.size + 1) bgPicker.launch(arrayOf("image/*")) else bgSel = i })
                    }
                    "ticker" -> Part { TickerPanel(tick, posMs) }
                    "deco" -> Part { DecoPanel(decoLetter, decoVig, decoBorder, { decoLetter = it }, { decoVig = it }, { decoBorder = it }) }
                    "fmt" -> Part {
                        Text("📐 Size / Format", style = MaterialTheme.typography.titleSmall)
                        Spacer(Modifier.height(6.dp))
                        ChipRow(formats, fmtSel) { fmtSel = it }
                        Text("In 9:16 Shorts the video is cropped from the center to stand upright. The preview above shows the same.", fontSize = 11.sp)
                    }
                    "audio" -> Part {
                        Text("🎵 Music / Voice", style = MaterialTheme.typography.titleSmall)
                        Spacer(Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Button(onClick = { musicPicker.launch(arrayOf("audio/*")) }) { Text("🎵 Add music") }
                            if (music != null) OutlinedButton(onClick = { music = null; musicName = ""; musicOrig = null; musicPk = null }) { Text("✕ Remove") }
                        }
                        if (music != null) {
                            Text("Music: $musicName", fontSize = 12.sp)
                            Text("Music volume: ${(musicVol * 100).toInt()}%", fontSize = 12.sp)
                            Slider(value = musicVol, onValueChange = { musicVol = it }, valueRange = 0f..1f)
                        } else Text("No music yet.", fontSize = 12.sp)
                        Spacer(Modifier.height(10.dp))
                        Text("🎙 Your voice (Voice-over)", style = MaterialTheme.typography.titleSmall)
                        Text("Put the yellow line where you want to start speaking, then press the button. The video plays and you keep speaking. Record with earphones, otherwise the speaker sound is recorded too.", fontSize = 11.sp)
                        Spacer(Modifier.height(4.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (!recording) Button(onClick = {
                                if (ctx.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED) startRec()
                                else micPerm.launch(Manifest.permission.RECORD_AUDIO)
                            }) { Text("🎙 Start recording") }
                            else Button(onClick = { stopRec() }) { Text("⏹ Stop recording") }
                            if (voice != null && !recording) OutlinedButton(onClick = { voice?.delete(); voice = null; voiceVer++ }) { Text("✕ Remove voice") }
                        }
                        if (voice != null) {
                            Text("Change voice (Voice changer)", fontSize = 12.sp)
                            ChipRow(voicePitchLabels, voicePitchSel) { voicePitchSel = it }
                            Spacer(Modifier.height(4.dp))
                            Text("Add Echo", fontSize = 12.sp)
                            ChipRow(echoLabels, -1) { k ->
                                val vf = voice
                                if (vf != null && !audioBusy && !recording) {
                                    audioBusy = true
                                    status = "Adding echo…"
                                    scope.launch {
                                        try {
                                            val nf = File(ctx.filesDir, "voice_${System.currentTimeMillis()}.wav")
                                            withContext(Dispatchers.Default) { addEcho(vf, nf, k) }
                                            voiceBackup?.delete(); voiceBackup = vf
                                            voice = nf; voiceDur = voiceDur + (if (k == 3) 2000L else 500L); voiceVer++
                                            status = "Echo added ✅ (press ↩ to undo)"
                                        } catch (e: Throwable) { status = "Error: ${e.message}" }
                                        audioBusy = false
                                    }
                                }
                            }
                            if (voiceBackup != null) OutlinedButton(onClick = {
                                val b = voiceBackup
                                if (b != null) { voice?.delete(); voice = b; voiceBackup = null; voiceVer++ }
                            }) { Text("↩ Undo echo") }
                            Text("Voice level: ${(voiceVol * 100).toInt()}%", fontSize = 12.sp)
                            Slider(value = voiceVol, onValueChange = { voiceVol = it }, valueRange = 0f..2f)
                            Text("A new recording replaces the old voice. The blue bar shows in the timeline.", fontSize = 11.sp)
                        }
                        val c = clips.getOrNull(sel)
                        if (c != null) {
                            Spacer(Modifier.height(6.dp))
                            OutlinedButton(onClick = {
                                clips = clips.toMutableList().also { it[sel] = c.copy(mute = !c.mute) }
                            }) { Text(if (c.mute) "🔊 Turn on sound of the selected clip" else "🔇 Turn off sound of the selected clip") }
                        }
                    }
                    "lst" -> Part {
                        Text("📋 List of all titles / captions (${titles.size})", style = MaterialTheme.typography.titleSmall)
                        Text("Fix the written words right here. Press ▶ and the yellow line jumps to that caption.", fontSize = 11.sp)
                        Spacer(Modifier.height(4.dp))
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedButton(onClick = {
                                titles = titles.map { it.copy(startMs = maxOf(it.startMs - 500, 0L)) }
                            }) { Text("◀ All 0.5 sec earlier", fontSize = 11.sp) }
                            OutlinedButton(onClick = {
                                titles = titles.map { it.copy(startMs = it.startMs + 500) }
                            }) { Text("All 0.5 sec later ▶", fontSize = 11.sp) }
                            OutlinedButton(onClick = { titles = titles.sortedBy { it.startMs } }) { Text("↕ Place by time", fontSize = 11.sp) }
                        }
                        Spacer(Modifier.height(4.dp))
                        Text("Change style of all at once", fontSize = 12.sp)
                        ChipRow(styles.map { it.name }, -1) { si -> titles = titles.map { it.copy(style = si) } }
                        Spacer(Modifier.height(4.dp))
                        OutlinedButton(onClick = {
                            if (titles.isEmpty()) status = "No titles"
                            else status = if (saveSrt(ctx, buildSrt(titles))) "SRT file saved in Download/CutKaro (you can add it as a subtitle on YouTube)"
                            else "Could not save SRT (needs Android 10 or newer)"
                        }) { Text("⬇ Make SRT file (YouTube subtitle)", fontSize = 12.sp) }
                        Spacer(Modifier.height(8.dp))
                        titles.withIndex().sortedBy { it.value.startMs }.forEach { iv ->
                            val ti = iv.index
                            val tt = iv.value
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(fmt(tt.startMs), fontSize = 10.sp, modifier = Modifier.width(34.dp))
                                OutlinedTextField(
                                    value = tt.text,
                                    onValueChange = { v -> titles = titles.toMutableList().also { it[ti] = tt.copy(text = v) } },
                                    modifier = Modifier.weight(1f),
                                    textStyle = androidx.compose.ui.text.TextStyle(fontSize = 13.sp)
                                )
                                TextButton(onClick = { gotoMs(tt.startMs + 1) }) { Text("▶") }
                                TextButton(onClick = { titles = titles.toMutableList().also { it.removeAt(ti) } }) { Text("✕") }
                            }
                        }
                    }
                    "thumb" -> Part {
                        Text("🖼 YouTube Thumbnail", style = MaterialTheme.typography.titleSmall)
                        Text("Put the yellow line on the best frame. Any photo / logo / title / caption visible at that time also appears in the thumbnail. You can also write a big headline on top.", fontSize = 11.sp)
                        Spacer(Modifier.height(4.dp))
                        OutlinedTextField(value = thumbText, onValueChange = { thumbText = it },
                            label = { Text("Thumbnail big headline (optional)") }, modifier = Modifier.fillMaxWidth())
                        Spacer(Modifier.height(4.dp))
                        Text("Color", fontSize = 12.sp)
                        ChipRow(listOf("Yellow", "White", "Red"), thumbColor) { thumbColor = it }
                        Text("Position", fontSize = 12.sp)
                        ChipRow(listOf("Top", "Middle", "Bottom"), thumbPos) { thumbPos = it }
                        Spacer(Modifier.height(6.dp))
                        Button(onClick = {
                            val c = clips.getOrNull(sel)
                            if (c == null) { status = "Select a clip first" }
                            else if (!thumbBusy) {
                                thumbBusy = true
                                val srcUs = (c.startMs + ((posMs - startIn(clips, sel)) * c.speed).toLong()) * 1000
                                val tNow = posMs
                                val titlesSnap = titles
                                val picsSnap = pics
                                val fmtSnap = fmtSel
                                val txt = thumbText.trim()
                                val colSnap = thumbColor
                                val posSnap = thumbPos
                                scope.launch {
                                    val ok = withContext(Dispatchers.IO) {
                                        try {
                                            val mr = MediaMetadataRetriever()
                                            mr.setDataSource(ctx, c.uri)
                                            val raw = mr.getFrameAtTime(srcUs, MediaMetadataRetriever.OPTION_CLOSEST)
                                            mr.release()
                                            if (raw == null) false
                                            else {
                                                var bm = raw.copy(Bitmap.Config.ARGB_8888, true)
                                                val want = when (fmtSnap) { 1 -> 16f / 9f; 2 -> 9f / 16f; 3 -> 1f; else -> 0f }
                                                if (want > 0f) {
                                                    val cur = bm.width.toFloat() / bm.height
                                                    var cw = bm.width
                                                    var ch = bm.height
                                                    if (cur > want) cw = (bm.height * want).toInt() else ch = (bm.width / want).toInt()
                                                    val cx = (bm.width - cw) / 2
                                                    val cy = (bm.height - ch) / 2
                                                    bm = Bitmap.createBitmap(bm, cx, cy, cw, ch)
                                                    bm = bm.copy(Bitmap.Config.ARGB_8888, true)
                                                }
                                                val w = bm.width
                                                val h = bm.height
                                                val imgs = picsSnap.mapNotNull { pc -> decodeBitmap(ctx, pc.uri, 1280)?.let { Pair(pc, it) } }
                                                val ov = FrameOverlay(titlesSnap, imgs)
                                                ov.configure(androidx.media3.common.util.Size(w, h))
                                                val cv = Canvas(bm)
                                                cv.drawBitmap(ov.getBitmap(tNow * 1000L), 0f, 0f, null)
                                                if (txt.isNotEmpty()) {
                                                    val tp = TextPaint(Paint.ANTI_ALIAS_FLAG)
                                                    tp.textSize = (if (w < h) w * 0.16f else h * 0.15f)
                                                    tp.typeface = Typeface.DEFAULT_BOLD
                                                    val maxW = (w * 0.9f).toInt()
                                                    val lay = StaticLayout.Builder.obtain(txt, 0, txt.length, tp, maxW)
                                                        .setAlignment(Layout.Alignment.ALIGN_CENTER).build()
                                                    val ox = (w - maxW) / 2f
                                                    val oy = when (posSnap) { 0 -> h * 0.05f; 1 -> (h - lay.height) / 2f; else -> h * 0.95f - lay.height }
                                                    cv.save()
                                                    cv.translate(ox, oy)
                                                    tp.style = Paint.Style.STROKE
                                                    tp.strokeWidth = tp.textSize * 0.16f
                                                    tp.color = 0xFF000000.toInt()
                                                    lay.draw(cv)
                                                    tp.style = Paint.Style.FILL
                                                    tp.color = when (colSnap) { 0 -> 0xFFFFEB3B.toInt(); 1 -> 0xFFFFFFFF.toInt(); else -> 0xFFFF1744.toInt() }
                                                    lay.draw(cv)
                                                    cv.restore()
                                                }
                                                saveFrameJpg(ctx, bm)
                                            }
                                        } catch (e: Exception) { false }
                                    }
                                    thumbBusy = false
                                    status = if (ok) "🖼 Thumbnail saved in Pictures/CutKaro" else "Could not make the thumbnail"
                                }
                            }
                        }, enabled = !thumbBusy, modifier = Modifier.fillMaxWidth()) { Text(if (thumbBusy) "⏳ Making…" else "🖼 Make Thumbnail") }
                    }
                    "pre" -> Part {
                        Text("🚀 Ready in one tap (Presets)", style = MaterialTheme.typography.titleSmall)
                        Text("Changes size, fade and caption settings all at once. You can still change each thing separately afterwards.", fontSize = 11.sp)
                        Spacer(Modifier.height(6.dp))
                        Button(onClick = {
                            fmtSel = 2; fadeInSel = 1; fadeOutSel = 1; capChunk = 2; capStyle = 1
                            status = "📱 Shorts mode on: 9:16, light fade, fast 2-word yellow captions"
                        }, modifier = Modifier.fillMaxWidth()) { Text("📱 YouTube Shorts mode") }
                        Spacer(Modifier.height(6.dp))
                        Button(onClick = {
                            fmtSel = 1; fadeInSel = 2; fadeOutSel = 2; capChunk = 0; capStyle = 0
                            status = "▶ Long video mode on: 16:9, 1 second fade, full-line subtitles"
                        }, modifier = Modifier.fillMaxWidth()) { Text("▶ YouTube Long mode") }
                        Spacer(Modifier.height(6.dp))
                        Text("After this make captions from 🤖 AI → Auto Caption and press ⬇ Export.", fontSize = 11.sp)
                    }
                    "astu" -> Part {
                        Text("🎧 Audio Studio", style = MaterialTheme.typography.titleSmall)
                        Spacer(Modifier.height(4.dp))
                        Text("🎵 Improve music", fontSize = 13.sp)
                        if (musicOrig == null) {
                            Text("Add music first.", fontSize = 12.sp)
                            Button(onClick = { musicPicker.launch(arrayOf("audio/*")) }) { Text("🎵 Add music") }
                        } else {
                            Text("Choose the music part: ${fmt((mTrimS * mSrcDur).toLong())} to ${fmt((mTrimE * mSrcDur).toLong())}", fontSize = 12.sp)
                            Text("Start", fontSize = 11.sp)
                            Slider(value = mTrimS, onValueChange = { mTrimS = it.coerceAtMost(mTrimE - 0.02f) }, valueRange = 0f..1f)
                            Text("End", fontSize = 11.sp)
                            Slider(value = mTrimE, onValueChange = { mTrimE = it.coerceAtLeast(mTrimS + 0.02f) }, valueRange = 0f..1f)
                            Text("Fade-in (start softly)", fontSize = 12.sp)
                            ChipRow(listOf("Off", "1 sec", "2 sec", "4 sec"), mFadeIn) { mFadeIn = it }
                            Text("Fade-out (end softly)", fontSize = 12.sp)
                            ChipRow(listOf("Off", "1 sec", "2 sec", "4 sec"), mFadeOut) { mFadeOut = it }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Switch(checked = mDuck, onCheckedChange = { mDuck = it })
                                Spacer(Modifier.width(8.dp))
                                Text("Music automatically gets quieter while speaking (Auto Ducking)", fontSize = 12.sp)
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Switch(checked = mNorm, onCheckedChange = { mNorm = it })
                                Spacer(Modifier.width(8.dp))
                                Text("Even out the volume (Normalize)", fontSize = 12.sp)
                            }
                            Spacer(Modifier.height(4.dp))
                            Button(enabled = !audioBusy, onClick = {
                                val src = musicOrig
                                if (src != null && clips.isNotEmpty()) {
                                    audioBusy = true
                                    status = "Preparing the music…"
                                    val snapClips = clips
                                    val tot = totalMs
                                    val vF = voice
                                    val ts = (mTrimS * mSrcDur).toLong()
                                    val te = (mTrimE * mSrcDur).toLong()
                                    val fin = longArrayOf(0, 1000, 2000, 4000)[mFadeIn]
                                    val fout = longArrayOf(0, 1000, 2000, 4000)[mFadeOut]
                                    val duckOn = mDuck
                                    val nrm = mNorm
                                    scope.launch {
                                        try {
                                            val ok = withContext(Dispatchers.Default) {
                                                var duck: List<Pair<Long, Long>>? = null
                                                if (duckOn) {
                                                    val l = mutableListOf<Pair<Long, Long>>()
                                                    for ((i, c) in snapClips.withIndex()) {
                                                        if (c.mute) continue
                                                        val base = startIn(snapClips, i)
                                                        for (rg in speechRanges(ctx, c, 400)) {
                                                            val a = base + ((rg.first - c.startMs) / c.speed).toLong()
                                                            val b = base + ((rg.second - c.startMs) / c.speed).toLong()
                                                            l.add(Pair(maxOf(a, 0L), b))
                                                        }
                                                    }
                                                    if (vF != null) l.addAll(wavSpeechRanges(vF))
                                                    duck = l
                                                }
                                                val out = File(ctx.filesDir, "music_${System.currentTimeMillis()}.wav")
                                                val done = renderMusic(ctx, src, ts, if (te >= mSrcDur) 0L else te, tot, fin, fout, duck, nrm, out)
                                                if (done) { music?.path?.let { if (music?.scheme == "file") File(it).delete() }; out } else null
                                            }
                                            if (ok is File) {
                                                music = Uri.fromFile(ok)
                                                musicName = nameOf(ctx, musicOrig!!) + " (processed)"
                                                status = "Music ready ✅ — a waveform shows in the timeline"
                                            } else status = "Music could not be prepared (file could not be read)"
                                        } catch (e: Throwable) { status = "Error: ${e.message}" }
                                        audioBusy = false
                                    }
                                } else status = "Add a video first"
                            }) { Text(if (audioBusy) "⏳ Wait…" else "✨ Prepare music") }
                            Text("Each time it is made fresh from the original song. If you change the video length, press it again.", fontSize = 11.sp)
                        }
                        Spacer(Modifier.height(10.dp))
                        Text("🎙 Clean voice", fontSize = 13.sp)
                        if (voice == null) Text("First record your voice in 🎵 Music / Voice.", fontSize = 12.sp)
                        else {
                            Text("Reduces light noise and humming, and evens out the voice.", fontSize = 11.sp)
                            Button(enabled = !audioBusy && !recording, onClick = {
                                val vf = voice
                                if (vf != null) {
                                    audioBusy = true
                                    status = "Cleaning the voice…"
                                    scope.launch {
                                        try {
                                            val nf = File(ctx.filesDir, "voice_${System.currentTimeMillis()}.wav")
                                            withContext(Dispatchers.Default) { cleanVoice(vf, nf) }
                                            vf.delete()
                                            voice = nf; voiceVer++
                                            status = "Voice cleaned ✅"
                                        } catch (e: Throwable) { status = "Error: ${e.message}" }
                                        audioBusy = false
                                    }
                                }
                            }) { Text("🧹 Clean voice") }
                        }
                        Spacer(Modifier.height(6.dp))
                        Text("Tip: first record and clean the voice, then prepare the music, so ducking fits correctly.", fontSize = 11.sp)
                    }
                    "pip" -> Part { PipPanel(pips, pipSel, { pipSel = it; layer = "pip" }, ctx, totalMs, posMs) { status = it } }
                    "stk" -> Part { StickerPanel(ctx) { f, em -> pics = pics + Pic(Uri.fromFile(f), em, posMs, 3000L, 0f, 0f, 0.25f); picSel = pics.size - 1; layer = "pic"; status = "Sticker added — move it in the preview with your finger" } }
                    "chroma" -> Part {
                        Text("🟩 Remove green screen (Chroma key)", style = MaterialTheme.typography.titleSmall)
                        Text("The green (or blue) backdrop of a video shot in front of it is removed and your 🌄 Background shows behind.", fontSize = 11.sp)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Switch(checked = chromaOn, onCheckedChange = { chromaOn = it })
                            Spacer(Modifier.width(8.dp))
                            Text(if (chromaOn) "Green screen on (all clips)" else "Green screen off", fontSize = 13.sp)
                        }
                        Text("Backdrop color", fontSize = 12.sp)
                        ChipRow(listOf("Green", "Blue"), chromaKeySel) { chromaKeySel = it }
                        Text("How much to remove: ${(chromaSim * 100).toInt()}%  (increase if backdrop remains, decrease if the person gets cut)", fontSize = 12.sp)
                        Slider(value = chromaSim, onValueChange = { chromaSim = it }, valueRange = 0.08f..0.6f)
                        Text("Scene behind: choose a color or gradient in 🌄 Background. If you choose none it shows black. Photo backgrounds do not work here yet, only colors and gradients.", fontSize = 11.sp)
                        Text("Tip: use a flat backdrop with even lighting and no green clothes. The same is applied in Export.", fontSize = 11.sp)
                    }
                    "bg" -> Part {
                        Text("🌄 Background (behind the video)", style = MaterialTheme.typography.titleSmall)
                        Text("Make the video smaller (zoom below 1x) or turn on the switch below, then this background shows at the edges. It is also the scene behind after green screen removal.", fontSize = 11.sp)
                        Spacer(Modifier.height(4.dp))
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                Modifier.size(44.dp).clip(RoundedCornerShape(10.dp)).background(Color(0xFF2A2A40))
                                    .border(if (bgSel == 0) 3.dp else 1.dp, if (bgSel == 0) Color(0xFFFFEB3B) else Color.Gray, RoundedCornerShape(10.dp))
                                    .clickable { bgSel = 0 }, contentAlignment = Alignment.Center
                            ) { Text("✕", fontSize = 16.sp) }
                            bgPresets.forEachIndexed { i, b ->
                                val br = if (b.c1 != b.c2) androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color(b.c1), Color(b.c2)))
                                         else androidx.compose.ui.graphics.SolidColor(Color(b.c1))
                                Box(
                                    Modifier.size(44.dp).clip(RoundedCornerShape(10.dp)).background(br)
                                        .border(if (bgSel == i + 1) 3.dp else 1.dp, if (bgSel == i + 1) Color(0xFFFFEB3B) else Color.Gray, RoundedCornerShape(10.dp))
                                        .clickable { bgSel = i + 1 }
                                )
                            }
                        }
                        Text(if (bgSel == 0) "No background (black shows)" else if (bgSel > 0) "Selected: ${bgPresets[bgSel - 1].name}" else "Selected: your photo", fontSize = 12.sp)
                        Spacer(Modifier.height(4.dp))
                        OutlinedButton(onClick = { bgPicker.launch(arrayOf("image/*")) }) { Text("🖼 Use your own photo as background") }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Switch(checked = bgFit, onCheckedChange = { bgFit = it })
                            Spacer(Modifier.width(8.dp))
                            Text("Show the whole video without cropping (background fills the rest)", fontSize = 12.sp)
                        }
                        Text("This helps when you pick 9:16 / 16:9 / 1:1 in 📐 Size. When on, the video is not cropped and the background fills top and bottom. It is applied in Export too.", fontSize = 11.sp)
                    }
                    "set" -> Part {
                        Text("⚙ Settings", style = MaterialTheme.typography.titleSmall)
                        Spacer(Modifier.height(4.dp))
                        Text("The app language is English.", fontSize = 12.sp)
                        Spacer(Modifier.height(8.dp))
                        Text("Export quality (resolution)", fontSize = 13.sp)
                        ChipRow(resOpts, resVals.indexOf(expRes).coerceAtLeast(0)) {
                            expRes = resVals[it]
                            prefs.edit().putInt("expRes", expRes).apply()
                        }
                        Text("On a weak phone (low RAM) choosing 4K or 2K can make export hang or close the app. In that case choose 720p or 1080p. \"Original\" exports at the video's own size. Enlarging a small video does not improve quality, it only makes the file bigger.", fontSize = 11.sp)
                        Spacer(Modifier.height(8.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Switch(checked = smoothOn, onCheckedChange = { smoothOn = it; prefs.edit().putBoolean("smooth", it).apply() })
                            Spacer(Modifier.width(8.dp))
                            Text("⚡ Play big videos smoothly (Smooth mode)", fontSize = 13.sp)
                        }
                        Text("When you add a 1080p, 2K or 4K video, the app quietly makes a light 720p copy in the background and edits on that, so the phone does not hang. Export is always made from the original high quality. It takes some time to make the copy; until then the original plays.", fontSize = 11.sp)
                    }
                    "tts" -> Part {
                        Text("🗣 Text to Speech", style = MaterialTheme.typography.titleSmall)
                        Text("Type any text and the app speaks it to make a voice. A voice-over without a mic. The voice starts from where the yellow line is.", fontSize = 11.sp)
                        OutlinedTextField(value = ttsText, onValueChange = { ttsText = it },
                            label = { Text("Type what should be spoken") }, modifier = Modifier.fillMaxWidth(), minLines = 2, maxLines = 5)
                        Text("Language", fontSize = 12.sp)
                        ChipRow(listOf("Hindi", "English"), ttsLang) { ttsLang = it }
                        Text("Speaking speed", fontSize = 12.sp)
                        ChipRow(listOf("Slow", "Normal", "Fast", "Very fast"), ttsSpeed) { ttsSpeed = it }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Switch(checked = ttsAddTitle, onCheckedChange = { ttsAddTitle = it })
                            Spacer(Modifier.width(8.dp))
                            Text("Also make this text a title on the screen", fontSize = 12.sp)
                        }
                        Spacer(Modifier.height(4.dp))
                        Button(enabled = !audioBusy && !recording && ttsText.isNotBlank() && clips.isNotEmpty(), onClick = {
                            if (!ttsOk) { status = "The speech engine is not ready yet, press again in a moment" }
                            else {
                                val loc = if (ttsLang == 0) Locale("hi", "IN") else Locale("en", "IN")
                                val lr = tts.setLanguage(loc)
                                if (lr == android.speech.tts.TextToSpeech.LANG_MISSING_DATA || lr == android.speech.tts.TextToSpeech.LANG_NOT_SUPPORTED) {
                                    status = "No ${if (ttsLang == 0) "Hindi" else "English"} voice on this phone. Go to Settings → Language → Text-to-speech and download Google's voice"
                                } else {
                                    tts.setSpeechRate(floatArrayOf(0.75f, 1f, 1.25f, 1.5f)[ttsSpeed])
                                    audioBusy = true
                                    status = "Making the voice…"
                                    val txt = ttsText.trim()
                                    val startAt = posNow
                                    val addT = ttsAddTitle
                                    scope.launch {
                                        try {
                                            val tmp = File(ctx.filesDir, "tts_tmp.wav")
                                            tmp.delete()
                                            val done = kotlinx.coroutines.CompletableDeferred<Boolean>()
                                            tts.setOnUtteranceProgressListener(object : android.speech.tts.UtteranceProgressListener() {
                                                override fun onStart(id: String?) {}
                                                override fun onDone(id: String?) { done.complete(true) }
                                                @Deprecated("old") override fun onError(id: String?) { done.complete(false) }
                                            })
                                            val rc = tts.synthesizeToFile(txt, android.os.Bundle(), tmp, "cutkaro_tts")
                                            val okSyn = if (rc == android.speech.tts.TextToSpeech.SUCCESS) (kotlinx.coroutines.withTimeoutOrNull(60000L) { done.await() } ?: false) else false
                                            if (!okSyn || !tmp.exists()) { status = "Could not make the voice"; }
                                            else {
                                                val nf = File(ctx.filesDir, "voice_${System.currentTimeMillis()}.wav")
                                                val durMsOut = withContext(Dispatchers.Default) {
                                                    val pc = readWavAny(tmp)
                                                    if (pc == null) -1L else {
                                                        val lead = (startAt * pc.rate / 1000).toInt() * pc.ch
                                                        val all = ShortArray(lead + pc.data.size)
                                                        System.arraycopy(pc.data, 0, all, lead, pc.data.size)
                                                        writeWav(nf, all, pc.rate, pc.ch)
                                                        (pc.data.size / pc.ch) * 1000L / pc.rate
                                                    }
                                                }
                                                tmp.delete()
                                                if (durMsOut <= 0) { status = "Could not read the voice" }
                                                else {
                                                    voice?.delete(); voiceBackup?.delete(); voiceBackup = null
                                                    voice = nf; voiceStart = startAt; voiceDur = durMsOut; voiceVer++
                                                    if (addT) titles = titles + Title(txt, startAt, durMsOut.coerceAtLeast(1000L), 1)
                                                    status = "Voice ready ✅ — the blue bar is in the timeline"
                                                }
                                            }
                                        } catch (e: Throwable) { status = "Error: ${e.message}" }
                                        audioBusy = false
                                    }
                                }
                            }
                        }) { Text(if (audioBusy) "⏳ Wait…" else "🗣 Speak to make a voice") }
                        Text("The new voice replaces the old voice-over. Afterwards you can also use 🎙 Change voice and add echo, and 🤖 Auto Caption will work too.", fontSize = 11.sp)
                    }
                    "sfx" -> Part {
                        Text("🔊 Sound effects", style = MaterialTheme.typography.titleSmall)
                        Text("The sound is added where the yellow line is. Place the line in the right spot first.", fontSize = 11.sp)
                        ChipRow(sfxNames, sfxSel) { sfxSel = it }
                        Spacer(Modifier.height(4.dp))
                        Button(enabled = !audioBusy && clips.isNotEmpty(), onClick = {
                            val nl = sfxList + Pair(sfxSel, posNow)
                            val tot = totalMs
                            audioBusy = true
                            scope.launch {
                                try {
                                    val nf = File(ctx.filesDir, "sfx_${System.currentTimeMillis()}.wav")
                                    withContext(Dispatchers.Default) { renderSfxTrack(nl, tot, nf) }
                                    sfxFile?.delete()
                                    sfxList = nl; sfxFile = nf; sfxVer++
                                    status = "${sfxNames[sfxSel]} added ✅"
                                } catch (e: Throwable) { status = "Error: ${e.message}" }
                                audioBusy = false
                            }
                        }) { Text("➕ Add here (${fmt(posNow)})") }
                        Spacer(Modifier.height(6.dp))
                        sfxList.forEachIndexed { i, it ->
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("🔊 ${sfxNames[it.first]} — ${fmt(it.second)}", fontSize = 12.sp, modifier = Modifier.weight(1f))
                                TextButton(onClick = {
                                    val nl = sfxList.toMutableList().also { l -> l.removeAt(i) }
                                    val tot = totalMs
                                    scope.launch {
                                        if (nl.isEmpty()) { sfxFile?.delete(); sfxFile = null; sfxList = emptyList(); sfxVer++ }
                                        else {
                                            val nf = File(ctx.filesDir, "sfx_${System.currentTimeMillis()}.wav")
                                            withContext(Dispatchers.Default) { renderSfxTrack(nl, tot, nf) }
                                            sfxFile?.delete(); sfxList = nl; sfxFile = nf; sfxVer++
                                        }
                                    }
                                }) { Text("✕") }
                            }
                        }
                    }
                    "sil" -> Part {
                        Text("🔇 Remove silence (Auto Jump-cut)", style = MaterialTheme.typography.titleSmall)
                        Text("Wherever nobody is speaking in the video, the silence is cut automatically and only the speaking parts remain. Very useful for long videos and stories.", fontSize = 11.sp)
                        Spacer(Modifier.height(6.dp))
                        Text("How long a silence to cut", fontSize = 12.sp)
                        ChipRow(listOf("More than 0.4 sec", "More than 0.7 sec", "More than 1 sec"), silSel) { silSel = it }
                        Spacer(Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(enabled = !silBusy && sel >= 0, onClick = {
                                val minMs = longArrayOf(400, 700, 1000)[silSel]
                                val snap = clips
                                val idxs = listOf(sel)
                                silBusy = true
                                status = "🔇 Listening… please wait"
                                scope.launch {
                                    try {
                                        val res = withContext(Dispatchers.Default) {
                                            idxs.associateWith { speechRanges(ctx, snap[it], minMs) }
                                        }
                                        var cur = clips
                                        var made = 0
                                        for (ci in idxs.sortedDescending()) {
                                            val rg = res[ci] ?: emptyList()
                                            if (rg.isEmpty()) continue
                                            val c0 = cur[ci]
                                            val pieces = rg.map { c0.copy(startMs = it.first, endMs = it.second) }
                                            cur = cur.toMutableList().also { l -> l.removeAt(ci); l.addAll(ci, pieces) }
                                            made += pieces.size
                                        }
                                        if (made == 0) status = "No silence found, or no speech found"
                                        else { clips = cur; status = "✅ $made pieces left, silence cut" }
                                    } catch (e: Throwable) { status = "Could not do it: ${e.message}" }
                                    silBusy = false
                                }
                            }) { Text(if (silBusy) "⏳ Working…" else "✂ From selected clip") }
                            Button(enabled = !silBusy && clips.isNotEmpty(), onClick = {
                                val minMs = longArrayOf(400, 700, 1000)[silSel]
                                val snap = clips
                                val idxs = snap.indices.toList()
                                silBusy = true
                                status = "🔇 Listening… please wait (long videos can take a few minutes)"
                                scope.launch {
                                    try {
                                        val res = withContext(Dispatchers.Default) {
                                            idxs.associateWith { speechRanges(ctx, snap[it], minMs) }
                                        }
                                        var cur = clips
                                        var made = 0
                                        for (ci in idxs.sortedDescending()) {
                                            val rg = res[ci] ?: emptyList()
                                            if (rg.isEmpty()) continue
                                            val c0 = cur[ci]
                                            val pieces = rg.map { c0.copy(startMs = it.first, endMs = it.second) }
                                            cur = cur.toMutableList().also { l -> l.removeAt(ci); l.addAll(ci, pieces) }
                                            made += pieces.size
                                        }
                                        if (made == 0) status = "No silence found, or no speech found"
                                        else { clips = cur; status = "✅ $made pieces left, silence cut" }
                                    } catch (e: Throwable) { status = "Could not do it: ${e.message}" }
                                    silBusy = false
                                }
                            }) { Text("✂ From all clips") }
                        }
                        Spacer(Modifier.height(4.dp))
                        Text("If it looks wrong, press ↶ above to undo. Titles and photos keep their timing, so do this first and add titles / captions afterwards.", fontSize = 11.sp)
                    }
                    "exp" -> { LaunchedEffect(Unit) { exportOpen = true; panel = "" } }
                    else -> {}
                }
                Spacer(Modifier.height(12.dp))
            }
        }
        if (status.isNotEmpty()) {
            Text(status, color = Color(0xFF8BC34A), fontSize = 12.sp, modifier = Modifier.clickable { status = "" }.padding(vertical = 2.dp))
        }
        // ======== नीचे का बटन-पट्टा (PowerDirector जैसा: ऊपर वर्ग, उनके नीचे औज़ार) ========
        if (cat.isNotEmpty() && menuOpen) {
            // PowerDirector style: the tools of the chosen group open as a floating grid, tap one and it closes
            FlowRow(
                Modifier.fillMaxWidth().background(Color(0xFF0E2A47), RoundedCornerShape(16.dp)).padding(8.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                maxItemsInEachRow = 4
            ) {
                fun pn(k: String) { panel = if (panel == k) "" else k; menuOpen = false }
                when (cat) {
                    "edit" -> {
                        ToolBtn("✂", "Cut", panel == "cut") { pn("cut") }
                        ToolBtn("⏩", "Speed", panel == "spd") { pn("spd") }
                        ToolBtn("🎚", "Volume/Zoom", panel == "clipfx") { pn("clipfx") }
                        ToolBtn("🔇", "Remove silence", panel == "sil") { pn("sil") }
                        ToolBtn("🎬", "Add video", panel == "add") { pn("add") }
                    }
                    "zoom" -> {
                        // these keep the menu open so you can tap again and again
                        ToolBtn("🔍", "Zoom in", false) { tlZoom = (tlZoom * 1.5f).coerceAtMost(8f) }
                        ToolBtn("🔎", "Zoom out", false) { tlZoom = (tlZoom / 1.5f).coerceAtLeast(0.05f) }
                        ToolBtn("⤢", "Show all", false) { zoomFitAll() }
                        ToolBtn("▣", "Focus clip", false) { zoomFocusClip() }
                    }
                    "ovl" -> {
                        ToolBtn("🖼", "Photo/Logo", panel == "ovl") { pn("ovl") }
                        ToolBtn("🪟", "Video overlay", panel == "pip") { pn("pip") }
                        ToolBtn("😀", "Sticker", panel == "stk") { pn("stk") }
                        ToolBtn("✏", "Drawing", panel == "draw") { pn("draw") }
                    }
                    "text" -> {
                        ToolBtn("🅣", "Title", panel == "title") { pn("title") }
                        ToolBtn("📋", "List", panel == "lst") { pn("lst") }
                        ToolBtn("📰", "News Ticker", panel == "ticker") { pn("ticker") }
                        ToolBtn("📝", "Subtitle", false) { subDlg = true }
                    }
                    "audio" -> {
                        ToolBtn("🎵", "Music/Voice", panel == "audio") { pn("audio") }
                        ToolBtn("🎧", "Studio", panel == "astu") { pn("astu") }
                        ToolBtn("🔊", "Sound FX", panel == "sfx") { pn("sfx") }
                        ToolBtn("🗣", "Text→Speech", panel == "tts") { pn("tts") }
                        ToolBtn("🎚", "Master Sound", panel == "studio") { pn("studio") }
                        ToolBtn("🥁", "Beat Sync", panel == "beat") { pn("beat") }
                    }
                    "ai" -> {
                        ToolBtn("🤖", "Auto caption", panel == "cap") { pn("cap") }
                        ToolBtn("⚡", "Auto YouTube", false) {
                            if (clips.isNotEmpty()) autoDlg = true else status = "Add a video first"
                        }
                        ToolBtn("🖼", "Thumbnail", panel == "thumb") { pn("thumb") }
                        ToolBtn("🚀", "Presets", panel == "pre") { pn("pre") }
                    }
                    "fx" -> {
                        ToolBtn("🎨", "Color", panel == "look") { pn("look") }
                        ToolBtn("🌄", "Background", panel == "bg") { pn("bg") }
                        ToolBtn("🟩", "Green screen", panel == "chroma") { pn("chroma") }
                        ToolBtn("🪟", "PiP", panel == "pip") { pn("pip") }
                        ToolBtn("✨", "Fade", panel == "fx") { pn("fx") }
                        ToolBtn("🎞", "Transition", panel == "trans") { pn("trans") }
                        ToolBtn("🎬", "Cinema/Border", panel == "deco") { pn("deco") }
                        ToolBtn("🎭", "Mask", panel == "mask") { pn("mask") }
                        ToolBtn("📐", "Size", panel == "fmt") { pn("fmt") }
                    }
                    else -> {}
                }
            }
            Spacer(Modifier.height(3.dp))
        }
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).background(Color(0xFF1B1B2F), RoundedCornerShape(12.dp)),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            fun ct(k: String) { if (cat == k && menuOpen) { menuOpen = false } else { cat = k; menuOpen = true; panel = "" } }
            ToolBtn("📁", "Project", false) { projDlg = true }
            ToolBtn("＋", "Add here", false) { menuOpen = false; openInsert() }
            ToolBtn("✂", "Edit", cat == "edit") { ct("edit") }
            ToolBtn("🖼", "Overlay", cat == "ovl") { ct("ovl") }
            ToolBtn("🅣", "Text", cat == "text") { ct("text") }
            ToolBtn("🎵", "Audio", cat == "audio") { ct("audio") }
            ToolBtn("🤖", "AI", cat == "ai") { ct("ai") }
            ToolBtn("🎨", "Effects", cat == "fx") { ct("fx") }
            ToolBtn("🔍", "Timeline zoom", cat == "zoom") { ct("zoom") }
        }
    }
}

fun cleanVideoName(s: String): String {
    var n = s.trim().replace(Regex("[\\\\/:*?\"<>|\\n\\r\\t]"), "_").trim().trimEnd('.')
    if (n.endsWith(".mp4", true)) n = n.dropLast(4).trim()
    return n.take(80)
}

fun saveToMovies(ctx: Context, f: File, wanted: String = ""): Boolean = try {
    val base = cleanVideoName(wanted).ifEmpty { "CutKaro_" + System.currentTimeMillis() }
    var name = "$base.mp4"
    if (Build.VERSION.SDK_INT >= 29) {
        val v = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, name)
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/CutKaro")
        }
        val u = ctx.contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, v)!!
        ctx.contentResolver.openOutputStream(u)!!.use { o -> f.inputStream().use { it.copyTo(o) } }
        lastSavedUri = u
    } else {
        val d = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES), "CutKaro")
        d.mkdirs()
        var k = 1
        while (File(d, name).exists()) { name = "$base ($k).mp4"; k++ }
        f.copyTo(File(d, name), true)
    }
    true
} catch (e: Exception) { false }
