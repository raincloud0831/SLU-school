package com.slu.campus

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.slu.campus.online.AliyunStsCredentials
import com.slu.campus.online.EvaluateApplyPayload
import com.slu.campus.online.EvaluateApplyResult
import com.slu.campus.online.EvaluateAttachment
import com.slu.campus.online.EvaluateOption
import com.slu.campus.online.EvaluateProjectDetail
import com.slu.campus.online.EvaluateProjectItem
import com.slu.campus.online.EvaluateRequestRecord
import com.slu.campus.online.EvaluateUpdatePayload
import com.slu.campus.online.OfflineCacheStore
import com.slu.campus.online.OnlineStore
import com.slu.campus.online.SecondClassroomAchievementDetail
import com.slu.campus.online.SecondClassroomAchievementTag
import com.slu.campus.online.SecondClassroomActivity
import com.slu.campus.online.SecondClassroomAnnouncement
import com.slu.campus.online.SecondClassroomApiException
import com.slu.campus.online.SecondClassroomBanner
import com.slu.campus.online.SecondClassroomClassifyScore
import com.slu.campus.online.SecondClassroomCreditSummary
import com.slu.campus.online.SecondClassroomDraftAttachment
import com.slu.campus.online.SecondClassroomExamItem
import com.slu.campus.online.SecondClassroomModuleEntry
import com.slu.campus.online.SecondClassroomModuleFlags
import com.slu.campus.online.SecondClassroomModules
import com.slu.campus.online.SecondClassroomOrgItem
import com.slu.campus.online.SecondClassroomPage
import com.slu.campus.online.SecondClassroomRankItem
import com.slu.campus.online.SecondClassroomRemote
import com.slu.campus.online.SecondClassroomReportPop
import com.slu.campus.online.SecondClassroomRewardPenalty
import com.slu.campus.online.SecondClassroomSchool
import com.slu.campus.online.SecondClassroomSelfRank
import com.slu.campus.online.SecondClassroomSession
import com.slu.campus.online.SecondClassroomSiteApply
import com.slu.campus.online.SecondClassroomTermScore
import com.slu.campus.online.SecondClassroomWaysConvert
import com.slu.campus.online.XqeBuildingFreeRoomsResult
import com.slu.campus.online.XqeClassroomBuilding
import com.slu.campus.online.XqeClassroomSchedule
import com.slu.campus.online.XqeCourse
import com.slu.campus.online.XqeCourseSearchItem
import com.slu.campus.online.XqeExamItem
import com.slu.campus.online.XqeExamRound
import com.slu.campus.online.XqeEvaluationForm
import com.slu.campus.online.XqeEvaluationOption
import com.slu.campus.online.XqeEvaluationQuestion
import com.slu.campus.online.XqeEvaluationSection
import com.slu.campus.online.XqeEvaluationSubmitResult
import com.slu.campus.online.XqeEvaluationTask
import com.slu.campus.online.XqeEvaluationTaskList
import com.slu.campus.online.XqeFreeClassroom
import com.slu.campus.online.XqeGradeFlag
import com.slu.campus.online.XqeGradeSummary
import com.slu.campus.online.XqeJwBellPeriod
import com.slu.campus.online.XqeJwRemote
import com.slu.campus.online.XqeLevelExamItem
import com.slu.campus.online.XqePeriodTime
import com.slu.campus.online.XqePlanPracticeGroup
import com.slu.campus.online.XqePlanPracticeItem
import com.slu.campus.online.XqePlanTermGroup
import com.slu.campus.online.XqePlanTheoryCourse
import com.slu.campus.online.XqeRemote
import com.slu.campus.online.XqeSchool
import com.slu.campus.online.XqeSchoolCalendar
import com.slu.campus.online.XqeSession
import com.slu.campus.online.XqeSlotStatus
import com.slu.campus.online.XqeTeacherRef
import com.slu.campus.online.XqeTerm
import com.slu.campus.online.XqeTrainingPlan
import com.slu.campus.online.XqeWeek
import com.slu.campus.ui.CampusViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SecondClassroomAndAcademicVmTest {

    private lateinit var app: Application
    private lateinit var fakeSc: FakeSecondClassroomRemote
    private lateinit var fakeXqe: FakeXqeRemoteForTests
    private lateinit var fakeJw: FakeXqeJwRemote

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        app = ApplicationProvider.getApplicationContext()
        listOf("slu_online_prefs", "slu_secure_store", "slu_campus_prefs", OfflineCacheStore.PREFS_NAME).forEach { name ->
            app.getSharedPreferences(name, Context.MODE_PRIVATE).edit().clear().commit()
        }
        fakeSc = FakeSecondClassroomRemote()
        fakeXqe = FakeXqeRemoteForTests()
        fakeJw = FakeXqeJwRemote()
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun newVm(
        xqeRemote: XqeRemote = fakeXqe,
        scRemote: SecondClassroomRemote = fakeSc,
        jwRemote: XqeJwRemote = fakeJw,
    ): CampusViewModel = CampusViewModel(
        application = app,
        qzxyRemote = FakeQzxyRemoteForTests(),
        xqeRemote = xqeRemote,
        autoSync = false,
        bleClient = FakeBleClientForTests(),
        yktRemote = FakeYktRemoteForTests(),
        libraryRemote = FakeLibraryRemoteForTests(),
        secondClassroomRemote = scRemote,
        xqeJwRemote = jwRemote,
    )

    @Test
    fun `second classroom login stores encrypted token without password degrades partial failures and clears on 10001`() {
        fakeSc.bannersFailure = IllegalStateException("轮播超时")
        val vm = newVm()
        vm.submitSecondClassroomLogin("20240001", "plain-pass")

        val sc = vm.uiState.value.secondClassroom
        assertTrue(sc.isLoggedIn)
        assertEquals("tok-sc-1", sc.session?.token)
        assertEquals("林知夏", sc.session?.userName)
        assertTrue(sc.homeLoaded)
        // Partial failure in banners does not prevent modules/achievement from rendering
        assertEquals(1, sc.modules.schoolServices.size)
        assertEquals(24.0, sc.achievement?.totalValue ?: 0.0, 0.001)
        assertEquals(1, sc.homePartialErrors.size)

        // Token persisted in encrypted OnlineStore; plaintext password never stored anywhere
        val stored = OnlineStore(app).loadOnlineState()
        assertEquals("tok-sc-1", stored.secondClassroomSession?.token)
        val rawVault = app.getSharedPreferences("slu_secure_store", Context.MODE_PRIVATE).all.toString()
        assertFalse(rawVault.contains("plain-pass"))

        // 10001 clears session cleanly and prompts re-login
        fakeSc.expireNextRequest = true
        vm.loadSecondClassroomRewards(force = true)
        assertFalse(vm.uiState.value.secondClassroom.isLoggedIn)
        assertTrue(vm.uiState.value.secondClassroom.sessionExpired)
        assertNull(OnlineStore(app).loadOnlineState().secondClassroomSession)
    }

    @Test
    fun `second classroom dry-run mutation preview never triggers live remote writes`() {
        val vm = newVm()
        val preview = vm.previewSecondClassroomMutation(
            actionLabel = "活动个人报名",
            endpointPath = "activity/enroll/person",
            payload = linkedMapOf("activityId" to 621661L),
        )
        assertEquals("活动个人报名", preview.actionLabel)
        assertEquals("activity/enroll/person", preview.endpointPath)
        assertTrue(preview.decodedPayloadJson.contains("621661"))
        assertTrue(preview.wireBytes > 10)
        assertTrue(preview.safetyNote.contains("未向学校服务器发送"))
    }

    @Test
    fun `second classroom submit update repeal delete and enroll flows run cleanly against fake remote`() {
        val vm = newVm()
        vm.submitSecondClassroomLogin("20240001", "plain-pass")

        val uploadedDraft = SecondClassroomDraftAttachment(
            displayName = "proof.pdf",
            sizeBytes = 2048L,
            type = 5,
            uploaded = EvaluateAttachment(0L, "https://example.test/proof.pdf", "1proof.pdf", 2048L, 5),
        )
        var createdId: Long? = null
        var submitErr: String? = null
        vm.submitSecondClassroomEvaluateApply(
            projectId = 150L,
            optionId = 368L,
            startDate = java.time.LocalDate.of(2026, 12, 21),
            endDate = java.time.LocalDate.of(2026, 12, 21),
            report = "真实提交流程单元测试",
            joinNumber = 1,
            relateActivityId = null,
            relateActivityName = "",
            draftAttachments = listOf(uploadedDraft),
        ) { err, id ->
            submitErr = err
            createdId = id
        }
        assertNull(submitErr)
        assertEquals(99001L, createdId)
        assertEquals(1, fakeSc.submittedEvaluatePayloads.size)
        assertEquals(368L, fakeSc.submittedEvaluatePayloads.first().optionId)

        var updateErr: String? = null
        vm.updateSecondClassroomEvaluateApply(
            applyId = 99001L,
            projectId = 150L,
            optionId = 368L,
            startDate = java.time.LocalDate.of(2026, 12, 21),
            endDate = java.time.LocalDate.of(2026, 12, 22),
            report = "修改后的总结报告",
            joinNumber = 1,
            relateActivityId = null,
            relateActivityName = "",
            draftAttachments = listOf(uploadedDraft),
        ) { err -> updateErr = err }
        assertNull(updateErr)
        assertEquals(listOf(99001L), fakeSc.updatedEvaluateIds)

        vm.repealSecondClassroomEvaluateApply(99001L)
        vm.deleteSecondClassroomEvaluateApply(99001L)
        vm.enrollSecondClassroomActivity(621661L)
        assertEquals(listOf(99001L), fakeSc.repealedEvaluateIds)
        assertEquals(listOf(99001L), fakeSc.deletedEvaluateIds)
        assertEquals(listOf(621661L), fakeSc.enrolledActivityIds)
    }

    @Test
    fun `xiqueer academic queries load training plan empty grades and pass oriKsap list dm to detail`() {
        val observedExamDetailTerms = mutableListOf<String>()
        val academicXqe = object : XqeRemote by fakeXqe {
            override suspend fun gradeTerms(session: XqeSession): List<XqeTerm> =
                listOf(XqeTerm("20251", "2025-2026学年第二学期", isCurrent = false))

            override suspend fun grades(session: XqeSession, termCode: String, flag: XqeGradeFlag): XqeGradeSummary =
                XqeGradeSummary(termCode, flag, emptyList(), null, 0, 0, 0, null)

            override suspend fun examRounds(session: XqeSession, termCode: String): List<XqeExamRound> =
                listOf(XqeExamRound("20251", "2025-2026学年第二学期", "2025103", "2025-2026-2期末考试"))

            override suspend fun examDetail(session: XqeSession, termCode: String, roundCode: String): List<XqeExamItem> {
                observedExamDetailTerms += termCode
                return emptyList()
            }
        }
        val vm = newVm(xqeRemote = academicXqe)
        vm.selectXqeSchool(XqeSchool("109591", "安徽三联学院", "ahslxy"))
        vm.submitXqeLogin("20240001", "pwd")

        vm.loadXqeTrainingPlan()
        assertEquals(6.5, vm.uiState.value.xqe.academic.trainingPlan?.totalPlanCredits ?: 0.0, 0.001)

        vm.loadXqeGrades()
        assertTrue(vm.uiState.value.xqe.academic.gradesLoaded)
        assertNull(vm.uiState.value.xqe.academic.gradeSummary?.earnedCredits)

        vm.loadXqeExams()
        // Requested term was 20260, but oriKsap/list returned dm=20251 -> detail MUST use 20251
        assertEquals(listOf("20251"), observedExamDetailTerms)
        assertTrue(vm.uiState.value.xqe.academic.exams.isEmpty())

        vm.loadXqeFreeClassrooms()
        assertEquals(1, vm.uiState.value.xqe.academic.freeClassrooms.size)
        assertNotNull(vm.uiState.value.xqe.academic.freeClassrooms.first().room)
    }

    @Test
    fun `custom exams persist per account and support add edit delete without touching official exams`() {
        val vm = newVm()
        vm.selectXqeSchool(XqeSchool("109591", "安徽三联学院", "ahslxy"))
        vm.submitXqeLogin("20240001", "pwd")

        assertFalse(vm.saveXqeCustomExam(null, "   ", "2026-12-30", "", "", ""))
        assertTrue(vm.uiState.value.xqe.academic.customExams.isEmpty())

        assertTrue(
            vm.saveXqeCustomExam(
                existingId = null,
                courseName = "数据结构期末考试",
                timeText = "2026-12-30 09:00-11:00",
                location = "A204",
                seatNumber = "12",
                examMode = "闭卷",
            ),
        )
        val added = vm.uiState.value.xqe.academic.customExams.single()
        assertEquals("数据结构期末考试", added.courseName)
        assertEquals("2026-12-30 09:00-11:00", added.timeText)
        assertEquals("A204", added.location)
        assertEquals("12", added.seatNumber)
        assertEquals("闭卷", added.examMode)

        // A fresh ViewModel for the same bound Xiqueer account restores local custom exams.
        val reloaded = newVm()
        assertEquals(listOf(added), reloaded.uiState.value.xqe.academic.customExams)
        assertTrue(
            reloaded.saveXqeCustomExam(
                existingId = added.id,
                courseName = "数据结构期末考试（改）",
                timeText = "2026-12-30 14:00-16:00",
                location = "B305",
                seatNumber = "8",
                examMode = "机考",
            ),
        )
        val edited = reloaded.uiState.value.xqe.academic.customExams.single()
        assertEquals(added.id, edited.id)
        assertEquals("数据结构期末考试（改）", edited.courseName)
        assertEquals("B305", edited.location)

        reloaded.deleteXqeCustomExam(added.id)
        assertTrue(reloaded.uiState.value.xqe.academic.customExams.isEmpty())
        assertTrue(newVm().uiState.value.xqe.academic.customExams.isEmpty())
    }

    @Test
    fun `one-click evaluation only prefills local answers and manual confirmation submits user-edited values`() {
        var submitCalls = 0
        var submittedAnswers: Map<String, String> = emptyMap()
        val options = listOf(
            XqeEvaluationOption("01", "好"),
            XqeEvaluationOption("02", "较好"),
            XqeEvaluationOption("03", "一般"),
            XqeEvaluationOption("04", "差"),
        )
        val form = XqeEvaluationForm(
            sections = listOf(
                XqeEvaluationSection(
                    id = "01",
                    title = "教学态度",
                    questions = listOf(
                        XqeEvaluationQuestion("q1", "第一题", "单选题", true, options),
                        XqeEvaluationQuestion("q2", "第二题", "单选题", true, options),
                        XqeEvaluationQuestion("q3", "第三题", "单选题", true, options),
                    ),
                ),
            ),
            submitWarning = "提交后将不可修改，确认提交吗？",
        )
        val pending = XqeEvaluationTask(
            key = "pending",
            courseCode = "330003",
            courseName = "大学生心理健康教育-1",
            teacherName = "陈思",
            credits = "0.2",
            typeName = "讲解",
            actionLabel = "评价",
            completed = false,
            hideKey = mapOf("kcdm" to "330003", "jsdm" to "0004530"),
        )
        val done = pending.copy(key = "done", completed = true, actionLabel = "查看")
        val evaluationRemote = object : XqeRemote by fakeXqe {
            override suspend fun studentEvaluationTasks(session: XqeSession): XqeEvaluationTaskList =
                XqeEvaluationTaskList("2026-2027第一学期学生评教", "2026-12-28 00:00-2027-01-04 23:59", listOf(pending, done))

            override suspend fun studentEvaluationForm(session: XqeSession, task: XqeEvaluationTask): XqeEvaluationForm = form

            override suspend fun submitStudentEvaluation(
                session: XqeSession,
                task: XqeEvaluationTask,
                answers: Map<String, String>,
            ): XqeEvaluationSubmitResult {
                submitCalls++
                submittedAnswers = answers
                return XqeEvaluationSubmitResult(true)
            }
        }
        val vm = newVm(xqeRemote = evaluationRemote)
        vm.selectXqeSchool(XqeSchool("109591", "安徽三联学院", "ahslxy"))
        vm.submitXqeLogin("20240001", "pwd")
        vm.loadXqeEvaluations()
        assertEquals(2, vm.uiState.value.xqe.academic.evaluation.tasks.size)

        vm.openXqeEvaluation(pending)
        assertTrue(vm.uiState.value.xqe.academic.evaluation.answers.isEmpty())
        vm.fillXqeEvaluationAllGood()
        val prefilled = vm.uiState.value.xqe.academic.evaluation.answers
        assertEquals(mapOf("q1" to "01", "q2" to "01", "q3" to "01"), prefilled)
        // The shortcut must not call the write endpoint or switch into submitting/success state.
        assertEquals(0, submitCalls)
        assertFalse(vm.uiState.value.xqe.academic.evaluation.submitting)
        assertFalse(vm.uiState.value.xqe.academic.evaluation.submitSuccess)

        vm.selectXqeEvaluationAnswer("q2", "03")
        vm.submitXqeEvaluation()
        assertEquals(1, submitCalls)
        assertEquals(mapOf("q1" to "01", "q2" to "03", "q3" to "01"), submittedAnswers)
        assertTrue(vm.uiState.value.xqe.academic.evaluation.submitSuccess)

        vm.closeXqeEvaluation()
        vm.openXqeEvaluation(done)
        vm.fillXqeEvaluationAllGood()
        assertTrue(vm.uiState.value.xqe.academic.evaluation.answers.isEmpty())
        vm.submitXqeEvaluation()
        assertEquals(1, submitCalls)
    }

    @Test
    fun `xiqueer live oriKxjs loads buildings switches date and building and serves cached pairs without duplicate calls`() {
        val fetchedPairs = mutableListOf<Pair<String, String>>()
        val liveRoomsXqe = object : XqeRemote by fakeXqe {
            override suspend fun freeRoomBuildings(session: XqeSession): List<XqeClassroomBuilding> = listOf(
                XqeClassroomBuilding("501", "第三校区 三校区", "5", "第三校区"),
                XqeClassroomBuilding("A01", "本部 A楼", "A", "本部"),
                XqeClassroomBuilding("A14", "本部 G楼", "A", "本部"),
            )

            override suspend fun buildingFreeRooms(
                session: XqeSession,
                date: String,
                buildingCode: String,
            ): XqeBuildingFreeRoomsResult {
                fetchedPairs += date to buildingCode
                val statuses = if (buildingCode == "A14") {
                    List(12) { idx -> if (idx < 8) XqeSlotStatus.OCCUPIED else XqeSlotStatus.FREE }
                } else {
                    List(12) { XqeSlotStatus.FREE }
                }
                return XqeBuildingFreeRoomsResult(
                    date = date,
                    buildingCode = buildingCode,
                    maxPeriods = 12,
                    rooms = listOf(
                        XqeClassroomSchedule("${buildingCode}-302", 70, "70", "05", "多媒体教室", statuses),
                    ),
                )
            }
        }
        val vm = newVm(xqeRemote = liveRoomsXqe)
        vm.selectXqeSchool(XqeSchool("109591", "安徽三联学院", "ahslxy"))
        vm.submitXqeLogin("20240001", "pwd")

        // Initial load picks A01 as preferred default building.
        vm.loadXqeFreeClassrooms(date = "2026-12-21")
        val firstState = vm.uiState.value.xqe.academic
        assertEquals(3, firstState.freeRoomBuildings.size)
        assertEquals("A01", firstState.selectedFreeRoomBuildingCode)
        assertEquals("A01-302", firstState.buildingFreeRooms?.rooms?.single()?.name)
        assertEquals(listOf("2026-12-21" to "A01"), fetchedPairs)

        // Switching building queries A14.
        vm.selectXqeFreeRoomBuilding("A14")
        assertEquals("A14", vm.uiState.value.xqe.academic.selectedFreeRoomBuildingCode)
        assertEquals(4, vm.uiState.value.xqe.academic.buildingFreeRooms?.rooms?.single()?.freePeriodCount)
        assertEquals(2, fetchedPairs.size)

        // Switching date queries new date for current building A14.
        vm.selectXqeFreeRoomDate("2026-12-22")
        assertEquals("2026-12-22", vm.uiState.value.xqe.academic.selectedFreeRoomDate)
        assertEquals(3, fetchedPairs.size)

        // Returning to cached (2026-12-21, A01) triggers zero extra network calls.
        vm.loadXqeFreeClassrooms(date = "2026-12-21", buildingCode = "A01")
        assertEquals("A01", vm.uiState.value.xqe.academic.selectedFreeRoomBuildingCode)
        assertEquals("2026-12-21", vm.uiState.value.xqe.academic.selectedFreeRoomDate)
        assertEquals(3, fetchedPairs.size)

        // Force refresh bypasses cache.
        vm.loadXqeFreeClassrooms(force = true)
        assertEquals(4, fetchedPairs.size)
    }

    @Test
    fun `xiqueer teacher search paginates and teacher weekly timetable caches visited weeks`() {
        val teacherWeekCalls = mutableListOf<Triple<String, String, Int>>()
        val teacherXqe = object : XqeRemote by fakeXqe {
            override suspend fun searchCoursesAndTeachers(
                session: XqeSession,
                termCode: String,
                keyword: String,
                page: Int,
            ): List<XqeCourseSearchItem> = if (page == 1) {
                (1..10).map { idx ->
                    XqeCourseSearchItem(
                        teacherCode = "081070",
                        teacherName = "周君",
                        courseName = "[24216001]公共外语（英语）$idx",
                        courseCode = "601536",
                        teachingClassCode = "601536-00$idx",
                        location = "本部、G楼[G楼304（多）]",
                        scheduleText = "周三1-2节(6-17周)",
                        classNames = "计算机班",
                        studentCount = "58",
                    )
                }
            } else {
                listOf(
                    XqeCourseSearchItem(
                        teacherCode = "141010",
                        teacherName = "刘丽丽",
                        courseName = "大学体育-1",
                        courseCode = "180090",
                        teachingClassCode = "180090-030",
                    ),
                )
            }

            override suspend fun teacherWeekTimetable(
                session: XqeSession,
                teacherCode: String,
                termCode: String,
                week: Int,
                periods: Map<Int, XqePeriodTime>,
            ): XqeWeek {
                teacherWeekCalls += Triple(teacherCode, termCode, week)
                return XqeWeek(
                    termCode = termCode,
                    week = week,
                    firstMonday = java.time.LocalDate.of(2026, 8, 31),
                    maxWeek = 18,
                    days = mapOf(
                        1 to listOf(
                            XqeCourse(
                                id = "t-$week-1",
                                weekday = 1,
                                name = "公共外语（英语）1",
                                teacher = "周君",
                                room = "F楼[F楼408（多）]",
                                sectionsText = "1-2",
                                startSection = 1,
                                endSection = 2,
                                startTime = "08:00",
                                endTime = "09:40",
                                weeksText = "7-18周",
                                teachingClass = "601536-006",
                                courseCode = "601536",
                                teacherCode = teacherCode,
                                studentCount = "44",
                            ),
                        ),
                    ),
                )
            }
        }
        val vm = newVm(xqeRemote = teacherXqe)
        vm.selectXqeSchool(XqeSchool("109591", "安徽三联学院", "ahslxy"))
        vm.submitXqeLogin("20240001", "pwd")

        vm.searchXqeTeachersAndCourses("周君", page = 1)
        assertEquals(10, vm.uiState.value.xqe.academic.teacherSearchResults.size)
        assertTrue(vm.uiState.value.xqe.academic.teacherSearchHasMore)

        vm.searchXqeTeachersAndCourses("周君", page = 2)
        assertEquals(11, vm.uiState.value.xqe.academic.teacherSearchResults.size)
        assertFalse(vm.uiState.value.xqe.academic.teacherSearchHasMore)

        val teacher = XqeTeacherRef("081070", "周君")
        vm.openXqeTeacherTimetable(teacher, termCode = "20260", week = 17)
        val wk17 = vm.uiState.value.xqe.academic.teacherWeek!!
        assertEquals(17, wk17.week)
        // F楼 matches BCFGQ building bell table (1-2 = 08:15-09:50)
        assertEquals("08:15", wk17.coursesFor(1).single().startTime)
        assertEquals("09:50", wk17.coursesFor(1).single().endTime)
        assertEquals(1, teacherWeekCalls.size)

        vm.selectXqeTeacherWeek(16)
        assertEquals(16, vm.uiState.value.xqe.academic.teacherWeekNumber)
        assertEquals(2, teacherWeekCalls.size)

        // Switching back to cached week 17 makes zero additional network calls.
        vm.selectXqeTeacherWeek(17)
        assertEquals(17, vm.uiState.value.xqe.academic.teacherWeekNumber)
        assertEquals(2, teacherWeekCalls.size)
    }

    @Test
    fun `timetable teacher freerooms calendar grades exams and training plan persist offline and fall back when server fails`() {
        var failNetwork = false
        val xqeWithFailure = object : XqeRemote {
            private val base = FakeXqeRemoteForTests()
            override suspend fun schools(): List<XqeSchool> = base.schools()
            override suspend fun login(schoolCode: String, account: String, rawPassword: String): XqeSession =
                base.login(schoolCode, account, rawPassword)
            override suspend fun terms(session: XqeSession): List<XqeTerm> {
                if (failNetwork) throw java.io.IOException("school server down")
                return base.terms(session)
            }
            override suspend fun periodTimes(session: XqeSession): Map<Int, XqePeriodTime> {
                if (failNetwork) throw java.io.IOException("school server down")
                return base.periodTimes(session)
            }
            override suspend fun weekTimetable(session: XqeSession, termCode: String, week: Int, periods: Map<Int, XqePeriodTime>): XqeWeek {
                if (failNetwork) throw java.io.IOException("school server down")
                return base.weekTimetable(session, termCode, week, periods)
            }
            override suspend fun gradeTerms(session: XqeSession): List<XqeTerm> {
                if (failNetwork) throw java.io.IOException("school server down")
                return listOf(XqeTerm("20260", "2026-2027学年第一学期", true))
            }
            override suspend fun grades(session: XqeSession, termCode: String, flag: XqeGradeFlag): XqeGradeSummary {
                if (failNetwork) throw java.io.IOException("school server down")
                return XqeGradeSummary(
                    termCode = termCode,
                    flag = flag,
                    items = listOf(com.slu.campus.online.XqeGradeItem("CS101", "数据结构", "必修", 4.0, "93", "4.3")),
                    earnedCredits = 4.0,
                    passedCount = 1,
                    failedCount = 0,
                    unknownCount = 0,
                    averageGpa = 4.3,
                )
            }
            override suspend fun examRounds(session: XqeSession, termCode: String): List<XqeExamRound> {
                if (failNetwork) throw java.io.IOException("school server down")
                return listOf(XqeExamRound("20260", "第一学期", "01", "期末考试"))
            }
            override suspend fun examDetail(session: XqeSession, termCode: String, roundCode: String): List<XqeExamItem> {
                if (failNetwork) throw java.io.IOException("school server down")
                return listOf(XqeExamItem("数据结构", "2026-12-28 09:00", "A201", "12"))
            }
            override suspend fun freeRoomBuildings(session: XqeSession): List<XqeClassroomBuilding> {
                if (failNetwork) throw java.io.IOException("school server down")
                return listOf(XqeClassroomBuilding("A01", "A楼", "1", "本部"))
            }
            override suspend fun buildingFreeRooms(session: XqeSession, date: String, buildingCode: String): XqeBuildingFreeRoomsResult {
                if (failNetwork) throw java.io.IOException("school server down")
                return XqeBuildingFreeRoomsResult(
                    date = date,
                    buildingCode = buildingCode,
                    maxPeriods = 12,
                    rooms = listOf(XqeClassroomSchedule("A101", 80, "80", "01", "多媒体", List(12) { XqeSlotStatus.FREE })),
                )
            }
            override suspend fun teacherWeekTimetable(session: XqeSession, teacherCode: String, termCode: String, week: Int, periods: Map<Int, XqePeriodTime>): XqeWeek {
                if (failNetwork) throw java.io.IOException("school server down")
                return XqeWeek(
                    termCode = termCode,
                    week = week,
                    firstMonday = java.time.LocalDate.of(2026, 8, 31),
                    maxWeek = 18,
                    days = mapOf(1 to listOf(XqeCourse("t1", 1, "算法设计", "周明", "A301", "1-2", 1, 2, "8:15", "9:50", "1-18周", "C1", "C1", teacherCode))),
                )
            }
        }
        val jwWithFailure = object : XqeJwRemote {
            override suspend fun trainingPlan(session: XqeSession): XqeTrainingPlan {
                if (failNetwork) throw java.io.IOException("school server down")
                return fakeJw.trainingPlan(session)
            }
            override suspend fun levelExams(session: XqeSession): List<XqeLevelExamItem> {
                if (failNetwork) throw java.io.IOException("school server down")
                return listOf(XqeLevelExamItem("外语", "CET-4", "2026-06", "550", "", "550"))
            }
            override suspend fun schoolCalendar(session: XqeSession, termCode: String): XqeSchoolCalendar {
                if (failNetwork) throw java.io.IOException("school server down")
                return XqeSchoolCalendar(termCode = termCode, remark = "第1周开学")
            }
            override suspend fun bellSchedule(session: XqeSession): List<XqeJwBellPeriod> {
                if (failNetwork) throw java.io.IOException("school server down")
                return listOf(XqeJwBellPeriod("1", "第一节", "08:15-09:00"))
            }
            override suspend fun freeClassrooms(session: XqeSession): List<XqeFreeClassroom> {
                if (failNetwork) throw java.io.IOException("school server down")
                return fakeJw.freeClassrooms(session)
            }
        }

        // 1) Online pass populates all offline caches.
        val onlineVm = newVm(xqeRemote = xqeWithFailure, jwRemote = jwWithFailure)
        onlineVm.selectXqeSchool(XqeSchool("12623", "测试学院", "ceshi"))
        onlineVm.submitXqeLogin("2024001", "pwd")
        onlineVm.loadXqeTrainingPlan(force = true)
        onlineVm.loadXqeGrades(force = true)
        onlineVm.loadXqeExams(force = true)
        onlineVm.loadXqeSchoolCalendar(force = true)
        onlineVm.loadXqeFreeClassrooms(date = "2026-12-22", buildingCode = "A01", force = true)
        onlineVm.openXqeTeacherTimetable(XqeTeacherRef("081070", "周明"), termCode = "20260", week = 5, force = true)

        // 2) Simulate cold app restart while school server is completely unreachable.
        failNetwork = true
        val offlineVm = newVm(xqeRemote = xqeWithFailure, jwRemote = jwWithFailure)
        assertTrue(offlineVm.uiState.value.xqe.timetableFromCache)
        assertNotNull(offlineVm.uiState.value.xqe.week)

        offlineVm.loadXqeTrainingPlan(force = true)
        assertTrue(offlineVm.uiState.value.xqe.academic.trainingPlanFromCache)
        assertEquals(1, offlineVm.uiState.value.xqe.academic.trainingPlan?.theoryCourseCount)

        offlineVm.loadXqeGrades(force = true)
        assertTrue(offlineVm.uiState.value.xqe.academic.gradesFromCache)
        assertEquals(1, offlineVm.uiState.value.xqe.academic.gradeSummary?.items?.size)
        assertEquals(1, offlineVm.uiState.value.xqe.academic.levelExams.size)

        offlineVm.loadXqeExams(force = true)
        assertTrue(offlineVm.uiState.value.xqe.academic.examsFromCache)
        assertEquals("数据结构", offlineVm.uiState.value.xqe.academic.exams.single().courseName)

        offlineVm.loadXqeSchoolCalendar(force = true)
        assertTrue(offlineVm.uiState.value.xqe.academic.calendarFromCache)
        assertEquals("第1周开学", offlineVm.uiState.value.xqe.academic.calendar?.remark)

        offlineVm.loadXqeFreeClassrooms(date = "2026-12-22", buildingCode = "A01", force = true)
        assertTrue(offlineVm.uiState.value.xqe.academic.freeClassroomsFromCache)
        assertEquals("A101", offlineVm.uiState.value.xqe.academic.buildingFreeRooms?.rooms?.single()?.name)

        offlineVm.openXqeTeacherTimetable(XqeTeacherRef("081070", "周明"), termCode = "20260", week = 5, force = true)
        assertTrue(offlineVm.uiState.value.xqe.academic.teacherWeekFromCache)
        assertEquals("算法设计", offlineVm.uiState.value.xqe.academic.teacherWeek?.coursesFor(1)?.single()?.name)

        // 3) Unbinding Xiqueer clears all offline academic/timetable caches cleanly.
        offlineVm.logoutXqe()
        val cache = OfflineCacheStore(app)
        assertNull(cache.loadXqeTimetable(null))
        assertNull(cache.loadXqeTrainingPlan(null))
        assertNull(cache.loadXqeGrades(null))
        assertNull(cache.loadXqeExams(null))
        assertNull(cache.loadXqeCalendar(null))
        assertNull(cache.loadXqeFreeRooms(null))
        assertNull(cache.loadXqeTeacherWeeks(null))
    }

    private class FakeSecondClassroomRemote : SecondClassroomRemote {
        var bannersFailure: Throwable? = null
        var expireNextRequest: Boolean = false
        val submittedEvaluatePayloads = mutableListOf<EvaluateApplyPayload>()
        val updatedEvaluateIds = mutableListOf<Long>()
        val repealedEvaluateIds = mutableListOf<Long>()
        val deletedEvaluateIds = mutableListOf<Long>()
        val enrolledActivityIds = mutableListOf<Long>()
        private fun checkExpired() {
            if (expireNextRequest) {
                expireNextRequest = false
                throw SecondClassroomApiException("Token 失效", code = 10001, tokenExpired = true)
            }
        }

        override suspend fun loginBanner(schoolId: String): String = "https://example.test/banner.png"
        override suspend fun searchSchools(name: String): List<SecondClassroomSchool> =
            listOf(SecondClassroomSchool("10959", "安徽三联学院", "三联"))
        override suspend fun login(schoolCode: String, account: String, rawPassword: String): String = "tok-sc-1"
        override suspend fun myInfo(token: String, current: SecondClassroomSession): SecondClassroomSession =
            current.copy(userId = "9001", userName = "林知夏", collegeName = "计算机工程学院")
        override suspend fun myInfoMine(token: String, current: SecondClassroomSession): SecondClassroomSession = current
        override suspend fun getUserId(token: String): String {
            checkExpired()
            return "9001"
        }
        override suspend fun hasMobile(token: String): Boolean = true
        override suspend fun userModules(token: String): SecondClassroomModules = SecondClassroomModules(
            schoolServiceTitle = "校园服务",
            schoolServices = listOf(SecondClassroomModuleEntry(1, "综合测评", "/service/evaluate")),
            mine = listOf(SecondClassroomModuleEntry(2, "我的活动", "/myAcitivty/0")),
        )
        override suspend fun decimal(token: String): String = "{}"
        override suspend fun unreadNoticeCount(token: String): Int = 2
        override suspend fun dynamicUnreadCount(token: String): Int = 0
        override suspend fun banners(token: String): List<SecondClassroomBanner> {
            bannersFailure?.let { throw it }
            return emptyList()
        }
        override suspend fun announcements(token: String): List<SecondClassroomAnnouncement> = emptyList()
        override suspend fun finalReportPop(token: String): SecondClassroomReportPop = SecondClassroomReportPop()
        override suspend fun waysConvert(token: String): List<SecondClassroomWaysConvert> = emptyList()
        override suspend fun homeActivities(token: String, pageNum: Int, pageSize: Int): SecondClassroomPage<SecondClassroomActivity> =
            SecondClassroomPage()
        override suspend fun myActivities(token: String, pageNum: Int, pageSize: Int): SecondClassroomPage<SecondClassroomActivity> =
            SecondClassroomPage()
        override suspend fun achievementDetail(token: String): SecondClassroomAchievementDetail =
            SecondClassroomAchievementDetail(
                totalValue = 24.0,
                tags = listOf(SecondClassroomAchievementTag("社会责任", 12.0, 8.0)),
            )
        override suspend fun achievementRank(token: String, pageNum: Int, pageSize: Int, level: Int): SecondClassroomPage<SecondClassroomRankItem> =
            SecondClassroomPage()
        override suspend fun achievementSelfRank(token: String, level: Int): SecondClassroomSelfRank =
            SecondClassroomSelfRank(rank = 18)
        override suspend fun achievementByClassify(token: String): List<SecondClassroomClassifyScore> = emptyList()
        override suspend fun achievementByTerm(token: String): List<SecondClassroomTermScore> = emptyList()
        override suspend fun rewardsPenalties(token: String, userId: String): List<SecondClassroomRewardPenalty> {
            checkExpired()
            return emptyList()
        }
        override suspend fun moduleFlags(token: String): SecondClassroomModuleFlags = SecondClassroomModuleFlags()
        override suspend fun myOrganizations(token: String, pageNum: Int, pageSize: Int): SecondClassroomPage<SecondClassroomOrgItem> =
            SecondClassroomPage()
        override suspend fun myCreatedOrganizations(token: String, pageNum: Int, pageSize: Int): SecondClassroomPage<SecondClassroomOrgItem> =
            SecondClassroomPage()
        override suspend fun myExaminations(token: String, pageNum: Int, pageSize: Int): SecondClassroomPage<SecondClassroomExamItem> =
            SecondClassroomPage()
        override suspend fun homeExaminations(token: String, pageNum: Int, pageSize: Int): SecondClassroomPage<SecondClassroomExamItem> =
            SecondClassroomPage()
        override suspend fun mySiteApplies(token: String, pageNum: Int, pageSize: Int): SecondClassroomPage<SecondClassroomSiteApply> =
            SecondClassroomPage()
        override suspend fun creditUserDetail(token: String): SecondClassroomCreditSummary = SecondClassroomCreditSummary()
        override suspend fun evaluateProjects(token: String, search: String, classifyId: String, pageNum: Int, pageSize: Int): SecondClassroomPage<EvaluateProjectItem> =
            SecondClassroomPage(1, 1, 10, listOf(EvaluateProjectItem(150, "职务锻炼", "社会责任", 12, 4)))
        override suspend fun evaluateRequests(token: String, search: String, classifyId: String, pageNum: Int, pageSize: Int): SecondClassroomPage<EvaluateRequestRecord> =
            SecondClassroomPage()
        override suspend fun evaluateProjectDetail(token: String, projectId: Long): EvaluateProjectDetail =
            EvaluateProjectDetail(150, "职务锻炼", "需证明", listOf(EvaluateOption(368, "班委", 6.0, "学时")))
        override suspend fun searchRelateActivities(token: String, keyword: String): List<SecondClassroomActivity> = emptyList()
        override suspend fun assumeOssRole(token: String): AliyunStsCredentials = AliyunStsCredentials("ak", "sk", "st")
        override suspend fun uploadAttachmentToOss(sts: AliyunStsCredentials, fileName: String, mimeType: String, bytes: ByteArray, timestampMs: Long): String =
            "https://example.test/activity/$timestampMs/$fileName"
        override suspend fun submitEvaluateApply(token: String, payload: EvaluateApplyPayload): EvaluateApplyResult {
            submittedEvaluatePayloads += payload
            return EvaluateApplyResult(id = 99001L, rawCode = 0, message = "ok")
        }
        override suspend fun updateEvaluateApply(token: String, payload: EvaluateUpdatePayload): EvaluateApplyResult {
            updatedEvaluateIds += payload.id
            return EvaluateApplyResult(id = payload.id, rawCode = 0, message = "ok")
        }
        override suspend fun repealEvaluateApply(token: String, applyId: Long): EvaluateApplyResult {
            repealedEvaluateIds += applyId
            return EvaluateApplyResult(rawCode = 0, message = "ok")
        }
        override suspend fun deleteEvaluateApply(token: String, applyId: Long): EvaluateApplyResult {
            deletedEvaluateIds += applyId
            return EvaluateApplyResult(rawCode = 0, message = "ok")
        }
        override suspend fun enrollActivity(token: String, activityId: Long): EvaluateApplyResult {
            enrolledActivityIds += activityId
            return EvaluateApplyResult(rawCode = 0, message = "ok")
        }
    }

    private class FakeXqeJwRemote : XqeJwRemote {
        override suspend fun trainingPlan(session: XqeSession): XqeTrainingPlan = XqeTrainingPlan(
            theoryGroups = listOf(
                XqePlanTermGroup("第一学期", listOf(XqePlanTheoryCourse("第一学期", "高等数学", "必修", 4.5))),
            ),
            practiceGroups = listOf(
                XqePlanPracticeGroup("实践", listOf(XqePlanPracticeItem("实践", "军训", "实践", 2.0))),
            ),
        )
        override suspend fun levelExams(session: XqeSession): List<XqeLevelExamItem> = emptyList()
        override suspend fun schoolCalendar(session: XqeSession, termCode: String): XqeSchoolCalendar =
            XqeSchoolCalendar(termCode = termCode)
        override suspend fun bellSchedule(session: XqeSession): List<XqeJwBellPeriod> = emptyList()
        override suspend fun freeClassrooms(session: XqeSession): List<XqeFreeClassroom> =
            listOf(XqeFreeClassroom("主校区", "A楼", "A201", "80", "A201"))
    }
}
