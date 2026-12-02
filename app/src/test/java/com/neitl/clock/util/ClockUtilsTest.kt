package com.neitl.clock.util

import com.neitl.clock.data.AlarmItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class ClockUtilsTest {

    private val utc = TimeZone.getTimeZone("UTC")

    private fun utcMillis(year: Int, monthZeroBased: Int, day: Int, hour: Int, minute: Int, second: Int = 0): Long {
        return Calendar.getInstance(utc).apply {
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, monthZeroBased)
            set(Calendar.DAY_OF_MONTH, day)
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, second)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    @Test
    fun oneShotAlarm_sameDayFuture() {
        // 2026-12-02 (Wednesday) 06:30 UTC -> alarm at 07:00 fires same day
        val now = utcMillis(2026, Calendar.DECEMBER, 2, 6, 30)
        val expected = utcMillis(2026, Calendar.DECEMBER, 2, 7, 0)
        assertEquals(expected, ClockUtils.computeNextTriggerMillis(7, 0, emptySet(), now, utc))
    }

    @Test
    fun oneShotAlarm_pastTimeRollsToNextDay() {
        // 2026-12-02 07:00 UTC -> alarm at 07:00 rolls to Dec 3
        val now = utcMillis(2026, Calendar.DECEMBER, 2, 7, 0)
        val expected = utcMillis(2026, Calendar.DECEMBER, 3, 7, 0)
        assertEquals(expected, ClockUtils.computeNextTriggerMillis(7, 0, emptySet(), now, utc))
    }

    @Test
    fun oneShotAlarm_yearRollover() {
        // 2026-12-31 23:45 UTC -> alarm at 00:15 rolls to 2027-01-01 00:15
        val now = utcMillis(2026, Calendar.DECEMBER, 31, 23, 45)
        val expected = utcMillis(2027, Calendar.JANUARY, 1, 0, 15)
        assertEquals(expected, ClockUtils.computeNextTriggerMillis(0, 15, emptySet(), now, utc))
    }

    @Test
    fun weekdayRepeat_sameDayFuture() {
        // 2026-12-02 is Wednesday (ISO 3)
        val now = utcMillis(2026, Calendar.DECEMBER, 2, 6, 0)
        val expected = utcMillis(2026, Calendar.DECEMBER, 2, 7, 30)
        assertEquals(expected, ClockUtils.computeNextTriggerMillis(7, 30, setOf(1, 3, 5), now, utc))
    }

    @Test
    fun weekdayRepeat_skipsToNextMatchingDay() {
        // 2026-12-02 (Wed, ISO 3) 08:00 -> repeat Mon(1), Fri(5) -> fires Fri Dec 4
        val now = utcMillis(2026, Calendar.DECEMBER, 2, 8, 0)
        val expected = utcMillis(2026, Calendar.DECEMBER, 4, 7, 30)
        assertEquals(expected, ClockUtils.computeNextTriggerMillis(7, 30, setOf(1, 5), now, utc))
    }

    @Test
    fun weekdayRepeat_sameWeekdayOnlyRollsSevenDays() {
        // 2026-12-02 (Wed, ISO 3) 09:00 -> repeat Wed(3) at 07:00 -> next Wed Dec 9
        val now = utcMillis(2026, Calendar.DECEMBER, 2, 9, 0)
        val expected = utcMillis(2026, Calendar.DECEMBER, 9, 7, 0)
        assertEquals(expected, ClockUtils.computeNextTriggerMillis(7, 0, setOf(3), now, utc))
    }

    @Test
    fun weekdayRepeat_weekendWrapFromFridayToMonday() {
        // 2026-12-04 (Fri, ISO 5) 10:00 -> weekdays (1..5) at 07:00 -> Mon Dec 7
        val now = utcMillis(2026, Calendar.DECEMBER, 4, 10, 0)
        val expected = utcMillis(2026, Calendar.DECEMBER, 7, 7, 0)
        assertEquals(expected, ClockUtils.computeNextTriggerMillis(7, 0, ClockUtils.WEEKDAYS, now, utc))
    }

    @Test
    fun snoozeMath_addsFiveMinutes() {
        val now = utcMillis(2026, Calendar.DECEMBER, 2, 7, 0, 15)
        val snoozed = ClockUtils.computeSnoozeTriggerMillis(now, 5)
        assertEquals(now + 5L * 60_000L, snoozed)
    }

    @Test
    fun countdownFormatting() {
        assertEquals("сейчас", ClockUtils.formatCountdown(0L))
        assertEquals("через <1м", ClockUtils.formatCountdown(30_000L))
        assertEquals("через 45м", ClockUtils.formatCountdown(45L * 60_000L))
        assertEquals("через 2ч", ClockUtils.formatCountdown(2L * 3600_000L))
        assertEquals("через 2ч 15м", ClockUtils.formatCountdown((2L * 60L + 15L) * 60_000L))
        assertEquals("через 1д 3ч", ClockUtils.formatCountdown((27L * 60L) * 60_000L))
    }

    @Test
    fun timerFormattingAndParsing() {
        assertEquals("00:00", ClockUtils.formatTimerMillis(0L))
        assertEquals("00:01", ClockUtils.formatTimerMillis(150L))
        assertEquals("05:00", ClockUtils.formatTimerMillis(5L * 60_000L))
        assertEquals("01:05:30", ClockUtils.formatTimerMillis(3930_000L))

        assertEquals(300_000L, ClockUtils.parseTimerInput("5"))
        assertEquals(450_000L, ClockUtils.parseTimerInput("07:30"))
        assertEquals(3661_000L, ClockUtils.parseTimerInput("01:01:01"))
        assertNull(ClockUtils.parseTimerInput(""))
        assertNull(ClockUtils.parseTimerInput("00:00"))
        assertNull(ClockUtils.parseTimerInput("10:75"))
        assertNull(ClockUtils.parseTimerInput("abc"))
    }

    @Test
    fun stopwatchFormatting() {
        assertEquals("00:00.00", ClockUtils.formatStopwatchMillis(0L))
        assertEquals("00:01.25", ClockUtils.formatStopwatchMillis(1250L))
        assertEquals("02:05.09", ClockUtils.formatStopwatchMillis(125_090L))
        assertEquals("01:00:00.00", ClockUtils.formatStopwatchMillis(3600_000L))
    }

    @Test
    fun alarmJsonSerializationRoundTrip() {
        val input = listOf(
            AlarmItem(id = 2, hour = 8, minute = 30, repeatDays = setOf(6, 7), label = "Выходные", enabled = false),
            AlarmItem(id = 1, hour = 7, minute = 0, repeatDays = setOf(1, 2, 3, 4, 5), label = "Работа", enabled = true)
        )
        val json = ClockUtils.alarmsToJson(input)
        val decoded = ClockUtils.alarmsFromJson(json)
        assertEquals(2, decoded.size)
        // Decoded list is sorted by hour, minute, id
        assertEquals(1, decoded[0].id)
        assertEquals(7, decoded[0].hour)
        assertEquals(0, decoded[0].minute)
        assertEquals(setOf(1, 2, 3, 4, 5), decoded[0].repeatDays)
        assertEquals("Работа", decoded[0].label)
        assertTrue(decoded[0].enabled)

        assertEquals(2, decoded[1].id)
        assertEquals(8, decoded[1].hour)
        assertEquals(30, decoded[1].minute)
        assertEquals(setOf(6, 7), decoded[1].repeatDays)
        assertEquals("Выходные", decoded[1].label)
        assertEquals(false, decoded[1].enabled)

        // Malformed JSON returns empty list safely
        assertTrue(ClockUtils.alarmsFromJson("{bad json").isEmpty())
        assertTrue(ClockUtils.alarmsFromJson(null).isEmpty())
    }
}
