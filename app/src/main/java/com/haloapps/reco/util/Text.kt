package com.haloapps.reco.util

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** WhatsApp packages Reco works with. */
object Packages {
    const val WHATSAPP = "com.whatsapp"
    const val BUSINESS = "com.whatsapp.w4b"
    val ALL = setOf(WHATSAPP, BUSINESS)

    fun label(pkg: String): String = if (pkg == BUSINESS) "Business" else "WhatsApp"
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

    fun isNoise(s: String): Boolean = newMessagesOnly.matches(clean(s))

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
