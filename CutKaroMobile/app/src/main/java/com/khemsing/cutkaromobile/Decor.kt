package com.khemsing.cutkaromobile

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size as CSize
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.util.Size
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BitmapOverlay

val decoLetterNames = listOf("Off", "Thin bars", "Cinema 2.39:1")
val decoVigNames = listOf("Off", "Light", "Strong")
val decoBorderNames = listOf("Off", "⚪ White", "⚫ Black", "🟡 Golden")
private val decoVigAlpha = floatArrayOf(0f, 0.5f, 0.85f)
private val decoBorderColor = intArrayOf(0, 0xFFFFFFFF.toInt(), 0xFF000000.toInt(), 0xFFFFC107.toInt())

/** काली पट्टी की मोटाई (हर तरफ़, ऊँचाई का हिस्सा) */
fun decoBarFrac(letter: Int, aspect: Float): Float {
    if (letter == 0) return 0f
    val target = if (letter == 1) 2.0f else 2.39f
    return ((1f - aspect / target) / 2f).coerceIn(0f, 0.2f)
}

@androidx.annotation.OptIn(UnstableApi::class)
class DecoOverlay(private val letter: Int, private val vig: Int, private val border: Int) : BitmapOverlay() {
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
            val cv = Canvas(b)
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            if (vig > 0) {
                val r = Math.hypot(w.toDouble(), h.toDouble()).toFloat() / 2f
                val a = (decoVigAlpha[vig] * 255).toInt()
                p.shader = RadialGradient(
                    w / 2f, h / 2f, r,
                    intArrayOf(0x00000000, 0x00000000, (a shl 24)), floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP
                )
                cv.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
                p.shader = null
            }
            val bf = decoBarFrac(letter, w.toFloat() / h)
            if (bf > 0f) {
                p.color = 0xFF000000.toInt()
                cv.drawRect(0f, 0f, w.toFloat(), h * bf, p)
                cv.drawRect(0f, h * (1f - bf), w.toFloat(), h.toFloat(), p)
            }
            if (border > 0) {
                val t = minOf(w, h) * 0.025f
                p.color = decoBorderColor[border]
                cv.drawRect(0f, 0f, w.toFloat(), t, p)
                cv.drawRect(0f, h - t, w.toFloat(), h.toFloat(), p)
                cv.drawRect(0f, 0f, t, h.toFloat(), p)
                cv.drawRect(w - t, 0f, w.toFloat(), h.toFloat(), p)
            }
            bmp = b
        }
        return b!!
    }
}

/** preview में वही सजावट (export जैसी) */
@Composable
fun DecoPreview(letter: Int, vig: Int, border: Int, modifier: Modifier) {
    androidx.compose.foundation.Canvas(modifier) {
        val w = size.width
        val h = size.height
        if (vig > 0) {
            val r = Math.hypot(w.toDouble(), h.toDouble()).toFloat() / 2f
            drawRect(
                Brush.radialGradient(
                    colorStops = arrayOf(0f to Color.Transparent, 0.5f to Color.Transparent, 1f to Color.Black.copy(alpha = decoVigAlpha[vig])),
                    center = Offset(w / 2f, h / 2f), radius = r
                )
            )
        }
        val bf = decoBarFrac(letter, w / h)
        if (bf > 0f) {
            drawRect(Color.Black, Offset(0f, 0f), CSize(w, h * bf))
            drawRect(Color.Black, Offset(0f, h * (1f - bf)), CSize(w, h * bf))
        }
        if (border > 0) {
            val t = minOf(w, h) * 0.025f
            drawRect(Color(decoBorderColor[border]), Offset(t / 2, t / 2), CSize(w - t, h - t), style = Stroke(t))
        }
    }
}

@Composable
fun DecoPanel(letter: Int, vig: Int, border: Int, onLetter: (Int) -> Unit, onVig: (Int) -> Unit, onBorder: (Int) -> Unit) {
    Text("🎬 Cinema look / Border", style = MaterialTheme.typography.titleSmall)
    Text("Bars, dark edges (vignette) and a colored frame make the video look cinematic. Applied in both preview and export.", fontSize = 11.sp)
    Spacer(Modifier.height(6.dp))
    Text("🎞 Black bars top and bottom (letterbox)", fontSize = 12.sp)
    ChipRow(decoLetterNames, letter, onLetter)
    Spacer(Modifier.height(4.dp))
    Text("🌑 Dark edges (vignette)", fontSize = 12.sp)
    ChipRow(decoVigNames, vig, onVig)
    Spacer(Modifier.height(4.dp))
    Text("🖼 Border (frame)", fontSize = 12.sp)
    ChipRow(decoBorderNames, border, onBorder)
}
