package app.whoops

import app.whoops.rest.TapGate
import app.whoops.strap.EventTime
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TapGateTest {
    private val start = 1_790_000_000L

    @Test
    fun aNewTapCountsOnce() {
        val g = TapGate()
        val t = EventTime(start + 10, 5)
        assertTrue(g.accept(t, start + 10, 10_000))
        // The same event again, later (a sync sends it again): no second rest.
        assertFalse(g.accept(t, start + 60, 60_000))
    }

    @Test
    fun twoTapsCloseTogetherCountOnce() {
        val g = TapGate()
        assertTrue(g.accept(EventTime(start + 10, 0), start + 10, 10_000))
        assertFalse(g.accept(EventTime(start + 11, 0), start + 11, 11_000))
        assertTrue(g.accept(EventTime(start + 16, 0), start + 16, 16_000))
    }

    @Test
    fun aTapJustAfterAVibrationDoesNotCount() {
        val g = TapGate()
        // Start in the app at 10 s: the strap vibrates and sends a tap 2 s later.
        g.hold(10_000)
        val echo = EventTime(start + 12, 0)
        assertFalse(g.accept(echo, start + 12, 12_000))
        assertFalse(g.accept(echo, start + 70, 70_000))
        assertTrue(g.accept(EventTime(start + 16, 0), start + 16, 16_000))
    }

    @Test
    fun aTapRefusedByThePauseDoesNotCountWhenItComesAgain() {
        val g = TapGate()
        val a = EventTime(start + 10, 0)
        val b = EventTime(start + 11, 0)
        assertTrue(g.accept(a, start + 10, 10_000))
        assertFalse(g.accept(b, start + 11, 11_000))
        // A sync sends both again a minute later.
        assertFalse(g.accept(a, start + 70, 70_000))
        assertFalse(g.accept(b, start + 70, 70_500))
    }

    @Test
    fun aTapFromBeforeTheStartDoesNotCount() {
        val g = TapGate()
        assertFalse(g.accept(EventTime(start - 600, 0), start + 5, 5_000))
    }

    @Test
    fun anOldTapDoesNotCount() {
        val g = TapGate()
        assertFalse(g.accept(EventTime(start + 100, 0), start + 1000, 1_000_000))
    }

    @Test
    fun aSmallClockDifferenceIsAccepted() {
        val g = TapGate()
        // The strap clock is 40 s behind the phone, just after the start.
        assertTrue(g.accept(EventTime(start - 35, 0), start + 5, 5_000))
    }

    @Test
    fun aTapWithNoTimeCountsAfterAPause() {
        val g = TapGate()
        assertTrue(g.accept(null, start, 1_000))
        assertFalse(g.accept(null, start, 1_500))
        assertTrue(g.accept(null, start, 7_000))
    }

    @Test
    fun aStrapWithNoSetClockStillWorks() {
        val g = TapGate()
        assertTrue(g.accept(EventTime(1_000, 0), start + 1, 1_000))
        assertTrue(g.accept(EventTime(1_000, 0), start + 7, 7_000))
    }

    @Test
    fun theTapThatStopsAnAlarmDoesNotCount() {
        val g = TapGate()
        g.alarm(EventTime(start + 100, 0), start + 100)
        assertFalse(g.accept(EventTime(start + 120, 0), start + 120, 120_000))
        // A second try some seconds later, while the alarm can still ring.
        assertFalse(g.accept(EventTime(start + 130, 0), start + 130, 130_000))
        assertTrue(g.accept(EventTime(start + 401, 0), start + 401, 401_000))
    }

    @Test
    fun aStoredAlarmDoesNotStopATapOfThisMoment() {
        val g = TapGate()
        // During a sync, the strap sends the alarm of this morning again.
        g.alarm(EventTime(start - 30_000, 0), start + 50)
        assertTrue(g.accept(EventTime(start + 60, 0), start + 60, 60_000))
    }

    @Test
    fun anAlarmWithNoTimeIsOfThisMoment() {
        val g = TapGate()
        g.alarm(null, start + 100)
        assertFalse(g.accept(null, start + 110, 110_000))
        assertFalse(g.accept(EventTime(start + 112, 0), start + 112, 112_000))
        assertTrue(g.accept(null, start + 401, 401_000))
    }

    @Test
    fun withTwiceOneTapDoesNotCount() {
        val g = TapGate()
        assertFalse(g.accept(EventTime(start + 10, 0), start + 10, 10_000, twice = true))
        // A second tap after the window is a new first tap.
        assertFalse(g.accept(EventTime(start + 14, 0), start + 14, 14_000, twice = true))
    }

    @Test
    fun withTwiceTwoTapsCloseTogetherCount() {
        val g = TapGate()
        assertFalse(g.accept(EventTime(start + 10, 0), start + 10, 10_000, twice = true))
        assertTrue(g.accept(EventTime(start + 11, 0), start + 11, 11_500, twice = true))
        // During the pause, a tap does not arm the gate.
        assertFalse(g.accept(EventTime(start + 13, 0), start + 13, 13_000, twice = true))
        assertFalse(g.accept(EventTime(start + 17, 0), start + 17, 17_000, twice = true))
        assertTrue(g.accept(EventTime(start + 18, 0), start + 18, 18_000, twice = true))
    }

    @Test
    fun withTwiceTheSameTapAgainDoesNotCount() {
        val g = TapGate()
        val t = EventTime(start + 10, 0)
        assertFalse(g.accept(t, start + 10, 10_000, twice = true))
        assertFalse(g.accept(t, start + 10, 10_200, twice = true))
    }

    @Test
    fun withTwiceAVibrationClearsTheFirstTap() {
        val g = TapGate()
        assertFalse(g.accept(EventTime(start + 10, 0), start + 10, 10_000, twice = true))
        g.hold(10_500)
        assertFalse(g.accept(EventTime(start + 16, 0), start + 16, 16_000, twice = true))
        assertTrue(g.accept(EventTime(start + 17, 0), start + 17, 17_000, twice = true))
    }

    @Test
    fun aStoredAlarmDoesNotReplaceTheAlarmThatRings() {
        val g = TapGate()
        g.alarm(EventTime(start + 100, 0), start + 100)
        g.alarm(EventTime(start - 30_000, 0), start + 105)
        assertFalse(g.accept(EventTime(start + 120, 0), start + 120, 120_000))
    }

    @Test
    fun manyOldTapsDoNotMakeACountedTapNewAgain() {
        val g = TapGate()
        val t = EventTime(start + 10, 0)
        assertTrue(g.accept(t, start + 10, 10_000))
        for (i in 0 until 40) assertFalse(g.accept(EventTime(start - 50_000 + i * 60, 0), start + 60, 60_000))
        assertFalse(g.accept(t, start + 60, 60_000))
    }

    @Test
    fun aPhoneClockThatGoesBackDoesNotStopTheTaps() {
        val g = TapGate()
        // Whoops started when the phone clock was 1 h ahead. Then the clock was corrected.
        g.listen(1_000)
        assertTrue(g.accept(EventTime(start - 3_600, 0), start - 3_600, 20_000))
    }

    @Test
    fun offAndOnDoesNotMakeATapNewAgain() {
        val g = TapGate()
        val t = EventTime(start + 10, 0)
        assertTrue(g.accept(t, start + 10, 10_000))
        g.listen(30_000)
        assertFalse(g.accept(t, start + 70, 70_000))
    }

    @Test
    fun aTapFromLongBeforeTheSwitchOnDoesNotCount() {
        val g = TapGate()
        g.listen(500_000)
        assertFalse(g.accept(EventTime(start + 300, 0), start + 510, 510_000))
    }

    @Test
    fun anAlarmFromAWrongClockDoesNotHideTheNextAlarm() {
        val g = TapGate()
        g.alarm(null, start + 86_400)
        g.alarm(EventTime(start + 600, 0), start + 600)
        assertFalse(g.accept(EventTime(start + 610, 0), start + 610, 610_000))
    }
}
