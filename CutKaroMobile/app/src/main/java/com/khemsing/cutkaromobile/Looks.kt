package com.khemsing.cutkaromobile

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Effect
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.Brightness
import androidx.media3.effect.Contrast
import androidx.media3.effect.HslAdjustment
import androidx.media3.effect.RgbAdjustment
import androidx.media3.effect.RgbFilter

val looks13 = listOf(
    "Normal", "Bright", "Contrast", "Warm", "Black & White",
    "Cool", "Vintage", "Cinematic", "Vibrant", "Faded", "Drama", "Sepia", "Neon"
)

/** k: 0..1 — फ़िल्टर की ताकत। preview और export दोनों में यही इस्तेमाल होता है */
@androidx.annotation.OptIn(UnstableApi::class)
fun lookEffects(sel: Int, k: Float): List<Effect> {
    fun rgb(r: Float, g: Float, b: Float): Effect =
        RgbAdjustment.Builder()
            .setRedScale(1f + (r - 1f) * k).setGreenScale(1f + (g - 1f) * k).setBlueScale(1f + (b - 1f) * k).build()
    fun sat(v: Float): Effect = HslAdjustment.Builder().adjustSaturation(v * k).build()
    return when (sel) {
        1 -> listOf(Brightness(0.12f * k))
        2 -> listOf(Contrast(0.25f * k))
        3 -> listOf(rgb(1.12f, 1.0f, 0.9f))
        4 -> listOf(RgbFilter.createGrayscaleFilter())
        5 -> listOf(rgb(0.9f, 1.0f, 1.12f))
        6 -> listOf(rgb(1.1f, 1.0f, 0.8f), Contrast(-0.1f * k), sat(-30f))
        7 -> listOf(Contrast(0.2f * k), rgb(1.05f, 1.0f, 1.1f), sat(-15f))
        8 -> listOf(sat(45f), Contrast(0.1f * k))
        9 -> listOf(Contrast(-0.2f * k), Brightness(0.08f * k), sat(-20f))
        10 -> listOf(Contrast(0.4f * k), sat(20f), Brightness(-0.05f * k))
        11 -> listOf(RgbFilter.createGrayscaleFilter(), rgb(1.2f, 1.0f, 0.75f))
        12 -> listOf(sat(70f), Contrast(0.2f * k))
        else -> emptyList()
    }
}

@Composable
fun LookPanel(sel: Int, k: Float, onSel: (Int) -> Unit, onK: (Float) -> Unit) {
    Text("🎨 Color / Look — shows instantly in the preview", style = MaterialTheme.typography.titleSmall)
    Spacer(Modifier.height(6.dp))
    ChipRow(looks13, sel, onSel)
    if (sel != 0) {
        Spacer(Modifier.height(6.dp))
        Text("Strength: ${(k * 100).toInt()}%", fontSize = 12.sp)
        Slider(value = k, valueRange = 0.1f..1f, onValueChange = onK)
    }
}

/** Preview-only: the same looks as lookEffects(), drawn as a colour matrix on the preview surface. Export still uses lookEffects(). */
fun lookColorMatrix(sel: Int, k: Float): android.graphics.ColorMatrix? {
    if (sel <= 0) return null
    val m = android.graphics.ColorMatrix()
    fun scale(r: Float, g: Float, b: Float) {
        val s = android.graphics.ColorMatrix(); s.setScale(1f + (r - 1f) * k, 1f + (g - 1f) * k, 1f + (b - 1f) * k, 1f); m.postConcat(s)
    }
    fun sat(f: Float) { val s = android.graphics.ColorMatrix(); s.setSaturation(f); m.postConcat(s) }
    fun contrast(c: Float) {
        val sc = 1f + c; val t = 128f * (1f - sc)
        m.postConcat(android.graphics.ColorMatrix(floatArrayOf(sc, 0f, 0f, 0f, t, 0f, sc, 0f, 0f, t, 0f, 0f, sc, 0f, t, 0f, 0f, 0f, 1f, 0f)))
    }
    fun bright(b: Float) {
        val t = b * 255f
        m.postConcat(android.graphics.ColorMatrix(floatArrayOf(1f, 0f, 0f, 0f, t, 0f, 1f, 0f, 0f, t, 0f, 0f, 1f, 0f, t, 0f, 0f, 0f, 1f, 0f)))
    }
    when (sel) {
        1 -> bright(0.12f * k)
        2 -> contrast(0.25f * k)
        3 -> scale(1.12f, 1.0f, 0.9f)
        4 -> sat(0f)
        5 -> scale(0.9f, 1.0f, 1.12f)
        6 -> { scale(1.1f, 1.0f, 0.8f); contrast(-0.1f * k); sat(1f - 0.3f * k) }
        7 -> { contrast(0.2f * k); scale(1.05f, 1.0f, 1.1f); sat(1f - 0.15f * k) }
        8 -> { sat(1f + 0.45f * k); contrast(0.1f * k) }
        9 -> { contrast(-0.2f * k); bright(0.08f * k); sat(1f - 0.2f * k) }
        10 -> { contrast(0.4f * k); sat(1f + 0.2f * k); bright(-0.05f * k) }
        11 -> { sat(0f); scale(1.2f, 1.0f, 0.75f) }
        12 -> { sat(1f + 0.7f * k); contrast(0.2f * k) }
        else -> return null
    }
    return m
}
