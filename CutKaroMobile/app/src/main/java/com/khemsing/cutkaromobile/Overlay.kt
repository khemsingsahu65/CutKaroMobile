package com.khemsing.cutkaromobile

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTransformGestures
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

/** फोटो / स्टिकर: उँगली से खींचो, दो उँगली से बड़ा-छोटा-घुमाओ; चुनने पर कोनों के गोले (साइज़) और नीचे घुमाने वाला गोला */
@Composable
fun PicBox(p: Pic, bmp: Bitmap, bw: Dp, bh: Dp, selected: Boolean, onSelect: () -> Unit, onChange: (Pic) -> Unit) {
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
                        size = (cur.size * zoom).coerceIn(0.05f, 1f),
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
                    Modifier.fillMaxSize().graphicsLayer { scaleX = if (latest.flip) -1f else 1f },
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
                                    chg(cur.copy(size = ((pwPx + 2f * delta) / bwPx).coerceIn(0.05f, 1f)))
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
