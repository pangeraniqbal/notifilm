package com.notifilm.app

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.notifilm.app.ui.NotifilmApp

class MainActivity : ComponentActivity() {

    private var pendingDeepLinkFranchiseId by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )

        pendingDeepLinkFranchiseId = extractFranchiseId(intent)

        setContent {
            NotifilmApp(
                deepLinkFranchiseId = pendingDeepLinkFranchiseId,
                onDeepLinkConsumed = { pendingDeepLinkFranchiseId = null },
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        extractFranchiseId(intent)?.let { franchiseId ->
            pendingDeepLinkFranchiseId = franchiseId
        }
    }

    private fun extractFranchiseId(intent: Intent?): String? {
        if (intent == null) return null

        val extraId = intent.getStringExtra(EXTRA_FRANCHISE_ID)?.trim()
        if (!extraId.isNullOrEmpty()) return extraId

        val uri = intent.data
        if (uri != null && uri.scheme == "notifilm" && uri.host == "franchise") {
            return uri.lastPathSegment?.trim()?.takeIf { it.isNotEmpty() }
        }

        return null
    }

    companion object {
        const val EXTRA_FRANCHISE_ID = "com.notifilm.app.EXTRA_FRANCHISE_ID"
    }
}
