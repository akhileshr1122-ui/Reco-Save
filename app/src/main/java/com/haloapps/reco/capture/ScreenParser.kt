package com.haloapps.reco.capture

import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo
import com.haloapps.reco.util.Text
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

/** One message read off the screen. */
data class ScreenMessage(
    val text: String,
    val time: Long,
    /** A date divider ("Today", "Nov 10, 2026") was visible above it. */
    val dateKnown: Boolean,
    val outgoing: Boolean,
    val sender: String?,
)

data class ScreenChat(val pkg: String, val chat: String, val messages: List<ScreenMessage>)

/**
 * Reads the chat that is open on screen. It works from the layout — the chat name in the top bar,
 * message bubbles between the top bar and the typing box, the time inside each bubble, the date
 * dividers, and which side a bubble sits on — so it works across chat apps. WhatsApp's own view
 * names are used where present (chat name, group sender).
 */
object ScreenParser {
    private class N(val node: AccessibilityNodeInfo, val text: String, val id: String?, val r: Rect, val cls: String)

    private val timeRe = Regex("^(\\d{1,2})[:.](\\d{2})\\s*([AaPp])?\\.?\\s?[Mm]?\\.?(?:\\s*[^\\p{L}\\p{N}\\s]{0,3})?$")
    private val trailingTime = Regex(
        "^(.*\\S)[,\\s]+(\\d{1,2}[:.]\\d{2}(?:\\s*[AaPp]\\.?\\s?[Mm]\\.?)?)(?:[,\\s][^\\n]{0,40})?$",
        RegexOption.DOT_MATCHES_ALL,
    )
    private val unread = Regex("^\\d+\\s+unread\\s+messages?$", RegexOption.IGNORE_CASE)
    private val duration = Regex("^\\d{1,2}:\\d{2}(:\\d{2})?$")

    /** Words that are app controls or status, never a message. */
    private val chromeExact = setOf(
        "type a message", "message", "online", "typing…", "typing...", "read more", "edited", "forwarded",
        "photo", "video", "voice message", "sticker", "gif", "audio", "document", "new", "unread messages",
        "text message", "rcs message", "chat", "reply", "today", "yesterday", "you",
    )
    private val chromeContains = listOf(
        "end-to-end encrypted", "last seen", "tap here for", "click here for", "created group", "added you",
        "joined using", "changed the group", "changed this group", "security code", "changed their phone",
        "disappearing messages", "is typing", "are typing", "recording audio",
        // Instagram / Messenger labels around bubbles
        "seen by", "you replied to", "replied to you", "replied to themselves", "replied to their own",
        "you sent an attachment", "sent an attachment", "liked a message", "tap to view",
    )

    /** "Asha reacted ❤️ to your message" */
    private val reaction = Regex("^.{0,60} reacted .{0,12} to (your|a|their|his|her) message\\.?$")

    /** Read receipts and presence ("Seen", "Seen 5m ago", "Delivered", "Active now"). */
    private val status = Regex(
        "^(seen|sent|delivered|read|active|active now|online)" +
            "( just now| now| yesterday| \\d{1,3}\\s?(s|m|h|d|w|min|mins|minutes?|hr|hrs|hours?|days?|weeks?)( ago)?)?\\.?$",
    )

    private const val WA_TITLE = "id/conversation_contact_name"
    private const val WA_SENDER = "id/name_in_group_tv"

