package com.slu.campus

import com.slu.campus.data.AppearanceConfig
import com.slu.campus.data.Vacation
import com.slu.campus.domain.campusGreeting
import com.slu.campus.ui.components.RefreshDrag
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CampusGreetingTest {
    private fun greeting(day: String, config: AppearanceConfig = AppearanceConfig(), hasClass: Boolean = false) =
        campusGreeting(LocalDate.parse(day), 15, hasClass, config)

    @Test
    fun holidayWeekendAndCalendarBoundaries() {
        assertEquals("元旦快乐", greeting("2027-01-01"))
        assertEquals("周六快乐", greeting("2027-01-09"))
        assertEquals("周日愉快", greeting("2027-01-10"))
        assertEquals("下午好", greeting("2027-01-09", hasClass = true))
        assertEquals("下午好", greeting("2027-05-08"))
        assertEquals("寒假愉快", greeting("2027-01-18"))
        assertEquals("新春快乐", greeting("2027-02-06"))
        assertEquals("寒假愉快", greeting("2027-02-20"))
        assertEquals("周日愉快", greeting("2027-02-21"))
        assertEquals("暑假愉快", greeting("2027-07-12"))
        assertEquals("端午安康", greeting("2027-06-09"))
        assertEquals("中秋快乐", greeting("2027-09-15"))
        assertEquals("国庆快乐", greeting("2027-10-01"))
    }

    @Test
    fun customDatesSurviveBackupAndReplaceDefaults() {
        val config = AppearanceConfig(
            winterBreak = Vacation(LocalDate.parse("2026-12-24"), LocalDate.parse("2027-01-11")),
            summerBreak = Vacation(LocalDate.parse("2027-07-27"), LocalDate.parse("2027-08-18")),
        )
        assertEquals(config, AppearanceConfig.fromJson(config.toJsonString()))
        assertEquals("寒假愉快", greeting("2026-12-24", config))
        assertEquals("元旦快乐", greeting("2027-01-01", config))
        assertEquals("寒假愉快", greeting("2027-01-11", config))
        assertEquals("下午好", greeting("2027-01-18", config))
        assertEquals("暑假愉快", greeting("2027-08-18", config))
        assertNull(AppearanceConfig.fromJson("""{"winterBreak":{"start":"2027-02-21","end":"2027-01-09"}}""").winterBreak)
    }

    @Test
    fun crossedThresholdFiresImmediatelyOnceAndReversalSubtractsDistance() {
        var calls = 0
        val pull = RefreshDrag(156f)
        fun move(delta: Float, busy: Boolean = false) = pull.drag(delta, busy) { calls++ }
        move(120f)
        move(-60f)
        move(95f)
        assertEquals(0, calls)
        move(1f)
        assertEquals(1, calls)
        move(-200f)
        move(300f)
        assertEquals(1, calls)
        pull.finish()
        move(200f, busy = true)
        assertEquals(1, calls)
        pull.finish()
        move(170f)
        assertEquals(2, calls)
    }
}
