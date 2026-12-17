package com.avio.player.ui

import com.avio.player.ui.tr
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.avio.player.data.AppLog
import com.avio.player.data.UpdateChecker
import com.avio.player.data.UpdateInfo
import com.avio.player.data.UpdateInstaller
import kotlinx.coroutines.launch

/** "Update verfügbar": download with progress, signature check, then the system install prompt. */
@Composable
fun UpdateDialog(info: UpdateInfo, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var progress by remember { mutableFloatStateOf(0f) }
    var downloading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val primary = remember { FocusRequester() }
    LaunchedEffect(Unit) { focusSoon(primary) }

    fun start() {
        if (Build.VERSION.SDK_INT >= 26 && !context.packageManager.canRequestPackageInstalls()) {
            error = tr("Bitte im nächsten Fenster erlauben, dass rlim Apps installieren darf, dann erneut „Aktualisieren“.")
            runCatching {
                context.startActivity(
                    Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + context.packageName))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
            return
        }
        downloading = true
        error = null
        scope.launch {
            runCatching {
                val file = UpdateChecker.download(context, info) { p -> progress = p }
                val check = UpdateInstaller.check(context, file)
                check.problem?.let { throw IllegalStateException(it) }
                UpdateInstaller.install(context, check)
            }.onSuccess { onDismiss() }
                .onFailure {
                    AppLog.e("Update", "In-App-Update fehlgeschlagen", it)
                    error = it.message ?: tr("Update fehlgeschlagen.")
                    downloading = false
                }
        }
    }

    com.avio.player.ui.AnimatedDialog(onDismissRequest = { if (!downloading) onDismiss() }) {
        Column(
            Modifier.width(460.dp).glassSurface(RoundedCornerShape(20.dp), 16.dp).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(tr("Update verfügbar"), color = Az.Text, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Text("rlim ${info.versionName} ist da.", color = Az.Cyan, fontSize = 15.sp)
            info.notes?.let { Text(it, color = Az.Muted, fontSize = 13.sp, maxLines = 4) }
            if (downloading) {
                if (progress >= 0f) {
                    LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth().height(4.dp),
                        color = Az.Cyan, trackColor = Az.Surface)
                    Text("Wird geladen … ${(progress * 100).toInt()} %", color = Az.Muted, fontSize = 13.sp)
                } else {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth().height(4.dp), color = Az.Cyan, trackColor = Az.Surface)
                }
            }
            error?.let { Text(it, color = Az.Error, fontSize = 13.sp) }
            if (!downloading) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    TvPill("Aktualisieren", selected = true, modifier = Modifier.focusRequester(primary)) { start() }
                    TvPill("Später", onClick = onDismiss)
                }
            }
        }
    }
}
