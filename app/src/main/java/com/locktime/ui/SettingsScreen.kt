package com.locktime.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.locktime.data.Pin
import com.locktime.data.Store
import com.locktime.service.LockService

/** Gap options in seconds. */
private val GAP_VALUES = listOf(5, 10, 30, 60, 120, 180, 300, 600, 900, 1200, 1800, 2700, 3600)

private fun formatGap(sec: Int): String = if (sec < 60) "$sec sec" else "${sec / 60} min"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val store = remember { Store.get(ctx) }
    val resume = rememberResumeTick()

    var gap by remember { mutableIntStateOf(store.gapSeconds) }
    var gate by remember { mutableStateOf<(() -> Unit)?>(null) }
    var gateReason by remember { mutableStateOf("") }
    var creatingPin by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }

    val serviceOn = remember(resume) { LockService.isEnabled(ctx) }
    val batteryOk = remember(resume) { Perms.batteryExempt(ctx) }
    val notifOk = remember(resume) {
        Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Settings") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            )
        },
    ) { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            SettingsCard("What counts as an opening") {
                Text(
                    "For apps without a time limit, coming back to an app within this time continues the same opening. " +
                        "For apps with a time limit, you have 30 seconds.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                Stepper(gap, GAP_VALUES, { v ->
                    if (v > gap) {
                        gateReason = "A longer gap loosens your limits."
                        gate = { store.gapSeconds = v; gap = v }
                    } else {
                        store.gapSeconds = v; gap = v
                    }
                }) { formatGap(it) }
            }

            SettingsCard("PIN") {
                OutlinedButton(onClick = {
                    gateReason = "Enter your current PIN first."
                    gate = { creatingPin = true }
                }) { Text("Change PIN") }
            }

            SettingsCard("Permissions") {
                StatusLine(serviceOn, if (serviceOn) "Accessibility service is on" else "Accessibility service is off")
                if (!serviceOn) TextLink("Turn on") { Perms.openAccessibility(ctx) }
                Spacer(Modifier.height(8.dp))
                StatusLine(notifOk, if (notifOk) "Notifications allowed" else "Notifications not allowed")
                if (!notifOk) TextLink("Open app settings") { Perms.openAppSettings(ctx) }
                Spacer(Modifier.height(8.dp))
                StatusLine(batteryOk, if (batteryOk) "Runs in background" else "Battery optimisation is on")
                if (!batteryOk) TextLink("Allow") { Perms.requestBatteryExemption(ctx) }
                Spacer(Modifier.height(8.dp))
                Text(
                    "On Samsung, also add LockTime to Settings → Battery → Background usage limits → Never sleeping apps.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            note?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
        }
    }

    gate?.let { action ->
        PinGateDialog(gateReason, onSuccess = { gate = null; action() }, onDismiss = { gate = null })
    }
    if (creatingPin) {
        CreatePinDialog(
            onCreated = { Pin.set(store, it); creatingPin = false; note = "PIN changed" },
            onDismiss = { creatingPin = false },
        )
    }
}

@Composable
private fun SettingsCard(title: String, content: @Composable () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
            content()
        }
    }
}

@Composable
private fun TextLink(text: String, onClick: () -> Unit) {
    androidx.compose.material3.TextButton(onClick = onClick) { Text(text) }
}
