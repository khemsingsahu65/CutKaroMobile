package com.khemsing.cutkaromobile

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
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
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.transformer.*
import androidx.media3.transformer.Composition
import androidx.media3.ui.PlayerView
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

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
fun Editor(speak: (String) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val pxPerMs = density.density * DP_PER_SEC / 1000f

    var clips by remember { mutableStateOf(listOf<Clip>()) }
    val clipsNow by rememberUpdatedState(clips)
    var status by remember { mutableStateOf("") }
    var exporting by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }
    var playing by remember { mutableStateOf(false) }
    var lockedSel by remember { mutableStateOf<Int?>(null) }
    var music by remember { mutableStateOf<Uri?>(null) }
    var musicName by remember { mutableStateOf("") }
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

    // clips बदलें तो पूरी कतार player में दोबारा लगाओ (थोड़ी देर रुककर)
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
    // चलते समय timeline अपने आप खिसकती रहे
    LaunchedEffect(Unit) {
        while (true) {
            delay(40)
            if (clipsNow.isNotEmpty() && player.isPlaying && !scroll.isScrollInProgress) {
                scroll.scrollTo((globalPos() * pxPerMs).toInt())
            }
        }
    }
    // उँगली से timeline खिसकाओ तो preview वहीं पहुँचे
    LaunchedEffect(Unit) {
        snapshotFlow { scroll.value }.collect { v ->
            if (scroll.isScrollInProgress) seekGlobal((v / pxPerMs).toLong())
        }
    }

    fun gotoClip(i: Int, list: List<Clip>) {
        val ms = startIn(list, i) + 1
        scope.launch { scroll.scrollTo((ms * pxPerMs).toInt()) }
    }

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
        val comp = Composition.Builder(seqs).build()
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

    Column(Modifier.fillMaxSize().padding(12.dp).verticalScroll(rememberScrollState())) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Image(painterResource(R.drawable.ic_logo), null, Modifier.size(40.dp).clip(RoundedCornerShape(10.dp)))
            Spacer(Modifier.width(10.dp))
            Text("CutKaro Mobile", style = MaterialTheme.typography.titleLarge)
        }
        Spacer(Modifier.height(8.dp))
        AndroidView(
            factory = { PlayerView(it).apply { this.player = player; useController = false } },
            modifier = Modifier.fillMaxWidth().height(210.dp).background(Color.Black)
        )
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

        // ---- Multi Timeline ----
        BoxWithConstraints(
            Modifier.fillMaxWidth().height(100.dp).background(Color(0xFF0D1B2A))
        ) {
            val half = maxWidth / 2
            Row(
                Modifier.horizontalScroll(scroll).padding(start = half, end = half).fillMaxHeight()
            ) {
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
            Box(
                Modifier.align(Alignment.Center).width(2.dp).fillMaxHeight().background(Color(0xFFFFEB3B))
            )
        }
        Text("टाइमलाइन को उँगली से खिसकाओ • क्लिप पर टैप करो (${clips.size} clips)", fontSize = 11.sp)

        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { picker.launch(arrayOf("video/*")) }) { Text("✚ वीडियो जोड़ो") }
            Button(onClick = { doExport() }, enabled = clips.isNotEmpty() && !exporting) { Text("⬇ Export") }
            OutlinedButton(onClick = { player.pause(); clips = emptyList(); lockedSel = null }) { Text("साफ़") }
        }
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(onClick = { musicPicker.launch(arrayOf("audio/*")) }) { Text("🎵 संगीत जोड़ो") }
            if (music != null) {
                OutlinedButton(onClick = { music = null; musicName = "" }) { Text("✕") }
            }
        }
        if (music != null) Text("संगीत: $musicName  (Export में पूरे video पर चलेगा)", fontSize = 12.sp)
        if (exporting) LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp))
        if (status.isNotEmpty()) Text(status, color = Color(0xFF8BC34A))

        val c = clips.getOrNull(sel)
        if (c != null) {
            Spacer(Modifier.height(6.dp))
            Text("${sel + 1}. ${c.name}  •  शुरू ${fmt(c.startMs)}  अंत ${fmt(c.endMs)}")
            Text("शुरू (Trim)")
            Slider(
                value = c.startMs.toFloat(), valueRange = 0f..c.durMs.toFloat(),
                onValueChange = { v ->
                    if (lockedSel == null) lockedSel = sel
                    val s = minOf(v.toLong(), c.endMs - 500).coerceAtLeast(0)
                    clips = clips.toMutableList().also { it[sel] = c.copy(startMs = s) }
                },
                onValueChangeFinished = { lockedSel = null }
            )
            Text("अंत (Trim)")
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
            OutlinedButton(onClick = {
                clips = clips.toMutableList().also { it[sel] = c.copy(mute = !c.mute) }
            }) { Text(if (c.mute) "🔊 इस क्लिप की आवाज़ चालू करो" else "🔇 इस क्लिप की आवाज़ बंद करो") }
            Spacer(Modifier.height(6.dp))
            OutlinedButton(onClick = {
                // पीली लाइन (playhead) पर क्लिप को दो हिस्सों में काटो
                val off = posMs - startIn(clips, sel)
                if (off > 500 && lenOf(c) - off > 500) {
                    val cut = c.startMs + off
                    val l = clips.toMutableList()
                    l[sel] = c.copy(endMs = cut)
                    l.add(sel + 1, c.copy(startMs = cut))
                    clips = l
                } else status = "काटने के लिए पीली लाइन क्लिप के बीच में रखो"
            }) { Text("✂ यहाँ काटो (पीली लाइन पर)") }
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
