package com.slu.campus.ui

import com.slu.campus.online.LifeCategory
import com.slu.campus.online.QzxyBill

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

sealed interface DetailRoute {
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
    data object Personalization : DetailRoute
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
