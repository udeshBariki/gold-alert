package com.goldalert.app

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.goldalert.app.ui.MainScreen
import com.goldalert.app.ui.OnboardingScreen
import com.goldalert.app.ui.SettingsScreen
import com.goldalert.app.ui.theme.GoldAlertTheme

class MainActivity : ComponentActivity() {

    private enum class Screen {
        ONBOARDING,
        MAIN,
        SETTINGS
    }

    private var currentScreen by mutableStateOf(Screen.MAIN)
    private var notificationsGranted by mutableStateOf(true)

    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            notificationsGranted = granted || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AppState.init(this)

        notificationsGranted = hasNotificationPermission()
        currentScreen = if (AppState.uiState.value.firstRunCompleted) {
            Screen.MAIN
        } else {
            Screen.ONBOARDING
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !notificationsGranted) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }

        setContent {
            GoldAlertTheme {
                val state by AppState.uiState.collectAsStateWithLifecycle()

                when (currentScreen) {
                    Screen.ONBOARDING -> OnboardingScreen(
                        notificationsGranted = notificationsGranted,
                        onRequestNotifications = { requestNotificationPermissionIfNeeded() },
                        onComplete = {
                            AppState.markFirstRunCompleted()
                            currentScreen = Screen.MAIN
                        }
                    )

                    Screen.SETTINGS -> SettingsScreen(
                        initialConfig = state.telegramConfig,
                        onSaveTelegram = { config -> AppState.saveTelegramConfig(config) },
                        onTestAlarm = { AlertService.testAlarm(this) },
                        onOpenSetupGuide = { currentScreen = Screen.ONBOARDING },
                        onBack = { currentScreen = Screen.MAIN }
                    )

                    Screen.MAIN -> MainScreen(
                        state = state,
                        onToggleMonitoring = { enable ->
                            if (enable) {
                                requestNotificationPermissionIfNeeded()
                                AlertService.start(this)
                            } else {
                                AlertService.stop(this)
                            }
                        },
                        onPriceBasisChange = { basis -> AppState.setPriceBasis(basis) },
                        onAddAlert = { price, note -> AppState.addAlert(price, note) },
                        onDeleteAlert = { id -> AppState.deleteAlert(id) },
                        onRearmAlert = { id -> AppState.rearmAlert(id) },
                        onDismissAlarm = { AlertService.dismissAlarm(this) },
                        onOpenSettings = { currentScreen = Screen.SETTINGS },
                        onOpenSetupGuide = { currentScreen = Screen.ONBOARDING }
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        notificationsGranted = hasNotificationPermission()
    }

    private fun hasNotificationPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !hasNotificationPermission()) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}
