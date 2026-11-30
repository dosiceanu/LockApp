package com.locktime.ui

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import com.locktime.data.AppRule
import com.locktime.data.Pin
import com.locktime.data.PinResult
import com.locktime.data.Store
import com.locktime.logic.BlockReason
import com.locktime.logic.RuleEngine
import com.locktime.service.LockService
import kotlinx.coroutines.delay
import java.time.ZoneId

/** Full-screen block shown over a locked app. */
class BlockActivity : ComponentActivity() {

    private var pkg by mutableStateOf("")
    private var reason by mutableStateOf(BlockReason.OPENINGS_USED)
    /** Bumped on every block request so the screen always starts fresh (no stale PIN/confirm step). */
    private var seq by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        readIntent(intent)
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = goHome()
        })
        setContent { LockTimeTheme { BlockScreen(pkg, reason, seq, ::goHome, ::unlock) } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        readIntent(intent)
    }

    private fun readIntent(i: Intent) {
        pkg = i.getStringExtra(EXTRA_PKG) ?: run { finish(); return }
        reason = runCatching { BlockReason.valueOf(i.getStringExtra(EXTRA_REASON)!!) }
            .getOrDefault(BlockReason.OPENINGS_USED)
        seq++
    }

    override fun onResume() { super.onResume(); visible = true }
    override fun onPause() { visible = false; super.onPause() }

    /** Never leave a half-finished unlock lying around (Home, screen off, recents). */
    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) {
            if (pkg.isNotEmpty()) LockService.instance?.onBlockHidden(pkg)
            finish()
        }
    }

    private fun goHome() {
        startActivity(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        finish()
    }

    private fun unlock() {
        val store = Store.get(this)
        val now = System.currentTimeMillis()
        val s = RuleEngine.current(store.state(pkg), now, ZoneId.systemDefault())
        store.saveState(pkg, RuleEngine.grantUnlock(s, now))
        LockService.instance?.onUnlocked(pkg)
        val launch = packageManager.getLaunchIntentForPackage(pkg)
        visible = false
        if (launch != null) startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        finish()
    }

    companion object {
        const val EXTRA_PKG = "pkg"
        const val EXTRA_REASON = "reason"

        /** True while this screen is in front; the service ignores the blocked app's events then. */
        @Volatile var visible = false
            private set
    }
}

private enum class Stage { MESSAGE, PIN, CONFIRM }

@Composable
private fun BlockScreen(pkg: String, reason: BlockReason, seq: Int, onClose: () -> Unit, onUnlock: () -> Unit) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val store = remember { Store.get(ctx) }
    val rule: AppRule? = remember(pkg, seq) { store.rule(pkg) }
    val label = rule?.label ?: pkg
    val icon = remember(pkg) {
        runCatching { ctx.packageManager.getApplicationIcon(pkg).toBitmap(192, 192).asImageBitmap() }.getOrNull()
    }
    var stage by remember(seq) { mutableStateOf(Stage.MESSAGE) }
    var pinError by remember { mutableStateOf<String?>(null) }
    var resetKey by remember { mutableIntStateOf(0) }
    var lockedMs by remember { mutableStateOf(Pin.lockoutRemaining(store)) }

    LaunchedEffect(lockedMs > 0) {
        while (lockedMs > 0) {
            delay(500)
            lockedMs = Pin.lockoutRemaining(store)
            if (lockedMs == 0L) pinError = null
            else pinError = "Too many wrong tries. Wait ${(lockedMs + 999) / 1000}s"
        }
    }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            when (stage) {
                Stage.MESSAGE, Stage.CONFIRM -> {
                    Spacer(Modifier.height(24.dp))
                    if (icon != null) Image(icon, null, Modifier.size(84.dp))
                    else Icon(Icons.Filled.Lock, null, Modifier.size(84.dp))
                    Spacer(Modifier.height(12.dp))
                    Text(label, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(28.dp))
                    Text(
                        rule?.message ?: "",
                        style = MaterialTheme.typography.headlineSmall,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(20.dp))
                    Text(
                        reasonText(rule, reason),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.primary,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(48.dp))
                    Button(onClick = onClose, modifier = Modifier.fillMaxWidth().height(52.dp)) { Text("Close") }
                    Spacer(Modifier.height(12.dp))
                    OutlinedButton(
                        onClick = { stage = Stage.PIN; pinError = null; resetKey++ },
                        modifier = Modifier.fillMaxWidth().height(52.dp),
                    ) { Text("Unlock with PIN") }
                }
                Stage.PIN -> {
                    PinPad(
                        title = "Enter your PIN",
                        error = pinError,
                        enabled = lockedMs == 0L,
                        resetKey = resetKey,
                        onComplete = { entered ->
                            when (val r = Pin.verify(store, entered)) {
                                PinResult.Ok -> { pinError = null; stage = Stage.CONFIRM }
                                is PinResult.Wrong -> {
                                    pinError = "Wrong PIN. ${r.attemptsLeft} tries left"; resetKey++
                                }
                                is PinResult.LockedOut -> {
                                    lockedMs = Pin.lockoutRemaining(store)
                                    pinError = "Too many wrong tries. Wait ${(lockedMs + 999) / 1000}s"; resetKey++
                                }
                            }
                        },
                    )
                    Spacer(Modifier.height(16.dp))
                    TextButton(onClick = { stage = Stage.MESSAGE }) { Text("Cancel") }
                }
            }
        }
    }

    if (stage == Stage.CONFIRM) {
        AlertDialog(
            onDismissRequest = { stage = Stage.MESSAGE },
            title = { Text("Open $label?") },
            text = { Text("Are you sure you want to open $label? Your limits stay as they are.") },
            confirmButton = { TextButton(onClick = onUnlock) { Text("Yes, open it") } },
            dismissButton = { TextButton(onClick = { stage = Stage.MESSAGE }) { Text("No") } },
        )
    }
}

private fun reasonText(rule: AppRule?, reason: BlockReason): String = when (reason) {
    BlockReason.OPENINGS_USED -> {
        val n = rule?.maxOpenings ?: 0
        "You've used all $n opening${if (n == 1) "" else "s"} for today."
    }
    BlockReason.SESSION_OVER -> "Your ${rule?.sessionMinutes ?: 0}-minute session is over."
    BlockReason.LOCK_WINDOW -> if (rule != null)
        "Locked from ${RuleEngine.formatMinutes(rule.lockStartMin)} to ${RuleEngine.formatMinutes(rule.lockEndMin)}."
    else "Locked for now."
}
