package com.slu.campus.ui

import androidx.compose.runtime.Composable
import com.slu.campus.online.LifeCategory
import com.slu.campus.ui.screens.AddDeviceScreen
import com.slu.campus.ui.screens.AlertsScreen
import com.slu.campus.ui.screens.BillsScreen
import com.slu.campus.ui.screens.BillDetailScreen
import com.slu.campus.ui.screens.HairdryerScreen
import com.slu.campus.ui.screens.BindQzxyScreen
import com.slu.campus.ui.screens.BindXiqueerScreen
import com.slu.campus.ui.screens.CampusCardScreen
import com.slu.campus.ui.screens.DormLeaveScreen
import com.slu.campus.ui.screens.DormLoginScreen
import com.slu.campus.ui.screens.FeatureSearchScreen
import com.slu.campus.ui.screens.LifeDeviceScreen
import com.slu.campus.ui.screens.LibraryBookScreen
import com.slu.campus.ui.screens.LibraryLoginScreen
import com.slu.campus.ui.screens.LibraryScreen
import com.slu.campus.ui.screens.LibrarySearchScreen
import com.slu.campus.ui.screens.PersonalizationScreen
import com.slu.campus.ui.screens.SecondClassroomActivityDetailScreen
import com.slu.campus.ui.screens.SecondClassroomActivityPlazaScreen
import com.slu.campus.ui.screens.SecondClassroomAssignScreen
import com.slu.campus.ui.screens.SecondClassroomDeclareScreen
import com.slu.campus.ui.screens.SecondClassroomEvaluateApplyDetailScreen
import com.slu.campus.ui.screens.SecondClassroomEvaluateDetailScreen
import com.slu.campus.ui.screens.SecondClassroomEvaluateScreen
import com.slu.campus.ui.screens.SecondClassroomFaqScreen
import com.slu.campus.ui.screens.SecondClassroomHubScreen
import com.slu.campus.ui.screens.SecondClassroomLoginScreen
import com.slu.campus.ui.screens.SecondClassroomOrgDetailScreen
import com.slu.campus.ui.screens.SecondClassroomOrgPlazaScreen
import com.slu.campus.ui.screens.SecondClassroomScreen
import com.slu.campus.ui.screens.SchoolCalendarScreen
import com.slu.campus.ui.screens.SpendingStatsScreen
import com.slu.campus.ui.screens.WasherScreen
import com.slu.campus.ui.screens.XqeAcademicScreen
import com.slu.campus.ui.screens.YktScreen

@Composable
fun DetailHost(
    state: CampusUiState,
    detail: DetailRoute,
    viewModel: CampusViewModel,
) {
    when (detail) {
        DetailRoute.SchoolCalendar -> SchoolCalendarScreen(state, viewModel)
        DetailRoute.FeatureSearch -> FeatureSearchScreen(viewModel)
        is DetailRoute.LifeDevice -> {
            if (detail.category == LifeCategory.WASHER) {
                WasherScreen(state = state, viewModel = viewModel)
            } else {
                LifeDeviceScreen(state = state, viewModel = viewModel, category = detail.category)
            }
        }
        DetailRoute.Washer -> WasherScreen(state = state, viewModel = viewModel)
        DetailRoute.HairDryer -> HairdryerScreen(state = state, viewModel = viewModel)
        DetailRoute.AddDevice -> AddDeviceScreen(state = state, viewModel = viewModel)
        DetailRoute.BindQzxy -> BindQzxyScreen(state = state, viewModel = viewModel)
        DetailRoute.BindXiqueer -> BindXiqueerScreen(state = state, viewModel = viewModel)
        DetailRoute.Bills -> BillsScreen(state = state, viewModel = viewModel)
        is DetailRoute.BillDetail -> BillDetailScreen(route = detail, viewModel = viewModel)
        DetailRoute.CampusCard -> CampusCardScreen(state = state, viewModel = viewModel)
        DetailRoute.Ykt -> YktScreen(state = state, viewModel = viewModel)
        DetailRoute.Alerts -> AlertsScreen(state = state, viewModel = viewModel)
        DetailRoute.SpendingStats -> SpendingStatsScreen(state = state, viewModel = viewModel)
        is DetailRoute.Personalization -> PersonalizationScreen(state, viewModel, detail.tab)
        DetailRoute.Library -> LibraryScreen(state = state, viewModel = viewModel)
        DetailRoute.LibraryLogin -> LibraryLoginScreen(state = state, viewModel = viewModel)
        DetailRoute.LibrarySearch -> LibrarySearchScreen(state = state, viewModel = viewModel)
        is DetailRoute.LibraryBook -> LibraryBookScreen(route = detail, state = state, viewModel = viewModel)
        DetailRoute.SecondClassroom -> SecondClassroomScreen(state = state, viewModel = viewModel)
        DetailRoute.SecondClassroomLogin -> SecondClassroomLoginScreen(state = state, viewModel = viewModel)
        DetailRoute.SecondClassroomEvaluate -> SecondClassroomEvaluateScreen(state = state, viewModel = viewModel)
        is DetailRoute.SecondClassroomEvaluateDetail -> SecondClassroomEvaluateDetailScreen(
            projectId = detail.projectId,
            state = state,
            viewModel = viewModel,
        )
        is DetailRoute.SecondClassroomEvaluateApplyDetail -> SecondClassroomEvaluateApplyDetailScreen(
            applyId = detail.applyId,
            state = state,
            viewModel = viewModel,
        )
        DetailRoute.SecondClassroomActivityPlaza -> SecondClassroomActivityPlazaScreen(state = state, viewModel = viewModel)
        is DetailRoute.SecondClassroomActivityDetail -> SecondClassroomActivityDetailScreen(
            activityId = detail.activityId,
            state = state,
            viewModel = viewModel,
        )
        DetailRoute.SecondClassroomAssign -> SecondClassroomAssignScreen(state = state, viewModel = viewModel)
        DetailRoute.SecondClassroomDeclare -> SecondClassroomDeclareScreen(state = state, viewModel = viewModel)
        DetailRoute.SecondClassroomOrgPlaza -> SecondClassroomOrgPlazaScreen(state = state, viewModel = viewModel)
        is DetailRoute.SecondClassroomOrgDetail -> SecondClassroomOrgDetailScreen(
            orgId = detail.orgId,
            state = state,
            viewModel = viewModel,
        )
        DetailRoute.SecondClassroomFaq -> SecondClassroomFaqScreen(state = state, viewModel = viewModel)
        is DetailRoute.SecondClassroomHub -> SecondClassroomHubScreen(
            section = detail.section,
            state = state,
            viewModel = viewModel,
        )
        is DetailRoute.XqeAcademic -> XqeAcademicScreen(
            initialSection = detail.initialSection,
            state = state,
            viewModel = viewModel,
        )
        DetailRoute.DormLogin -> DormLoginScreen(state = state, viewModel = viewModel)
        DetailRoute.DormLeave -> DormLeaveScreen(state = state, viewModel = viewModel)
    }
}
