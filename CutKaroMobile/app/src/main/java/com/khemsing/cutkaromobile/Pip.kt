package com.khemsing.cutkaromobile

import android.content.Context
import android.net.Uri
import android.view.Gravity
import android.view.TextureView
import android.widget.FrameLayout
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.Size
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.OverlaySettings
import androidx.media3.effect.Presentation
import androidx.media3.effect.VideoCompositorSettings
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.ui.AspectRatioFrameLayout
import kotlinx.coroutines.delay

/** PiP / वीडियो ओवरले: x, y: -1..1 (y: -1 ऊपर, 1 नीचे), size: चौड़ाई का हिस्सा, rot: घड़ी की दिशा में डिग्री, startMs: timeline में कब से */
class PipState {
    var uri by mutableStateOf<Uri?>(null)
    var name by mutableStateOf("")
    var durMs by mutableStateOf(0L)
    var startMs by mutableStateOf(0L)
    var size by mutableStateOf(0.35f)
    var x by mutableStateOf(0.85f)
    var y by mutableStateOf(0.85f)
    var rot by mutableStateOf(0f)
    var mute by mutableStateOf(true)
    var alpha by mutableStateOf(1f)
    var mask by mutableIntStateOf(0)
    /** crop: fraction of the overlay video cut away from each side (0..0.8) */
    var cl by mutableStateOf(0f)
    var ct by mutableStateOf(0f)
    var cr by mutableStateOf(0f)
    var cb by mutableStateOf(0f)
}

@androidx.annotation.OptIn(UnstableApi::class)
fun pipSequence(p: PipState, totalMs: Long, outAspect: Float, useMask: Boolean = true): EditedMediaItemSequence {
    val start = p.startMs.coerceIn(0L, maxOf(totalMs - 500L, 0L))
    val room = maxOf(totalMs - start, 500L)
    val end = if (p.durMs > 0) minOf(p.durMs, room) else room
    val item = EditedMediaItem.Builder(
        MediaItem.Builder().setUri(p.uri!!).setClippingConfiguration(
            MediaItem.ClippingConfiguration.Builder().setStartPositionMs(0).setEndPositionMs(end).build()
        ).build()
    ).setRemoveAudio(p.mute)
        .setEffects(Effects(listOf<AudioProcessor>(), buildList<Effect> {
            add(Presentation.createForAspectRatio(outAspect, Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP))
            if (p.mask > 0 && useMask) add(ShapeMaskEffect(shapeAlphaBitmap(512, (512f / outAspect).toInt(), p.mask)))
        }))
        .build()
    val b = EditedMediaItemSequence.Builder()
    if (start > 0L) b.addGap(start * 1000L)
    b.addItem(item)
    return b.build()
}

@androidx.annotation.OptIn(UnstableApi::class)
fun pipSettings(list: List<PipState>): VideoCompositorSettings = object : VideoCompositorSettings {
    override fun getOutputSize(inputSizes: List<Size>): Size = inputSizes[0]
    override fun getOverlaySettings(inputId: Int, presentationTimeUs: Long): OverlaySettings {
        val p = list.getOrNull(inputId - 1) ?: return OverlaySettings.Builder().build()
        val ax = p.x.coerceIn(-1f, 1f)
        val ay = -p.y.coerceIn(-1f, 1f)
        val b = OverlaySettings.Builder()
            .setScale(p.size, p.size)
            .setOverlayFrameAnchor(ax, ay)
            .setBackgroundFrameAnchor(ax, ay)
            .setRotationDegrees(-p.rot)
            .setAlphaScale(if (presentationTimeUs < p.startMs * 1000L) 0f else p.alpha.coerceIn(0f, 1f))
        return b.build()
    }
}

