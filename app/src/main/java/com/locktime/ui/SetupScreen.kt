package com.locktime.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.locktime.data.Pin
import com.locktime.data.Store
import com.locktime.service.LockService

@Composable
fun SetupScreen(onDone: () -> Unit) {
    val ctx = LocalContext.current
    val store = remember { Store.get(ctx) }
    // If a PIN already exists (setup interrupted), skip the PIN step.
    var step by rememberSaveable { mutableIntStateOf(0) }
    val resume = rememberResumeTick()
    val total = 5

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp)) {
            LinearProgressIndicator(progress = { (step + 1) / total.toFloat() }, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(24.dp))
            Column(
                Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                when (step) {
                    0 -> {
                        StepHeader(Icons.Filled.Lock, "Welcome to LockTime",
                            "Pick the apps you want to use less. For each one you choose how many times a day you can open it, " +
                                "how long each visit can last, and a time at night when it locks completely.\n\n" +
                                "Limits reset every night at midnight. Everything stays on this phone.")
                        Spacer(Modifier.height(32.dp))
                        Button(onClick = { step = if (Pin.isSet(store)) 2 else 1 }, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                            Text("Get started")
                        }
                    }
                    1 -> {
                        Text(
                            "You'll need this PIN to open a blocked app or loosen a limit. There's no way to recover it, so pick one you'll remember.",
                            textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(24.dp))
                        CreatePin(onCreated = { Pin.set(store, it); step = 2 })
                    }
                    2 -> {
                        val on = remember(resume) { LockService.isEnabled(ctx) }
                        StepHeader(Icons.Filled.Visibility, "Let LockTime see which app is open",
                            "LockTime uses Android's Accessibility feature to notice when you open a locked app. " +
                                "It only sees app names, never what's on your screen.\n\n" +
                                "On your Samsung: tap the button, then Installed apps → LockTime → turn it on → Allow.\n\n" +
                                "If it says \"Restricted setting\": go to Settings → Apps → LockTime → ⋮ (top right) → Allow restricted settings, then try again.")
                        Spacer(Modifier.height(16.dp))
                        StatusLine(on, if (on) "Turned on" else "Not turned on yet")
                        Spacer(Modifier.height(24.dp))
                        if (!on) Button(onClick = { Perms.openAccessibility(ctx) }, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                            Text("Open Accessibility settings")
                        }
                        NextRow(onNext = { step = 3 }, done = on)
                    }
                    3 -> {
                        val needs = Build.VERSION.SDK_INT >= 33
                        val granted = remember(resume) {
                            !needs || ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) ==
                                PackageManager.PERMISSION_GRANTED
                        }
                        var grantedNow by remember { mutableIntStateOf(0) }
                        val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
                            grantedNow++
                        }
                        val ok = granted || (grantedNow > 0 && ContextCompat.checkSelfPermission(
                            ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED)
                        StepHeader(Icons.Filled.Notifications, "Allow a quiet notification",
                            "LockTime keeps a small silent notification so Android doesn't stop it in the background. It never buzzes or makes sound.")
                        Spacer(Modifier.height(16.dp))
                        StatusLine(ok, if (ok) "Allowed" else "Not allowed yet")
                        Spacer(Modifier.height(24.dp))
                        if (!ok) Button(
                            onClick = { launcher.launch(Manifest.permission.POST_NOTIFICATIONS) },
                            modifier = Modifier.fillMaxWidth().height(52.dp),
                        ) { Text("Allow notifications") }
                        NextRow(onNext = { step = 4 }, done = ok)
                    }
                    else -> {
                        val ok = remember(resume) { Perms.batteryExempt(ctx) }
                        StepHeader(Icons.Filled.BatteryChargingFull, "Keep LockTime running",
                            "Samsung phones put background apps to sleep, which would stop LockTime. LockTime itself uses almost no battery.\n\n" +
                                "1. Tap the button below and choose Allow.\n" +
                                "2. Then in Settings → Battery → Background usage limits → Never sleeping apps, add LockTime.")
                        Spacer(Modifier.height(16.dp))
                        StatusLine(ok, if (ok) "Battery optimisation is off for LockTime" else "Battery optimisation is still on")
                        Spacer(Modifier.height(24.dp))
                        if (!ok) Button(onClick = { Perms.requestBatteryExemption(ctx) }, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                            Text("Allow running in background")
                        }
                        Spacer(Modifier.height(12.dp))
                        OutlinedButton(onClick = onDone, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                            Text(if (ok) "Finish" else "Finish anyway")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StepHeader(icon: ImageVector, title: String, body: String) {
    Icon(icon, null, Modifier.size(56.dp), tint = MaterialTheme.colorScheme.primary)
    Spacer(Modifier.height(16.dp))
    Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
    Spacer(Modifier.height(12.dp))
    Text(body, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
fun StatusLine(ok: Boolean, text: String) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = if (ok) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(
                if (ok) Icons.Filled.CheckCircle else Icons.Filled.Lock, null,
                tint = if (ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(text)
        }
    }
}

@Composable
private fun NextRow(onNext: () -> Unit, done: Boolean) {
    Spacer(Modifier.height(8.dp))
    if (done) Button(onClick = onNext, modifier = Modifier.fillMaxWidth().height(52.dp)) { Text("Next") }
    else TextButton(onClick = onNext, modifier = Modifier.fillMaxWidth()) { Text("Skip for now") }
}
