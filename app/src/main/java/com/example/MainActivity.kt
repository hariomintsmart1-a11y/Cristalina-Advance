package com.example

import android.content.Intent
import android.os.Bundle
import android.webkit.WebView
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.example.notifications.NocNotificationManager
import com.example.ui.CristalinaWebScreen
import com.example.ui.NocViewModel
import com.example.ui.theme.CristalinaNocTheme

class MainActivity : ComponentActivity() {

    private val nocViewModel: NocViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        WebView.enableSlowWholeDocumentDraw()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        NocNotificationManager.ensureChannels(this)
        handleNotificationIntent(intent)

        setContent {
            CristalinaNocTheme {
                CristalinaWebScreen(viewModel = nocViewModel)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleNotificationIntent(intent)
    }

    private fun handleNotificationIntent(intent: Intent?) {
        if (intent == null) return
        val ticketId = intent.getStringExtra(NocNotificationManager.EXTRA_COMPLAINT_ID)
        val openNoc = intent.getBooleanExtra(NocNotificationManager.EXTRA_OPEN_NOC_VIEW, false)
        if (!ticketId.isNullOrBlank() || openNoc) {
            nocViewModel.handleDeepLink(ticketId, openNoc)
        }
    }
}
