package com.example.screenmirror

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat

/**
 * Triggered automatically when the phone finishes booting.
 * Starts the background service so the phone is always reachable —
 * the user never needs to open the app manually.
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED ||
            intent.action == Intent.ACTION_MY_PACKAGE_REPLACED
        ) {
            val serviceIntent = Intent(context, ScreenCaptureService::class.java).apply {
                putExtra("bootStart", true) // no screen capture yet — just connect to relay
            }
            ContextCompat.startForegroundService(context, serviceIntent)
        }
    }
}
