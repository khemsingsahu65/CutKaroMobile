package com.khemsing.cutkaromobile

import android.content.ContentValues
import android.content.Context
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
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.transformer.*
import androidx.media3.transformer.Composition
import androidx.media3.ui.PlayerView
import java.io.File
import java.util.Locale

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

data class Clip(val uri: Uri, val name: String, val durMs: Long, val startMs: Long = 0, val endMs: Long = durMs)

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

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
fun Editor(speak: (String) -> Unit) {
    val ctx = LocalContext.current
    var clips by remember { mutableStateOf(listOf<Clip>()) }
    var sel by remember { mutableIntStateOf(-1) }
    var status by remember { mutableStateOf("") }
    var exporting by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        val add = uris.map { Triple(it, nameOf(ctx, it), 0L) }
            .sortedWith { x, y -> natCompare(x.second, y.second) }
            .map { Clip(it.first, it.second, durOf(ctx, it.first)) }
        clips = clips + add
        if (sel < 0 && clips.isNotEmpty()) sel = 0
    }

    val player = remember { ExoPlayer.Builder(ctx).build() }
    DisposableEffect(Unit) { onDispose { player.release() } }
    LaunchedEffect(sel, clips.getOrNull(sel)?.startMs, clips.getOrNull(sel)?.endMs, clips.size) {
        val c = clips.getOrNull(sel)
        if (c != null) {
            player.setMediaItem(
                MediaItem.Builder().setUri(c.uri).setClippingConfiguration(
                    MediaItem.ClippingConfiguration.Builder()
                        .setStartPositionMs(c.startMs).setEndPositionMs(c.endMs).build()
                ).build()
            )
            player.prepare()
        } else player.clearMediaItems()
    }

    fun doExport() {
        if (clips.isEmpty() || exporting) return
        exporting = true; progress = 0f; status = "Export चल रहा है…"
        val items = clips.map { c ->
            EditedMediaItem.Builder(
                MediaItem.Builder().setUri(c.uri).setClippingConfiguration(
                    MediaItem.ClippingConfiguration.Builder()
                        .setStartPositionMs(c.startMs).setEndPositionMs(c.endMs).build()
                ).build()
            ).build()
        }
        val seq = EditedMediaItemSequence.Builder().apply { items.forEach { addItem(it) } }.build()
        val comp = Composition.Builder(seq).build()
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

    Column(Modifier.fillMaxSize().padding(12.dp)) {
        Text("CutKaro Mobile", style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(8.dp))
        AndroidView(
            factory = { PlayerView(it).apply { this.player = player } },
            modifier = Modifier.fillMaxWidth().height(220.dp).background(Color.Black)
        )
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { picker.launch(arrayOf("video/*")) }) { Text("✚ वीडियो जोड़ो") }
            Button(onClick = { doExport() }, enabled = clips.isNotEmpty() && !exporting) { Text("⬇ Export") }
            OutlinedButton(onClick = { clips = emptyList(); sel = -1 }) { Text("साफ़") }
        }
        if (exporting) LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp))
        if (status.isNotEmpty()) Text(status, color = Color(0xFF8BC34A))
        val c = clips.getOrNull(sel)
        if (c != null && c.durMs > 0) {
            Spacer(Modifier.height(6.dp))
            Text("${c.name}  •  शुरू ${fmt(c.startMs)}  अंत ${fmt(c.endMs)}")
            Text("शुरू (Trim)")
            Slider(value = c.startMs.toFloat(), valueRange = 0f..c.durMs.toFloat(),
                onValueChange = { v ->
                    val s = minOf(v.toLong(), c.endMs - 500).coerceAtLeast(0)
                    clips = clips.toMutableList().also { it[sel] = c.copy(startMs = s) }
                })
            Text("अंत (Trim)")
            Slider(value = c.endMs.toFloat(), valueRange = 0f..c.durMs.toFloat(),
                onValueChange = { v ->
                    val e = maxOf(v.toLong(), c.startMs + 500).coerceAtMost(c.durMs)
                    clips = clips.toMutableList().also { it[sel] = c.copy(endMs = e) }
                })
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = {
                    if (sel > 0) { val l = clips.toMutableList(); l.add(sel - 1, l.removeAt(sel)); clips = l; sel-- }
                }) { Text("◀ आगे") }
                OutlinedButton(onClick = {
                    if (sel < clips.size - 1) { val l = clips.toMutableList(); l.add(sel + 1, l.removeAt(sel)); clips = l; sel++ }
                }) { Text("पीछे ▶") }
                OutlinedButton(onClick = {
                    val l = clips.toMutableList(); l.removeAt(sel); clips = l
                    sel = if (l.isEmpty()) -1 else minOf(sel, l.size - 1)
                }) { Text("🗑 हटाओ") }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text("Timeline (${clips.size} clips)")
        LazyColumn(Modifier.weight(1f)) {
            itemsIndexed(clips) { i, cl ->
                Row(
                    Modifier.fillMaxWidth().clickable { sel = i }
                        .background(if (i == sel) Color(0xFF37474F) else Color.Transparent).padding(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("${i + 1}.", Modifier.width(32.dp))
                    Text(cl.name, Modifier.weight(1f), maxLines = 1)
                    Text(fmt(cl.endMs - cl.startMs))
                }
            }
        }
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
