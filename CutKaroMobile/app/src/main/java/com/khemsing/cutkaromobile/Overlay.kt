package com.khemsing.cutkaromobile

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

/** फोटो / स्टिकर: उँगली से खींचो, दो उँगली से बड़ा-छोटा-घुमाओ; चुनने पर कोनों के गोले (साइज़) और नीचे घुमाने वाला गोला */
@Composable
val picAnimNames = listOf("None", "Fade", "Pop", "Slide from left", "Slide from bottom")

/** [alpha, scale, dx (फ्रेम की चौड़ाई का हिस्सा), dy (ऊँचाई का हिस्सा)]: आने पर 0.5 सेकंड, जाते समय 0.4 सेकंड फेड */
fun picAnim(anim: Int, ms: Long, start: Long, dur: Long): FloatArray {
    val t = ((ms - start) / 500f).coerceIn(0f, 1f)
    val e = ((start + dur - ms) / 400f).coerceIn(0f, 1f)
    val k = 1f - (1f - t) * (1f - t) * (1f - t)
    val a = minOf(k, e)
    return when (anim) {
        1 -> floatArrayOf(a, 1f, 0f, 0f)
        2 -> floatArrayOf(a, 0.3f + 0.7f * k, 0f, 0f)
        3 -> floatArrayOf(a, 1f, -(1f - k) * 0.6f, 0f)
        4 -> floatArrayOf(a, 1f, 0f, (1f - k) * 0.5f)
        else -> floatArrayOf(1f, 1f, 0f, 0f)
    }
}

@Composable
fun PicBox(p: Pic, bmp: Bitmap, bw: Dp, bh: Dp, selected: Boolean, onSelect: () -> Unit, animPos: Long = -1L, onChange: (Pic) -> Unit) {
    val dens = LocalDensity.current
    val m = 30.dp
    val pw = bw * p.size
    val ph = pw * bmp.height / bmp.width.toFloat()
    val cx = bw * (1f + p.x) / 2f
    val cy = bh * (1f - p.y) / 2f
    val bwPx = with(dens) { bw.toPx() }
    val bhPx = with(dens) { bh.toPx() }
    val latest by rememberUpdatedState(p)
    val sel by rememberUpdatedState(onSelect)
    val chg by rememberUpdatedState(onChange)
    val dpPx = dens.density

    Box(
        Modifier.offset(cx - pw / 2 - m, cy - ph / 2 - m).size(pw + m * 2, ph + m * 2)
            .pointerInput(Unit) {
                detectTransformGestures { _, pan, zoom, rot ->
                    val cur = latest
                    sel()
                    chg(cur.copy(
                        x = (cur.x + pan.x / bwPx * 2f).coerceIn(-1f, 1f),
                        y = (cur.y - pan.y / bhPx * 2f).coerceIn(-1f, 1f),
                        size = (cur.size * zoom).coerceIn(0.05f, 1.5f),
                        rot = cur.rot + rot
                    ))
                }
            }
            .clickable { sel() }
    ) {
        Box(Modifier.fillMaxSize().graphicsLayer { rotationZ = latest.rot }) {
            Box(Modifier.fillMaxSize().padding(m)) {
                Image(
                    bmp.asImageBitmap(), null,
                    Modifier.fillMaxSize().graphicsLayer {
                        val an = if (animPos >= 0L && latest.anim != 0) picAnim(latest.anim, animPos, latest.startMs, latest.durMs) else floatArrayOf(1f, 1f, 0f, 0f)
                        scaleX = (if (latest.flip) -1f else 1f) * an[1]; scaleY = an[1]
                        alpha = latest.alpha * an[0]
                        translationX = an[2] * bwPx; translationY = an[3] * bhPx
                    },
                    contentScale = ContentScale.Fit
                )
                if (selected) Box(Modifier.fillMaxSize().border(1.5.dp, Color.White))
            }
            if (selected) {
                @Composable
                fun Corner(al: Alignment, ox: Dp, oy: Dp, sx: Float, sy: Float) {
                    Box(
                        Modifier.align(al).offset(ox, oy).size(22.dp).clip(CircleShape).background(Color.White)
                            .pointerInput(sx, sy) {
                                detectDragGestures { ch, d ->
                                    ch.consume()
                                    val cur = latest
                                    val pwPx = bwPx * cur.size
                                    val phPx = pwPx * bmp.height / bmp.width.toFloat()
                                    val delta = (d.x * sx + d.y * sy * pwPx / phPx) / 2f
                                    chg(cur.copy(size = ((pwPx + 2f * delta) / bwPx).coerceIn(0.05f, 1.5f)))
                                }
                            }
                    )
                }
                val o = m - 11.dp
                Corner(Alignment.TopStart, o, o, -1f, -1f)
                Corner(Alignment.TopEnd, -o, o, 1f, -1f)
                Corner(Alignment.BottomStart, o, -o, -1f, 1f)
                Corner(Alignment.BottomEnd, -o, -o, 1f, 1f)
                // घुमाने वाला गोला (नीचे बीच में)
                Box(
                    Modifier.align(Alignment.BottomCenter).offset(0.dp, -3.dp).size(24.dp).clip(CircleShape).background(Color.White)
                        .pointerInput(Unit) {
                            detectDragGestures { ch, d ->
                                ch.consume()
                                val cur = latest
                                val phPx = bwPx * cur.size * bmp.height / bmp.width.toFloat()
                                val r = phPx / 2f + 15f * dpPx
                                val dTheta = Math.toDegrees(Math.atan2((-d.x).toDouble(), (r + d.y).toDouble())).toFloat()
                                chg(cur.copy(rot = cur.rot + dTheta))
                            }
                        },
                    contentAlignment = Alignment.Center
                ) { Text("↻", fontSize = 15.sp, color = Color.Black) }
            }
        }
    }
}

