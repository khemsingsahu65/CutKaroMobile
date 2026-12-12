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
    var sel by mutableStateOf(true)
}

@androidx.annotation.OptIn(UnstableApi::class)
fun pipSequence(p: PipState, totalMs: Long, outAspect: Float): EditedMediaItemSequence {
    val start = p.startMs.coerceIn(0L, maxOf(totalMs - 500L, 0L))
    val room = maxOf(totalMs - start, 500L)
    val end = if (p.durMs > 0) minOf(p.durMs, room) else room
    val item = EditedMediaItem.Builder(
        MediaItem.Builder().setUri(p.uri!!).setClippingConfiguration(
            MediaItem.ClippingConfiguration.Builder().setStartPositionMs(0).setEndPositionMs(end).build()
        ).build()
    ).setRemoveAudio(p.mute)
        .setEffects(Effects(listOf<AudioProcessor>(), listOf<Effect>(Presentation.createForAspectRatio(outAspect, Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP))))
        .build()
    val b = EditedMediaItemSequence.Builder()
    if (start > 0L) b.addGap(start * 1000L)
    b.addItem(item)
    return b.build()
}

@androidx.annotation.OptIn(UnstableApi::class)
fun pipSettings(p: PipState): VideoCompositorSettings = object : VideoCompositorSettings {
    override fun getOutputSize(inputSizes: List<Size>): Size = inputSizes[0]
    override fun getOverlaySettings(inputId: Int, presentationTimeUs: Long): OverlaySettings {
        if (inputId == 0) return OverlaySettings.Builder().build()
        val ax = p.x.coerceIn(-1f, 1f)
        val ay = -p.y.coerceIn(-1f, 1f)
        val b = OverlaySettings.Builder()
            .setScale(p.size, p.size)
            .setOverlayFrameAnchor(ax, ay)
            .setBackgroundFrameAnchor(ax, ay)
            .setRotationDegrees(-p.rot)
        if (presentationTimeUs < p.startMs * 1000L) b.setAlphaScale(0f)
        return b.build()
    }
}

