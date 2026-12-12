package com.khemsing.cutkaromobile

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.io.File
import java.io.FileOutputStream

val emojiList = listOf(
    "😂", "🤣", "😍", "😎", "🥳", "😱", "😡", "😭", "🤩", "😴",
    "🔥", "💯", "❤️", "💔", "👍", "👎", "👏", "🙏", "💪", "🎉",
    "⭐", "✨", "💥", "💫", "⚡", "🌈", "☀️", "🌙", "🌸", "🍕",
    "🎵", "🎬", "📌", "❗", "❓", "✅", "❌", "🚩", "👑", "💎",
    "🕉️", "🚀", "😈", "👀", "🤔", "🥰", "😜", "🤯", "🙌", "🎁"
)

/** emoji को PNG फ़ोटो बनाता है (cache में), ताकि वह फोटो/लोगो की तरह लग सके */
fun emojiFile(ctx: Context, e: String): File {
    val key = e.codePoints().toArray().joinToString("_") { Integer.toHexString(it) }
    val f = File(ctx.cacheDir, "emoji_$key.png")
    if (!f.exists() || f.length() < 100) {
        val s = 384
        val bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
        val cv = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.textSize = 300f
        p.textAlign = Paint.Align.CENTER
        val fm = p.fontMetrics
        cv.drawText(e, s / 2f, s / 2f - (fm.ascent + fm.descent) / 2f, p)
        FileOutputStream(f).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bmp.recycle()
    }
    return f
}

@Composable
fun StickerPanel(ctx: Context, onPick: (File, String) -> Unit) {
    Text("😀 Stickers / Emoji", style = MaterialTheme.typography.titleSmall)
    Text("Tap an emoji and it is placed on the video for 3 seconds from the playhead (yellow line). Then drag it in the preview with your finger and pinch with two fingers to resize.", fontSize = 11.sp)
    Spacer(Modifier.height(6.dp))
    for (row in emojiList.chunked(6)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            for (e in row) {
                Box(Modifier.size(52.dp).clickable { onPick(emojiFile(ctx, e), e) }, contentAlignment = Alignment.Center) {
                    Text(e, fontSize = 30.sp)
                }
            }
        }
    }
}
