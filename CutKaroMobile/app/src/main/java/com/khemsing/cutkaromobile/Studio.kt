package com.khemsing.cutkaromobile

import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.media.audiofx.PresetReverb
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * MASTER SOUND: one sound setting for the WHOLE video (any number of clips: 10, 100, 200).
 * It is applied once to the final mixed sound, so it costs almost no extra export time.
 */
data class StudioCfg(
    val bassDb: Float = 0f,      // 0..12  deep bass
    val trebleDb: Float = 0f,    // 0..10  bright / crisp
    val clarityDb: Float = 0f,   // 0..8   voice clarity (presence)
    val echo: Float = 0f,        // 0..1   echo / room
    val loud: Boolean = false    // loud and even (compressor + limiter)
) {
    val on: Boolean get() = bassDb > 0.05f || trebleDb > 0.05f || clarityDb > 0.05f || echo > 0.02f || loud
}

val studioPresetNames = listOf("Off", "🎙 Studio Voice", "🔊 Deep Bass", "🎬 Cinema", "📻 Podcast", "✨ Bright & Loud")
val studioPresets = listOf(
    StudioCfg(),
    StudioCfg(bassDb = 3f, trebleDb = 2f, clarityDb = 5f, echo = 0.08f, loud = true),
    StudioCfg(bassDb = 10f, trebleDb = 1f, clarityDb = 0f, echo = 0f, loud = true),
    StudioCfg(bassDb = 6f, trebleDb = 4f, clarityDb = 1f, echo = 0.30f, loud = true),
    StudioCfg(bassDb = 2f, trebleDb = 0f, clarityDb = 6f, echo = 0f, loud = true),
    StudioCfg(bassDb = 4f, trebleDb = 7f, clarityDb = 3f, echo = 0.05f, loud = true)
)

fun studioToJson(c: StudioCfg): String = "${c.bassDb},${c.trebleDb},${c.clarityDb},${c.echo},${if (c.loud) 1 else 0}"
fun studioFromJson(s: String?): StudioCfg {
    val p = s?.split(",") ?: return StudioCfg()
    if (p.size < 5) return StudioCfg()
    return try { StudioCfg(p[0].toFloat(), p[1].toFloat(), p[2].toFloat(), p[3].toFloat(), p[4] == "1") } catch (e: Throwable) { StudioCfg() }
}

private class Biquad(private val kind: Int, f0: Double, gainDb: Double, q: Double, sr: Double) {
    private var b0 = 1.0; private var b1 = 0.0; private var b2 = 0.0; private var a1 = 0.0; private var a2 = 0.0
    private var z1 = 0.0; private var z2 = 0.0
    init {
        val a = 10.0.pow(gainDb / 40.0)
        val w = 2 * PI * f0 / sr
        val cw = cos(w); val sw = sin(w)
        val al = sw / (2 * q)
        var nb0: Double; var nb1: Double; var nb2: Double; var na0: Double; var na1: Double; var na2: Double
        when (kind) {
            0 -> { // low shelf
                val s = 2 * sqrt(a) * al
                nb0 = a * ((a + 1) - (a - 1) * cw + s); nb1 = 2 * a * ((a - 1) - (a + 1) * cw); nb2 = a * ((a + 1) - (a - 1) * cw - s)
                na0 = (a + 1) + (a - 1) * cw + s; na1 = -2 * ((a - 1) + (a + 1) * cw); na2 = (a + 1) + (a - 1) * cw - s
            }
            1 -> { // high shelf
                val s = 2 * sqrt(a) * al
                nb0 = a * ((a + 1) + (a - 1) * cw + s); nb1 = -2 * a * ((a - 1) + (a + 1) * cw); nb2 = a * ((a + 1) + (a - 1) * cw - s)
                na0 = (a + 1) - (a - 1) * cw + s; na1 = 2 * ((a - 1) - (a + 1) * cw); na2 = (a + 1) - (a - 1) * cw - s
            }
            else -> { // peaking
                nb0 = 1 + al * a; nb1 = -2 * cw; nb2 = 1 - al * a
                na0 = 1 + al / a; na1 = -2 * cw; na2 = 1 - al / a
            }
        }
        b0 = nb0 / na0; b1 = nb1 / na0; b2 = nb2 / na0; a1 = na1 / na0; a2 = na2 / na0
    }
    fun p(x: Double): Double {
        val y = b0 * x + z1
        z1 = b1 * x - a1 * y + z2
        z2 = b2 * x - a2 * y
        return y
    }
}

