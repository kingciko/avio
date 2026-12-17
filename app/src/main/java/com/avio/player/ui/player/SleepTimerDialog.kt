package com.avio.player.ui.player

import com.avio.player.ui.frostedGlass
import com.avio.player.ui.tr
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.avio.player.playback.SleepTimer
import com.avio.player.ui.Az
import com.avio.player.ui.FocusRow

/** Sleep timer choice: each duration is picked directly (no cycling through). */
@Composable
fun SleepTimerDialog(onDismiss: () -> Unit) {
    val current = SleepTimer.chosen
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    com.avio.player.ui.AnimatedDialog(onDismissRequest = onDismiss) {
        com.avio.player.ui.DialogBlur()
        Column(
            Modifier.width(320.dp).frostedGlass().padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(tr("Schlaf-Timer"), color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            if (current > 0) Text(SleepTimer.label(), color = Az.Muted, fontSize = 12.sp)
            SleepTimer.options.forEach { minutes ->
                FocusRow(
                    modifier = if (minutes == current) Modifier.focusRequester(focus) else Modifier,
                    selected = minutes == current,
                    onClick = { SleepTimer.set(minutes); onDismiss() }
                ) {
                    Text(
                        (if (minutes == current) "✓ " else "") + if (minutes == 0) tr("Aus") else "$minutes Minuten",
                        color = Color.White, modifier = Modifier.padding(vertical = 2.dp)
                    )
                }
            }
        }
    }
}
