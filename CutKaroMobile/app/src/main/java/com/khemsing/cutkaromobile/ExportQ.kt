package com.khemsing.cutkaromobile

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Clock
import androidx.media3.transformer.DefaultAssetLoaderFactory
import androidx.media3.transformer.DefaultDecoderFactory
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings

val qualityNames = listOf("Auto", "Low (small file)", "Medium", "High", "Best")
val qualityMbps = intArrayOf(0, 4, 8, 16, 30)

/** आख़िरी बार सेव हुई video का पता (share के लिए) */
var lastSavedUri: Uri? = null

@androidx.annotation.OptIn(UnstableApi::class)
fun transformerBuilder(ctx: Context, q: Int): Transformer.Builder {
    val b = Transformer.Builder(ctx)
    // hardware decoder न मिले तो software decoder पर चले (दो video एक साथ चलाने में ज़रूरी)
    b.setAssetLoaderFactory(
        DefaultAssetLoaderFactory(ctx, DefaultDecoderFactory.Builder(ctx).setEnableDecoderFallback(true).build(), Clock.DEFAULT)
    )
    val turbo = ctx.getSharedPreferences("cutkaro", Context.MODE_PRIVATE).getBoolean("turbo", true)
    if (q in 1..4 || turbo) {
        val vb = VideoEncoderSettings.Builder()
        if (q in 1..4) vb.setBitrate(qualityMbps[q] * 1_000_000)
        if (turbo) {
            // ask the hardware encoder to run as fast as it can (not real-time). Done by reflection so an API difference can never break the build.
            try {
                vb.javaClass.getMethod("setEncoderPerformanceParameters", Int::class.javaPrimitiveType, Int::class.javaPrimitiveType)
                    .invoke(vb, Short.MAX_VALUE.toInt(), 1)
            } catch (_: Throwable) {}
        }
        b.setEncoderFactory(
            DefaultEncoderFactory.Builder(ctx).setRequestedVideoEncoderSettings(vb.build()).build()
        )
    }
    return b
}

/** गड़बड़ी की पूरी वजह की लड़ी (cause chain) */
fun causeChain(e: Throwable): String {
    val sb = StringBuilder()
    var c: Throwable? = e
    var n = 0
    while (c != null && n < 6) {
        sb.append(c.javaClass.simpleName).append(": ").append((c.message ?: "").take(220)).append("\n")
        c = c.cause
        n++
    }
    return sb.toString()
}

/** बनी हुई video को सीधे player (Gallery / Photos) में चलाता है */
fun playLast(ctx: Context): Boolean {
    val u = lastSavedUri ?: return openFolder(ctx)
    return try {
        val i = Intent(Intent.ACTION_VIEW)
        i.setDataAndType(u, "video/mp4")
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        ctx.startActivity(i)
        true
    } catch (e: Exception) { openFolder(ctx) }
}

/** Movies/CutKaro फोल्डर को Files app में खोलता है */
fun openFolder(ctx: Context): Boolean {
    try {
        val i = Intent(Intent.ACTION_VIEW)
        i.setDataAndType(Uri.parse("content://com.android.externalstorage.documents/document/primary%3AMovies%2FCutKaro"), "vnd.android.document/directory")
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        ctx.startActivity(i)
        return true
    } catch (e: Exception) { }
    return try {
        val i = Intent(android.app.DownloadManager.ACTION_VIEW_DOWNLOADS)
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        ctx.startActivity(i)
        true
    } catch (e: Exception) { false }
}

fun shareLast(ctx: Context): Boolean {
    val u = lastSavedUri ?: return false
    return try {
        val i = Intent(Intent.ACTION_SEND)
        i.type = "video/mp4"
        i.putExtra(Intent.EXTRA_STREAM, u)
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        val ch = Intent.createChooser(i, "Share video")
        ch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        ctx.startActivity(ch)
        true
    } catch (e: Exception) { false }
}

@Composable
fun ExportExtras(q: Int, onQ: (Int) -> Unit, ctx: Context, canShare: Boolean, onNoShare: () -> Unit) {
    Spacer(Modifier.height(6.dp))
    Text("🎚 Quality (bigger number = bigger file, clearer picture)", fontSize = 12.sp)
    ChipRow(qualityNames, q, onQ)
    Spacer(Modifier.height(6.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = { if (!playLast(ctx)) onNoShare() }, enabled = canShare) { Text("▶ Play last video", fontSize = 12.sp) }
        OutlinedButton(onClick = { openFolder(ctx) }) { Text("📁 Open folder", fontSize = 12.sp) }
    }
    var turbo by remember { mutableStateOf(ctx.getSharedPreferences("cutkaro", Context.MODE_PRIVATE).getBoolean("turbo", true)) }
    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        Switch(checked = turbo, onCheckedChange = { turbo = it; ctx.getSharedPreferences("cutkaro", Context.MODE_PRIVATE).edit().putBoolean("turbo", it).apply() })
        Spacer(Modifier.width(8.dp))
        Text(if (turbo) "⚡ Turbo encoder: ON (faster export)" else "⚡ Turbo encoder: off", fontSize = 12.sp)
    }
    Text("If an export ever fails or looks wrong, switch Turbo off and try again.", fontSize = 11.sp)
    var instant by remember { mutableStateOf(ctx.getSharedPreferences("cutkaro", Context.MODE_PRIVATE).getBoolean("instant", true)) }
    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        Switch(checked = instant, onCheckedChange = { instant = it; ctx.getSharedPreferences("cutkaro", Context.MODE_PRIVATE).edit().putBoolean("instant", it).apply() })
        Spacer(Modifier.width(8.dp))
        Text(if (instant) "🚀 Instant export: ON" else "🚀 Instant export: off", fontSize = 12.sp)
    }
    Text("When you only join whole clips (no effects, text, music, speed, zoom or quality change) and all clips have the same size, the video is joined in seconds without re-encoding. Otherwise the normal export runs.", fontSize = 11.sp)
    OutlinedButton(onClick = { if (!shareLast(ctx)) onNoShare() }, enabled = canShare) { Text("📤 Share the last video (WhatsApp / YouTube…)", fontSize = 12.sp) }
}
