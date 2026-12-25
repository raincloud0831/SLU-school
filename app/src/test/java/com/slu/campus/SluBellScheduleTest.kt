package com.slu.campus

import com.slu.campus.domain.BuildingScheduleGroup
import com.slu.campus.domain.CourseTimeOverride
import com.slu.campus.domain.SluBellSchedule
import com.slu.campus.domain.calculateMonthlyBorrowProgress
import com.slu.campus.online.LibraryHistoryItem
import com.slu.campus.online.LibraryLoan
import com.slu.campus.online.XqeCourse
import com.slu.campus.online.XqePeriodTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.YearMonth

class SluBellScheduleTest {

    private fun course(
        room: String,
        startSection: Int,
        endSection: Int,
        startTime: String = "08:00",
        endTime: String = "09:35",
    ): XqeCourse = XqeCourse(
        id = "c-$startSection-$endSection",
        weekday = 1,
        name = "测试课程",
        teacher = "张老师",
        room = room,
        sectionsText = "$startSection-$endSection",
        startSection = startSection,
        endSection = endSection,
        startTime = startTime,
        endTime = endTime,
        weeksText = "1-16周",
        teachingClass = "",
        courseCode = "CS101",
    )

    @Test
    fun `detects all four SLU building schedule groups accurately`() {
        assertEquals(BuildingScheduleGroup.BUILDING_A, SluBellSchedule.detectBuildingGroup("A203"))
        assertEquals(BuildingScheduleGroup.BUILDING_A, SluBellSchedule.detectBuildingGroup("信息楼 A305"))
        assertEquals(BuildingScheduleGroup.BUILDING_A, SluBellSchedule.detectBuildingGroup("Ａ楼101"))

        assertEquals(BuildingScheduleGroup.BUILDING_DEHK, SluBellSchedule.detectBuildingGroup("D301"))
        assertEquals(BuildingScheduleGroup.BUILDING_DEHK, SluBellSchedule.detectBuildingGroup("明德楼 E202"))
        assertEquals(BuildingScheduleGroup.BUILDING_DEHK, SluBellSchedule.detectBuildingGroup("H楼405"))
        assertEquals(BuildingScheduleGroup.BUILDING_DEHK, SluBellSchedule.detectBuildingGroup("K-108"))

        assertEquals(BuildingScheduleGroup.BUILDING_BCFGQ, SluBellSchedule.detectBuildingGroup("博学楼 B203"))
        assertEquals(BuildingScheduleGroup.BUILDING_BCFGQ, SluBellSchedule.detectBuildingGroup("C108"))
        assertEquals(BuildingScheduleGroup.BUILDING_BCFGQ, SluBellSchedule.detectBuildingGroup("F楼201"))
        assertEquals(BuildingScheduleGroup.BUILDING_BCFGQ, SluBellSchedule.detectBuildingGroup("G302"))
        assertEquals(BuildingScheduleGroup.BUILDING_BCFGQ, SluBellSchedule.detectBuildingGroup("Q105"))

        assertEquals(BuildingScheduleGroup.BUILDING_KANGYANG_LAB, SluBellSchedule.detectBuildingGroup("康养1号楼201"))
        assertEquals(BuildingScheduleGroup.BUILDING_KANGYANG_LAB, SluBellSchedule.detectBuildingGroup("康养2号楼305"))
        assertEquals(BuildingScheduleGroup.BUILDING_KANGYANG_LAB, SluBellSchedule.detectBuildingGroup("实验实训楼401"))
        assertEquals(BuildingScheduleGroup.BUILDING_KANGYANG_LAB, SluBellSchedule.detectBuildingGroup("智能实训中心"))

        assertNull(SluBellSchedule.detectBuildingGroup(""))
        assertNull(SluBellSchedule.detectBuildingGroup("操场"))
    }

