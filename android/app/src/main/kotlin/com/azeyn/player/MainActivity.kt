package com.azeyn.player

import android.content.Context
import android.media.AudioManager
import android.os.Build
import android.view.KeyEvent
import io.flutter.embedding.android.FlutterActivity
import io.flutter.embedding.engine.FlutterEngine
import io.flutter.plugin.common.MethodChannel
import java.net.NetworkInterface

/**
 * Native host for the Flutter UI. Exposes a small set of device functions over
 * a single MethodChannel, mirroring DeviceChannel on the Dart side.
 */
class MainActivity : FlutterActivity() {

    private val channelName = "com.azeyn.player/device"

    override fun configureFlutterEngine(engine: FlutterEngine) {
        super.configureFlutterEngine(engine)
        MethodChannel(engine.dartExecutor.binaryMessenger, channelName)
            .setMethodCallHandler { call, result ->
                when (call.method) {
                    "macAddresses" -> result.success(readMacAddresses())
                    "injectKeyEvent" -> {
                        injectKey(call.argument<String>("key")); result.success(null)
                    }
                    "adjustVolume" -> {
                        adjustVolume(call.argument<String>("direction")); result.success(null)
                    }
                    "mediaPerformanceClass" -> result.success(mediaPerformanceClass())
                    "forceCloseApp" -> {
                        result.success(true); finishAffinity()
                        android.os.Process.killProcess(android.os.Process.myPid())
                    }
                    else -> result.notImplemented()
                }
            }
    }

    private fun readMacAddresses(): Map<String, String> {
        val out = HashMap<String, String>()
        try {
            for (nif in NetworkInterface.getNetworkInterfaces()) {
                val mac = nif.hardwareAddress ?: continue
                if (nif.name == "wlan0" || nif.name == "eth0") {
                    out[nif.name] = mac.joinToString(":") { b -> "%02X".format(b) }
                }
            }
        } catch (_: Exception) { }
        return out
    }

    private fun injectKey(key: String?) {
        val code = when (key) {
            "up" -> KeyEvent.KEYCODE_DPAD_UP
            "down" -> KeyEvent.KEYCODE_DPAD_DOWN
            "left" -> KeyEvent.KEYCODE_DPAD_LEFT
            "right" -> KeyEvent.KEYCODE_DPAD_RIGHT
            "center", "select", "ok" -> KeyEvent.KEYCODE_DPAD_CENTER
            "back" -> KeyEvent.KEYCODE_BACK
            else -> return
        }
        window.decorView.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
        window.decorView.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
    }

    private fun adjustVolume(direction: String?) {
        val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val dir = when (direction) {
            "up" -> AudioManager.ADJUST_RAISE
            "down" -> AudioManager.ADJUST_LOWER
            "mute" -> AudioManager.ADJUST_TOGGLE_MUTE
            else -> return
        }
        am.adjustStreamVolume(AudioManager.STREAM_MUSIC, dir, AudioManager.FLAG_SHOW_UI)
    }

    private fun mediaPerformanceClass(): Int =
        if (Build.VERSION.SDK_INT >= 31) Build.VERSION.MEDIA_PERFORMANCE_CLASS else 0
}
