package com.haloapps.reco.capture

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.haloapps.reco.R
import com.haloapps.reco.data.Message
import com.haloapps.reco.ui.MainActivity
import com.haloapps.reco.util.Permissions
import com.haloapps.reco.util.Prefs

object Alerts {
    private const val CHANNEL = "deleted_messages"
    const val EXTRA_APP = "open_app"
    const val EXTRA_CHAT = "open_chat"

    fun createChannel(ctx: Context) {
        val ch = NotificationChannel(CHANNEL, "Deleted message alerts", NotificationManager.IMPORTANCE_DEFAULT).apply {
            description = "Tells you when someone deletes a message Reco already saved"
        }
        ctx.getSystemService(NotificationManager::class.java).createNotificationChannel(ch)
    }

    @SuppressLint("MissingPermission")
    fun deletedMessage(ctx: Context, m: Message) {
        if (!Prefs(ctx).alertOnDelete || !Permissions.postNotifications(ctx)) return
        val who = m.sender ?: m.chat
        val title = if (m.isGroup && m.sender != null) "$who deleted a message in ${m.chat}" else "$who deleted a message"
        val open = Intent(ctx, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_APP, m.app)
            putExtra(EXTRA_CHAT, m.chat)
        }
        val pi = PendingIntent.getActivity(
            ctx, m.id.toInt(), open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val n = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_reco)
            .setContentTitle(title)
            .setContentText(m.text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(m.text))
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(ctx).notify(m.id.toInt(), n)
    }
}