    @Test
    fun `applies exact per-building bell times including 4th 5th 7th and evening sections`() {
        val fallback = mapOf(
            1 to XqePeriodTime(1, "08:00", "08:45"),
            2 to XqePeriodTime(2, "08:50", "09:35"),
        )
        // A楼: 1-2 = 08:15-09:50, 3-4 = 10:05-11:40, 5-6 = 13:35-15:10, 7-8 = 15:20-16:55
        val a12 = SluBellSchedule.resolveCourse(course("A201", 1, 2), emptyMap(), fallback)
        assertEquals("08:15", a12.course.startTime)
        assertEquals("09:50", a12.course.endTime)
        val a34 = SluBellSchedule.resolveCourse(course("A201", 3, 4), emptyMap(), fallback)
        assertEquals("10:05", a34.course.startTime)
        assertEquals("11:40", a34.course.endTime)
        val a56 = SluBellSchedule.resolveCourse(course("A201", 5, 6), emptyMap(), fallback)
        assertEquals("13:35", a56.course.startTime)
        assertEquals("15:10", a56.course.endTime)

        // DEHK楼: 1-2 = 08:10-09:45, 7-8 = 15:15-16:50
        val d12 = SluBellSchedule.resolveCourse(course("H302", 1, 2), emptyMap(), fallback)
        assertEquals("08:10", d12.course.startTime)
        assertEquals("09:45", d12.course.endTime)
        val d78 = SluBellSchedule.resolveCourse(course("E102", 7, 8), emptyMap(), fallback)
        assertEquals("15:15", d78.course.startTime)
        assertEquals("16:50", d78.course.endTime)

        // BCFGQ楼: 4th ends 11:45 (starts 11:00), 5-6 = 13:40-15:15, 7-8 = 15:25-17:00
        val b34 = SluBellSchedule.resolveCourse(course("B203", 3, 4), emptyMap(), fallback)
        assertEquals("10:05", b34.course.startTime)
        assertEquals("11:45", b34.course.endTime)
        val b56 = SluBellSchedule.resolveCourse(course("Q101", 5, 6), emptyMap(), fallback)
        assertEquals("13:40", b56.course.startTime)
        assertEquals("15:15", b56.course.endTime)
        val b78 = SluBellSchedule.resolveCourse(course("C108", 7, 8), emptyMap(), fallback)
        assertEquals("15:25", b78.course.startTime)
        assertEquals("17:00", b78.course.endTime)

        // 康养/实验实训楼: 5-6 = 13:30-15:05, 7-8 = 15:20-16:55 (afternoon break 15min)
        val k56 = SluBellSchedule.resolveCourse(course("实验实训楼301", 5, 6), emptyMap(), fallback)
        assertEquals("13:30", k56.course.startTime)
        assertEquals("15:05", k56.course.endTime)
        val k78 = SluBellSchedule.resolveCourse(course("康养1号楼202", 7, 8), emptyMap(), fallback)
        assertEquals("15:20", k78.course.startTime)
        assertEquals("16:55", k78.course.endTime)

        // Evening 9-12 unified across all buildings
        val eve = SluBellSchedule.resolveCourse(course("D101", 9, 10), emptyMap(), fallback)
        assertEquals("18:00", eve.course.startTime)
        assertEquals("19:35", eve.course.endTime)
        val eve1112 = SluBellSchedule.resolveCourse(course("A101", 11, 12), emptyMap(), fallback)
        assertEquals("19:40", eve1112.course.startTime)
        assertEquals("21:15", eve1112.course.endTime)
    }

    @Test
    fun `missing room falls back to default and manual override resolves building time`() {
        val fallback = mapOf(
            1 to XqePeriodTime(1, "08:00", "08:45"),
            2 to XqePeriodTime(2, "08:50", "09:35"),
        )
        val noRoom = course("", 1, 2)
        val defaultResolved = SluBellSchedule.resolveCourse(noRoom, emptyMap(), fallback)
        assertTrue(defaultResolved.needsRoomInput)
        assertNull(defaultResolved.buildingGroup)
        assertEquals("08:00", defaultResolved.course.startTime)
        assertEquals("09:35", defaultResolved.course.endTime)

        val key = SluBellSchedule.courseRoomKey(noRoom)
        val manualResolved = SluBellSchedule.resolveCourse(noRoom, mapOf(key to "H204"), fallback)
        assertFalse(manualResolved.needsRoomInput)
        assertTrue(manualResolved.isCustomRoom)
        assertEquals(BuildingScheduleGroup.BUILDING_DEHK, manualResolved.buildingGroup)
        assertEquals("H204", manualResolved.course.room)
        assertEquals("08:10", manualResolved.course.startTime)
        assertEquals("09:45", manualResolved.course.endTime)
        assertEquals("8:10-9:45", SluBellSchedule.compactTimeRange(manualResolved.course))
    }

