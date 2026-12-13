package com.khemsing.cutkaromobile

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.opengl.GLES20
import android.opengl.GLUtils
import androidx.compose.ui.geometry.Size as CSize
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.media3.common.VideoFrameProcessingException
import androidx.media3.common.util.GlProgram
import androidx.media3.common.util.GlUtil
import androidx.media3.common.util.Size
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BaseGlShaderProgram
import androidx.media3.effect.GlEffect
import androidx.media3.effect.GlShaderProgram

/** photo / sticker / logo को आकार में काटता है (बाहर का हिस्सा पारदर्शी)। आकार पूरी तस्वीर में फैलता है */
fun maskedBmp(src: Bitmap, shape: Int): Bitmap {
    if (shape <= 0) return src
    val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
    val cv = Canvas(out)
    val pt = Paint(Paint.ANTI_ALIAS_FLAG)
    cv.drawPath(maskPath(shape, src.width.toFloat(), src.height.toFloat(), 1f, ""), pt)
    pt.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
    cv.drawBitmap(src, 0f, 0f, pt)
    return out
}

/** आकार का alpha-mask bitmap (अंदर सफ़ेद, बाहर पारदर्शी) */
fun shapeAlphaBitmap(w: Int, h: Int, shape: Int): Bitmap {
    val b = Bitmap.createBitmap(w.coerceAtLeast(2), h.coerceAtLeast(2), Bitmap.Config.ARGB_8888)
    val pt = Paint(Paint.ANTI_ALIAS_FLAG)
    pt.color = 0xFFFFFFFF.toInt()
    Canvas(b).drawPath(maskPath(shape, b.width.toFloat(), b.height.toFloat(), 1f, ""), pt)
    return b
}

/** Compose में किसी view / video को इसी आकार में काटने के लिए */
class MaskShape(private val shape: Int) : Shape {
    override fun createOutline(size: CSize, layoutDirection: LayoutDirection, density: Density): Outline =
        Outline.Generic(maskPath(shape, size.width, size.height, 1f, "").asComposePath())
}

private const val SM_VS = """
attribute vec4 aFramePosition;
varying vec2 vTexSamplingCoord;
void main() {
  gl_Position = aFramePosition;
  vTexSamplingCoord = aFramePosition.xy * 0.5 + 0.5;
}
"""

private const val SM_FS = """
precision mediump float;
uniform sampler2D uTexSampler;
uniform sampler2D uMask;
varying vec2 vTexSamplingCoord;
void main() {
  vec4 c = texture2D(uTexSampler, vTexSamplingCoord);
  float a = texture2D(uMask, vec2(vTexSamplingCoord.x, 1.0 - vTexSamplingCoord.y)).a;
  gl_FragColor = vec4(c.rgb * a, c.a * a);
}
"""

@androidx.annotation.OptIn(UnstableApi::class)
class ShapeMaskEffect(private val mask: Bitmap) : GlEffect {
    override fun toGlShaderProgram(context: Context, useHdr: Boolean): GlShaderProgram = ShapeMaskShader(useHdr, mask)
}

@androidx.annotation.OptIn(UnstableApi::class)
class ShapeMaskShader(useHdr: Boolean, mask: Bitmap) : BaseGlShaderProgram(useHdr, 1) {
    private val prog: GlProgram = try {
        GlProgram(SM_VS, SM_FS)
    } catch (e: Exception) {
        throw VideoFrameProcessingException(e)
    }
    private var maskTex = 0

    init {
        try {
            prog.setBufferAttribute("aFramePosition", GlUtil.getNormalizedCoordinateBounds(), GlUtil.HOMOGENEOUS_COORDINATE_VECTOR_SIZE)
            val ids = IntArray(1)
            GLES20.glGenTextures(1, ids, 0)
            maskTex = ids[0]
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, maskTex)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
            GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, mask, 0)
        } catch (e: Exception) {
            throw VideoFrameProcessingException(e)
        }
    }

    override fun configure(inputWidth: Int, inputHeight: Int): Size = Size(inputWidth, inputHeight)

    override fun drawFrame(inputTexId: Int, presentationTimeUs: Long) {
        try {
            prog.use()
            prog.setSamplerTexIdUniform("uTexSampler", inputTexId, 0)
            prog.setSamplerTexIdUniform("uMask", maskTex, 1)
            prog.bindAttributesAndUniforms()
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        } catch (e: Exception) {
            throw VideoFrameProcessingException(e)
        }
    }

    override fun release() {
        super.release()
        try { prog.delete() } catch (_: Exception) {}
        try { GLES20.glDeleteTextures(1, intArrayOf(maskTex), 0) } catch (_: Exception) {}
    }
}
