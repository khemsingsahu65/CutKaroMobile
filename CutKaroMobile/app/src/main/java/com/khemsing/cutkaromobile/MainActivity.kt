package com.khemsing.cutkaromobile

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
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
import android.text.SpannableString
import android.text.Spanned
import android.text.style.AbsoluteSizeSpan
import android.text.style.BackgroundColorSpan
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.scrollBy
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.Brightness
import androidx.media3.effect.Contrast
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.OverlaySettings
import androidx.media3.effect.Presentation
import androidx.media3.effect.RgbAdjustment
import androidx.media3.effect.RgbFilter
import androidx.media3.effect.TextOverlay
import androidx.media3.effect.TextureOverlay
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.transformer.*
import androidx.media3.transformer.Composition
import androidx.media3.ui.PlayerView
import com.google.common.collect.ImmutableList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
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

data class Clip(val uri: Uri, val name: String, val durMs: Long, val startMs: Long = 0, val endMs: Long = durMs, val mute: Boolean = false)
data class Title(val text: String, val startMs: Long, val durMs: Long, val style: Int)

/** pos: 0 नीचे-बीच, 1 ऊपर-बीच, 2 नीचे-बायाँ (लोअर थर्ड), 3 बीच */
class TStyle(val name: String, val fg: Int, val bg: Int, val sizePx: Int, val bold: Boolean, val pos: Int)

val styles = listOf(
    TStyle("सबटाइटल", 0xFFFFFFFF.toInt(), 0xAA000000.toInt(), 54, false, 0),
    TStyle("YouTube पीला", 0xFFFFEB3B.toInt(), 0xCC000000.toInt(), 60, true, 0),
    TStyle("बड़ी हेडलाइन", 0xFFFFFFFF.toInt(), 0xDDD50000.toInt(), 84, true, 1),
    TStyle("लोअर थर्ड", 0xFFFFFFFF.toInt(), 0xDDFF6F00.toInt(), 52, true, 2),
    TStyle("सुनहरा", 0xFFFFD54F.toInt(), 0x99000000.toInt(), 76, true, 3)
)
val looks = listOf("सामान्य", "चमकीला", "कॉन्ट्रास्ट", "गर्म रंग", "ब्लैक-व्हाइट")
val formats = listOf("मूल", "16:9 YouTube", "9:16 Shorts", "1:1 चौकोर")

fun lenOf(c: Clip): Long = c.endMs - c.startMs
fun startIn(list: List<Clip>, i: Int): Long = list.take(i).sumOf { lenOf(it) }

fun nameOf(ctx: Context, uri: Uri): String =
    ctx.contentResolver.query(uri, null, null, null, null)?.use { c ->
        val i = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
        if (i >= 0 && c.moveToFirst()) c.getString(i) else null
    } ?: (uri.lastPathSegment ?: "video")

fun durOf(ctx: Context, uri: Uri): Long = try {
    val r = MediaMetadataRetriever()
    r.setDataSource(ctx, uri)
    val d = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLong() ?: 0L
    r.release(); d
} catch (e: Exception) { 0L }

fun fmt(ms: Long): String { val s = ms / 1000; return "%d:%02d".format(s / 60, s % 60) }

val thumbCache = ConcurrentHashMap<String, Bitmap>()

