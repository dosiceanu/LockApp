package com.locktime

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.locktime.data.Store
import com.locktime.ui.AppPickerScreen
import com.locktime.ui.HomeScreen
import com.locktime.ui.LockTimeTheme
import com.locktime.ui.RuleEditorScreen
import com.locktime.ui.SettingsScreen
import com.locktime.ui.SetupScreen

sealed class Screen {
    data object Home : Screen()
    data object Picker : Screen()
    data class Editor(val pkg: String, val label: String, val isNew: Boolean) : Screen()
    data object Settings : Screen()
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { LockTimeTheme { App() } }
    }
}

@Composable
private fun App() {
    val ctx = LocalContext.current
    val store = remember { Store.get(ctx) }
    val version by store.changes.collectAsState()
    @Suppress("UNUSED_VARIABLE") val v = version

    if (!store.setupDone) {
        SetupScreen(onDone = { store.setupDone = true })
        return
    }

    val stack = remember { mutableStateListOf<Screen>(Screen.Home) }
    fun push(s: Screen) = stack.add(s)
    fun pop() { if (stack.size > 1) stack.removeAt(stack.lastIndex) }

    BackHandler(enabled = stack.size > 1) { pop() }

    when (val top = stack.last()) {
        Screen.Home -> HomeScreen(
            onAdd = { push(Screen.Picker) },
            onEdit = { push(Screen.Editor(it.packageName, it.label, isNew = false)) },
            onSettings = { push(Screen.Settings) },
        )
        Screen.Picker -> AppPickerScreen(
            onBack = ::pop,
            onPicked = { pkg, label ->
                pop(); push(Screen.Editor(pkg, label, isNew = true))
            },
        )
        is Screen.Editor -> RuleEditorScreen(
            pkg = top.pkg, label = top.label, isNew = top.isNew,
            onDone = ::pop,
        )
        Screen.Settings -> SettingsScreen(onBack = ::pop)
    }
}
