package com.khemsing.cutkaromobile

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.io.File
import java.io.FileOutputStream

class DStroke(val pts: MutableList<Offset>, val color: Int, val w: Float)

private val drawColors = listOf(
    0xFFFFFFFF.toInt(), 0xFFFF1744.toInt(), 0xFFFFEB3B.toInt(), 0xFF00E676.toInt(),
    0xFF29B6F6.toInt(), 0xFFE040FB.toInt(), 0xFFFF9100.toInt(), 0xFF000000.toInt()
)

/** video का एक फ्रेम (ड्रॉइंग के पीछे दिखाने के लिए) */
fun frameForDraw(ctx: Context, uri: Uri, atMs: Long): Bitmap? = try {
    val r = MediaMetadataRetriever()
    r.setDataSource(ctx, uri)
    val f = r.getFrameAtTime(atMs.coerceAtLeast(0L) * 1000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
    r.release()
    if (f == null) null else {
        val w = 960
        val h = (f.height * w / f.width.toFloat()).toInt().coerceAtLeast(1)
        Bitmap.createScaledBitmap(f, w, h, true)
    }
} catch (e: Exception) { null }

fun renderStrokes(ctx: Context, strokes: List<DStroke>, aspect: Float, boxW: Float): File? = try {
    val bw = 1280
    val bh = (bw / aspect).toInt().coerceAtLeast(2)
    val bmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
    val cv = Canvas(bmp)
    val k = bw / boxW.coerceAtLeast(1f)
    for (s in strokes) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.color = s.color
        p.strokeWidth = s.w * k
        p.strokeCap = Paint.Cap.ROUND
        p.strokeJoin = Paint.Join.ROUND
        if (s.pts.size == 1) {
            p.style = Paint.Style.FILL
            cv.drawCircle(s.pts[0].x * k, s.pts[0].y * k, s.w * k / 2f, p)
        } else {
            p.style = Paint.Style.STROKE
            val path = Path()
            path.moveTo(s.pts[0].x * k, s.pts[0].y * k)
            for (i in 1 until s.pts.size) path.lineTo(s.pts[i].x * k, s.pts[i].y * k)
            cv.drawPath(path, p)
        }
    }
    val f = File(ctx.cacheDir, "draw_" + System.currentTimeMillis() + ".png")
    FileOutputStream(f).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    bmp.recycle()
    f
} catch (e: Exception) { null }

@Composable
fun DrawDialog(frame: Bitmap?, aspect: Float, onDone: (File?) -> Unit) {
    val ctx = LocalContext.current
    val strokes = remember { mutableStateListOf<DStroke>() }
    var tick by remember { mutableIntStateOf(0) }
    var color by remember { mutableIntStateOf(drawColors[1]) }
    var width by remember { mutableFloatStateOf(10f) }
    var boxW by remember { mutableFloatStateOf(1f) }
    Dialog(onDismissRequest = { onDone(null) }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = Color(0xFF101018)) {
            Column(Modifier.fillMaxSize().padding(8.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { onDone(null) }) { Text("✕ Cancel") }
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = { if (strokes.isNotEmpty()) strokes.removeAt(strokes.lastIndex) }) { Text("↩ Undo") }
                    TextButton(onClick = { strokes.clear() }) { Text("🗑 Clear all") }
                    Button(onClick = { onDone(if (strokes.isEmpty()) null else renderStrokes(ctx, strokes.toList(), aspect, boxW)) }) { Text("✔ Apply") }
                }
                Spacer(Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    for (c in drawColors) {
                        Box(
                            Modifier.size(34.dp).clip(CircleShape).background(Color(c))
                                .border(if (c == color) 3.dp else 1.dp, if (c == color) Color(0xFF80D8FF) else Color.Gray, CircleShape)
                                .clickable { color = c }
                        )
                    }
                }
                Text("Thickness", fontSize = 11.sp)
                Slider(value = width, valueRange = 3f..40f, onValueChange = { width = it })
                Text("Draw or write on the frame with your finger (arrows, circles, names…).", fontSize = 11.sp)
                Spacer(Modifier.height(4.dp))
                Box(Modifier.fillMaxWidth().aspectRatio(aspect).background(Color.Black).onSizeChanged { boxW = it.width.toFloat() }) {
                    if (frame != null) Image(frame.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    androidx.compose.foundation.Canvas(
                        Modifier.fillMaxSize().pointerInput(Unit) {
                            detectDragGestures(
                                onDragStart = { o -> strokes.add(DStroke(mutableListOf(o), color, width)); tick++ },
                                onDrag = { ch, _ -> ch.consume(); strokes.lastOrNull()?.pts?.add(ch.position); tick++ }
                            )
                        }
                    ) {
                        val t = tick
                        for (s in strokes) {
                            if (s.pts.size == 1) {
                                drawCircle(Color(s.color), s.w / 2f, s.pts[0])
                            } else {
                                val path = androidx.compose.ui.graphics.Path()
                                path.moveTo(s.pts[0].x, s.pts[0].y)
                                for (i in 1 until s.pts.size) path.lineTo(s.pts[i].x, s.pts[i].y)
                                drawPath(path, Color(s.color), style = Stroke(width = s.w, cap = StrokeCap.Round, join = StrokeJoin.Round))
                            }
                        }
                    }
                }
            }
        }
    }
}
