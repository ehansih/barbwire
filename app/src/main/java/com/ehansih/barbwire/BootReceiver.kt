package com.ehansih.barbwire

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
            val prefs = context.getSharedPreferences("barbwire_prefs", Context.MODE_PRIVATE)
            if (prefs.getBoolean("auto_start", false)) {
                context.startForegroundService(
                    Intent(context, AdBlockVpnService::class.java)
                        .setAction(AdBlockVpnService.ACTION_START)
                )
            }
        }
    }
}