/** Works on 16-bit sound. Bass / treble / clarity (EQ), echo, then compressor + safe limiter. */
@androidx.annotation.OptIn(UnstableApi::class)
class StudioAudioProcessor(private val cfg: StudioCfg) : BaseAudioProcessor() {
    private var ch = 2
    private var sr = 44100
    private var eq: Array<Array<Biquad>> = emptyArray()
    private var d1: Array<FloatArray> = emptyArray()
    private var d2: Array<FloatArray> = emptyArray()
    private var p1 = 0
    private var p2 = 0
    private var env = 0f

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) throw AudioProcessor.UnhandledAudioFormatException(inputAudioFormat)
        ch = inputAudioFormat.channelCount.coerceAtLeast(1)
        sr = inputAudioFormat.sampleRate
        build()
        return inputAudioFormat
    }

    private fun build() {
        val s = sr.toDouble()
        eq = Array(ch) {
            val l = ArrayList<Biquad>()
            if (cfg.bassDb > 0.05f) l.add(Biquad(0, 110.0, cfg.bassDb.toDouble(), 0.9, s))
            if (cfg.clarityDb > 0.05f) l.add(Biquad(2, 3200.0, cfg.clarityDb.toDouble(), 0.9, s))
            if (cfg.trebleDb > 0.05f) l.add(Biquad(1, 8000.0, cfg.trebleDb.toDouble(), 0.8, s))
            l.toTypedArray()
        }
        val n1 = (sr * 0.083).toInt().coerceAtLeast(8)
        val n2 = (sr * 0.137).toInt().coerceAtLeast(8)
        d1 = Array(ch) { FloatArray(n1) }
        d2 = Array(ch) { FloatArray(n2) }
        p1 = 0; p2 = 0; env = 0f
    }

    override fun onFlush() { if (ch > 0 && sr > 0) build() }
    override fun onReset() { eq = emptyArray(); d1 = emptyArray(); d2 = emptyArray() }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val size = inputBuffer.remaining()
        if (size == 0) return
        val out = replaceOutputBuffer(size)
        val frames = size / (2 * ch)
        val tmp = DoubleArray(ch)
        val mix = (cfg.echo * 0.55f)
        val fb = 0.38f
        val atk = (1.0 - Math.exp(-1.0 / (0.010 * sr))).toFloat()
        val rel = (1.0 - Math.exp(-1.0 / (0.180 * sr))).toFloat()
        val thr = 0.125f          // about -18 dB
        val ratio = 3f
        val makeup = 1.9f         // about +5.5 dB
        for (f in 0 until frames) {
            var peak = 0f
            for (c in 0 until ch) {
                var x = inputBuffer.short / 32768.0
                for (b in eq[c]) x = b.p(x)
                var y = x.toFloat()
                if (mix > 0.01f) {
                    val a1 = d1[c][p1]; val a2 = d2[c][p2]
                    d1[c][p1] = y + a1 * fb
                    d2[c][p2] = y + a2 * fb
                    y += (a1 + a2) * mix
                }
                tmp[c] = y.toDouble()
                val ay = abs(y)
                if (ay > peak) peak = ay
            }
            if (mix > 0.01f) { p1++; if (p1 >= d1[0].size) p1 = 0; p2++; if (p2 >= d2[0].size) p2 = 0 }
            var gain = 1f
            if (cfg.loud) {
                env += (if (peak > env) atk else rel) * (peak - env)
                if (env > thr) gain = (thr + (env - thr) / ratio) / env
                gain *= makeup
            }
            for (c in 0 until ch) {
                var v = (tmp[c] * gain).toFloat()
                // soft limiter: never harsh clipping
                if (v > 0.9f) v = 0.9f + 0.1f * kotlin.math.tanh((v - 0.9f) / 0.1f)
                else if (v < -0.9f) v = -0.9f + 0.1f * kotlin.math.tanh((v + 0.9f) / 0.1f)
                out.putShort((v.coerceIn(-1f, 1f) * 32767f).toInt().toShort())
            }
        }
        // any half frame left over is dropped (never happens with whole frames)
        inputBuffer.position(inputBuffer.limit())
        out.flip()
    }
}

/** Live preview with Android's own sound effects. Export uses StudioAudioProcessor (similar sound). */
class StudioPreview {
    private var bb: BassBoost? = null
    private var eqz: Equalizer? = null
    private var le: LoudnessEnhancer? = null
    private var rv: PresetReverb? = null
    private var sid = 0
    private var cfg = StudioCfg()

