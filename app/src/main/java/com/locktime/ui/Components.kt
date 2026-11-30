package com.locktime.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.graphics.drawable.toBitmap
import com.locktime.data.Pin
import com.locktime.data.PinResult
import com.locktime.data.Store
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

// ---------- App icon (loaded off the main thread) ----------

@Composable
fun AppIcon(pkg: String, size: Dp = 44.dp) {
    val ctx = LocalContext.current
    val bmp by produceState<ImageBitmap?>(null, pkg) {
        value = withContext(Dispatchers.IO) {
            runCatching { ctx.packageManager.getApplicationIcon(pkg).toBitmap(144, 144).asImageBitmap() }.getOrNull()
        }
    }
    Box(Modifier.size(size).clip(RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
        val b = bmp
        if (b != null) Image(b, null, Modifier.size(size))
        else Icon(Icons.Filled.Android, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

// ---------- Stepper ----------

/** − value + control over a fixed list of allowed [values]. */
@Composable
fun Stepper(value: Int, values: List<Int>, onChange: (Int) -> Unit, display: (Int) -> String = { it.toString() }) {
    val idx = values.indexOf(value).let { if (it < 0) values.indexOfLast { v -> v <= value }.coerceAtLeast(0) else it }
    Row(verticalAlignment = Alignment.CenterVertically) {
        FilledTonalIconButton(onClick = { onChange(values[idx - 1]) }, enabled = idx > 0) {
            Icon(Icons.Filled.Remove, "Less")
        }
        Text(
            display(value),
            modifier = Modifier.widthIn(min = 92.dp),
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
        )
        FilledTonalIconButton(onClick = { onChange(values[idx + 1]) }, enabled = idx < values.lastIndex) {
            Icon(Icons.Filled.Add, "More")
        }
    }
}

// ---------- PIN dialogs ----------

@Composable
private fun FullDialog(onDismiss: () -> Unit, content: @Composable () -> Unit) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(
                Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) { content() }
        }
    }
}

/** Asks for the existing PIN; calls [onSuccess] when correct. */
@Composable
fun PinGateDialog(reason: String, onSuccess: () -> Unit, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val store = remember { Store.get(ctx) }
    var error by remember { mutableStateOf<String?>(null) }
    var resetKey by remember { mutableIntStateOf(0) }
    var lockedMs by remember { mutableStateOf(Pin.lockoutRemaining(store)) }

    LaunchedEffect(lockedMs > 0) {
        while (lockedMs > 0) {
            error = "Too many wrong tries. Wait ${(lockedMs + 999) / 1000}s"
            delay(500)
            lockedMs = Pin.lockoutRemaining(store)
            if (lockedMs == 0L) error = null
        }
    }

    FullDialog(onDismiss) {
        Text(reason, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.size(20.dp))
        PinPad(
            title = "Enter your PIN",
            error = error,
            enabled = lockedMs == 0L,
            resetKey = resetKey,
            onComplete = { pin ->
                when (val r = Pin.verify(store, pin)) {
                    PinResult.Ok -> onSuccess()
                    is PinResult.Wrong -> { error = "Wrong PIN. ${r.attemptsLeft} tries left"; resetKey++ }
                    is PinResult.LockedOut -> { lockedMs = Pin.lockoutRemaining(store); resetKey++ }
                }
            },
        )
        Spacer(Modifier.size(12.dp))
        TextButton(onClick = onDismiss) { Text("Cancel") }
    }
}

/** Two-step "create PIN / repeat PIN". Calls [onCreated] with the new PIN. */
@Composable
fun CreatePin(onCreated: (String) -> Unit, modifier: Modifier = Modifier) {
    var first by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var resetKey by remember { mutableIntStateOf(0) }
    PinPad(
        title = if (first == null) "Create a 6-digit PIN" else "Enter the same PIN again",
        error = error,
        resetKey = resetKey,
        modifier = modifier,
        onComplete = { pin ->
            val f = first
            if (f == null) { first = pin; error = null; resetKey++ }
            else if (f == pin) onCreated(pin)
            else { first = null; error = "PINs didn't match. Start again."; resetKey++ }
        },
    )
}

@Composable
fun CreatePinDialog(onCreated: (String) -> Unit, onDismiss: () -> Unit) {
    FullDialog(onDismiss) {
        CreatePin(onCreated)
        Spacer(Modifier.size(12.dp))
        TextButton(onClick = onDismiss) { Text("Cancel") }
    }
}

// ---------- Permission helpers ----------

object Perms {
    fun batteryExempt(ctx: Context): Boolean =
        ctx.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(ctx.packageName)

    fun openAccessibility(ctx: Context) {
        ctx.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    fun requestBatteryExemption(ctx: Context) {
        val i = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${ctx.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { ctx.startActivity(i) }.onFailure {
            ctx.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    fun openAppSettings(ctx: Context) {
        ctx.startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }
}

// ---------- Lifecycle ----------

/** Increments every time the screen resumes (e.g. coming back from Android Settings). */
@Composable
fun rememberResumeTick(): Int {
    val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    var tick by remember { mutableIntStateOf(0) }
    androidx.compose.runtime.DisposableEffect(owner) {
        val obs = androidx.lifecycle.LifecycleEventObserver { _, e ->
            if (e == androidx.lifecycle.Lifecycle.Event.ON_RESUME) tick++
        }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }
    return tick
}
