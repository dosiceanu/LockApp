package com.locktime.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.locktime.data.AppRule
import com.locktime.data.MAX_MESSAGE_LENGTH
import com.locktime.data.PREDEFINED_MESSAGES
import com.locktime.data.Store
import com.locktime.logic.RuleEngine
import com.locktime.service.LockService

private val OPENING_VALUES = (1..50).toList()
private val SESSION_VALUES = listOf(0, 1, 2, 3, 5, 10, 15, 20, 30, 45, 60, 90, 120, 180, 240)
private const val CUSTOM = -1

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RuleEditorScreen(pkg: String, label: String, isNew: Boolean, onDone: () -> Unit) {
    val ctx = LocalContext.current
    val store = remember { Store.get(ctx) }
    val old: AppRule? = remember(pkg) { store.rule(pkg) }

    var openings by remember { mutableIntStateOf(old?.maxOpenings ?: 3) }
    var session by remember { mutableIntStateOf(old?.sessionMinutes ?: 0) }
    var lockOn by remember { mutableStateOf(old?.lockEnabled ?: false) }
    var lockStart by remember { mutableIntStateOf(old?.lockStartMin ?: (22 * 60)) }
    var lockEnd by remember { mutableIntStateOf(old?.lockEndMin ?: (7 * 60)) }
    val oldMsg = old?.message ?: PREDEFINED_MESSAGES.first()
    var msgChoice by remember { mutableIntStateOf(PREDEFINED_MESSAGES.indexOf(oldMsg).let { if (it < 0) CUSTOM else it }) }
    var custom by remember { mutableStateOf(if (PREDEFINED_MESSAGES.contains(oldMsg)) "" else oldMsg) }

    var editingTime by remember { mutableStateOf<String?>(null) } // "start" / "end"
    var gate by remember { mutableStateOf<(() -> Unit)?>(null) }
    var gateReason by remember { mutableStateOf("") }
    var confirmRemove by remember { mutableStateOf(false) }

    val message = if (msgChoice == CUSTOM) custom.trim() else PREDEFINED_MESSAGES[msgChoice]
    val sameTimes = lockOn && lockStart == lockEnd
    val canSave = message.isNotEmpty() && !sameTimes

    fun build() = AppRule(pkg, label, openings, session, lockOn, lockStart, lockEnd, message)
    fun commit(rule: AppRule) {
        store.saveRule(rule)
        LockService.instance?.onRulesChanged()
        onDone()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(label) },
                navigationIcon = { IconButton(onClick = onDone) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            )
        },
    ) { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).imePadding().verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AppIcon(pkg, 52.dp)
                Spacer(Modifier.width(14.dp))
                Text(if (isNew) "Set the limits for $label" else "Edit the limits for $label",
                    style = MaterialTheme.typography.titleMedium)
            }

            Section("Openings per day", "How many times you can open $label each day. Resets at midnight.") {
                Stepper(openings, OPENING_VALUES, { openings = it }) { if (it == 1) "1 time" else "$it times" }
            }

            Section(
                "Time per opening",
                "How long each opening can last. \"No limit\" means only the number of openings counts.",
            ) {
                Stepper(session, SESSION_VALUES, { session = it }) { if (it == 0) "No limit" else "$it min" }
            }

            Section("Night lock", "Lock $label completely between two times, even if openings are left.") {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(if (lockOn) "On" else "Off", Modifier.weight(1f))
                    Switch(checked = lockOn, onCheckedChange = { lockOn = it })
                }
                if (lockOn) {
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        OutlinedButton(onClick = { editingTime = "start" }, modifier = Modifier.weight(1f)) {
                            Text("From ${RuleEngine.formatMinutes(lockStart)}")
                        }
                        OutlinedButton(onClick = { editingTime = "end" }, modifier = Modifier.weight(1f)) {
                            Text("Until ${RuleEngine.formatMinutes(lockEnd)}")
                        }
                    }
                    if (sameTimes) Text("Start and end can't be the same.", color = MaterialTheme.colorScheme.error)
                }
            }

            Section("Message when blocked", "What you'll see when $label is locked.") {
                PREDEFINED_MESSAGES.forEachIndexed { i, m ->
                    MessageOption(m, msgChoice == i) { msgChoice = i }
                }
                MessageOption("Write my own", msgChoice == CUSTOM) { msgChoice = CUSTOM }
                if (msgChoice == CUSTOM) {
                    OutlinedTextField(
                        value = custom,
                        onValueChange = { custom = it.take(MAX_MESSAGE_LENGTH) },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 2,
                        placeholder = { Text("Your message") },
                        supportingText = { Text("${custom.length}/$MAX_MESSAGE_LENGTH") },
                        isError = custom.isBlank(),
                    )
                }
            }

            Button(
                onClick = {
                    val r = build()
                    if (old != null && RuleEngine.isLoosening(old, r)) {
                        gateReason = "These changes loosen your limits."
                        gate = { commit(r) }
                    } else commit(r)
                },
                enabled = canSave,
                modifier = Modifier.fillMaxWidth().height(52.dp),
            ) { Text(if (isNew) "Lock $label" else "Save") }

            if (!isNew) {
                TextButton(onClick = { confirmRemove = true }, modifier = Modifier.fillMaxWidth()) {
                    Text("Remove $label from LockTime", color = MaterialTheme.colorScheme.error)
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }

    editingTime?.let { which ->
        val initial = if (which == "start") lockStart else lockEnd
        val st = rememberTimePickerState(initial / 60, initial % 60, is24Hour = true)
        AlertDialog(
            onDismissRequest = { editingTime = null },
            title = { Text(if (which == "start") "Lock from" else "Lock until") },
            text = { TimePicker(st) },
            confirmButton = {
                TextButton(onClick = {
                    val m = st.hour * 60 + st.minute
                    if (which == "start") lockStart = m else lockEnd = m
                    editingTime = null
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { editingTime = null }) { Text("Cancel") } },
        )
    }

    if (confirmRemove) {
        AlertDialog(
            onDismissRequest = { confirmRemove = false },
            title = { Text("Remove $label?") },
            text = { Text("$label will no longer be limited. You'll need your PIN.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmRemove = false
                    gateReason = "Enter your PIN to remove $label."
                    gate = {
                        store.removeRule(pkg)
                        LockService.instance?.onRulesChanged()
                        onDone()
                    }
                }) { Text("Remove") }
            },
            dismissButton = { TextButton(onClick = { confirmRemove = false }) { Text("Cancel") } },
        )
    }

    gate?.let { action ->
        PinGateDialog(gateReason, onSuccess = { gate = null; action() }, onDismiss = { gate = null })
    }
}

@Composable
private fun Section(title: String, hint: String, content: @Composable () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(12.dp))
            content()
        }
    }
}

@Composable
private fun MessageOption(text: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().selectable(selected, onClick = onClick, role = Role.RadioButton).padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null)
        Spacer(Modifier.width(10.dp))
        Text(text)
    }
}