    @Test
    fun `custom start and end time overrides building schedule and validates 24h clock format`() {
        assertEquals("08:15", SluBellSchedule.normalizeClockTime("8:15"))
        assertEquals("08:15", SluBellSchedule.normalizeClockTime("08:15"))
        assertEquals("14:30", SluBellSchedule.normalizeClockTime("１４：３０"))
        assertNull(SluBellSchedule.normalizeClockTime("24:00"))
        assertNull(SluBellSchedule.normalizeClockTime("08:60"))
        assertNull(SluBellSchedule.normalizeClockTime("abc"))
        assertNull(SluBellSchedule.parseTimeOverride("10:00", "10:00"))
        assertNull(SluBellSchedule.parseTimeOverride("11:00", "09:30"))

        val valid = SluBellSchedule.parseTimeOverride("8:30", "10:05")
        assertEquals(CourseTimeOverride("08:30", "10:05"), valid)

        val fallback = mapOf(
            1 to XqePeriodTime(1, "08:00", "08:45"),
            2 to XqePeriodTime(2, "08:50", "09:35"),
        )
        val aCourse = course("A201", 1, 2)
        val key = SluBellSchedule.courseRoomKey(aCourse)
        val overridden = SluBellSchedule.resolveCourse(
            course = aCourse,
            customRooms = emptyMap(),
            fallbackPeriods = fallback,
            customTimes = mapOf(key to valid!!),
        )
        assertTrue(overridden.isCustomTime)
        assertEquals(BuildingScheduleGroup.BUILDING_A, overridden.buildingGroup)
        assertEquals("08:30", overridden.course.startTime)
        assertEquals("10:05", overridden.course.endTime)

        // Clearing custom time falls back cleanly to building schedule
        val restored = SluBellSchedule.resolveCourse(aCourse, emptyMap(), fallback, emptyMap())
        assertFalse(restored.isCustomTime)
        assertEquals("08:15", restored.course.startTime)
        assertEquals("09:50", restored.course.endTime)

        assertEquals("08:10-09:45", SluBellSchedule.previewBuildingTimeRange(aCourse, "H204", fallback))
    }

    @Test
    fun `formats building and classroom names uniformly into compact codes like A000 and D02`() {
        assertEquals("A000", SluBellSchedule.formatRoomDisplay("A楼000"))
        assertEquals("A000", SluBellSchedule.formatRoomDisplay("Ａ楼 ０００室"))
        assertEquals("D02", SluBellSchedule.formatRoomDisplay("明德楼 D-02"))
        assertEquals("D02", SluBellSchedule.formatRoomDisplay("d楼02教室"))
        assertEquals("B203", SluBellSchedule.formatRoomDisplay("博学楼 B203"))
        assertEquals("A305", SluBellSchedule.formatRoomDisplay("信息楼 A305"))
        assertEquals("C108", SluBellSchedule.formatRoomDisplay("教学楼C-108"))
        // Non-letter buildings and special venues remain intact.
        assertEquals("康养1号楼201", SluBellSchedule.formatRoomDisplay("康养1号楼201"))
        assertEquals("实验实训楼305", SluBellSchedule.formatRoomDisplay("实验实训楼305"))
        assertEquals("A楼", SluBellSchedule.formatRoomDisplay("A楼"))
        assertEquals("操场", SluBellSchedule.formatRoomDisplay("操场"))
        assertEquals("3D打印实验室", SluBellSchedule.formatRoomDisplay("3D打印实验室"))

        val resolved = SluBellSchedule.resolveCourse(course("博学楼 B203", 3, 4), emptyMap(), emptyMap())
        assertEquals("B203", resolved.course.room)
        assertEquals("10:05", resolved.course.startTime)
        assertEquals("11:45", resolved.course.endTime)
    }