fun loadThumb(ctx: Context, uri: Uri, atMs: Long): Bitmap? = try {
    val r = MediaMetadataRetriever()
    r.setDataSource(ctx, uri)
    val f = r.getFrameAtTime(atMs * 1000, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
    r.release()
    if (f == null) null else {
        val w = 160
        val h = (f.height * w / f.width.toFloat()).toInt().coerceAtLeast(1)
        Bitmap.createScaledBitmap(f, w, h, true)
    }
} catch (e: Exception) { null }

@Composable
fun Thumb(uri: Uri, atMs: Long, modifier: Modifier) {
    val ctx = LocalContext.current
    val key = uri.toString() + "@" + (atMs / 1000)
    val bmp by produceState<Bitmap?>(thumbCache[key], key) {
        if (value == null) {
            value = withContext(Dispatchers.Default) { loadThumb(ctx, uri, atMs) }?.also { thumbCache[key] = it }
        }
    }
    val b = bmp
    if (b != null) Image(b.asImageBitmap(), null, modifier, contentScale = ContentScale.Crop)
    else Box(modifier.background(Color(0xFF223344)))
}

fun buildSpan(t: Title): SpannableString {
    val st = styles[t.style]
    val s = SpannableString(" " + t.text + " ")
    val n = s.length
    s.setSpan(ForegroundColorSpan(st.fg), 0, n, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    s.setSpan(BackgroundColorSpan(st.bg), 0, n, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    s.setSpan(AbsoluteSizeSpan(st.sizePx), 0, n, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    if (st.bold) s.setSpan(StyleSpan(Typeface.BOLD), 0, n, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    return s
}

@androidx.annotation.OptIn(UnstableApi::class)
fun makeTitleOverlay(titles: List<Title>): TextureOverlay {
    val spans = titles.map { buildSpan(it) }
    val blank = SpannableString(" ")
    blank.setSpan(ForegroundColorSpan(0x00000000), 0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    fun active(us: Long): Int {
        val ms = us / 1000
        return titles.indexOfFirst { ms >= it.startMs && ms < it.startMs + it.durMs }
    }
    return object : TextOverlay() {
        override fun getText(presentationTimeUs: Long): SpannableString {
            val i = active(presentationTimeUs)
            return if (i >= 0) spans[i] else blank
        }
        override fun getOverlaySettings(presentationTimeUs: Long): OverlaySettings {
            val i = active(presentationTimeUs)
            val pos = if (i >= 0) styles[titles[i].style].pos else 0
            val b = OverlaySettings.Builder()
            when (pos) {
                1 -> b.setBackgroundFrameAnchor(0f, 0.8f)
                2 -> { b.setBackgroundFrameAnchor(-0.95f, -0.7f); b.setOverlayFrameAnchor(-1f, 0f) }
                3 -> b.setBackgroundFrameAnchor(0f, 0f)
                else -> b.setBackgroundFrameAnchor(0f, -0.78f)
            }
            return b.build()
        }
    }
}

class MainActivity : ComponentActivity() {
    private var tts: TextToSpeech? = null
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tts = TextToSpeech(this) { st -> if (st == TextToSpeech.SUCCESS) tts?.language = Locale("hi", "IN") }
        setContent { MaterialTheme(colorScheme = darkColorScheme()) { Surface(Modifier.fillMaxSize()) { Editor { speak(it) } } } }
    }
    private fun speak(t: String) { tts?.speak(t, TextToSpeech.QUEUE_FLUSH, null, "done") }
    override fun onDestroy() { tts?.shutdown(); super.onDestroy() }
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

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
fun Editor(speak: (String) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val pxPerMs = density.density * DP_PER_SEC / 1000f

    var clips by remember { mutableStateOf(listOf<Clip>()) }
    val clipsNow by rememberUpdatedState(clips)
    var titles by remember { mutableStateOf(listOf<Title>()) }
    var status by remember { mutableStateOf("") }
    var exporting by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }
    var playing by remember { mutableStateOf(false) }
    var lockedSel by remember { mutableStateOf<Int?>(null) }
    var music by remember { mutableStateOf<Uri?>(null) }
    var musicName by remember { mutableStateOf("") }
    var fmtSel by remember { mutableIntStateOf(0) }
    var lookSel by remember { mutableIntStateOf(0) }
    var dlg by remember { mutableStateOf<Title?>(null) }
    var dlgIdx by remember { mutableIntStateOf(-1) }
    val scroll = rememberScrollState()

    val player = remember { ExoPlayer.Builder(ctx).build() }
    DisposableEffect(Unit) {
        val l = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) { playing = isPlaying }
        }
        player.addListener(l)
        onDispose { player.removeListener(l); player.release() }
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
        player.seekTo(i, (ms - startIn(clipsNow, i)).coerceAtLeast(0))
    }
    fun globalPos(): Long = startIn(clipsNow, player.currentMediaItemIndex) + player.currentPosition

    val posMs = (scroll.value / pxPerMs).toLong()
    val totalMs = clips.sumOf { lenOf(it) }
    val derivedSel = if (clips.isEmpty()) -1 else idxAt(posMs)
    val sel = (lockedSel ?: derivedSel).let { if (it in clips.indices) it else -1 }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        val add = uris.map { Pair(it, nameOf(ctx, it)) }
            .sortedWith { x, y -> natCompare(x.second, y.second) }
            .map { Clip(it.first, it.second, durOf(ctx, it.first)) }
            .filter { it.durMs > 0 }
        clips = clips + add
    }
    val musicPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u ->
        if (u != null) { music = u; musicName = nameOf(ctx, u) }
    }

    LaunchedEffect(clips) {
        delay(250)
        val items = clips.map { c ->
            MediaItem.Builder().setUri(c.uri).setClippingConfiguration(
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
    LaunchedEffect(Unit) {
        while (true) {
            delay(40)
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

    fun gotoMs(ms: Long) { scope.launch { scroll.scrollTo((ms * pxPerMs).toInt()) } }
    fun gotoClip(i: Int, list: List<Clip>) { gotoMs(startIn(list, i) + 1) }

    fun doExport() {
        if (clips.isEmpty() || exporting) return
        player.pause()
        exporting = true; progress = 0f; status = "Export चल रहा है…"
        val items = clips.map { c ->
            EditedMediaItem.Builder(
                MediaItem.Builder().setUri(c.uri).setClippingConfiguration(
                    MediaItem.ClippingConfiguration.Builder()
                        .setStartPositionMs(c.startMs).setEndPositionMs(c.endMs).build()
                ).build()
            ).setRemoveAudio(c.mute).build()
        }
        val seq = EditedMediaItemSequence.Builder().apply { items.forEach { addItem(it) } }.build()
        val seqs = mutableListOf(seq)
        music?.let { mu ->
            val ai = EditedMediaItem.Builder(MediaItem.fromUri(mu)).build()
            seqs.add(EditedMediaItemSequence.Builder().addItem(ai).setIsLooping(true).build())
        }
        val vfx = mutableListOf<Effect>()
        when (fmtSel) {
            1 -> vfx.add(Presentation.createForAspectRatio(16f / 9f, Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP))
            2 -> vfx.add(Presentation.createForAspectRatio(9f / 16f, Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP))
            3 -> vfx.add(Presentation.createForAspectRatio(1f, Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP))
        }
        when (lookSel) {
            1 -> vfx.add(Brightness(0.12f))
            2 -> vfx.add(Contrast(0.25f))
            3 -> vfx.add(RgbAdjustment.Builder().setRedScale(1.12f).setBlueScale(0.9f).build())
            4 -> vfx.add(RgbFilter.createGrayscaleFilter())
        }
        if (titles.isNotEmpty()) vfx.add(OverlayEffect(ImmutableList.of<TextureOverlay>(makeTitleOverlay(titles))))
        val comp = Composition.Builder(seqs).setEffects(Effects(listOf<AudioProcessor>(), vfx)).build()
        val out = File(ctx.cacheDir, "cutkaro_out.mp4").also { it.delete() }
        val tr = Transformer.Builder(ctx).addListener(object : Transformer.Listener {
            override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                exporting = false
                val saved = saveToMovies(ctx, out)
                status = if (saved) "हो गया! Movies/CutKaro में सेव है" else "सेव नहीं हो पाया"
                speak("Khemsing Sahu ji, aapka video export ho gaya hai")
            }
            override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                exporting = false
                status = "Export में गड़बड़: ${exportException.errorCodeName}"
            }
        }).build()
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
    }

    // ---- टाइटल का dialog ----
    val dl = dlg
    if (dl != null) {
        AlertDialog(
            onDismissRequest = { dlg = null },
            title = { Text("टाइटल") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    OutlinedTextField(
                        value = dl.text, onValueChange = { dlg = dl.copy(text = it) },
                        label = { Text("यहाँ लिखो") }, modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    Text("स्टाइल")
                    ChipRow(styles.map { it.name }, dl.style) { dlg = dl.copy(style = it) }
                    Spacer(Modifier.height(8.dp))
                    Text("शुरू: ${fmt(dl.startMs)}")
                    Slider(
                        value = dl.startMs.toFloat(), valueRange = 0f..maxOf(totalMs, 1000L).toFloat(),
                        onValueChange = { dlg = dl.copy(startMs = it.toLong()) }
                    )
                    Text("कितनी देर दिखे: ${dl.durMs / 1000} सेकंड")
                    Slider(
                        value = dl.durMs.toFloat(), valueRange = 1000f..15000f,
                        onValueChange = { dlg = dl.copy(durMs = it.toLong()) }
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val l = titles.toMutableList()
                    if (dlgIdx < 0) l.add(dl) else l[dlgIdx] = dl
                    titles = l; dlg = null
                }) { Text("ठीक है") }
            },
            dismissButton = {
                Row {
                    if (dlgIdx >= 0) TextButton(onClick = {
                        titles = titles.toMutableList().also { it.removeAt(dlgIdx) }; dlg = null
                    }) { Text("🗑 हटाओ") }
                    TextButton(onClick = { dlg = null }) { Text("रद्द") }
                }
            }
        )
    }

    Column(Modifier.fillMaxSize().padding(12.dp).verticalScroll(rememberScrollState())) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Image(painterResource(R.drawable.ic_logo), null, Modifier.size(40.dp).clip(RoundedCornerShape(10.dp)))
            Spacer(Modifier.width(10.dp))
            Text("CutKaro Mobile", style = MaterialTheme.typography.titleLarge)
        }
        Spacer(Modifier.height(8.dp))

        val activeT = titles.firstOrNull { posMs >= it.startMs && posMs < it.startMs + it.durMs }
        Box(Modifier.fillMaxWidth().height(210.dp).background(Color.Black)) {
            AndroidView(
                factory = { PlayerView(it).apply { this.player = player; useController = false } },
                modifier = Modifier.fillMaxSize()
            )
            if (activeT != null) {
                val st = styles[activeT.style]
                val al = when (st.pos) {
                    1 -> Alignment.TopCenter
                    2 -> Alignment.BottomStart
                    3 -> Alignment.Center
                    else -> Alignment.BottomCenter
                }
                Text(
                    activeT.text,
                    Modifier.align(al).padding(10.dp).background(Color(st.bg)).padding(horizontal = 6.dp, vertical = 2.dp),
                    color = Color(st.fg), fontSize = (st.sizePx / 3.2f).sp,
                    fontWeight = if (st.bold) FontWeight.Bold else FontWeight.Normal
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(onClick = {
                if (clips.isEmpty()) return@Button
                if (player.isPlaying) player.pause()
                else {
                    if (player.playbackState == Player.STATE_ENDED || posMs >= totalMs - 100) {
                        scope.launch { scroll.scrollTo(0) }; seekGlobal(0)
                    }
                    player.play()
                }
            }) { Text(if (playing) "⏸ रोको" else "▶ चलाओ") }
            Text("${fmt(posMs)} / ${fmt(totalMs)}")
        }
        Spacer(Modifier.height(6.dp))

        // ---- Multi Timeline: ऊपर video clips, नीचे टाइटल की पट्टी ----
        BoxWithConstraints(Modifier.fillMaxWidth().height(140.dp).background(Color(0xFF0D1B2A))) {
            val half = maxWidth / 2
            Column(Modifier.horizontalScroll(scroll).padding(start = half, end = half).fillMaxHeight()) {
                Row(Modifier.height(100.dp)) {
                    clips.forEachIndexed { i, c ->
                        val wDp = (lenOf(c) / 1000f * DP_PER_SEC).dp
                        val n = Math.ceil((wDp.value / 54f).toDouble()).toInt().coerceIn(1, 8)
                        Box(
                            Modifier.width(wDp).fillMaxHeight().padding(2.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .border(
                                    if (i == sel) 3.dp else 1.dp,
                                    if (i == sel) Color.White else Color(0xFF556677),
                                    RoundedCornerShape(6.dp)
                                )
                                .clickable {
                                    lockedSel = null
                                    gotoClip(i, clipsNow)
                                    seekGlobal(startIn(clipsNow, i) + 1)
                                }
                        ) {
                            Row(Modifier.fillMaxSize()) {
                                for (t in 0 until n) {
                                    Thumb(
                                        c.uri,
                                        c.startMs + (lenOf(c) * (2 * t + 1)) / (2 * n),
                                        Modifier.weight(1f).fillMaxHeight()
                                    )
                                }
                            }
                            Text(
                                "${i + 1}. ${c.name}  ${fmt(lenOf(c))}${if (c.mute) " 🔇" else ""}",
                                Modifier.align(Alignment.BottomStart).background(Color(0x99000000)).padding(horizontal = 4.dp),
                                fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Clip
                            )
                        }
                    }
                }
                Box(Modifier.width((totalMs / 1000f * DP_PER_SEC).dp).height(36.dp)) {
                    titles.forEachIndexed { i, t ->
                        Box(
                            Modifier.offset(x = (t.startMs / 1000f * DP_PER_SEC).dp)
                                .width((t.durMs / 1000f * DP_PER_SEC).dp)
                                .fillMaxHeight().padding(2.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(Color(0xFF8E24AA))
                                .clickable { dlgIdx = i; dlg = t }
                        ) {
                            Text("T ${t.text}", Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                                fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Clip, color = Color.White)
                        }
                    }
                }
            }
            Box(Modifier.align(Alignment.Center).width(2.dp).fillMaxHeight().background(Color(0xFFFFEB3B)))
        }
        Text("टाइमलाइन खिसकाओ • क्लिप पर टैप = चुनो • बैंगनी पट्टी पर टैप = टाइटल बदलो", fontSize = 11.sp)

        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { picker.launch(arrayOf("video/*")) }) { Text("✚ वीडियो जोड़ो") }
            Button(onClick = { doExport() }, enabled = clips.isNotEmpty() && !exporting) { Text("⬇ Export") }
            OutlinedButton(onClick = { player.pause(); clips = emptyList(); titles = emptyList(); lockedSel = null }) { Text("साफ़") }
        }
        if (exporting) LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp))
        if (status.isNotEmpty()) Text(status, color = Color(0xFF8BC34A))

        Spacer(Modifier.height(8.dp))
        Text("🅣 टाइटल / YouTube", style = MaterialTheme.typography.titleSmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = {
                dlgIdx = -1
                dlg = Title("यहाँ टाइटल लिखो", posMs, 3000, 0)
            }) { Text("टाइटल जोड़ो") }
            OutlinedButton(onClick = {
                if (clips.isNotEmpty()) {
                    val l = mutableListOf<Title>()
                    l.add(Title("यहाँ वीडियो का नाम लिखो", 0, 3000, 2))
                    l.add(Title("चैनल का नाम", minOf(4000L, maxOf(totalMs - 1000, 0)), 4000, 3))
                    l.add(Title("👍 लाइक करें  🔔 सब्सक्राइब करें", maxOf(totalMs - 5000, 0), 4500, 1))
                    titles = titles + l
                } else status = "पहले वीडियो जोड़ो"
            }) { Text("⚡ Auto YouTube") }
        }
        Text("Auto YouTube: शुरू में हेडलाइन, बीच में चैनल का नाम, आख़िर में सब्सक्राइब — बाद में पट्टी पर टैप करके बदल लो।", fontSize = 11.sp)

        Spacer(Modifier.height(8.dp))
        Text("साइज़ / फ़ॉर्मेट (Export में)")
        ChipRow(formats, fmtSel) { fmtSel = it }
        Spacer(Modifier.height(4.dp))
        Text("रंग / Look (Export में)")
        ChipRow(looks, lookSel) { lookSel = it }

        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(onClick = { musicPicker.launch(arrayOf("audio/*")) }) { Text("🎵 संगीत जोड़ो") }
            if (music != null) OutlinedButton(onClick = { music = null; musicName = "" }) { Text("✕") }
        }
        if (music != null) Text("संगीत: $musicName  (Export में पूरे video पर चलेगा)", fontSize = 12.sp)

        val c = clips.getOrNull(sel)
        if (c != null) {
            Spacer(Modifier.height(10.dp))
            Text("चुना हुआ: ${sel + 1}. ${c.name}  •  शुरू ${fmt(c.startMs)}  अंत ${fmt(c.endMs)}", style = MaterialTheme.typography.titleSmall)
            val off = posMs - startIn(clips, sel)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = {
                    // पीली लाइन तक का आगे का हिस्सा हटाओ
                    if (off > 300 && lenOf(c) - off > 300) {
                        val l = clips.toMutableList()
                        l[sel] = c.copy(startMs = c.startMs + off)
                        clips = l
                        gotoClip(sel, l)
                    } else status = "पीली लाइन को क्लिप के बीच में रखो"
                }) { Text("◀✂ आगे का हटाओ") }
                OutlinedButton(onClick = {
                    // पीली लाइन के बाद का पिछला हिस्सा हटाओ
                    if (off > 300 && lenOf(c) - off > 300) {
                        val l = clips.toMutableList()
                        l[sel] = c.copy(endMs = c.startMs + off)
                        clips = l
                        gotoMs(startIn(l, sel) + lenOf(l[sel]) - 1)
                    } else status = "पीली लाइन को क्लिप के बीच में रखो"
                }) { Text("✂▶ पीछे का हटाओ") }
            }
            Text("पीली लाइन को जहाँ रखो, वहाँ से आगे या पीछे का हिस्सा कटेगा।", fontSize = 11.sp)

            Text("शुरू (Trim) — आगे से काटो")
            Slider(
                value = c.startMs.toFloat(), valueRange = 0f..c.durMs.toFloat(),
                onValueChange = { v ->
                    if (lockedSel == null) lockedSel = sel
                    val s = minOf(v.toLong(), c.endMs - 500).coerceAtLeast(0)
                    val d = s - c.startMs
                    clips = clips.toMutableList().also { it[sel] = c.copy(startMs = s) }
                    scope.launch { scroll.scrollBy(-d * pxPerMs) }
                },
                onValueChangeFinished = { lockedSel = null }
            )
            Text("अंत (Trim) — पीछे से काटो")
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
                    if (sel > 0) {
                        val l = clips.toMutableList(); l.add(sel - 1, l.removeAt(sel)); clips = l
                        gotoClip(sel - 1, l)
                    }
                }) { Text("◀ आगे") }
                OutlinedButton(onClick = {
                    if (sel < clips.size - 1) {
                        val l = clips.toMutableList(); l.add(sel + 1, l.removeAt(sel)); clips = l
                        gotoClip(sel + 1, l)
                    }
                }) { Text("पीछे ▶") }
                OutlinedButton(onClick = {
                    val l = clips.toMutableList(); l.removeAt(sel); clips = l
                    if (l.isNotEmpty()) gotoClip(minOf(sel, l.lastIndex), l)
                }) { Text("🗑 हटाओ") }
            }
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = {
                    clips = clips.toMutableList().also { it[sel] = c.copy(mute = !c.mute) }
                }) { Text(if (c.mute) "🔊 आवाज़ चालू" else "🔇 आवाज़ बंद") }
                OutlinedButton(onClick = {
                    if (off > 500 && lenOf(c) - off > 500) {
                        val cut = c.startMs + off
                        val l = clips.toMutableList()
                        l[sel] = c.copy(endMs = cut)
                        l.add(sel + 1, c.copy(startMs = cut))
                        clips = l
                    } else status = "काटने के लिए पीली लाइन क्लिप के बीच में रखो"
                }) { Text("✂ यहाँ दो टुकड़े") }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

fun saveToMovies(ctx: Context, f: File): Boolean = try {
    val name = "CutKaro_" + System.currentTimeMillis() + ".mp4"
    if (Build.VERSION.SDK_INT >= 29) {
        val v = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, name)
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/CutKaro")
        }
        val u = ctx.contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, v)!!
        ctx.contentResolver.openOutputStream(u)!!.use { o -> f.inputStream().use { it.copyTo(o) } }
    } else {
        val d = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES), "CutKaro")
        d.mkdirs(); f.copyTo(File(d, name), true)
    }
    true
} catch (e: Exception) { false }
