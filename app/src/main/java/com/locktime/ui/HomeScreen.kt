package com.locktime.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.HourglassBottom
import androidx.compose.material.icons.filled.LockClock
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.locktime.data.AppRule
import com.locktime.data.Store
import com.locktime.logic.RuleEngine
import com.locktime.service.LockService
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(onAdd: () -> Unit, onEdit: (AppRule) -> Unit, onSettings: () -> Unit) {
    val ctx = LocalContext.current
    val store = remember { Store.get(ctx) }
    val version by store.changes.collectAsState()
    val resume = rememberResumeTick()
    val rules = remember(version, resume) { store.rules() }
    val serviceOn = remember(resume) { LockService.isEnabled(ctx) }
    // Re-read the clock when the screen resumes and once a minute while it's visible,
    // so counts reset on screen at midnight and lock windows start/end on time.
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(resume) {
        while (true) {
            now = System.currentTimeMillis()
            delay(60_000L - now % 60_000L)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("LockTime", fontWeight = FontWeight.SemiBold) },
                actions = { IconButton(onClick = onSettings) { Icon(Icons.Filled.Settings, "Settings") } },
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = onAdd,
                icon = { Icon(Icons.Filled.Add, null) },
                text = { Text("Lock an app") },
            )
        },
    ) { pad ->
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 16.dp, end = 16.dp, top = pad.calculateTopPadding() + 4.dp,
                bottom = pad.calculateBottomPadding() + 96.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (!serviceOn) item { ServiceOffBanner { Perms.openAccessibility(ctx) } }
            if (rules.isEmpty()) item { EmptyState() } else item { ResetBanner(now) }
            items(rules, key = { it.packageName }) { r -> RuleCard(r, store, version, now) { onEdit(r) } }
        }
    }
}

@Composable
private fun ServiceOffBanner(onFix: () -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Warning, null, tint = MaterialTheme.colorScheme.onErrorContainer)
                Spacer(Modifier.width(10.dp))
                Text("LockTime can't block apps right now", fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onErrorContainer)
            }
            Spacer(Modifier.height(6.dp))
            Text("Its Accessibility service is turned off. Turn it on so your limits work.",
                color = MaterialTheme.colorScheme.onErrorContainer)
            Spacer(Modifier.height(10.dp))
            Button(
                onClick = onFix,
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
            ) { Text("Turn on") }
        }
    }
}

@Composable
private fun EmptyState() {
    Column(
        Modifier.fillMaxWidth().padding(top = 80.dp, start = 24.dp, end = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(Icons.Filled.LockClock, null, Modifier.size(72.dp), tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(16.dp))
        Text("No locked apps yet", style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(8.dp))
        Text(
            "Tap \"Lock an app\" to choose an app you want to use less and set its limits.",
            textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun RuleCard(rule: AppRule, store: Store, version: Int, now: Long, onClick: () -> Unit) {
    val zone = ZoneId.systemDefault()
    val state = remember(version, rule, now) { RuleEngine.current(store.state(rule.packageName), now, zone) }
    val inWindow = RuleEngine.isInLockWindow(rule, now, zone)
    val used = state.openingsUsed.coerceAtMost(rule.maxOpenings)
    val left = (rule.maxOpenings - state.openingsUsed).coerceAtLeast(0)

    Card(Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AppIcon(rule.packageName)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(rule.label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text(
                        "$used of ${rule.maxOpenings} openings used today",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                val (chip, warn) = when {
                    inWindow -> "Locked now" to true
                    left == 0 -> "None left" to true
                    else -> "$left left" to false
                }
                AssistChip(
                    onClick = onClick,
                    label = { Text(chip) },
                    colors = if (warn) AssistChipDefaults.assistChipColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                        labelColor = MaterialTheme.colorScheme.onErrorContainer,
                    ) else AssistChipDefaults.assistChipColors(),
                )
            }
            Spacer(Modifier.height(12.dp))
            LinearProgressIndicator(
                progress = { if (rule.maxOpenings == 0) 1f else used / rule.maxOpenings.toFloat() },
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Detail(Icons.Filled.TouchApp, "${rule.maxOpenings}/day")
                Detail(
                    Icons.Filled.HourglassBottom,
                    if (rule.sessionMinutes == 0) "No time limit" else "${rule.sessionMinutes} min each",
                )
                if (rule.lockEnabled) Detail(
                    Icons.Filled.Bedtime,
                    "${RuleEngine.formatMinutes(rule.lockStartMin)}–${RuleEngine.formatMinutes(rule.lockEndMin)}",
                )
            }
            // If the night lock ends after midnight, counts are already reset by then; if it
            // ends later today with no openings left, the app stays blocked until midnight.
            val t = Instant.ofEpochMilli(now).atZone(zone)
            val lockEndsAfterMidnight = rule.lockEndMin <= t.hour * 60 + t.minute
            val availableAgain = when {
                inWindow && (left > 0 || lockEndsAfterMidnight) ->
                    "Unlocks at ${RuleEngine.formatMinutes(rule.lockEndMin)}"
                left == 0 -> "New openings at midnight (in ${untilMidnight(now, zone)})"
                else -> null
            }
            if (availableAgain != null) {
                Spacer(Modifier.height(8.dp))
                Text(
                    availableAgain,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}

/** "3 h 42 min" / "42 min" / "less than a minute" until the next local midnight. */
private fun untilMidnight(now: Long, zone: ZoneId): String {
    val t = Instant.ofEpochMilli(now).atZone(zone)
    val midnight = t.toLocalDate().plusDays(1).atStartOfDay(zone)
    val mins = Duration.between(t, midnight).toMinutes()
    val h = mins / 60
    val m = mins % 60
    return when {
        mins < 1 -> "less than a minute"
        h == 0L -> "$m min"
        m == 0L -> "$h h"
        else -> "$h h $m min"
    }
}

@Composable
private fun ResetBanner(now: Long) {
    val zone = ZoneId.systemDefault()
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Filled.Schedule, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(8.dp))
        Text(
            "All limits reset at midnight · in ${untilMidnight(now, zone)}",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun Detail(icon: ImageVector, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(4.dp))
        Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
