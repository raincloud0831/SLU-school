package com.slu.campus.ui

import com.slu.campus.online.LifeCategory
import com.slu.campus.online.QzxyBill

internal fun QzxyUiState.serviceRoute(category: LifeCategory): DetailRoute = when {
    !isLoggedIn -> DetailRoute.BindQzxy
    selectedDevice(category) == null -> DetailRoute.AddDevice
    category == LifeCategory.WASHER -> DetailRoute.Washer
    category == LifeCategory.HAIR_DRYER -> DetailRoute.HairDryer
    else -> DetailRoute.LifeDevice(category)
}

enum class ProfileDialog { LIBRARY_GOAL, BACKUP, ABOUT }

enum class TimetablePanel(val label: String) {
    COURSES("我的课表"),
    ROOMS("空教室"),
    TEACHERS("教师课表"),
}

internal enum class AcademicCenterTab(val label: String) {
    GRADES("学业成绩"),
    EXAMS("考试安排"),
    EVALUATION("学生评教"),
    TRAINING_PLAN("培养方案"),
}

enum class SecondClassroomHubSection(val title: String) {
    INBOX("阅办与消息"),
    SQUARE("校园动态"),
    CLOCK("每日打卡"),
    SITE("场地查询"),
    IDEOLOGY("思政教育"),
    INNOVATION("创新创业"),
    VOLUNTEER("志愿公益"),
    PRACTICE("社会实践"),
    BUILD("共建活动"),
}

enum class AppearanceTab(val label: String) {
    THEME("主题"), GLASS("玻璃"), BACKGROUND("背景"), TIMETABLE("课表"),
}

sealed interface DetailRoute {
    data object FeatureSearch : DetailRoute
    data object SchoolCalendar : DetailRoute
    data class LifeDevice(val category: LifeCategory) : DetailRoute
    data object Washer : DetailRoute
    data object HairDryer : DetailRoute
    data object AddDevice : DetailRoute
    data object BindQzxy : DetailRoute
    data object BindXiqueer : DetailRoute
    data object Bills : DetailRoute
    data object CampusCard : DetailRoute
    data object Ykt : DetailRoute
    data object Alerts : DetailRoute
    data object SpendingStats : DetailRoute
    data class Personalization(val tab: AppearanceTab = AppearanceTab.THEME) : DetailRoute
    data object Library : DetailRoute
    data object LibraryLogin : DetailRoute
    data object LibrarySearch : DetailRoute
    data class LibraryBook(val id: String) : DetailRoute
    data class BillDetail(val bill: QzxyBill, val projectName: String = "") : DetailRoute
    data object SecondClassroom : DetailRoute
    data object SecondClassroomLogin : DetailRoute
    data object SecondClassroomEvaluate : DetailRoute
    data class SecondClassroomEvaluateDetail(val projectId: Long) : DetailRoute
    data class SecondClassroomEvaluateApplyDetail(val applyId: Long) : DetailRoute
    data object SecondClassroomActivityPlaza : DetailRoute
    data class SecondClassroomActivityDetail(val activityId: Long) : DetailRoute
    data object SecondClassroomAssign : DetailRoute
    data object SecondClassroomDeclare : DetailRoute
    data object SecondClassroomOrgPlaza : DetailRoute
    data class SecondClassroomOrgDetail(val orgId: Long) : DetailRoute
    data object SecondClassroomFaq : DetailRoute
    data class SecondClassroomHub(val section: SecondClassroomHubSection) : DetailRoute
    data class XqeAcademic(val initialSection: Int = 0) : DetailRoute
    data object DormLogin : DetailRoute
    data object DormLeave : DetailRoute
}
