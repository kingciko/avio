package com.azeyn.player.data

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.widget.Toast
import java.io.File
import java.security.MessageDigest

/** What a chosen APK file is, compared with the installed app. */
data class ApkCheck(
    val file: File,
    val versionName: String,
    val versionCode: Long,
    val signature: String,
    val installedVersionCode: Long,
    val installedSignature: String
) {
    val sameSignature get() = signature == installedSignature
    val newer get() = versionCode > installedVersionCode
    val problem: String?
        get() = when {
            !sameSignature -> "Andere Signatur ($signature statt $installedSignature): Diese Datei wurde mit einem anderen Schlüssel " +
                "gebaut. Android lässt sie nur nach Deinstallation zu."
            !newer -> "Gleiche oder ältere Version ($versionName, Nr. $versionCode; installiert Nr. $installedVersionCode). " +
                "Bitte die neueste Datei nehmen."
            else -> null
        }
}

/**
 * Installs an update APK from a file and reports the exact reason when Android
 * refuses it (the system dialog only says "App nicht installiert").
 */
object UpdateInstaller {
    private const val ACTION = "com.azeyn.player.INSTALL_RESULT"

    fun check(context: Context, uri: Uri): ApkCheck {
        val file = File(context.cacheDir, "update.apk")
        context.contentResolver.openInputStream(uri)!!.use { input -> file.outputStream().use { input.copyTo(it) } }
        return check(context, file)
    }

    fun check(context: Context, file: File): ApkCheck {
        val pm = context.packageManager
        val flags = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else @Suppress("DEPRECATION") PackageManager.GET_SIGNATURES
        val archive = pm.getPackageArchiveInfo(file.path, flags)
            ?: throw IllegalArgumentException("Die Datei ist kein gültiges APK.")
        if (archive.packageName != context.packageName) throw IllegalArgumentException("Das APK ist nicht AZEYN Player (${archive.packageName}).")
        val installed = pm.getPackageInfo(context.packageName, flags)
        return ApkCheck(
            file = file,
            versionName = archive.versionName ?: "?",
            versionCode = code(archive),
            signature = fingerprint(archive),
            installedVersionCode = code(installed),
            installedSignature = fingerprint(installed)
        )
    }

    fun install(context: Context, check: ApkCheck) {
        AppLog.i("Update", "Installiere ${check.versionName} (${check.versionCode}), Signatur ${check.signature}")
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        params.setAppPackageName(context.packageName)
        val id = installer.createSession(params)
        installer.openSession(id).use { session ->
            session.openWrite("update.apk", 0, check.file.length()).use { out ->
                check.file.inputStream().use { it.copyTo(out) }
                session.fsync(out)
            }
            val intent = Intent(context, InstallResultReceiver::class.java).setAction(ACTION)
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
            session.commit(PendingIntent.getBroadcast(context, id, intent, flags).intentSender)
        }
    }

    private fun code(info: PackageInfo): Long =
        if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else @Suppress("DEPRECATION") info.versionCode.toLong()

    private fun fingerprint(info: PackageInfo): String = runCatching {
        val bytes = if (Build.VERSION.SDK_INT >= 28) info.signingInfo!!.apkContentsSigners.first().toByteArray()
        else @Suppress("DEPRECATION") info.signatures!!.first().toByteArray()
        MessageDigest.getInstance("SHA-256").digest(bytes).take(8).joinToString(":") { "%02X".format(it) }
    }.getOrDefault("unbekannt")
}

/** Receives the installer's answer: asks for confirmation or reports the reason it failed. */
class InstallResultReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        val message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)
        when (status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION")
                val confirm = (if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                else intent.getParcelableExtra(Intent.EXTRA_INTENT)) ?: return
                context.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            PackageInstaller.STATUS_SUCCESS -> AppLog.i("Update", "Installiert")
            else -> {
                val reason = when (status) {
                    PackageInstaller.STATUS_FAILURE_CONFLICT -> "Konflikt mit der installierten App (meist andere Signatur)"
                    PackageInstaller.STATUS_FAILURE_INCOMPATIBLE -> "Nicht kompatibel mit diesem Gerät"
                    PackageInstaller.STATUS_FAILURE_INVALID -> "Ungültige oder beschädigte Datei"
                    PackageInstaller.STATUS_FAILURE_STORAGE -> "Zu wenig Speicher"
                    PackageInstaller.STATUS_FAILURE_BLOCKED -> "Vom System blockiert (z. B. Play Protect / Auto Blocker)"
                    PackageInstaller.STATUS_FAILURE_ABORTED -> "Abgebrochen"
                    else -> "Fehler $status"
                }
                AppLog.e("Update", "$reason · $message")
                Toast.makeText(context, "Update fehlgeschlagen: $reason\n$message", Toast.LENGTH_LONG).show()
            }
        }
    }
}