/** preview में PiP window — मुख्य player के साथ चलती है; कोनों के गोले = साइज़, नीचे ↻ = घुमाओ, बीच में खींचो = जगह */
@Composable
fun PipPreview(p: PipState, bw: Dp, bh: Dp, ar: Float, isPlaying: () -> Boolean, getPos: () -> Long) {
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
    val pw = bw * p.size
    val ph = pw / ar
    val cx = bw * (1f + p.x) / 2f
    val cy = bh * (1f + p.y) / 2f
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
                    p.sel = true
                    val tx = (bwPx - bwPx * p.size).coerceAtLeast(1f)
                    val ty = (bhPx - bwPx * p.size / ar).coerceAtLeast(1f)
                    p.x = (p.x + pan.x / tx * 2f).coerceIn(-1f, 1f)
                    p.y = (p.y + pan.y / ty * 2f).coerceIn(-1f, 1f)
                    if (zoom != 1f) p.size = (p.size * zoom).coerceIn(0.15f, 0.9f)
                    p.rot = p.rot + rot
                }
            }
            .clickable { p.sel = true }
    ) {
        Box(Modifier.fillMaxSize().graphicsLayer { rotationZ = p.rot }) {
            Box(Modifier.fillMaxSize().padding(m).clip(androidx.compose.foundation.shape.RoundedCornerShape(2.dp))) {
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
                if (p.sel) Box(Modifier.fillMaxSize().border(1.5.dp, Color.White))
            }
            if (p.sel) {
                @Composable
                fun Corner(al: Alignment, ox: Dp, oy: Dp, sx: Float, sy: Float) {
                    Box(
                        Modifier.align(al).offset(ox, oy).size(22.dp).clip(CircleShape).background(Color.White)
                            .pointerInput(sx, sy) {
                                detectDragGestures { ch, d ->
                                    ch.consume()
                                    val pwPx = bwPx * p.size
                                    val phPx = pwPx / ar
                                    val delta = (d.x * sx + d.y * sy * pwPx / phPx) / 2f
                                    p.size = ((pwPx + 2f * delta) / bwPx).coerceIn(0.15f, 0.9f)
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
                                val phPx = bwPx * p.size / ar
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
fun PipPanel(p: PipState, ctx: Context, totalMs: Long, posMs: Long, setStatus: (String) -> Unit) {
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u ->
        if (u != null) {
            try { ctx.contentResolver.takePersistableUriPermission(u, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (e: Exception) {}
            p.uri = u
            p.name = nameOf(ctx, u)
            p.durMs = durOf(ctx, u)
            p.startMs = posMs
            p.sel = true
            setStatus("वीडियो ओवरले जुड़ गया — preview में उँगली से हिलाओ")
        }
    }
    Text("🪟 वीडियो ओवरले (PiP)", style = MaterialTheme.typography.titleSmall)
    Text("मुख्य video के ऊपर छोटी दूसरी video। preview में उँगली से खींचो, कोने के गोलों से बड़ा-छोटा करो, नीचे ↻ से घुमाओ। timeline में 🪟 की पट्टी खींचकर समय बदलो।", fontSize = 11.sp)
    Spacer(Modifier.height(6.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Button(onClick = { picker.launch(arrayOf("video/*")) }) { Text(if (p.uri == null) "🎬 ओवरले video चुनो" else "🔄 बदलो") }
        if (p.uri != null) OutlinedButton(onClick = { p.uri = null; p.name = ""; p.durMs = 0L; p.startMs = 0L; p.rot = 0f }) { Text("🗑 हटाओ") }
    }
    if (p.uri != null) {
        Text(p.name + "  (" + fmt(p.durMs) + ")  • शुरू " + fmt(p.startMs), fontSize = 11.sp)
        Spacer(Modifier.height(4.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedButton(onClick = { p.startMs = posMs.coerceIn(0L, maxOf(totalMs - 500L, 0L)); setStatus("ओवरले अब यहाँ से शुरू होगा") }) { Text("▶ यहाँ से शुरू", fontSize = 12.sp) }
            OutlinedButton(onClick = { p.rot = (p.rot + 90f) % 360f }) { Text("↻ 90°", fontSize = 12.sp) }
            OutlinedButton(onClick = { p.rot = 0f }) { Text("सीधा", fontSize = 12.sp) }
        }
        Text("जगह", fontSize = 12.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedButton(onClick = { p.x = -0.85f; p.y = -0.85f }) { Text("↖", fontSize = 12.sp) }
            OutlinedButton(onClick = { p.x = 0.85f; p.y = -0.85f }) { Text("↗", fontSize = 12.sp) }
            OutlinedButton(onClick = { p.x = 0f; p.y = 0f }) { Text("●", fontSize = 12.sp) }
            OutlinedButton(onClick = { p.x = -0.85f; p.y = 0.85f }) { Text("↙", fontSize = 12.sp) }
            OutlinedButton(onClick = { p.x = 0.85f; p.y = 0.85f }) { Text("↘", fontSize = 12.sp) }
        }
        Text("साइज़", fontSize = 12.sp)
        Slider(value = p.size, valueRange = 0.15f..0.9f, onValueChange = { p.size = it })
        Row(verticalAlignment = Alignment.CenterVertically) {
            Switch(checked = p.mute, onCheckedChange = { p.mute = it })
            Spacer(Modifier.width(8.dp))
            Text(if (p.mute) "ओवरले की आवाज़ बंद" else "ओवरले की आवाज़ चालू", fontSize = 13.sp)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Switch(checked = p.sel, onCheckedChange = { p.sel = it })
            Spacer(Modifier.width(8.dp))
            Text("preview में box और गोले दिखाओ", fontSize = 13.sp)
        }
    }
}