    fun attach(sessionId: Int) {
        if (sessionId == sid || sessionId <= 0) return
        release()
        sid = sessionId
        try { bb = BassBoost(0, sid) } catch (e: Throwable) {}
        try { eqz = Equalizer(0, sid) } catch (e: Throwable) {}
        try { le = LoudnessEnhancer(sid) } catch (e: Throwable) {}
        try { rv = PresetReverb(0, sid) } catch (e: Throwable) {}
        apply(cfg)
    }

    fun apply(c: StudioCfg) {
        cfg = c
        try { bb?.let { it.setStrength((c.bassDb / 12f * 1000f).toInt().coerceIn(0, 1000).toShort()); it.enabled = c.bassDb > 0.05f } } catch (e: Throwable) {}
        try {
            eqz?.let { e ->
                val r = e.bandLevelRange
                val lo = r[0].toInt(); val hi = r[1].toInt()
                for (b in 0 until e.numberOfBands) {
                    val f = e.getCenterFreq(b.toShort()) / 1000   // Hz
                    var db = 0f
                    if (f in 2000..5000) db += c.clarityDb
                    if (f > 6000) db += c.trebleDb
                    e.setBandLevel(b.toShort(), (db * 100f).toInt().coerceIn(lo, hi).toShort())
                }
                e.enabled = c.clarityDb > 0.05f || c.trebleDb > 0.05f
            }
        } catch (e: Throwable) {}
        try { le?.let { it.setTargetGain(if (c.loud) 700 else 0); it.enabled = c.loud } } catch (e: Throwable) {}
        try {
            rv?.let {
                it.preset = if (c.echo > 0.6f) PresetReverb.PRESET_LARGEHALL else if (c.echo > 0.25f) PresetReverb.PRESET_MEDIUMROOM else PresetReverb.PRESET_SMALLROOM
                it.enabled = c.echo > 0.05f
            }
        } catch (e: Throwable) {}
    }

    fun release() {
        try { bb?.release() } catch (e: Throwable) {}
        try { eqz?.release() } catch (e: Throwable) {}
        try { le?.release() } catch (e: Throwable) {}
        try { rv?.release() } catch (e: Throwable) {}
        bb = null; eqz = null; le = null; rv = null; sid = 0
    }
}

@Composable
fun StudioPanel(cfg: StudioCfg, onChange: (StudioCfg) -> Unit) {
    Text("🎚 Master Sound (whole video)", style = MaterialTheme.typography.titleSmall)
    Text("One sound setting for ALL clips together — 10, 100 or 200 clips, same. It is applied once when you export, so it adds almost no time. In the preview you can already hear most of it.", fontSize = 11.sp)
    Spacer(Modifier.height(6.dp))
    Text("Quick styles", fontSize = 12.sp)
    ChipRow(studioPresetNames, -1) { onChange(studioPresets[it]) }
    Spacer(Modifier.height(6.dp))
    Text("🔊 Bass (deep sound): ${cfg.bassDb.toInt()} dB", fontSize = 12.sp)
    Slider(value = cfg.bassDb, onValueChange = { onChange(cfg.copy(bassDb = it)) }, valueRange = 0f..12f)
    Text("✨ Treble (crisp, bright): ${cfg.trebleDb.toInt()} dB", fontSize = 12.sp)
    Slider(value = cfg.trebleDb, onValueChange = { onChange(cfg.copy(trebleDb = it)) }, valueRange = 0f..10f)
    Text("🎙 Voice clarity (speech clearer): ${cfg.clarityDb.toInt()} dB", fontSize = 12.sp)
    Slider(value = cfg.clarityDb, onValueChange = { onChange(cfg.copy(clarityDb = it)) }, valueRange = 0f..8f)
    Text("🏛 Echo / hall: ${(cfg.echo * 100).toInt()}%", fontSize = 12.sp)
    Slider(value = cfg.echo, onValueChange = { onChange(cfg.copy(echo = it)) }, valueRange = 0f..1f)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Switch(checked = cfg.loud, onCheckedChange = { onChange(cfg.copy(loud = it)) })
        Spacer(Modifier.width(8.dp))
        Text("📢 Loud and even (quiet parts louder, loud parts never crack)", fontSize = 12.sp)
    }
    Spacer(Modifier.height(4.dp))
    Text(if (cfg.on) "Master Sound is ON — it will be in the exported video." else "Master Sound is OFF.", fontSize = 11.sp)
    Text("Tip: with Master Sound ON, the fast 🚀 Instant export is skipped (the sound must be processed), but a normal export is still quick.", fontSize = 11.sp)
}
