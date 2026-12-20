package com.haloapps.reco.util

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** Apps Reco knows by name. Reco saves messages from any app that posts chat-style notifications. */
object Packages {
    const val WHATSAPP = "com.whatsapp"
    const val BUSINESS = "com.whatsapp.w4b"
    const val SAMSUNG_MESSAGES = "com.samsung.android.messaging"
    const val GOOGLE_MESSAGES = "com.google.android.apps.messaging"

    /** Default SMS apps; their notification copies of texts are skipped once Reco reads the inbox. */
    val SMS_APPS = setOf(SAMSUNG_MESSAGES, GOOGLE_MESSAGES)

    /** WhatsApp packages: media folder, chat export and edit detection only apply to these. */
    val ALL = setOf(WHATSAPP, BUSINESS)

    /** Common messaging apps, shown in More so each can be switched off. */
    val KNOWN = linkedMapOf(
        WHATSAPP to "WhatsApp",
        BUSINESS to "Business",
        SAMSUNG_MESSAGES to "Messages",
        GOOGLE_MESSAGES to "Messages",
        "org.telegram.messenger" to "Telegram",
        "org.thoughtcrime.securesms" to "Signal",
        "com.instagram.android" to "Instagram",
        "com.facebook.orca" to "Messenger",
        "com.facebook.katana" to "Facebook",
        "com.facebook.lite" to "Facebook Lite",
        "com.snapchat.android" to "Snapchat",
        "com.discord" to "Discord",
        "com.Slack" to "Slack",
        "com.microsoft.teams" to "Teams",
        "com.linkedin.android" to "LinkedIn",
        "com.twitter.android" to "X",
        "jp.naver.line.android" to "LINE",
        "com.viber.voip" to "Viber",
        "com.tencent.mm" to "WeChat",
        "com.google.android.apps.dynamite" to "Google Chat",
    )

    /** WhatsApp keeps its old labels so chats saved before this update stay in one thread. */
    fun label(pkg: String): String = if (pkg == BUSINESS) "Business" else if (pkg == WHATSAPP) "WhatsApp" else KNOWN[pkg] ?: pkg

    /** Name used to group chats. Unknown apps use the phone's own app name. */
    fun label(ctx: android.content.Context, pkg: String): String = KNOWN[pkg] ?: runCatching {
        val pm = ctx.packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
    }.getOrDefault(pkg)

    const val INSTAGRAM = "com.instagram.android"
    const val MESSENGER = "com.facebook.orca"
    const val FACEBOOK = "com.facebook.katana"
    const val FACEBOOK_LITE = "com.facebook.lite"
    const val TEAMS = "com.microsoft.teams"

    fun isWhatsApp(pkg: String?) = pkg != null && pkg in ALL

    /**
     * Chat apps whose plain (non-MessagingStyle) notifications are read too, even when the app
     * doesn't mark them as messages. Instagram also posts likes and follows, so for Instagram only
     * its Direct notifications count, and for Facebook only its chat notifications
     * (see WhatsAppNotificationListener).
     */
    val PLAIN_CHAT = setOf(
        INSTAGRAM, MESSENGER, "com.facebook.mlite", "org.telegram.messenger", "org.thoughtcrime.securesms",
        "jp.naver.line.android", "com.viber.voip", TEAMS,
    )
}

object Text {
    private val spaces = Regex("\\s+")
    private val countSuffix = Regex("\\s*\\(\\d+\\s+(new\\s+)?messages?\\)\\s*$", RegexOption.IGNORE_CASE)
    private val newMessagesOnly = Regex("^\\d+\\s+new\\s+messages?$", RegexOption.IGNORE_CASE)

    /** What WhatsApp shows in place of a message the sender deleted. */
    private val deletedPhrases = listOf(
        "this message was deleted",
        "se eliminó este mensaje",
        "este mensaje fue eliminado",
        "ce message a été supprimé",
        "diese nachricht wurde gelöscht",
        "esta mensagem foi apagada",
        "questo messaggio è stato eliminato",
        "यह मैसेज डिलीट कर दिया गया",
        "यह संदेश हटा दिया गया था",
        "ఈ సందేశం తొలగించబడింది",
    )

    /** Placeholders for messages you deleted yourself. Ignored. */
    private val ownDeletedPhrases = listOf("you deleted this message")

    fun clean(s: String): String =
        s.replace(' ', ' ').replace(' ', ' ').replace('‎', ' ').replace('‏', ' ')
            .trim().replace(spaces, " ")

    fun norm(s: String): String = clean(s).lowercase(Locale.ROOT)

    fun cleanChat(s: String): String = clean(s).replace(countSuffix, "").trim()

    fun isDeletedMarker(s: String): Boolean {
        val n = norm(s)
        return deletedPhrases.any { n == it || n == "$it." }
    }

    fun isOwnDeletedMarker(s: String): Boolean {
        val n = norm(s)
        return ownDeletedPhrases.any { n.startsWith(it) }
    }

    /** Placeholders Android or apps show instead of real text. */
    private val noisePhrases = listOf(
        "sensitive notification content hidden",
        "sensitive content hidden",
    )

    fun isNoise(s: String): Boolean {
        val n = norm(s).trimEnd('.')
        return newMessagesOnly.matches(clean(s)) || noisePhrases.any { n == it }
    }

    /** yyyyMMddHHmm in local time. Fixed width, so string comparison sorts correctly. */
    fun minuteKey(epoch: Long): String = SimpleDateFormat("yyyyMMddHHmm", Locale.US).format(Date(epoch))

    fun hhmm(minuteKey: String): String = minuteKey.substring(8, 12)
}

object Days {
    const val DAY_MS = 24L * 60 * 60 * 1000

    fun startOf(epoch: Long): Long = Calendar.getInstance().apply {
        timeInMillis = epoch
        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }.timeInMillis
}

/** Finds a one-time code (OTP) in a text message. */
object Otp {
    private val keyword = Regex(
        "otp|one[ -]?time|code|passcode|password|verification|verify|pin\\b|auth|2fa|login|sign[ -]?in",
        RegexOption.IGNORE_CASE,
    )
    private val number = Regex("(?<![\\d.,/:])(?<!\\d-)(\\d{4,8})(?![\\d,/:]|[.]\\d|-\\d)")
    /** A number right after these is money or an account/card number, not a code. */
    private val notCode = Regex(
        "(rs\\.?|inr|₹|\\$|usd|cad|amt|amount|x|\\*|ending|ending in|a/c|a/c no\\.?|acct|card|no\\.)\\s*$",
        RegexOption.IGNORE_CASE,
    )

    fun find(text: String): String? {
        val keys = keyword.findAll(text).map { it.range.first }.toList()
        if (keys.isEmpty()) return null
        val candidates = number.findAll(text).filter { m ->
            !notCode.containsMatchIn(text.substring(maxOf(0, m.range.first - 12), m.range.first))
        }.toList()
        return candidates.minByOrNull { m -> keys.minOf { k -> kotlin.math.abs(k - m.range.first) } }?.groupValues?.get(1)
    }
}
