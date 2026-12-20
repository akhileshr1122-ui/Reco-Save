package com.haloapps.reco.capture

import android.app.Application
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Calendar

/** The date-and-time dividers Instagram and Messenger show above each run of messages. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class ScreenParserDateTest {
    private fun cal(ts: Long) = Calendar.getInstance().apply { timeInMillis = ts }

    @Test
    fun todayWithTime() {
        val (ts, known) = ScreenParser.parseDateTime("Today 5:43 PM")!!
        val c = cal(ts)
        assertTrue(known)
        assertEquals(17, c.get(Calendar.HOUR_OF_DAY))
        assertEquals(43, c.get(Calendar.MINUTE))
        assertEquals(Calendar.getInstance().get(Calendar.DAY_OF_YEAR), c.get(Calendar.DAY_OF_YEAR))
    }

    @Test
    fun yesterdayAt() {
        val (ts, known) = ScreenParser.parseDateTime("Yesterday at 9:02 PM")!!
        val y = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -1) }
        assertTrue(known)
        assertEquals(y.get(Calendar.DAY_OF_YEAR), cal(ts).get(Calendar.DAY_OF_YEAR))
        assertEquals(21, cal(ts).get(Calendar.HOUR_OF_DAY))
    }

    @Test
    fun weekdayUpperCaseAt() {
        // Messenger: "FRI AT 3:12 PM". Whatever today is, it is a day within the last week.
        val days = listOf("MON", "TUE", "WED", "THU", "FRI", "SAT", "SUN")
        val today = String.format(java.util.Locale.US, "%ta", java.util.Date()).uppercase()
        val other = days.first { it != today }
        val r = ScreenParser.parseDateTime("$other AT 3:12 PM")
        assertNotNull(r)
        assertTrue(r!!.second)
        assertEquals(15, cal(r.first).get(Calendar.HOUR_OF_DAY))
        assertTrue(r.first < System.currentTimeMillis())
    }

    @Test
    fun fullDateWithTime() {
        val (ts, known) = ScreenParser.parseDateTime("Dec 13, 2026, 4:05 PM")!!
        val c = cal(ts)
        assertTrue(known)
        assertEquals(2026, c.get(Calendar.YEAR))
        assertEquals(Calendar.DECEMBER, c.get(Calendar.MONTH))
        assertEquals(13, c.get(Calendar.DAY_OF_MONTH))
        assertEquals(16, c.get(Calendar.HOUR_OF_DAY))
        assertEquals(5, c.get(Calendar.MINUTE))
    }

    @Test
    fun bareTimeHasNoKnownDay() {
        val r = ScreenParser.parseDateTime("5:43 PM")
        assertNotNull(r)
        assertFalse(r!!.second)
    }

    @Test
    fun messagesAreNotDividers() {
        assertNull(ScreenParser.parseDateTime("Hello"))
        assertNull(ScreenParser.parseDateTime("I can do 400 cash tomorrow if its ok for you?"))
        assertNull(ScreenParser.parseDateTime("Meet me at the station at 5:30 PM please"))
    }
}
