package com.haloapps.reco.capture

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import com.haloapps.reco.RecoApp
import com.haloapps.reco.data.SmsItem
import kotlinx.coroutines.launch

/**
 * Saves each text the moment it arrives from the network, before the messaging app stores it,
 * so an OTP is kept even if the messaging app later auto-deletes it.
 */
class SmsReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        val parts = runCatching { Telephony.Sms.Intents.getMessagesFromIntent(intent) }.getOrNull()
            ?.filterNotNull().orEmpty()
        if (parts.isEmpty()) return
        val app = RecoApp.instance
        val now = System.currentTimeMillis()
        val pending = goAsync()
        app.appScope.launch {
            try {
                val pkg = app.sms.defaultSmsPackage()
                // A long text arrives in several parts from the same sender: join them.
                val items = parts.groupBy { it.originatingAddress?.trim().orEmpty() }
                    .filterKeys { it.isNotEmpty() }
                    .map { (address, list) ->
                        SmsItem(app.sms.nameFor(address), list.joinToString("") { it.messageBody.orEmpty() }, now, false, pkg)
                    }
                app.store.saveSms(items)
            } finally {
                pending.finish()
            }
            app.sms.syncSoon(4000)
        }
    }
}
