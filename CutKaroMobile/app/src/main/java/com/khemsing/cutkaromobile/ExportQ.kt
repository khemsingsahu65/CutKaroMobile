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
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings

val qualityNames = listOf("अपने आप", "कम (छोटी फ़ाइल)", "मध्यम", "उच्च", "सबसे बढ़िया")
val qualityMbps = intArrayOf(0, 4, 8, 16, 30)

/** आख़िरी बार सेव हुई video का पता (share के लिए) */
var lastSavedUri: Uri? = null

@androidx.annotation.OptIn(UnstableApi::class)
fun transformerBuilder(ctx: Context, q: Int): Transformer.Builder {
    val b = Transformer.Builder(ctx)
    if (q in 1..4) {
        b.setEncoderFactory(
            DefaultEncoderFactory.Builder(ctx)
                .setRequestedVideoEncoderSettings(VideoEncoderSettings.Builder().setBitrate(qualityMbps[q] * 1_000_000).build())
                .build()
        )
    }
    return b
}

fun shareLast(ctx: Context): Boolean {
    val u = lastSavedUri ?: return false
    return try {
        val i = Intent(Intent.ACTION_SEND)
        i.type = "video/mp4"
        i.putExtra(Intent.EXTRA_STREAM, u)
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        val ch = Intent.createChooser(i, "Video share करो")
        ch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        ctx.startActivity(ch)
        true
    } catch (e: Exception) { false }
}

@Composable
fun ExportExtras(q: Int, onQ: (Int) -> Unit, ctx: Context, canShare: Boolean, onNoShare: () -> Unit) {
    Spacer(Modifier.height(6.dp))
    Text("🎚 Quality (बड़ा नंबर = बड़ी फ़ाइल, साफ़ तस्वीर)", fontSize = 12.sp)
    ChipRow(qualityNames, q, onQ)
    Spacer(Modifier.height(6.dp))
    OutlinedButton(onClick = { if (!shareLast(ctx)) onNoShare() }, enabled = canShare) { Text("📤 आख़िरी video share करो (WhatsApp / YouTube…)", fontSize = 12.sp) }
}
