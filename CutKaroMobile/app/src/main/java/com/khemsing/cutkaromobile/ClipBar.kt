package com.khemsing.cutkaromobile

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.background
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
private fun QBtn(label: String, red: Boolean = false, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = if (red) Color(0xFFC62828) else Color(0xFF263B52),
            contentColor = Color.White
        ),
        modifier = Modifier.height(34.dp)
    ) { Text(label, fontSize = 12.sp, maxLines = 1) }
}

/** clip पर टैप करते ही timeline के नीचे आने वाली झटपट बटन-पट्टी */
@Composable
fun ClipBar(
    c: Clip, number: Int, canSplit: Boolean, hasLeft: Boolean, hasRight: Boolean,
    onSplit: () -> Unit, onCutLeft: () -> Unit, onCutRight: () -> Unit, onDelete: () -> Unit, onCopy: () -> Unit,
    onChange: (Clip) -> Unit, onLeft: () -> Unit, onRight: () -> Unit, onMore: () -> Unit
) {
    Row(
        Modifier.fillMaxWidth().background(Color(0xFF14212F)).horizontalScroll(rememberScrollState()).padding(horizontal = 6.dp, vertical = 3.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically
    ) {
        Text("🎞 $number", fontSize = 12.sp, color = Color.White)
        QBtn("🗑 Delete", true) { onDelete() }
        QBtn("✂ Split here") { if (canSplit) onSplit() }
        QBtn("◀✂ Delete left", true) { onCutLeft() }
        QBtn("✂▶ Delete right", true) { onCutRight() }
        QBtn("⧉ Copy") { onCopy() }
        QBtn("🔍＋ Bigger") { onChange(c.copy(zoom = (c.zoom + 0.2f).coerceAtMost(3f))) }
        QBtn("🔍－ Smaller") { onChange(c.copy(zoom = (c.zoom - 0.2f).coerceAtLeast(1f))) }
        QBtn("⏩ Faster") { onChange(c.copy(speed = (c.speed + 0.25f).coerceAtMost(4f))) }
        QBtn("⏪ Slower") { onChange(c.copy(speed = (c.speed - 0.25f).coerceAtLeast(0.25f))) }
        QBtn(if (c.mute) "🔊 Sound" else "🔇 Mute") { onChange(c.copy(mute = !c.mute)) }
        QBtn("↻ Rotate") { onChange(c.copy(rot = (c.rot + 90) % 360)) }
        QBtn("⇋ Flip") { onChange(c.copy(flip = !c.flip)) }
        if (hasLeft) QBtn("◀ Move earlier") { onLeft() }
        if (hasRight) QBtn("Move later ▶") { onRight() }
        QBtn("⚙ More") { onMore() }
    }
}