    fun parse(root: AccessibilityNodeInfo, pkg: String, width: Int, height: Int): ScreenChat? {
        if (width <= 0 || height <= 0) return null
        val all = ArrayList<N>()
        collect(root, all, 0)

        // A chat screen has a typing box in its lower part; chat lists and settings don't.
        val contentBottom: Int = all.firstOrNull { it.node.isEditable && it.r.top > height * 0.5 }?.r?.top
            ?: findEditable(root, height)?.top
            ?: return null

        val title = chatTitle(all, width, height) ?: return null
        val contentTop = title.r.bottom

        val content = all.filter { it.r.top >= contentTop && it.r.bottom <= contentBottom + 4 && it.r.height() > 0 }
            .sortedWith(compareBy({ it.r.top }, { it.r.left }))

        fun centred(n: N) = kotlin.math.abs(n.r.centerX() - width / 2) < width * 0.12

        // Date dividers: centred text that reads as a date.
        val dividers = content.mapNotNull { n ->
            if (centred(n)) parseDate(n.text)?.let { n.r.top to it } else null
        }
        // Instagram and Messenger show no time in each bubble. They put a centred divider with a date
        // and time ("Today 5:43 PM", "FRI AT 3:12 PM") above each run of messages instead.
        val stamps = content.mapNotNull { n ->
            if (centred(n)) parseDateTime(n.text)?.let { Triple(n, it.first, it.second) } else null
        }
        val stampNodes = stamps.map { it.first }.toSet()

        // Message texts, grouped by the bubble around them.
        val byBubble = LinkedHashMap<String, Pair<Rect, MutableList<N>>>()
        val timeNodes = ArrayList<N>()
        for (n in content) {
            if (n.cls.contains("Button") || n.cls.contains("EditText") || n.cls.contains("Image")) continue
            val t = n.text.trim()
            if (n in stampNodes) continue
            if (timeRe.matches(t)) { timeNodes += n; continue }
            if (isChrome(t) || duration.matches(t) || parseDate(t) != null) continue
            val b = bubbleOf(n, width)
            byBubble.getOrPut(b.flattenToString()) { b to ArrayList() }.second += n
        }

        val out = ArrayList<ScreenMessage>()
        for ((bubble, texts) in byBubble.values) {
            // The time usually sits in its own small box inside the bubble.
            val times = timeNodes.filter { bubble.contains(it.r.centerX(), it.r.centerY()) }
            if (texts.isEmpty()) continue
            val senderNode = texts.firstOrNull { it.id?.endsWith(WA_SENDER) == true }
            val body = texts.filter { it !== senderNode }.maxWithOrNull(compareBy({ it.r.bottom }, { it.text.length })) ?: continue

            var text = body.text.trim()
            var timeText = times.maxByOrNull { it.r.bottom }?.text?.trim()
            if (timeText == null) {
                // Some apps put the time inside the message's own text ("Hi, 6:44 PM, Read").
                val m = trailingTime.find(text)
                if (m != null) {
                    text = m.groupValues[1].trim().trimEnd(',').trim()
                    timeText = m.groupValues[2].trim()
                }
            }
            if (text.isEmpty()) continue

            // Your messages hug the right edge; theirs sit on the left (sometimes after a profile photo).
            val outgoing = (width - bubble.right) < bubble.left
            val ts: Long
            val dateKnown: Boolean
            if (timeText != null) {
                val day = dividers.lastOrNull { it.first <= bubble.top }?.second
                ts = toEpoch(timeText, day) ?: continue
                dateKnown = day != null
            } else {
                // No time in the bubble: use the newest date-and-time divider above it.
                val stamp = stamps.lastOrNull { it.first.r.top <= bubble.top } ?: continue
                ts = stamp.second
                dateKnown = stamp.third
            }
            out += ScreenMessage(
                text = text, time = ts, dateKnown = dateKnown, outgoing = outgoing,
                sender = if (outgoing) null else senderNode?.text?.trim()?.takeIf { it.isNotEmpty() },
            )
        }
        if (out.isEmpty()) return null
        return ScreenChat(pkg, Text.cleanChat(title.text), out)
    }

    /** The screen's node tree as text, for tuning the reader to a new app layout. */
    fun dump(root: AccessibilityNodeInfo): String {
        val sb = StringBuilder()
        fun walk(n: AccessibilityNodeInfo?, depth: Int) {
            if (n == null || depth > 60 || sb.length > 400_000) return
            val r = Rect(); n.getBoundsInScreen(r)
            sb.append("  ".repeat(depth)).append(n.className).append(' ')
                .append(n.viewIdResourceName ?: "-").append(' ')
                .append(r.toShortString())
                .append(if (n.isEditable) " editable" else "")
                .append(" text=").append(n.text?.toString()?.replace('\n', ' ') ?: "")
                .append(" desc=").append(n.contentDescription?.toString()?.replace('\n', ' ') ?: "")
                .append('\n')
            for (i in 0 until n.childCount) walk(n.getChild(i), depth + 1)
        }
        walk(root, 0)
        return sb.toString()
    }

