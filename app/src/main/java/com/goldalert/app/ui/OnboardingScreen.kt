package com.goldalert.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.goldalert.app.DeviceSettingsHelper
import com.goldalert.app.ui.theme.BorderSubtle
import com.goldalert.app.ui.theme.CanvasDark
import com.goldalert.app.ui.theme.GoldOnPrimary
import com.goldalert.app.ui.theme.GoldPrimary
import com.goldalert.app.ui.theme.StatusLive
import com.goldalert.app.ui.theme.SurfaceDark
import com.goldalert.app.ui.theme.TextMuted
import com.goldalert.app.ui.theme.TextPrimary

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OnboardingScreen(
    notificationsGranted: Boolean,
    onRequestNotifications: () -> Unit,
    onComplete: () -> Unit
) {
    val context = LocalContext.current
    val batteryUnrestricted = DeviceSettingsHelper.isIgnoringBatteryOptimizations(context)

    Scaffold(
        containerColor = CanvasDark,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "iQOO 9 Pro Reliability Setup",
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = CanvasDark)
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = "FuntouchOS / OriginOS aggressively stops background apps when the screen turns off. Complete these 5 steps once so your XAUTUSD alerts ring instantly during a 5-hour session.",
                style = MaterialTheme.typography.bodyMedium,
                color = TextMuted
            )

            SetupStepCard(
                stepNumber = "1",
                title = "Allow Notifications (Android 13+)",
                description = "Required for the persistent 'Gold Alert is ON' monitor notification, loud price alarms, and the 60-second feed-lost warning.",
                actionLabel = if (notificationsGranted) "Granted" else "Grant Notification Permission",
                isDone = notificationsGranted,
                onClick = onRequestNotifications
            )

            SetupStepCard(
                stepNumber = "2",
                title = "Battery: Unrestricted / High Background Power",
                description = "Tap below to disable Android battery optimization. On iQOO/Vivo, also verify Settings → Battery → Background power consumption management → Gold Alert → Don't restrict.",
                actionLabel = if (batteryUnrestricted) "Unrestricted (Open Settings)" else "Allow Unrestricted Battery",
                isDone = batteryUnrestricted,
                onClick = { DeviceSettingsHelper.openBatteryUnrestrictedSettings(context) }
            )

            SetupStepCard(
                stepNumber = "3",
                title = "Enable Autostart (iManager)",
                description = "Open iManager → App management → Autostart (or App info → Permissions → Autostart) and toggle Gold Alert ON so FuntouchOS doesn't kill the service.",
                actionLabel = "Open Autostart / App Info",
                isDone = false,
                onClick = { DeviceSettingsHelper.openIqooAutostartSettings(context) }
            )

            SetupStepCard(
                stepNumber = "4",
                title = "Lock Gold Alert in Recents",
                description = "After opening Gold Alert, swipe up to open the Recent Apps switcher, tap the Gold Alert icon or down-arrow above the card, and tap Lock (padlock icon).",
                actionLabel = "Open App Info",
                isDone = false,
                onClick = { DeviceSettingsHelper.openAppDetails(context) }
            )

            SetupStepCard(
                stepNumber = "5",
                title = "Do Not Disturb Exception",
                description = "Gold Alert rings on the ALARM audio stream so it bypasses Silent/Vibrate. In Do Not Disturb settings, verify Alarms & Gold Alert notifications are allowed to interrupt.",
                actionLabel = "Open Do Not Disturb Settings",
                isDone = false,
                onClick = { DeviceSettingsHelper.openDoNotDisturbSettings(context) }
            )

            Spacer(modifier = Modifier.height(4.dp))

            Button(
                onClick = onComplete,
                colors = ButtonDefaults.buttonColors(
                    containerColor = GoldPrimary,
                    contentColor = GoldOnPrimary
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
            ) {
                Text(
                    text = "Continue to Gold Alert",
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.titleSmall
                )
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun SetupStepCard(
    stepNumber: String,
    title: String,
    description: String,
    actionLabel: String,
    isDone: Boolean,
    onClick: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = SurfaceDark),
        border = BorderStroke(1.dp, if (isDone) StatusLive.copy(alpha = 0.55f) else BorderSubtle),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "$stepNumber.",
                    color = GoldPrimary,
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.titleSmall
                )
                Text(
                    text = title,
                    color = TextPrimary,
                    fontWeight = FontWeight.SemiBold,
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f)
                )
                if (isDone) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = "Configured",
                        tint = StatusLive,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted
            )

            OutlinedButton(
                onClick = onClick,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(actionLabel)
                Spacer(modifier = Modifier.width(6.dp))
                Icon(
                    imageVector = Icons.Rounded.OpenInNew,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}
