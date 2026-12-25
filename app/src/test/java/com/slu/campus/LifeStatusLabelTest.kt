package com.slu.campus

import com.slu.campus.online.HairdryerOrder
import com.slu.campus.online.LifeCategory
import com.slu.campus.ui.HairdryerUiState
import com.slu.campus.ui.LifeUsageState
import com.slu.campus.ui.QzxyUiState
import com.slu.campus.ui.WasherUiState
import com.slu.campus.ui.screens.lifeDeviceActivityLabel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LifeStatusLabelTest {
    @Test
    fun `refreshed idle hairdryer and washer show idle on life tab`() {
        val qzxy = QzxyUiState(
            washer = WasherUiState(refreshedAtMs = 100L),
            hairdryer = HairdryerUiState(refreshedAtMs = 100L),
        )
        assertEquals("空闲", lifeDeviceActivityLabel(qzxy, LifeCategory.WASHER))
        assertEquals("空闲", lifeDeviceActivityLabel(qzxy, LifeCategory.HAIR_DRYER))
    }

    @Test
    fun `unknown device state has no badge while active or occupied states override idle`() {
        assertNull(lifeDeviceActivityLabel(QzxyUiState(), LifeCategory.HAIR_DRYER))
        assertNull(lifeDeviceActivityLabel(QzxyUiState(), LifeCategory.WASHER))

        val hairdryer = QzxyUiState(
            hairdryer = HairdryerUiState(
                order = HairdryerOrder(orderNo = "DRY-1"),
                refreshedAtMs = 100L,
            ),
        )
        assertEquals("使用中", lifeDeviceActivityLabel(hairdryer, LifeCategory.HAIR_DRYER))

        val occupied = QzxyUiState(
            hairdryer = HairdryerUiState(
                occupiedMessage = "设备正在使用中",
                refreshedAtMs = 100L,
            ),
        )
        assertEquals("他人使用中", lifeDeviceActivityLabel(occupied, LifeCategory.HAIR_DRYER))
    }

    @Test
    fun `water idle state is labeled consistently`() {
        val qzxy = QzxyUiState(usage = mapOf(LifeCategory.DRINKING to LifeUsageState.Idle))
        assertEquals("空闲", lifeDeviceActivityLabel(qzxy, LifeCategory.DRINKING))
    }
}