    private fun collect(n: AccessibilityNodeInfo?, into: MutableList<N>, depth: Int) {
        if (n == null || depth > 60 || into.size > 3000) return
        if (!n.isVisibleToUser) return
        val text = n.text?.toString()?.takeIf { it.isNotBlank() }
            ?: n.contentDescription?.toString()?.takeIf { it.isNotBlank() && n.childCount == 0 }
        val r = Rect(); n.getBoundsInScreen(r)
        if (text != null || n.isEditable) into += N(n, text ?: "", n.viewIdResourceName, r, n.className?.toString() ?: "")
        for (i in 0 until n.childCount) collect(n.getChild(i), into, depth + 1)
    }

    private fun findEditable(root: AccessibilityNodeInfo, height: Int): Rect? {
        val f = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: return null
        if (!f.isEditable) return null
        val r = Rect(); f.getBoundsInScreen(r)
        return if (r.top > height * 0.5) r else null
    }

    private fun chatTitle(all: List<N>, width: Int, height: Int): N? {
        all.firstOrNull { it.id?.endsWith(WA_TITLE) == true && it.text.isNotBlank() }?.let { return it }
        return all.filter { n ->
            val t = n.text.trim()
            n.r.bottom < height * 0.17 && n.r.left > width * 0.08 && n.r.left < width * 0.6 &&
                t.isNotEmpty() && t.length <= 60 && !n.node.isEditable && !timeRe.matches(t) && !isChrome(t) &&
                !n.cls.contains("Button")
        }.minWithOrNull(compareBy({ it.r.top }, { it.r.left }))
    }

    /**
     * The message bubble around a text: the largest parent (a few levels up) that is still narrower
     * than the screen. Rows are full width; the bubble inside a row is not.
     */
    private fun bubbleOf(n: N, width: Int): Rect {
        var best = Rect(n.r)
        var p: AccessibilityNodeInfo? = n.node.parent
        var level = 0
        while (p != null && level < 6) {
            val r = Rect(); p.getBoundsInScreen(r)
            if (r.width() >= width * 0.92) break
            if (r.contains(n.r)) best = r
            p = p.parent
            level++
        }
        return best
    }

    private fun isChrome(t: String): Boolean {
        val n = Text.norm(t)
        return n.isEmpty() || n in chromeExact || chromeContains.any { n.contains(it) } || unread.matches(n) ||
            status.matches(n) || reaction.matches(n)
    }

    private val datePatterns = listOf(
        "MMMM d, yyyy", "MMM d, yyyy", "d MMMM yyyy", "d MMM yyyy", "EEE, MMM d, yyyy", "EEEE, MMMM d, yyyy",
        "dd/MM/yyyy", "M/d/yy", "MM/dd/yyyy", "yyyy-MM-dd", "MMMM d", "MMM d", "d MMMM", "d MMM", "EEE, MMM d",
    )

    private val numericDate = Regex("^\\d{1,4}[/.-]\\d{1,2}[/.-]\\d{1,4}$")
    private val locales = listOf(Locale.getDefault(), Locale.US).distinct()
    private val formats: List<SimpleDateFormat> by lazy {
        locales.flatMap { loc -> datePatterns.map { p -> SimpleDateFormat(p, loc).apply { isLenient = false } } }
    }
    private val weekdayFormats: List<SimpleDateFormat> by lazy {
        locales.flatMap { listOf(SimpleDateFormat("EEEE", it), SimpleDateFormat("EEE", it)) }
    }

