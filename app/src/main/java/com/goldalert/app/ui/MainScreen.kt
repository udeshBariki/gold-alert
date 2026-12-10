package com.goldalert.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.TrendingDown
import androidx.compose.material.icons.rounded.TrendingUp
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.goldalert.app.ActiveAlarm
import com.goldalert.app.AlertDirection
import com.goldalert.app.AlertEvaluator
import com.goldalert.app.ConnectionStatus
import com.goldalert.app.PriceAlert
import com.goldalert.app.PriceBasis
import com.goldalert.app.UiState
import com.goldalert.app.ui.theme.BorderSubtle
import com.goldalert.app.ui.theme.CanvasDark
import com.goldalert.app.ui.theme.GoldOnPrimary
import com.goldalert.app.ui.theme.GoldPrimary
import com.goldalert.app.ui.theme.StatusDanger
import com.goldalert.app.ui.theme.StatusLive
import com.goldalert.app.ui.theme.StatusWarn
import com.goldalert.app.ui.theme.SurfaceDark
import com.goldalert.app.ui.theme.SurfaceElevated
import com.goldalert.app.ui.theme.TextMuted
import com.goldalert.app.ui.theme.TextPrimary
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(
    state: UiState,
    onToggleMonitoring: (Boolean) -> Unit,
    onPriceBasisChange: (PriceBasis) -> Unit,
    onAddAlert: (Double, String) -> String?,
    onDeleteAlert: (String) -> Unit,
    onRearmAlert: (String) -> String?,
    onDismissAlarm: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenSetupGuide: () -> Unit
) {
    var priceInput by remember { mutableStateOf("") }
    var noteInput by remember { mutableStateOf("") }
    var formError by remember { mutableStateOf<String?>(null) }

    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(state.isMonitoring) {
        while (state.isMonitoring) {
            nowMs = System.currentTimeMillis()
            delay(1_000L)
        }
    }

    Scaffold(
        containerColor = CanvasDark,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "Gold Alert",
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary
                        )
                        Text(
                            text = "XAUTUSD · Delta Exchange India",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextMuted
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = CanvasDark),
                actions = {
                    IconButton(onClick = onOpenSetupGuide) {
                        Icon(
                            imageVector = Icons.Rounded.Shield,
                            contentDescription = "iQOO reliability setup",
                            tint = GoldPrimary
                        )
                    }
                    IconButton(onClick = onOpenSettings) {
                        Icon(
                            imageVector = Icons.Rounded.Settings,
                            contentDescription = "Settings",
                            tint = TextPrimary
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (state.activeAlarm != null) {
                item(key = "active_alarm") {
                    ActiveAlarmBanner(
                        alarm = state.activeAlarm,
                        onDismiss = onDismissAlarm
                    )
                }
            }

            if (state.connectionStatus == ConnectionStatus.FEED_STALE) {
                item(key = "feed_stale_warning") {
                    FeedStaleBanner()
                }
            }

            item(key = "monitor_card") {
                MonitorAndPriceCard(
                    state = state,
                    nowMs = nowMs,
                    onToggleMonitoring = onToggleMonitoring,
                    onPriceBasisChange = onPriceBasisChange
                )
            }

            item(key = "add_alert_card") {
                AddAlertCard(
                    currentPrice = state.activePrice,
                    priceBasis = state.priceBasis,
                    priceInput = priceInput,
                    noteInput = noteInput,
                    errorMessage = formError,
                    onPriceInputChange = {
                        priceInput = it
                        formError = null
                    },
                    onNoteInputChange = { noteInput = it },
                    onSubmit = {
                        val parsed = priceInput.trim().toDoubleOrNull()
                        if (parsed == null) {
                            formError = "Enter a valid number (for example, 3780.50)."
                        } else {
                            val err = onAddAlert(parsed, noteInput)
                            if (err != null) {
                                formError = err
                            } else {
                                priceInput = ""
                                noteInput = ""
                                formError = null
                            }
                        }
                    }
                )
            }

            item(key = "alerts_header") {
                val armedCount = state.alerts.count { !it.isTriggered }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Price Alerts",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = TextPrimary
                    )
                    Text(
                        text = "$armedCount waiting · ${state.alerts.size} total",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted
                    )
                }
            }

            if (state.alerts.isEmpty()) {
                item(key = "empty_alerts") {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = SurfaceDark),
                        border = BorderStroke(1.dp, BorderSubtle),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "No alerts set yet",
                                style = MaterialTheme.typography.titleSmall,
                                color = TextPrimary
                            )
                            Text(
                                text = "Turn monitoring ON to load live XAUTUSD price, then add a level above or below market.",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextMuted
                            )
                        }
                    }
                }
            } else {
                items(state.alerts, key = { it.id }) { alert ->
                    AlertRowCard(
                        alert = alert,
                        onRearm = {
                            val err = onRearmAlert(alert.id)
                            if (err != null) formError = err
                        },
                        onDelete = { onDeleteAlert(alert.id) }
                    )
                }
            }

            item { Spacer(modifier = Modifier.height(24.dp)) }
        }
    }
}