@Composable
private fun TBtn(label: String, onClick: () -> Unit) {
    Box(
        Modifier.size(40.dp).clip(CircleShape).background(Color(0xE6202830)).clickable { onClick() },
        contentAlignment = Alignment.Center
    ) { Text(label, fontSize = 18.sp, color = Color.White) }
}

/** चुने हुए फोटो/स्टिकर के ऊपर छोटी बटन-पट्टी: कॉपी, पलटो, हटाओ */
@Composable
fun PicToolbar(modifier: Modifier, onDup: () -> Unit, onFlip: () -> Unit, onDelete: () -> Unit) {
    Row(
        modifier.clip(RoundedCornerShape(24.dp)).background(Color(0x99000000)).padding(horizontal = 6.dp, vertical = 3.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically
    ) {
        TBtn("⧉") { onDup() }
        TBtn("⇋") { onFlip() }
        TBtn("🗑") { onDelete() }
    }
}

@Composable
private fun RBtn(label: String, onClick: () -> Unit) {
    val scope = rememberCoroutineScope()
    val cb by rememberUpdatedState(onClick)
    Box(
        Modifier.size(46.dp).clip(RoundedCornerShape(10.dp)).background(Color(0xFF263B52))
            .pointerInput(Unit) {
                detectTapGestures(onPress = {
                    cb()
                    val job = scope.launch { kotlinx.coroutines.delay(350); while (true) { cb(); kotlinx.coroutines.delay(60) } }
                    tryAwaitRelease()
                    job.cancel()
                })
            },
        contentAlignment = Alignment.Center
    ) { Text(label, fontSize = 18.sp, color = Color.White) }
}

/** उँगली से दबाने वाले बटन: ऊपर-नीचे-बाएँ-दाएँ, बड़ा-छोटा, घुमाओ (दबाए रखो तो बार-बार चलता है) */
@Composable
fun NudgePad(onMove: (Float, Float) -> Unit, onSize: (Float) -> Unit, onRot: (Float) -> Unit) {
    val st = 0.03f
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            RBtn("▲") { onMove(0f, st) }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                RBtn("◀") { onMove(-st, 0f) }
                Spacer(Modifier.size(46.dp))
                RBtn("▶") { onMove(st, 0f) }
            }
            RBtn("▼") { onMove(0f, -st) }
        }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                RBtn("＋") { onSize(1.03f) }
                RBtn("－") { onSize(1f / 1.03f) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                RBtn("↺") { onRot(-3f) }
                RBtn("↻") { onRot(3f) }
            }
        }
        Column {
            Text("▲▼◀▶ move", fontSize = 11.sp)
            Text("＋－ size", fontSize = 11.sp)
            Text("↺↻ rotate", fontSize = 11.sp)
            Text("hold = faster", fontSize = 11.sp)
        }
    }
}