/** preview में PiP window — मुख्य player के साथ चलती है; कोनों के गोले = साइज़, नीचे ↻ = घुमाओ, बीच में खींचो = जगह */
@Composable
fun PipPreview(p: PipState, selected: Boolean, onSelect: () -> Unit, bw: Dp, bh: Dp, ar: Float, isPlaying: () -> Boolean, getPos: () -> Long) {
    val onSel by rememberUpdatedState(onSelect)
    val ctx = LocalContext.current
    val dens = LocalDensity.current
    val pp = remember { ExoPlayer.Builder(ctx).build() }
    val uri = p.uri
    var pos by remember { mutableStateOf(0L) }
    LaunchedEffect(uri) {
        if (uri != null) { pp.setMediaItem(MediaItem.fromUri(uri)); pp.volume = 0f; pp.prepare() }
    }
    LaunchedEffect(uri) {
        while (true) {
            if (uri != null) {
                val g = getPos()
                pos = g
                val rel = g - p.startMs
                val inside = rel >= 0L && (p.durMs <= 0L || rel < p.durMs)
                val want = isPlaying() && inside
                if (pp.playWhenReady != want) pp.playWhenReady = want
                if (inside && kotlin.math.abs(pp.currentPosition - rel) > 350L) pp.seekTo(rel)
            }
            delay(150)
        }
    }
    DisposableEffect(Unit) { onDispose { pp.release() } }

    val rel0 = pos - p.startMs
    val inside0 = rel0 >= 0L && (p.durMs <= 0L || rel0 < p.durMs)
    if (!inside0) return

    val m = 30.dp
    val cwF = (1f - p.cl - p.cr).coerceAtLeast(0.1f)
    val chF = (1f - p.ct - p.cb).coerceAtLeast(0.1f)
    val fw = bw * p.size
    val fh = fw / ar
    val pw = fw * cwF
    val ph = fh * chF
    val bwPx = with(dens) { bw.toPx() }
    val bhPx = with(dens) { bh.toPx() }
    val dpPx = dens.density
    // पिछली स्थिति के हिसाब से window को किनारे तक जाने दो
    val offX = (bw - pw) * ((p.x + 1f) / 2f)
    val offY = (bh - ph) * ((p.y + 1f) / 2f)

    Box(
        Modifier.offset(offX - m, offY - m).size(pw + m * 2, ph + m * 2)
            .pointerInput(Unit) {
                detectTransformGestures { _, pan, zoom, rot ->
                    onSel()
                    val tx = (bwPx - bwPx * p.size * cwF).coerceAtLeast(1f)
                    val ty = (bhPx - bwPx * p.size / ar * chF).coerceAtLeast(1f)
                    p.x = (p.x + pan.x / tx * 2f).coerceIn(-1f, 1f)
                    p.y = (p.y + pan.y / ty * 2f).coerceIn(-1f, 1f)
                    if (zoom != 1f) p.size = (p.size * zoom).coerceIn(0.1f, 1.5f)
                    p.rot = p.rot + rot
                }
            }
            .clickable { onSel() }
    ) {
        Box(Modifier.fillMaxSize().graphicsLayer { rotationZ = p.rot }) {
            Box(Modifier.fillMaxSize().padding(m).clip(if (p.mask > 0) MaskShape(p.mask) else androidx.compose.foundation.shape.RoundedCornerShape(2.dp)).graphicsLayer { alpha = p.alpha }) {
                Box(Modifier.requiredSize(fw, fh).offset(-fw * p.cl, -fh * p.ct)) {
                AndroidView(
                    factory = { c ->
                        val root = FrameLayout(c)
                        val frame = AspectRatioFrameLayout(c)
                        frame.resizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                        val tv = TextureView(c)
                        frame.addView(tv)
                        root.addView(frame, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT, Gravity.CENTER))
                        pp.setVideoTextureView(tv)
                        pp.addListener(object : Player.Listener {
                            override fun onVideoSizeChanged(v: VideoSize) {
                                if (v.height > 0) frame.setAspectRatio(v.width * v.pixelWidthHeightRatio / v.height)
                            }
                        })
                        root
                    },
                    modifier = Modifier.fillMaxSize()
                )
                }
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
                                    val pwPx = bwPx * p.size * cwF
                                    val phPx = bwPx * p.size / ar * chF
                                    val delta = (d.x * sx + d.y * sy * pwPx / phPx) / 2f
                                    p.size = ((pwPx + 2f * delta) / (bwPx * cwF)).coerceIn(0.1f, 1.5f)
                                }
                            }
                    )
                }
                val o = m - 11.dp
                Corner(Alignment.TopStart, o, o, -1f, -1f)
                Corner(Alignment.TopEnd, -o, o, 1f, -1f)
                Corner(Alignment.BottomStart, o, -o, -1f, 1f)
                Corner(Alignment.BottomEnd, -o, -o, 1f, 1f)
                Box(
                    Modifier.align(Alignment.BottomCenter).offset(0.dp, -3.dp).size(24.dp).clip(CircleShape).background(Color.White)
                        .pointerInput(Unit) {
                            detectDragGestures { ch, d ->
                                ch.consume()
                                val phPx = bwPx * p.size / ar * chF
                                val r = phPx / 2f + 15f * dpPx
                                p.rot = p.rot + Math.toDegrees(Math.atan2((-d.x).toDouble(), (r + d.y).toDouble())).toFloat()
                            }
                        },
                    contentAlignment = Alignment.Center
                ) { Text("↻", fontSize = 15.sp, color = Color.Black) }
            }
        }
    }
}

