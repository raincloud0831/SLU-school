package com.slu.campus.ui.controllers

import android.content.Context
import com.slu.campus.data.MainTab
import com.slu.campus.online.OfflineCacheStore
import com.slu.campus.online.OnlineException
import com.slu.campus.online.OnlineStore
import com.slu.campus.ui.CampusUiState
import com.slu.campus.ui.DetailRoute
import com.slu.campus.ui.QzxyUiState
import com.slu.campus.ui.SecondClassroomUiState
import com.slu.campus.ui.XqeUiState
import com.slu.campus.ui.YktUiState
import kotlinx.coroutines.CoroutineScope

/**
 * Shared coordinator contract between [com.slu.campus.ui.CampusViewModel] and its domain controllers.
 */
internal interface CampusFeatureHost {
    val appContext: Context
    val scope: CoroutineScope
    val store: OnlineStore
    val offlineCache: OfflineCacheStore
    val state: CampusUiState

    fun updateState(transform: (CampusUiState) -> CampusUiState)
    fun updateQzxy(transform: (QzxyUiState) -> QzxyUiState) = updateState { it.copy(qzxy = transform(it.qzxy)) }
    fun updateXqe(transform: (XqeUiState) -> XqeUiState) = updateState { it.copy(xqe = transform(it.xqe)) }
    fun updateYkt(transform: (YktUiState) -> YktUiState) = updateState { it.copy(ykt = transform(it.ykt)) }
    fun updateSecondClassroom(transform: (SecondClassroomUiState) -> SecondClassroomUiState) =
        updateState { it.copy(secondClassroom = transform(it.secondClassroom)) }

    fun emitMessage(text: String)
    fun persistOnline()
    fun pushDetail(stack: List<DetailRoute>, route: DetailRoute): List<DetailRoute>
    fun openDetail(route: DetailRoute)
    fun closeDetail()
    fun selectTab(tab: MainTab)
    fun syncDeviceReminders()
    fun cancelDeviceReminders()
    fun maybeNotifyYktLowBalance(walletCents: Long?)

    fun isSessionExpired(error: Throwable): Boolean =
        error is OnlineException && error.sessionExpired
}
