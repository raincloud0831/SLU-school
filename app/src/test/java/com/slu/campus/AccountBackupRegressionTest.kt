package com.slu.campus

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.slu.campus.data.ConfigImportMode
import com.slu.campus.data.LocalConfigBackup
import com.slu.campus.domain.CourseTimeOverride
import com.slu.campus.online.OnlineStore
import com.slu.campus.ui.CampusViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@OptIn(ExperimentalCoroutinesApi::class)
class AccountBackupRegressionTest {
    private lateinit var app: Application
    private val remote = FakeXqeRemoteForTests()
    private val backup = LocalConfigBackup(
        courseCustomRoomsByTerm = mapOf("20260" to mapOf("course|1|1-2" to "Room A")),
        courseCustomTimesByTerm = mapOf("20260" to mapOf("course|1|1-2" to CourseTimeOverride("08:00", "09:40"))),
    )

    @Before
    fun setup() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        app = ApplicationProvider.getApplicationContext()
        listOf("slu_online_prefs", "slu_secure_store", "slu_campus_prefs", "slu_offline_cache", "slu_reminder_prefs")
            .forEach { app.getSharedPreferences(it, 0).edit().clear().commit() }
    }

    @After
    fun teardown() = Dispatchers.resetMain()

    private fun model() = CampusViewModel(
        app, FakeQzxyRemoteForTests(), remote, OnlineStore(app), autoSync = false, bleClient = FakeBleClientForTests(),
    )

    private fun CampusViewModel.login(account: String) {
        selectXqeSchool(remote.schoolsList.first())
        submitXqeLogin(account, "sample")
        check(uiState.value.xqe.week != null)
    }

    private suspend fun CampusViewModel.export() =
        parseConfigBackupJson(exportConfigBackupJson(includeWallpapers = false)).getOrThrow()

    @Test
    fun `a backup imported before login survives restart and stays unassigned`() = runBlocking {
        model().applyConfigBackup(backup, ConfigImportMode.OVERWRITE)
        val cold = model()
        val pending = cold.export()
        assertEquals(backup.courseCustomRoomsByTerm, pending.courseCustomRoomsByTerm)
        assertEquals(backup.courseCustomTimesByTerm, pending.courseCustomTimesByTerm)
        cold.login("second")
        assertTrue(cold.export().courseCustomRoomsByTerm.isEmpty())
        cold.applyConfigBackup(pending, ConfigImportMode.MERGE)
        assertEquals(backup.courseCustomRoomsByTerm, cold.export().courseCustomRoomsByTerm)
    }

    @Test
    fun `overwriting a different account preserves the original rooms and times`() = runBlocking {
        val vm = model()
        vm.login("first")
        vm.applyConfigBackup(backup, ConfigImportMode.OVERWRITE)
        vm.logoutXqe()
        vm.login("second")
        assertTrue(vm.export().courseCustomRoomsByTerm.isEmpty())
        vm.applyConfigBackup(LocalConfigBackup(), ConfigImportMode.OVERWRITE)
        vm.logoutXqe()
        vm.login("first")
        val restored = vm.export()
        assertEquals(backup.courseCustomRoomsByTerm, restored.courseCustomRoomsByTerm)
        assertEquals(backup.courseCustomTimesByTerm, restored.courseCustomTimesByTerm)
    }

    @Test
    fun `search history is local even when importing an older backup`() = runBlocking {
        val store = OnlineStore(app)
        val local = listOf("private-query")
        store.saveLibrarySearchHistory(local)
        val vm = model()
        assertFalse(vm.exportConfigBackupJson(false).contains(local.single()))
        vm.applyConfigBackup(backup.copy(librarySearchHistory = listOf("old-query")), ConfigImportMode.OVERWRITE)
        assertEquals(local, store.loadLibrarySearchHistory())
    }
}
