package com.example

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.mutableStateOf
import com.example.core.configureAppCheck
import com.example.ui.IncomingSharePayload
import com.example.ui.PulseFlowApp
import com.example.ui.theme.PulseFlowTheme

class MainActivity : ComponentActivity() {

    private val incomingShareState = mutableStateOf<IncomingSharePayload?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Configure Firebase App Check with launch intent before any UI or Firebase calls
        configureAppCheck(this, intent)

        enableEdgeToEdge()
        captureShareIntent(intent)

        setContent {
            PulseFlowTheme {
                PulseFlowApp(
                    incomingShare = incomingShareState.value,
                    onShareConsumed = { incomingShareState.value = null },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        captureShareIntent(intent)
    }

    private fun captureShareIntent(intent: Intent?) {
        if (intent?.action == Intent.ACTION_SEND && intent.type == "text/plain") {
            val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)?.trim().orEmpty()
            val subject = intent.getStringExtra(Intent.EXTRA_SUBJECT)?.trim().orEmpty()
            val referrerHint = referrer?.host.orEmpty().let { host ->
                when {
                    "facebook" in host -> "Facebook"
                    "orca" in host -> "Messenger"
                    "messaging" in host -> "Messages"
                    "whatsapp" in host -> "WhatsApp"
                    "instagram" in host -> "Instagram"
                    else -> subject.ifBlank { "Shared App" }
                }
            }
            if (sharedText.isNotBlank()) {
                incomingShareState.value = IncomingSharePayload(
                    text = sharedText,
                    sourceApp = referrerHint,
                )
            }
        }
    }
}
