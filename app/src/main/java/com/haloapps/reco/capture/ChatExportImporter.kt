package com.haloapps.reco.capture

import com.haloapps.reco.data.ImportMessage
import com.haloapps.reco.util.Packages
import com.haloapps.reco.util.Text
import java.io.BufferedReader
import java.io.InputStream
import java.io.InputStreamReader
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Parses a WhatsApp "Export chat" .txt file (WhatsApp → chat → ⋮ → More → Export chat → Without media).
 *
 * This is WhatsApp's own export, so it covers every message in the chat — including ones you already
 * read, which notifications never report. It handles the Android and iOS export layouts and
 * multi-line messages.
 */
object ChatExportImporter {

    // Android:  "10/3/26, 4:32 PM - Alice: hello"   (separator is " - ")
    // iOS:      "[10/3/26, 4:32:11 PM] Alice: hello"
    private val androidLine = Regex("""^(\d{1,2}[./]\d{1,2}[./]\d{2,4}),?\s+([^-]+?)\s[-–]\s(.*)$""")
    private val iosLine = Regex("""^\[(\d{1,2}[./]\d{1,2}[./]\d{2,4}),?\s+([^\]]+?)]\s(.*)$""")

    private val datePatterns = listOf(
        "M/d/yy", "M/d/yyyy", "d/M/yy", "d/M/yyyy",
        "dd/MM/yy", "dd/MM/yyyy", "MM/dd/yy", "MM/dd/yyyy",
        "d.M.yy", "d.M.yyyy", "dd.MM.yyyy",
    )
    private val timePatterns = listOf("h:mm:ss a", "h:mm a", "HH:mm:ss", "HH:mm")

    private val systemPrefixes = listOf(
        "messages and calls are end-to-end encrypted",
        "your security code with",
        "you created group",
        "you added", "you removed", "you left", "changed the group",
        "changed their phone number", "changed this group's",
        "joined using this group's invite link",
    )
    private val mediaOmitted = listOf("<media omitted>", "image omitted", "video omitted",
        "audio omitted", "sticker omitted", "gif omitted", "document omitted", "<attached:")

    data class Parsed(val chat: String, val isGroup: Boolean, val messages: List<ImportMessage>)

    fun parse(input: InputStream, fileName: String, pkg: String = Packages.WHATSAPP): Parsed {
        val app = Packages.label(pkg)
        val chat = chatNameFromFile(fileName)
        val raw = ArrayList<Triple<Long, String?, String>>()

        BufferedReader(InputStreamReader(input, Charsets.UTF_8)).use { reader ->
            var curTs: Long? = null
            var curSender: String? = null
            val curText = StringBuilder()

            fun flush() {
                val ts = curTs ?: return
                if (curText.isNotEmpty()) raw += Triple(ts, curSender, curText.toString())
            }

            reader.forEachLine { lineRaw ->
                val line = lineRaw.replace("‎", "").replace("‏", "")
                val m = androidLine.find(line) ?: iosLine.find(line)
                if (m != null) {
                    val ts = parseTimestamp(m.groupValues[1], m.groupValues[2])
                    if (ts != null) {
                        flush()
                        curText.setLength(0)
                        curTs = ts
                        val rest = m.groupValues[3]
                        val colon = rest.indexOf(": ")
                        if (colon in 1..60 && !rest.substring(0, colon).contains(':')) {
                            curSender = rest.substring(0, colon).trim()
                            curText.append(rest.substring(colon + 2))
                        } else {
                            curSender = null // system line (no sender)
                            curText.append(rest)
                        }
                        return@forEachLine
                    }
                }
                // Continuation of a multi-line message.
                if (curTs != null) {
                    curText.append('\n').append(line)
                }
            }
            flush()
        }

        val senders = raw.mapNotNull { it.second }.toSet()
        val isGroup = senders.size > 2
        val messages = raw.mapNotNull { (ts, sender, body) ->
            val text = body.trim()
            val low = Text.norm(text)
            if (sender == null && systemPrefixes.any { low.startsWith(it) }) return@mapNotNull null
            if (mediaOmitted.any { low.startsWith(it) || low == it }) return@mapNotNull null
            ImportMessage(
                app = app, chat = chat, sender = sender, text = text, timestamp = ts,
                isGroup = isGroup, isDeletedMarker = Text.isDeletedMarker(text),
            )
        }
        return Parsed(chat, isGroup, messages)
    }

    private fun chatNameFromFile(fileName: String): String {
        val n = fileName.removeSuffix(".txt").trim()
        val markers = listOf("WhatsApp Chat with ", "WhatsApp Chat - ", "Chat with ")
        for (mk in markers) if (n.startsWith(mk, true)) return n.substring(mk.length).trim()
        return n.ifEmpty { "Imported chat" }
    }

    private fun parseTimestamp(date: String, time: String): Long? {
        val d = date.trim()
        val t = time.trim()
        for (loc in listOf(Locale.getDefault(), Locale.US).distinct()) {
            for (dp in datePatterns) for (tp in timePatterns) {
                val parsed = runCatching {
                    SimpleDateFormat("$dp $tp", loc).apply { isLenient = false }.parse("$d $t")
                }.getOrNull() ?: continue
                if (plausible(parsed)) return parsed.time
            }
        }
        return null
    }

    private fun plausible(d: Date): Boolean {
        val y = 1900 + d.year
        return y in 2009..2100
    }
}
