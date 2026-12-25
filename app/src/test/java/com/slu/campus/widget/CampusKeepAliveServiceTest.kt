package com.slu.campus.widget

import android.app.Application
import android.app.AlarmManager
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import com.slu.campus.data.ReminderSettings
import com.slu.campus.online.OnlineStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class CampusKeepAliveServiceTest {
    private lateinit var app: Application

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        listOf("slu_online_prefs", "slu_secure_store", "slu_reminder_prefs").forEach { name ->
            app.getSharedPreferences(name, 0).edit().clear().commit()
        }
    }

    @Test
    fun `enabled service enters foreground with persistent low priority notification and watchdog`() {
        val service = Robolectric.buildService(CampusKeepAliveService::class.java).create().get()
        val result = service.onStartCommand(Intent(app, CampusKeepAliveService::class.java), 0, 1)
        val shadow = Shadows.shadowOf(service)
        assertTrue(shadow.isLastForegroundNotificationAttached)
        assertEquals(7090, shadow.lastForegroundNotificationId)
        val notification = shadow.lastForegroundNotification
        assertNotNull(notification)
        assertEquals(ReminderNotifications.CHANNEL_KEEP_ALIVE, notification.channelId)
        assertTrue(notification.flags and android.app.Notification.FLAG_ONGOING_EVENT != 0)
        assertEquals(android.app.Service.START_STICKY, result)

        val alarmManager = app.getSystemService(AlarmManager::class.java)
        val heartbeat = Shadows.shadowOf(alarmManager).scheduledAlarms.any { alarm ->
            Shadows.shadowOf(alarm.operation).savedIntent.action == "com.slu.campus.action.KEEP_ALIVE_HEARTBEAT"
        }
        assertTrue("Expected keep-alive heartbeat alarm", heartbeat)
    }

    @Test
    fun `disabled service stops itself and never enters foreground`() {
        OnlineStore(app).saveReminderSettings(ReminderSettings(backgroundKeepAliveEnabled = false))
        val service = Robolectric.buildService(CampusKeepAliveService::class.java).create().get()
        val result = service.onStartCommand(Intent(app, CampusKeepAliveService::class.java), 0, 1)
        val shadow = Shadows.shadowOf(service)
        assertFalse(shadow.isLastForegroundNotificationAttached)
        assertTrue(shadow.isStoppedBySelf)
        assertEquals(android.app.Service.START_NOT_STICKY, result)
    }
}
