package com.khemsing.cutkaromobile

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.border
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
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
import androidx.media3.ui.PlayerView
import androidx.media3.common.audio.AudioProcessor
import kotlinx.coroutines.delay

/** PiP: मुख्य video के ऊपर छोटी दूसरी video। x, y: -1..1 (y: -1 ऊपर, 1 नीचे), size: चौड़ाई का हिस्सा */
class PipState {
    var uri by mutableStateOf<Uri?>(null)
    var name by mutableStateOf("")
    var durMs by mutableStateOf(0L)
    var size by mutableStateOf(0.35f)
    var x by mutableStateOf(0.85f)
    var y by mutableStateOf(0.85f)
    var mute by mutableStateOf(true)
    var border by mutableStateOf(true)
}

@androidx.annotation.OptIn(UnstableApi::class)
fun pipSequence(p: PipState, totalMs: Long, outAspect: Float): EditedMediaItemSequence {
    val end = if (p.durMs > 0) minOf(p.durMs, totalMs) else totalMs
    val item = EditedMediaItem.Builder(
        MediaItem.Builder().setUri(p.uri!!).setClippingConfiguration(
            MediaItem.ClippingConfiguration.Builder().setStartPositionMs(0).setEndPositionMs(end).build()
        ).build()
    ).setRemoveAudio(p.mute)
        .setEffects(Effects(listOf<AudioProcessor>(), listOf<Effect>(Presentation.createForAspectRatio(outAspect, Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP))))
        .build()
    return EditedMediaItemSequence.Builder().addItem(item).build()
}

@androidx.annotation.OptIn(UnstableApi::class)
fun pipSettings(p: PipState): VideoCompositorSettings = object : VideoCompositorSettings {
    override fun getOutputSize(inputSizes: List<Size>): Size = inputSizes[0]
    override fun getOverlaySettings(inputId: Int, presentationTimeUs: Long): OverlaySettings {
        if (inputId == 0) return OverlaySettings.Builder().build()
        val ax = p.x.coerceIn(-1f, 1f)
        val ay = -p.y.coerceIn(-1f, 1f)
        return OverlaySettings.Builder()
            .setScale(p.size, p.size)
            .setOverlayFrameAnchor(ax, ay)
            .setBackgroundFrameAnchor(ax, ay)
            .build()
    }
}

/** preview में छोटी window — मुख्य player के साथ चलती है */
@Composable
fun PipPreview(p: PipState, bw: Dp, bh: Dp, ar: Float, isPlaying: () -> Boolean, getPos: () -> Long) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val pp = remember { ExoPlayer.Builder(ctx).build() }
    val uri = p.uri
    LaunchedEffect(uri) {
        if (uri != null) { pp.setMediaItem(MediaItem.fromUri(uri)); pp.volume = 0f; pp.prepare() }
    }
    LaunchedEffect(uri) {
        while (true) {
            if (uri != null) {
                val pos = getPos()
                val inside = pos < p.durMs || p.durMs <= 0L
                val want = isPlaying() && inside
                if (pp.playWhenReady != want) pp.playWhenReady = want
                val cur = pp.currentPosition
                if (kotlin.math.abs(cur - pos) > 350L) pp.seekTo(pos.coerceAtLeast(0L))
            }
            delay(150)
        }
    }
    DisposableEffect(Unit) { onDispose { pp.release() } }
    val w = bw * p.size
    val h = bh * p.size
    val offX = (bw - w) * ((p.x + 1f) / 2f)
    val offY = (bh - h) * ((p.y + 1f) / 2f)
    Box(
        Modifier.offset(offX, offY).size(w, h)
            .clip(RoundedCornerShape(2.dp))
            .then(if (p.border) Modifier.border(1.dp, Color.White) else Modifier)
            .pointerInput(Unit) {
                detectTransformGestures { _, pan, zoom, _ ->
                    val bwPx = bw.toPx(); val bhPx = bh.toPx()
                    val wPx = bwPx * p.size; val hPx = bhPx * p.size
                    val tx = (bwPx - wPx).coerceAtLeast(1f); val ty = (bhPx - hPx).coerceAtLeast(1f)
                    p.x = (p.x + pan.x / tx * 2f).coerceIn(-1f, 1f)
                    p.y = (p.y + pan.y / ty * 2f).coerceIn(-1f, 1f)
                    if (zoom != 1f) p.size = (p.size * zoom).coerceIn(0.15f, 0.7f)
                }
            }
    ) {
        AndroidView(
            factory = { PlayerView(it).apply { this.player = pp; useController = false; resizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM } },
            modifier = Modifier.fillMaxSize()
        )
    }
}

@Composable
fun PipPanel(p: PipState, ctx: Context, setStatus: (String) -> Unit) {
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u ->
        if (u != null) {
            try { ctx.contentResolver.takePersistableUriPermission(u, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (e: Exception) {}
            p.uri = u
            p.name = nameOf(ctx, u)
            p.durMs = durOf(ctx, u)
            setStatus("PiP video जुड़ गया")
        }
    }
    Text("🪟 PiP (video के ऊपर video)", style = MaterialTheme.typography.titleSmall)
    Text("मुख्य video के ऊपर एक छोटी दूसरी video दिखती है, जैसे reaction या कमेंट्री video में। यह 0:00 से शुरू होती है और अपनी लंबाई तक चलती है।", fontSize = 11.sp)
    Spacer(Modifier.height(6.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Button(onClick = { picker.launch(arrayOf("video/*")) }) { Text(if (p.uri == null) "🎬 PiP video चुनो" else "🔄 बदलो") }
        if (p.uri != null) OutlinedButton(onClick = { p.uri = null; p.name = ""; p.durMs = 0L }) { Text("❌ हटाओ") }
    }
    if (p.uri != null) {
        Text(p.name + "  (" + fmt(p.durMs) + ")", fontSize = 11.sp)
        Spacer(Modifier.height(4.dp))
        Text("जगह", fontSize = 12.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedButton(onClick = { p.x = -0.85f; p.y = -0.85f }) { Text("↖", fontSize = 12.sp) }
            OutlinedButton(onClick = { p.x = 0.85f; p.y = -0.85f }) { Text("↗", fontSize = 12.sp) }
            OutlinedButton(onClick = { p.x = 0f; p.y = 0f }) { Text("●", fontSize = 12.sp) }
            OutlinedButton(onClick = { p.x = -0.85f; p.y = 0.85f }) { Text("↙", fontSize = 12.sp) }
            OutlinedButton(onClick = { p.x = 0.85f; p.y = 0.85f }) { Text("↘", fontSize = 12.sp) }
        }
        Text("साइज़", fontSize = 12.sp)
        Slider(value = p.size, valueRange = 0.15f..0.7f, onValueChange = { p.size = it })
        Text("दाएँ-बाएँ", fontSize = 12.sp)
        Slider(value = p.x, valueRange = -1f..1f, onValueChange = { p.x = it })
        Text("ऊपर-नीचे", fontSize = 12.sp)
        Slider(value = p.y, valueRange = -1f..1f, onValueChange = { p.y = it })
        Row(verticalAlignment = Alignment.CenterVertically) {
            Switch(checked = p.mute, onCheckedChange = { p.mute = it })
            Spacer(Modifier.width(8.dp))
            Text(if (p.mute) "PiP की आवाज़ बंद" else "PiP की आवाज़ चालू", fontSize = 13.sp)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Switch(checked = p.border, onCheckedChange = { p.border = it })
            Spacer(Modifier.width(8.dp))
            Text("preview में सफ़ेद किनारा", fontSize = 13.sp)
        }
    }
}
