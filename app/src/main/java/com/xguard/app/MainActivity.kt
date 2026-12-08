package com.xguard.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.xguard.app.navigation.XGuardNavHost
import com.xguard.app.service.alarm.SecurityAlarmService
import com.xguard.app.ui.theme.XGuardTheme

class MainActivity : ComponentActivity() {

    private var pendingEventId by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        hideSystemNavigationBar()

        pendingEventId = if (savedInstanceState == null) {
            extractEventId(intent)
        } else {
            savedInstanceState.getString(STATE_PENDING_EVENT_ID)
        }

        val container = (application as XGuardApplication).container

        setContent {
            XGuardTheme {
                XGuardNavHost(
                    container = container,
                    pendingEventId = pendingEventId,
                    onPendingEventIdConsumed = { pendingEventId = null },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        extractEventId(intent)?.let { eventId ->
            pendingEventId = eventId
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(STATE_PENDING_EVENT_ID, pendingEventId)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            hideSystemNavigationBar()
        }
    }

    private fun hideSystemNavigationBar() {
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.navigationBars())
    }

    private fun extractEventId(intent: Intent?): String? =
        intent?.getStringExtra(SecurityAlarmService.EXTRA_EVENT_ID)
            ?.takeIf { it.isNotBlank() }

    private companion object {
        const val STATE_PENDING_EVENT_ID = "state_pending_event_id"
    }
}
