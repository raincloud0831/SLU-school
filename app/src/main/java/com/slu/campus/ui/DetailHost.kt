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
import com.slu.campus.ui.screens.LifeDeviceScreen
import com.slu.campus.ui.screens.LibraryBookScreen
import com.slu.campus.ui.screens.LibraryLoginScreen
import com.slu.campus.ui.screens.LibraryScreen
import com.slu.campus.ui.screens.LibrarySearchScreen
import com.slu.campus.ui.screens.PersonalizationScreen
import com.slu.campus.ui.screens.SpendingStatsScreen
import com.slu.campus.ui.screens.WasherScreen
import com.slu.campus.ui.screens.YktScreen

@Composable
fun DetailHost(
    state: CampusUiState,
    detail: DetailRoute,
    viewModel: CampusViewModel,
) {
    when (detail) {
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
        DetailRoute.Personalization -> PersonalizationScreen(state = state, viewModel = viewModel)
        DetailRoute.Library -> LibraryScreen(state = state, viewModel = viewModel)
        DetailRoute.LibraryLogin -> LibraryLoginScreen(state = state, viewModel = viewModel)
        DetailRoute.LibrarySearch -> LibrarySearchScreen(state = state, viewModel = viewModel)
        is DetailRoute.LibraryBook -> LibraryBookScreen(route = detail, state = state, viewModel = viewModel)
    }
}
