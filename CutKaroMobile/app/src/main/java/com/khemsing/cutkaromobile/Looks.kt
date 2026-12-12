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
    "सामान्य", "चमकीला", "कॉन्ट्रास्ट", "गर्म रंग", "ब्लैक-व्हाइट",
    "ठंडा", "विंटेज", "सिनेमैटिक", "वाइब्रेंट", "फीका (Faded)", "ड्रामा", "सेपिया", "नियॉन"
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
    Text("🎨 रंग / Look — preview में तुरंत दिखता है", style = MaterialTheme.typography.titleSmall)
    Spacer(Modifier.height(6.dp))
    ChipRow(looks13, sel, onSel)
    if (sel != 0) {
        Spacer(Modifier.height(6.dp))
        Text("ताकत: ${(k * 100).toInt()}%", fontSize = 12.sp)
        Slider(value = k, valueRange = 0.1f..1f, onValueChange = onK)
    }
}
