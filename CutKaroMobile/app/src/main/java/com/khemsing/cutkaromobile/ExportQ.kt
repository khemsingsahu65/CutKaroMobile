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
    if (q in 1..4) {
        b.setEncoderFactory(
            DefaultEncoderFactory.Builder(ctx)
                .setRequestedVideoEncoderSettings(VideoEncoderSettings.Builder().setBitrate(qualityMbps[q] * 1_000_000).build())
                .build()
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
    OutlinedButton(onClick = { if (!shareLast(ctx)) onNoShare() }, enabled = canShare) { Text("📤 Share the last video (WhatsApp / YouTube…)", fontSize = 12.sp) }
}
