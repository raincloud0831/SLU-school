package com.slu.campus

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.slu.campus.ui.CampusApp
import com.slu.campus.widget.CampusKeepAliveService
import com.slu.campus.widget.ReminderNotifications

class MainActivity : ComponentActivity() {
    private var pendingNavTarget by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        CampusKeepAliveService.startIfEnabled(this)
        enableEdgeToEdge()
        consumeNavIntent(intent)
        setContent {
            CampusApp(
                pendingNavTarget = pendingNavTarget,
                onNavTargetConsumed = { pendingNavTarget = null },
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        consumeNavIntent(intent)
    }

    private fun consumeNavIntent(intent: Intent?) {
        val target = intent?.getStringExtra(ReminderNotifications.EXTRA_NAV_TARGET)
        if (!target.isNullOrBlank()) {
            pendingNavTarget = target
            intent.removeExtra(ReminderNotifications.EXTRA_NAV_TARGET)
        }
    }
}