    @Test
    fun `monthly library borrow progress supports mode switch and counts renewed books only once`() {
        val month = YearMonth.of(2026, 12)
        val loans = listOf(
            // Renewed twice in Dec (original borrow 12-01, renewed 12-10 & 12-18)
            LibraryLoan("k1", "高等数学", "O13 1", "一楼", 2, "2026-12-18 10:00:00", "2027-02-18"),
            // Never-renewed active loan in Dec (missing from OPAC history page)
            LibraryLoan("k2", "线性代数", "O15 2", "二楼", 0, "2026/12/5", "2027-01-05"),
            // Borrowed in Nov, renewed in Dec (still unreturned)
            LibraryLoan("k3", "跨月续借未还书", "TP1 3", "三楼", 1, "2026-12-12 09:30:00", "2027-01-12"),
        )
        val history = listOf(
            // Two chained renewal rows in history for the same copy O13 1 — MUST count only once!
            LibraryHistoryItem("高等数学", "O13 1", "2026-12-01 08:00:00", "2026-12-10 09:00:00"),
            LibraryHistoryItem("高等数学", "O13 1", "2026-12-10 09:00:00", "2026-12-18 10:00:00"),
            // Original Nov borrow + Dec renewal for TP1 3 (slash date format to verify tolerance)
            LibraryHistoryItem("跨月续借未还书", "TP1 3", "2026-11-12 08:00:00", "2026/12/12 9:30:00"),
            // Returned book borrowed in Dec (renewed once before return — MUST count only once!)
            LibraryHistoryItem("算法导论", "TP3 9", "2026-12-02 09:00:00", "2026-12-06 10:00:00"),
            LibraryHistoryItem("算法导论", "TP3 9", "2026-12-06 10:00:00", "2026-12-15 11:00:00"),
            // Returned book from Nov (must NOT count in either mode)
            LibraryHistoryItem("历史旧书", "H1 1", "2026-11-15", "2026-11-25"),
        )

        // Mode 1 (default): include all currently unreturned books + target-month returns, renewals deduped to 1
        val withUnreturned = calculateMonthlyBorrowProgress(
            loans = loans,
            history = history,
            goal = 12,
            targetMonth = month,
            includesHistory = true,
            includeAllUnreturned = true,
        )
        // O13 1 (1) + O15 2 (1) + TP1 3 (1) + TP3 9 (1) = 4
        assertEquals(4, withUnreturned.borrowedCount)
        assertEquals(3, withUnreturned.activeUnreturnedCount)
        assertEquals(3, withUnreturned.countedUnreturnedCount)
        assertEquals(1, withUnreturned.returnedThisMonthCount)
        assertEquals(8, withUnreturned.remainingCount)
        assertFalse(withUnreturned.completed)

        // Mode 2: switch off excludes every currently unreturned copy; only returned Dec borrow remains.
        val monthOnly = calculateMonthlyBorrowProgress(
            loans = loans,
            history = history,
            goal = 12,
            targetMonth = month,
            includesHistory = true,
            includeAllUnreturned = false,
        )
        assertEquals(1, monthOnly.borrowedCount)
        assertEquals(3, monthOnly.activeUnreturnedCount)
        assertEquals(0, monthOnly.countedUnreturnedCount)
        assertEquals(1, monthOnly.returnedThisMonthCount)
        assertEquals(11, monthOnly.remainingCount)
        assertFalse(monthOnly.completed)

        val customReached = calculateMonthlyBorrowProgress(
            loans = loans,
            history = history,
            goal = 4,
            targetMonth = month,
            includesHistory = true,
            includeAllUnreturned = true,
        )
        assertEquals(0, customReached.remainingCount)
        assertTrue(customReached.completed)
    }
}
