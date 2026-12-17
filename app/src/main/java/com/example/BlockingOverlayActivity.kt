package com.example

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.preferences.AnchorPreferencesRepository
import com.example.service.FocusSessionManager
import com.example.service.FocusTimerService
import com.example.ui.screens.BlockingOverlayScreen
import com.example.ui.theme.AnchorTheme
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class BlockingOverlayActivity : ComponentActivity() {

    @Inject lateinit var focusSessionManager: FocusSessionManager
    @Inject lateinit var preferencesRepository: AnchorPreferencesRepository

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val blockedAppName = intent?.getStringExtra(EXTRA_BLOCKED_APP_NAME)
            ?: intent?.getStringExtra(EXTRA_BLOCKED_PACKAGE)
            ?: "Distracting App"

        setContent {
            val timerSnapshot by focusSessionManager.timerSnapshot.collectAsStateWithLifecycle()
            val prefs by preferencesRepository.preferencesFlow.collectAsStateWithLifecycle(
                initialValue = com.example.domain.model.ShieldPreferences()
            )

            AnchorTheme(darkTheme = prefs.darkThemeEnabled) {
                BlockingOverlayScreen(
                    blockedAppName = blockedAppName,
                    snapshot = timerSnapshot,
                    onReturnToStudy = {
                        val mainIntent = Intent(this, MainActivity::class.java).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                        }
                        startActivity(mainIntent)
                        finish()
                    },
                    onGrantTemporaryPass = {
                        focusSessionManager.grantTemporaryBypass(120_000L)
                        finish()
                    },
                    onEndSessionEarly = {
                        FocusTimerService.dispatchAction(this, FocusTimerService.ACTION_STOP_AND_SAVE)
                        finish()
                    }
                )
            }
        }
    }

    companion object {
        const val EXTRA_BLOCKED_PACKAGE = "extra_blocked_package"
        const val EXTRA_BLOCKED_APP_NAME = "extra_blocked_app_name"
    }
}
