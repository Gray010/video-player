package com.gray.player.browse

import android.os.Environment
import android.os.StatFs
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gray.player.Aether

/** Screen header from the design: gradient badge, title, storage pill. */
@Composable
fun ScreenHeader(title: String, icon: ImageVector, modifier: Modifier = Modifier, onBack: (() -> Unit)? = null) {
    Row(modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, top = 8.dp, bottom = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        if (onBack != null) {
            IconButton(onClick = onBack, modifier = Modifier.size(30.dp)) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Aether.Text)
            }
        } else {
            val shape = RoundedCornerShape(10.dp)
            Box(
                Modifier.size(30.dp).clip(shape)
                    .background(Brush.linearGradient(listOf(Aether.Indigo.copy(alpha = 0.24f), Aether.Cyan.copy(alpha = 0.24f))))
                    .border(1.dp, Aether.Indigo.copy(alpha = 0.42f), shape),
                contentAlignment = Alignment.Center,
            ) { Icon(icon, null, tint = Aether.Indigo, modifier = Modifier.size(17.dp)) }
        }
        Spacer(Modifier.width(10.dp))
        Text(
            title, color = Aether.Text, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.4).sp,
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
        )
        StoragePill()
    }
}

@Composable
fun StoragePill() {
    val text = remember {
        runCatching {
            val stat = StatFs(Environment.getExternalStorageDirectory().path)
            val gb = 1_000_000_000.0
            val total = stat.totalBytes / gb
            val used = (stat.totalBytes - stat.availableBytes) / gb
            "${used.toInt()} / ${total.toInt()} GB"
        }.getOrNull()
    } ?: return
    Row(
        Modifier.clip(RoundedCornerShape(50)).background(Aether.Pill).border(1.dp, Aether.Border, RoundedCornerShape(50))
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(6.dp).clip(CircleShape).background(Aether.Cyan))
        Spacer(Modifier.width(7.dp))
        Text(text, color = Aether.Sub, fontSize = 11.sp, fontWeight = FontWeight.Medium)
    }
}