    /** Start of the day a divider names, or null if the text isn't a date. Called from one thread only. */
    fun parseDate(raw: String): Long? {
        val t = raw.trim()
        // Quick no: dates are short, and either have letters (month/day names) or look like 12/20/2026.
        if (t.isEmpty() || t.length > 30 || t.count { it == ' ' } > 4) return null
        if (!t.any { it.isLetter() } && !numericDate.matches(t)) return null
        val now = Calendar.getInstance()
        val today = startOfDay(now.timeInMillis)
        when (t.lowercase(Locale.ROOT)) {
            "today" -> return today
            "yesterday" -> return today - DAY_MS
        }
        // A weekday name means that day within the last week.
        for (i in 1..6) {
            val d = today - i * DAY_MS
            if (weekdayFormats.any { it.format(d).equals(t, ignoreCase = true) }) return d
        }
        for (f in formats) {
            val pos = java.text.ParsePosition(0)
            val parsed = runCatching { f.parse(t, pos) }.getOrNull() ?: continue
            if (pos.index != t.length) continue // the whole text must be the date
            val c = Calendar.getInstance().apply { time = parsed }
            if (!f.toPattern().contains("y")) {
                c.set(Calendar.YEAR, now.get(Calendar.YEAR))
                if (c.timeInMillis > now.timeInMillis + DAY_MS) c.add(Calendar.YEAR, -1)
            }
            return startOfDay(c.timeInMillis)
        }
        return null
    }

    /** True when the screen has a typing box in its lower half, the sign of an open chat. */
    fun hasTypingBox(root: AccessibilityNodeInfo, height: Int): Boolean {
        val all = ArrayList<N>()
        collect(root, all, 0)
        return all.any { it.node.isEditable && it.r.top > height * 0.5 } || findEditable(root, height) != null
    }

    private val dividerTime = Regex(
        "^(.*?)[,\\s]*(?:\\bat\\s+)?(\\d{1,2}[:.]\\d{2}(?:\\s*[AaPp]\\.?\\s?[Mm]\\.?)?)$",
        RegexOption.IGNORE_CASE,
    )

    /**
     * A divider with a date and a time ("Today 5:43 PM", "Yesterday at 9:02 PM", "FRI AT 3:12 PM",
     * "Dec 13, 2026, 4:05 PM"): its time, and whether its day was named. A time alone means today.
     * Called from one thread only.
     */
    fun parseDateTime(raw: String): Pair<Long, Boolean>? {
        val t = Text.clean(raw)
        if (t.isEmpty() || t.length > 40) return null
        val m = dividerTime.matchEntire(t) ?: return null
        val dayPart = m.groupValues[1].trim().trimEnd(',').trim()
            .replace(Regex("\\s+at$", RegexOption.IGNORE_CASE), "").trim()
        if (dayPart.isEmpty()) {
            // A bare time is a bubble's own time in most apps; only a centred one is a divider.
            return toEpoch(m.groupValues[2], null)?.let { it to false }
        }
        val day = parseDate(dayPart) ?: return null
        return toEpoch(m.groupValues[2], day)?.let { it to true }
    }

    private fun toEpoch(time: String, day: Long?): Long? {
        val m = timeRe.matchEntire(time.trim()) ?: return null
        var h = m.groupValues[1].toInt()
        val min = m.groupValues[2].toInt()
        val ampm = m.groupValues[3].lowercase(Locale.ROOT)
        if (h > 23 || min > 59) return null
        if (ampm == "p" && h < 12) h += 12
        if (ampm == "a" && h == 12) h = 0
        val base = day ?: startOfDay(System.currentTimeMillis())
        var ts = base + h * 60 * 60 * 1000L + min * 60 * 1000L
        // No divider visible: a time later than now must be from yesterday.
        if (day == null && ts > System.currentTimeMillis() + 5 * 60 * 1000L) ts -= DAY_MS
        return ts
    }

    private fun startOfDay(epoch: Long): Long = Calendar.getInstance().apply {
        timeInMillis = epoch
        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    private const val DAY_MS = 24L * 60 * 60 * 1000
}
