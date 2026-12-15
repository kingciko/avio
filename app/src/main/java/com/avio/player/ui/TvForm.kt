package com.avio.player.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Text field for the remote. Up/down move between fields; OK opens the
 * keyboard; "Weiter"/OK on the keyboard closes it and moves to the next
 * field. The focused field gets a clear white frame.
 */
@Composable
fun TvTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    password: Boolean = false,
    keyboardType: KeyboardType = KeyboardType.Uri
) {
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val context = androidx.compose.ui.platform.LocalContext.current
    // On phones and tablets the field works like any text field (tap to type);
    // the OK-to-edit behaviour is only for TV remotes.
    val tv = remember { isTvDevice(context) }
    var focused by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }

    LaunchedEffect(editing) { if (editing && tv) keyboard?.show() }
    LaunchedEffect(focused, editing) { if (focused && tv && !editing) keyboard?.hide() }

    fun finish() {
        editing = false
        // Phones keep the keyboard open for the next field.
        if (tv) keyboard?.hide()
        focusManager.moveFocus(FocusDirection.Down)
    }

    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(tr(label)) },
        singleLine = true,
        readOnly = tv && !editing,
        visualTransformation = if (password) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = KeyboardOptions(
            keyboardType = if (password) KeyboardType.Password else keyboardType,
            imeAction = ImeAction.Next,
            autoCorrectEnabled = false
        ),
        keyboardActions = KeyboardActions(onNext = { finish() }, onDone = { finish() }),
        shape = RoundedCornerShape(AzRadii.sm),
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = Az.Text,
            unfocusedTextColor = Az.Text,
            focusedBorderColor = Az.Accent,
            unfocusedBorderColor = Az.Outline,
            focusedLabelColor = Az.Accent,
            unfocusedLabelColor = Az.Muted,
            focusedContainerColor = androidx.compose.ui.graphics.Color.Transparent,
            unfocusedContainerColor = androidx.compose.ui.graphics.Color.Transparent,
            cursorColor = Az.Accent
        ),
        modifier = modifier
            .fillMaxWidth()
            .onFocusChanged {
                focused = it.isFocused
                // Moving here with the D-pad must not open the keyboard. OK sets editing.
                if (it.isFocused && tv && !editing) keyboard?.hide()
                if (!it.isFocused) editing = false
            }
            .onPreviewKeyEvent { event ->
                if (!tv || event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                        if (editing) finish() else editing = true
                        true
                    }
                    Key.DirectionDown -> if (!editing) focusManager.moveFocus(FocusDirection.Down) else false
                    Key.DirectionUp -> if (!editing) focusManager.moveFocus(FocusDirection.Up) else false
                    else -> false
                }
            }
    )
}

/** Pill button for forms: accent when chosen, focus ring while focused. */
@Composable
fun TvPill(label: String, selected: Boolean = false, modifier: Modifier = Modifier, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(AzRadii.chip)
    Text(
        tr(label),
        color = Az.Text,
        fontSize = 14.sp,
        fontWeight = FontWeight.SemiBold,
        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        modifier = modifier
            .then(
                when {
                    focused -> Modifier.neonFocus(true)
                    selected -> Modifier.clip(shape).background(Az.SelectedFill)
                    else -> Modifier.glassOutline(shape)
                }
            )
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp)
    )
}

/** True on Android TV / Google TV / Fire TV (remote, no touchscreen). */
/** A phone (not TV, smallest side under 600 dp): portrait layout with the bottom bar. */
fun isPhone(context: android.content.Context): Boolean =
    !isTvDevice(context) && context.resources.configuration.smallestScreenWidthDp < 600

fun isTvDevice(context: android.content.Context): Boolean {
    val uiMode = context.getSystemService(android.content.Context.UI_MODE_SERVICE) as? android.app.UiModeManager
    if (uiMode?.currentModeType == android.content.res.Configuration.UI_MODE_TYPE_TELEVISION) return true
    val pm = context.packageManager
    return pm.hasSystemFeature(android.content.pm.PackageManager.FEATURE_LEANBACK) ||
        !pm.hasSystemFeature(android.content.pm.PackageManager.FEATURE_TOUCHSCREEN)
}
