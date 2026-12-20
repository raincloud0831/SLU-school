package com.slu.campus.ui

import com.slu.campus.online.LifeCategory
import com.slu.campus.online.QzxyBill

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
}