@Composable
fun PipPanel(pips: SnapshotStateList<PipState>, selIdx: Int, onSel: (Int) -> Unit, ctx: Context, totalMs: Long, posMs: Long, setStatus: (String) -> Unit) {
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u ->
        if (u != null) {
            try { ctx.contentResolver.takePersistableUriPermission(u, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (e: Exception) {}
            val n = PipState()
            n.uri = u
            n.name = nameOf(ctx, u)
            n.durMs = durOf(ctx, u)
            n.startMs = posMs
            val k = pips.size
            n.x = if (k % 2 == 0) 0.85f else -0.85f
            n.y = 0.85f - (k / 2) * 0.5f
            pips.add(n)
            onSel(pips.size - 1)
            setStatus("Video overlay added — move it in the preview with your finger")
        }
    }
    Text("🪟 Video overlay (as many as you want)", style = MaterialTheme.typography.titleSmall)
    Text("A small second video over the main video. Each overlay can be placed at its own time and position.", fontSize = 11.sp)
    Spacer(Modifier.height(6.dp))
    Button(onClick = { picker.launch(arrayOf("video/*")) }) { Text("➕ Add new overlay video") }
    if (pips.isNotEmpty()) {
        Spacer(Modifier.height(4.dp))
        Text("Choose overlay (${pips.size})", fontSize = 12.sp)
        ChipRow(pips.mapIndexed { i, q -> "${i + 1}. " + q.name.take(10) }, selIdx.coerceIn(0, pips.lastIndex)) { onSel(it) }
    }
    val p = pips.getOrNull(selIdx)
    if (p != null) {
        Spacer(Modifier.height(4.dp))
        Text(p.name + "  (" + fmt(p.durMs) + ")  • Start " + fmt(p.startMs), fontSize = 11.sp)
        Spacer(Modifier.height(4.dp))
        NudgePad(
            onMove = { dx, dy -> p.x = (p.x + dx * 2f).coerceIn(-1f, 1f); p.y = (p.y - dy * 2f).coerceIn(-1f, 1f) },
            onSize = { f -> p.size = (p.size * f).coerceIn(0.1f, 1.5f) },
            onRot = { d -> p.rot = p.rot + d }
        )
        Spacer(Modifier.height(4.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedButton(onClick = { p.x = -0.85f; p.y = -0.85f }) { Text("↖", fontSize = 12.sp) }
            OutlinedButton(onClick = { p.x = 0.85f; p.y = -0.85f }) { Text("↗", fontSize = 12.sp) }
            OutlinedButton(onClick = { p.x = 0f; p.y = 0f }) { Text("●", fontSize = 12.sp) }
            OutlinedButton(onClick = { p.x = -0.85f; p.y = 0.85f }) { Text("↙", fontSize = 12.sp) }
            OutlinedButton(onClick = { p.x = 0.85f; p.y = 0.85f }) { Text("↘", fontSize = 12.sp) }
            OutlinedButton(onClick = { p.rot = 0f }) { Text("Straight", fontSize = 12.sp) }
        }
        Text("Size: ${(p.size * 100).toInt()}%", fontSize = 12.sp)
        Slider(value = p.size, valueRange = 0.1f..1.5f, onValueChange = { p.size = it })
        Text("Transparency: ${(p.alpha * 100).toInt()}%", fontSize = 12.sp)
        Slider(value = p.alpha, valueRange = 0.1f..1f, onValueChange = { p.alpha = it })
        Text("✂ Crop this video (cut its sides, then push it to the edge)", fontSize = 12.sp)
        Text("Left: ${(p.cl * 100).toInt()}%", fontSize = 11.sp)
        Slider(value = p.cl, valueRange = 0f..0.8f, onValueChange = { p.cl = it.coerceAtMost(0.9f - p.cr) })
        Text("Right: ${(p.cr * 100).toInt()}%", fontSize = 11.sp)
        Slider(value = p.cr, valueRange = 0f..0.8f, onValueChange = { p.cr = it.coerceAtMost(0.9f - p.cl) })
        Text("Top: ${(p.ct * 100).toInt()}%", fontSize = 11.sp)
        Slider(value = p.ct, valueRange = 0f..0.8f, onValueChange = { p.ct = it.coerceAtMost(0.9f - p.cb) })
        Text("Bottom: ${(p.cb * 100).toInt()}%", fontSize = 11.sp)
        Slider(value = p.cb, valueRange = 0f..0.8f, onValueChange = { p.cb = it.coerceAtMost(0.9f - p.ct) })
        OutlinedButton(onClick = { p.cl = 0f; p.cr = 0f; p.ct = 0f; p.cb = 0f }) { Text("Reset crop", fontSize = 12.sp) }
        Text("Shape (mask) — cuts this video into a shape", fontSize = 12.sp)
        ChipRow(maskNames.take(12), p.mask) { p.mask = it }
        Text("Starts at: ${fmt(p.startMs)}", fontSize = 12.sp)
        Slider(value = p.startMs.toFloat(), valueRange = 0f..maxOf(totalMs - 500L, 1000L).toFloat(), onValueChange = { p.startMs = it.toLong() })
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedButton(onClick = { p.startMs = posMs.coerceIn(0L, maxOf(totalMs - 500L, 0L)) }) { Text("▶ Start at yellow line", fontSize = 12.sp) }
            OutlinedButton(onClick = { p.startMs = 0L }) { Text("From 0:00", fontSize = 12.sp) }
        }
        Text("Layer (which one stays on top)", fontSize = 12.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedButton(onClick = { if (selIdx < pips.size - 1) { val t = pips.removeAt(selIdx); pips.add(selIdx + 1, t); onSel(selIdx + 1) } }) { Text("▲ Bring forward", fontSize = 12.sp) }
            OutlinedButton(onClick = { if (selIdx > 0) { val t = pips.removeAt(selIdx); pips.add(selIdx - 1, t); onSel(selIdx - 1) } }) { Text("▼ Send back", fontSize = 12.sp) }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Switch(checked = p.mute, onCheckedChange = { p.mute = it })
            Spacer(Modifier.width(8.dp))
            Text(if (p.mute) "Its sound is off" else "Its sound is on", fontSize = 13.sp)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedButton(onClick = {
                val c = PipState(); c.uri = p.uri; c.name = p.name; c.durMs = p.durMs; c.startMs = p.startMs
                c.size = p.size; c.x = (p.x - 0.2f).coerceIn(-1f, 1f); c.y = (p.y - 0.2f).coerceIn(-1f, 1f); c.rot = p.rot; c.mute = true; c.alpha = p.alpha; c.cl = p.cl; c.cr = p.cr; c.ct = p.ct; c.cb = p.cb
                pips.add(c); onSel(pips.size - 1)
            }) { Text("⧉ Copy", fontSize = 12.sp) }
            OutlinedButton(onClick = { pips.removeAt(selIdx); onSel(if (pips.isEmpty()) -1 else minOf(selIdx, pips.lastIndex)) }) { Text("🗑 Delete", fontSize = 12.sp) }
        }
    }
}


fun pipsToJson(list: List<PipState>): org.json.JSONArray {
    val a = org.json.JSONArray()
    list.forEach { p ->
        val u = p.uri ?: return@forEach
        a.put(org.json.JSONObject().put("u", u.toString()).put("n", p.name).put("d", p.durMs).put("s", p.startMs)
            .put("z", p.size.toDouble()).put("x", p.x.toDouble()).put("y", p.y.toDouble()).put("r", p.rot.toDouble())
            .put("m", p.mute).put("a", p.alpha.toDouble()).put("k", p.mask)
            .put("cl", p.cl.toDouble()).put("ct", p.ct.toDouble()).put("cr", p.cr.toDouble()).put("cb", p.cb.toDouble()))
    }
    return a
}

fun pipsFromJson(ctx: android.content.Context, a: org.json.JSONArray?): List<PipState> {
    val out = mutableListOf<PipState>()
    if (a == null) return out
    for (i in 0 until a.length()) {
        try {
            val o = a.getJSONObject(i)
            val u = Uri.parse(o.getString("u"))
            if (!canOpen(ctx, u)) continue
            val p = PipState()
            p.uri = u; p.name = o.optString("n", ""); p.durMs = o.optLong("d", 0L); p.startMs = o.optLong("s", 0L)
            p.size = o.optDouble("z", 0.35).toFloat(); p.x = o.optDouble("x", 0.85).toFloat(); p.y = o.optDouble("y", 0.85).toFloat()
            p.rot = o.optDouble("r", 0.0).toFloat(); p.mute = o.optBoolean("m", true); p.alpha = o.optDouble("a", 1.0).toFloat()
            p.mask = o.optInt("k", 0)
            p.cl = o.optDouble("cl", 0.0).toFloat(); p.ct = o.optDouble("ct", 0.0).toFloat()
            p.cr = o.optDouble("cr", 0.0).toFloat(); p.cb = o.optDouble("cb", 0.0).toFloat()
            out.add(p)
        } catch (_: Throwable) {}
    }
    return out
}
