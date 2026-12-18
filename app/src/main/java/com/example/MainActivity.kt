package com.example

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.cloud.CloudListenerService
import com.example.cloud.CloudNotificationHelper
import com.example.ui.MirsalRoot
import com.example.ui.theme.MirsalTheme
import com.example.ui.viewmodel.MirsalViewModel
import kotlinx.coroutines.flow.MutableStateFlow

class MainActivity : ComponentActivity() {

    private val viewModel: MirsalViewModel by viewModels()
    private val pendingOpenChatId = MutableStateFlow<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleIncomingIntent(intent)
        setContent {
            val themeMode by viewModel.themeMode.collectAsStateWithLifecycle()
            val accentPalette by viewModel.accentPalette.collectAsStateWithLifecycle()
            val openChatId by pendingOpenChatId.collectAsStateWithLifecycle()
            MirsalTheme(themeMode = themeMode, accentPalette = accentPalette) {
                MirsalRoot(
                    viewModel = viewModel,
                    pendingOpenChatId = openChatId,
                    onConsumePendingChatId = { pendingOpenChatId.value = null }
                )
            }
        }
    }

    override fun onStart() {
        super.onStart()
        CloudListenerService.isAppInForeground = true
    }

    override fun onStop() {
        CloudListenerService.isAppInForeground = false
        super.onStop()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return

        val chatId = intent.getStringExtra(CloudNotificationHelper.EXTRA_OPEN_CHAT_ID)
        if (!chatId.isNullOrBlank()) {
            pendingOpenChatId.value = chatId
            intent.removeExtra(CloudNotificationHelper.EXTRA_OPEN_CHAT_ID)
        }

        if (intent.action == Intent.ACTION_SEND) {
            val sharedUri: Uri? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableExtra(Intent.EXTRA_STREAM)
            }
            val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)
            if (sharedUri != null || !sharedText.isNullOrBlank()) {
                viewModel.handleIncomingSharedUri(sharedUri, sharedText)
                intent.action = null
            }
        }
    }
}
