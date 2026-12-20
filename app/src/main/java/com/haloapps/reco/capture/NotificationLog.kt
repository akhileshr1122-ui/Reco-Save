package com.haloapps.reco.capture

import android.app.Notification
import android.content.Context
import android.os.Bundle
import android.os.Parcelable
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * While layouts are being recorded, keeps the newest notifications of each chat app as text
 * (channel, category, style, title, text and each message), next to the screen layouts, so an app
 * whose messages aren't saved can be looked at and the reader tuned to it. Stays on the phone
 * unless shared from More.
 */
object NotificationLog {
    private const val KEEP = 30
    private const val SEP = "\n----\n"

    @Synchronized
    fun record(ctx: Context, pkg: String, n: Notification, saved: Int, skipped: String?) {
        runCatching {
            val dir = File(ctx.filesDir, ScreenReaderService.LAYOUT_DIR).apply { mkdirs() }
            val file = File(dir, "notifications-$pkg.txt")
            val old = if (file.isFile) file.readText().split(SEP).filter { it.isNotBlank() } else emptyList()
            val entry = describe(n, saved, skipped)
            file.writeText((old + entry).takeLast(KEEP).joinToString(SEP) + SEP)
        }
    }

    fun describe(n: Notification, saved: Int, skipped: String?): String {
        val sb = StringBuilder()
        val time = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
        sb.append("at=").append(time).append(" saved=").append(saved)
        if (skipped != null) sb.append(" skipped=").append(skipped)
        sb.append('\n')
        sb.append("channel=").append(WhatsAppNotificationListener.channelOf(n))
            .append(" category=").append(n.category)
            .append(" flags=0x").append(Integer.toHexString(n.flags))
            .append(" group=").append(n.group)
            .append('\n')
        dump(n.extras, sb, "  ")
        return sb.toString()
    }

    private fun dump(b: Bundle?, sb: StringBuilder, indent: String) {
        if (b == null) return
        for (key in b.keySet().sorted()) {
            if (key in skippedKeys) continue
            @Suppress("DEPRECATION")
            val v = runCatching { b.get(key) }.getOrNull() ?: continue
            when (v) {
                is CharSequence -> line(sb, indent, key, v.toString())
                is Array<*> -> {
                    sb.append(indent).append(key).append(" [").append(v.size).append("]\n")
                    v.forEach { item ->
                        when (item) {
                            is Bundle -> { sb.append(indent).append("  -\n"); dump(item, sb, "$indent    ") }
                            is CharSequence -> line(sb, "$indent  ", "-", item.toString())
                            else -> line(sb, "$indent  ", "-", item?.javaClass?.simpleName ?: "null")
                        }
                    }
                }
                is Bundle -> { sb.append(indent).append(key).append(":\n"); dump(v, sb, "$indent  ") }
                is Boolean, is Number -> line(sb, indent, key, v.toString())
                is Parcelable -> line(sb, indent, key, v.javaClass.simpleName + personName(v))
                else -> line(sb, indent, key, v.javaClass.simpleName)
            }
        }
    }

    private fun personName(v: Any): String =
        if (android.os.Build.VERSION.SDK_INT >= 28 && v is android.app.Person) "(${v.name})" else ""

    private fun line(sb: StringBuilder, indent: String, key: String, value: String) {
        sb.append(indent).append(key).append('=').append(value.replace('\n', ' ').take(500)).append('\n')
    }

    /** Pictures and large objects that tell nothing about the text. */
    private val skippedKeys = setOf(
        "android.largeIcon", "android.largeIcon.big", "android.picture", "android.pictureIcon",
        "android.appInfo", "android.reduced.images",
    )
}
