package com.avio.player.ui

import com.avio.player.ui.tr
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.avio.player.data.ParentalControl
import com.avio.player.data.PinPrompt

private const val PIN_LENGTH = 4

/**
 * Four-digit PIN entry for the remote: an on-screen number pad, number keys
 * on the remote work too. [onPin] returns true when the PIN is accepted.
 */
@Composable
fun PinDialog(title: String, message: String?, onDismiss: () -> Unit, onPin: (String) -> Boolean) {
    var pin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    val firstKey = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { firstKey.requestFocus() } }

    fun type(digit: String) {
        if (pin.length >= PIN_LENGTH) return
        error = null
        pin += digit
        if (pin.length == PIN_LENGTH) {
            if (!onPin(pin)) {
                error = tr("Falsche PIN")
                pin = ""
            }
        }
    }

    com.avio.player.ui.AnimatedDialog(onDismissRequest = onDismiss) {

        com.avio.player.ui.DialogBlur()
        Column(
            Modifier.width(340.dp).frostedGlass().padding(20.dp)
                .onPreviewKeyEvent { e ->
                    if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    val digit = when (e.key) {
                        Key.Zero, Key.NumPad0 -> "0"; Key.One, Key.NumPad1 -> "1"; Key.Two, Key.NumPad2 -> "2"
                        Key.Three, Key.NumPad3 -> "3"; Key.Four, Key.NumPad4 -> "4"; Key.Five, Key.NumPad5 -> "5"
                        Key.Six, Key.NumPad6 -> "6"; Key.Seven, Key.NumPad7 -> "7"; Key.Eight, Key.NumPad8 -> "8"
                        Key.Nine, Key.NumPad9 -> "9"; else -> null
                    }
                    if (digit != null) { type(digit); true } else false
                },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(tr(title), color = Az.Text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            message?.let { Text(tr(it), color = Az.Muted, fontSize = 13.sp) }
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.padding(vertical = 6.dp)) {
                repeat(PIN_LENGTH) { i ->
                    Box(
                        Modifier.size(14.dp).background(
                            if (i < pin.length) Az.Cyan else Color.White.copy(alpha = 0.18f), CircleShape
                        )
                    )
                }
            }
            error?.let { Text(it, color = Az.Error, fontSize = 13.sp) }
            listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9"), listOf("⌫", "0", "✕")).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    row.forEach { label ->
                        TvPill(
                            label,
                            modifier = Modifier.width(64.dp).then(if (label == "1") Modifier.focusRequester(firstKey) else Modifier)
                        ) {
                            when (label) {
                                "⌫" -> pin = pin.dropLast(1)
                                "✕" -> onDismiss()
                                else -> type(label)
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Shows the PIN question whenever something locked is about to play. */
@Composable
fun PinPromptHost() {
    val request = PinPrompt.request ?: return
    PinDialog(
        title = "Eltern-PIN",
        message = request.message,
        onDismiss = { PinPrompt.finish(false) },
        onPin = { pin -> ParentalControl.check(pin).also { ok -> if (ok) PinPrompt.finish(true) } }
    )
}