@Composable
private fun ActiveAlarmBanner(
    alarm: ActiveAlarm,
    onDismiss: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = StatusDanger),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.NotificationsActive,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(28.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "ALERT HIT: $${AlertEvaluator.formatPrice(alarm.alert.targetPrice)}",
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        text = "XAUTUSD ${alarm.basis.label}: $${AlertEvaluator.formatPrice(alarm.hitPrice)}",
                        color = Color.White.copy(alpha = 0.92f),
                        style = MaterialTheme.typography.bodyMedium
                    )
                    if (alarm.alert.note.isNotBlank()) {
                        Text(
                            text = alarm.alert.note,
                            color = Color.White,
                            fontWeight = FontWeight.Medium,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
            Button(
                onClick = onDismiss,
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color.White,
                    contentColor = StatusDanger
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                Text("Dismiss Alarm", fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun FeedStaleBanner() {
    Card(
        colors = CardDefaults.cardColors(containerColor = Color(0xFF3A1616)),
        border = BorderStroke(1.dp, StatusDanger),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Warning,
                contentDescription = null,
                tint = StatusDanger
            )
            Text(
                text = "Price feed lost — alerts are NOT being checked. Waiting for Delta Exchange India ticks to resume.",
                style = MaterialTheme.typography.bodySmall,
                color = TextPrimary
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MonitorAndPriceCard(
    state: UiState,
    nowMs: Long,
    onToggleMonitoring: (Boolean) -> Unit,
    onPriceBasisChange: (PriceBasis) -> Unit
) {
    val statusColor = when (state.connectionStatus) {
        ConnectionStatus.LIVE -> StatusLive
        ConnectionStatus.CONNECTING, ConnectionStatus.RECONNECTING -> StatusWarn
        ConnectionStatus.FEED_STALE -> StatusDanger
        ConnectionStatus.OFF -> TextMuted
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = SurfaceDark),
        border = BorderStroke(1.dp, BorderSubtle),
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = if (state.isMonitoring) "Monitoring ON" else "Monitoring OFF",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(9.dp)
                                .clip(CircleShape)
                                .background(statusColor)
                        )
                        Text(
                            text = state.connectionStatus.label,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            color = statusColor
                        )
                        val remainingMs = state.sessionEndsAtMs?.let { (it - nowMs).coerceAtLeast(0L) }
                        if (state.isMonitoring && remainingMs != null) {
                            val totalMinutes = (remainingMs / 60_000L).toInt()
                            val hours = totalMinutes / 60
                            val mins = totalMinutes % 60
                            Text(
                                text = "· Auto-off in ${hours}h ${mins}m",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextMuted
                            )
                        }
                    }
                }

                Switch(
                    checked = state.isMonitoring,
                    onCheckedChange = onToggleMonitoring,
                    modifier = Modifier.scale(1.25f),
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = GoldOnPrimary,
                        checkedTrackColor = GoldPrimary,
                        uncheckedThumbColor = TextMuted,
                        uncheckedTrackColor = SurfaceElevated
                    )
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "XAUTUSD · ${state.priceBasis.label}",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted
                )
                Text(
                    text = state.activePrice?.let { "$${AlertEvaluator.formatPrice(it)}" } ?: "— —",
                    style = TextStyle(
                        fontSize = 42.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        fontFeatureSettings = "tnum",
                        color = if (state.activePrice != null) GoldPrimary else TextMuted
                    )
                )
                val otherBasis = if (state.priceBasis == PriceBasis.LAST_TRADED) {
                    PriceBasis.MARK
                } else {
                    PriceBasis.LAST_TRADED
                }
                val otherPrice = state.ticker?.priceFor(otherBasis)
                if (otherPrice != null) {
                    Text(
                        text = "${otherBasis.label}: $${AlertEvaluator.formatPrice(otherPrice)}",
                        style = TextStyle(
                            fontSize = 13.sp,
                            fontFamily = FontFamily.Monospace,
                            fontFeatureSettings = "tnum",
                            color = TextMuted
                        )
                    )
                }
            }

            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                PriceBasis.entries.forEachIndexed { index, basis ->
                    SegmentedButton(
                        selected = state.priceBasis == basis,
                        onClick = { onPriceBasisChange(basis) },
                        shape = SegmentedButtonDefaults.itemShape(
                            index = index,
                            count = PriceBasis.entries.size
                        ),
                        colors = SegmentedButtonDefaults.colors(
                            activeContainerColor = GoldPrimary,
                            activeContentColor = GoldOnPrimary,
                            inactiveContainerColor = SurfaceElevated,
                            inactiveContentColor = TextPrimary
                        )
                    ) {
                        Text(
                            text = basis.label,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AddAlertCard(
    currentPrice: Double?,
    priceBasis: PriceBasis,
    priceInput: String,
    noteInput: String,
    errorMessage: String?,
    onPriceInputChange: (String) -> Unit,
    onNoteInputChange: (String) -> Unit,
    onSubmit: () -> Unit
) {
    val parsedTarget = priceInput.trim().toDoubleOrNull()
    val detectedDirection = if (parsedTarget != null && currentPrice != null) {
        AlertEvaluator.detectDirection(parsedTarget, currentPrice)
    } else {
        null
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = SurfaceDark),
        border = BorderStroke(1.dp, BorderSubtle),
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "New Price Alert",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = TextPrimary
            )

            OutlinedTextField(
                value = priceInput,
                onValueChange = onPriceInputChange,
                label = { Text("Target XAUTUSD price (${priceBasis.label})") },
                placeholder = {
                    Text(
                        currentPrice?.let { AlertEvaluator.formatPrice(it + 5.0) } ?: "3780.00"
                    )
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = noteInput,
                onValueChange = onNoteInputChange,
                label = { Text("Note / label (optional)") },
                placeholder = { Text("e.g. Resistance breakout or TP1") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            if (currentPrice == null) {
                Text(
                    text = "Current price is unknown. Switch monitoring ON to fetch live XAUTUSD before adding alerts.",
                    style = MaterialTheme.typography.bodySmall,
                    color = StatusWarn
                )
            } else if (detectedDirection != null && parsedTarget != null) {
                val hint = if (detectedDirection == AlertDirection.ABOVE) {
                    "Auto-direction: ABOVE — rings when price rises to ≥ $${AlertEvaluator.formatPrice(parsedTarget)}"
                } else {
                    "Auto-direction: BELOW — rings when price drops to ≤ $${AlertEvaluator.formatPrice(parsedTarget)}"
                }
                Text(
                    text = hint,
                    style = MaterialTheme.typography.bodySmall,
                    color = GoldPrimary
                )
            }

            if (errorMessage != null) {
                Text(
                    text = errorMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = StatusDanger
                )
            }

            Button(
                onClick = onSubmit,
                enabled = priceInput.isNotBlank(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = GoldPrimary,
                    contentColor = GoldOnPrimary
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("Add Alert", fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun AlertRowCard(
    alert: PriceAlert,
    onRearm: () -> Unit,
    onDelete: () -> Unit
) {
    val isAbove = alert.direction == AlertDirection.ABOVE
    val dirColor = if (isAbove) StatusLive else StatusDanger

    Card(
        colors = CardDefaults.cardColors(
            containerColor = if (alert.isTriggered) SurfaceElevated else SurfaceDark
        ),
        border = BorderStroke(
            width = 1.dp,
            color = if (alert.isTriggered) GoldPrimary.copy(alpha = 0.5f) else BorderSubtle
        ),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = if (isAbove) Icons.Rounded.TrendingUp else Icons.Rounded.TrendingDown,
                        contentDescription = alert.direction.label,
                        tint = dirColor,
                        modifier = Modifier.size(22.dp)
                    )
                    Column {
                        Text(
                            text = "$${AlertEvaluator.formatPrice(alert.targetPrice)}",
                            style = TextStyle(
                                fontSize = 20.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace,
                                fontFeatureSettings = "tnum",
                                color = TextPrimary
                            )
                        )
                        Text(
                            text = "${alert.direction.label} · ${if (alert.isTriggered) "Triggered" else "Waiting"}",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (alert.isTriggered) GoldPrimary else TextMuted
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (alert.isTriggered) {
                        OutlinedButton(
                            onClick = onRearm,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Re-arm", fontSize = 13.sp)
                        }
                    }
                    IconButton(onClick = onDelete) {
                        Icon(
                            imageVector = Icons.Rounded.Delete,
                            contentDescription = "Delete alert",
                            tint = TextMuted
                        )
                    }
                }
            }

            if (alert.note.isNotBlank()) {
                Text(
                    text = alert.note,
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextPrimary.copy(alpha = 0.9f)
                )
            }

            if (alert.isTriggered && alert.triggeredPrice != null) {
                Text(
                    text = "Hit at $${AlertEvaluator.formatPrice(alert.triggeredPrice)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = GoldPrimary
                )
            }
        }
    }
}
