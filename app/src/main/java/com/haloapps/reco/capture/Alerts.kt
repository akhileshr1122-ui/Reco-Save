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

    private const val LINKED = "linked_phone"

    fun createChannel(ctx: Context) {
        val ch = NotificationChannel(CHANNEL, "Deleted message alerts", NotificationManager.IMPORTANCE_DEFAULT).apply {
            description = "Tells you when someone deletes a message Reco already saved"
        }
        val linked = NotificationChannel(LINKED, "Messages from your linked phone", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Texts and chats your other phone sends to this one, such as OTP codes"
        }
        ctx.getSystemService(NotificationManager::class.java).createNotificationChannels(listOf(ch, linked))
    }

    /** A message that arrived from the linked phone. */
    @SuppressLint("MissingPermission")
    fun linkedMessage(ctx: Context, m: Message) {
        if (!Permissions.postNotifications(ctx)) return
        val open = Intent(ctx, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_APP, m.app)
            putExtra(EXTRA_CHAT, m.chat)
        }
        val pi = PendingIntent.getActivity(
            ctx, m.id.toInt(), open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val n = NotificationCompat.Builder(ctx, LINKED)
            .setSmallIcon(R.drawable.ic_stat_reco)
            .setContentTitle("${m.sender ?: m.chat} · ${m.app.substringAfter(" · ")}")
            .setContentText(m.text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(m.text))
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(ctx).notify(m.id.toInt(), n)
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
