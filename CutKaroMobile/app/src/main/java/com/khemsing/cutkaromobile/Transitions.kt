package com.khemsing.cutkaromobile

import android.graphics.Bitmap
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.util.Size
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BitmapOverlay
import androidx.media3.effect.OverlaySettings

val transNames = listOf("None", "⚫ Black dip (short)", "⚫ Black dip (long)", "⚪ White flash (fast)", "⚪ White flash (slow)")
val transHalfMs = longArrayOf(0L, 250L, 600L, 150L, 450L)
val transColors = intArrayOf(0, 0xFF000000.toInt(), 0xFF000000.toInt(), 0xFFFFFFFF.toInt(), 0xFFFFFFFF.toInt())

/** clips के जोड़ (cut points) का समय, ms में */
fun clipBoundaries(clips: List<Clip>): List<Long> {
    val r = mutableListOf<Long>()
    var acc = 0L
    for (i in 0 until clips.size - 1) { acc += lenOf(clips[i]); r.add(acc) }
    return r
}

/** पलक झपकने जैसा बदलाव: हर जोड़ पर परदा धीरे से गहरा होकर वापस साफ़ हो जाता है */
fun transAlpha(ms: Long, bounds: List<Long>, half: Long): Float {
    if (half <= 0L) return 0f
    var a = 0f
    for (t in bounds) {
        val d = kotlin.math.abs(ms - t)
        if (d < half) a = maxOf(a, 1f - d.toFloat() / half)
    }
    return a
}

@androidx.annotation.OptIn(UnstableApi::class)
class TransOverlay(private val bounds: List<Long>, private val half: Long, private val color: Int) : BitmapOverlay() {
    private var w = 1280
    private var h = 720
    private var bmp: Bitmap? = null

    override fun configure(videoSize: Size) {
        w = videoSize.width.coerceAtLeast(2)
        h = videoSize.height.coerceAtLeast(2)
        bmp = null
    }

    override fun getBitmap(presentationTimeUs: Long): Bitmap {
        var b = bmp
        if (b == null) {
            b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            b.eraseColor(color)
            bmp = b
        }
        return b!!
    }

    override fun getOverlaySettings(presentationTimeUs: Long): OverlaySettings =
        OverlaySettings.Builder().setAlphaScale(transAlpha(presentationTimeUs / 1000, bounds, half).coerceIn(0f, 1f)).build()
}

@Composable
fun TransPanel(sel: Int, clipCount: Int, onSel: (Int) -> Unit) {
    Text("🎞 Transition (where two clips join)", style = MaterialTheme.typography.titleSmall)
    Text("Where one clip ends and the next begins there is no sudden jump — the screen slowly darkens and clears again. Shown in the preview and in the export.", fontSize = 11.sp)
    Spacer(Modifier.height(6.dp))
    ChipRow(transNames, sel, onSel)
    if (clipCount < 2) Text("Note: a transition needs at least 2 clips.", fontSize = 11.sp)
}
