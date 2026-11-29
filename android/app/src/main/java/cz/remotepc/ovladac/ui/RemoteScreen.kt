package cz.remotepc.ovladac.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cz.remotepc.ovladac.ConnectionState
import cz.remotepc.ovladac.RemoteViewModel
import java.util.Locale

@Composable
fun RemoteScreen(vm: RemoteViewModel) {
    val state by vm.connectionState.collectAsStateWithLifecycle()
    val connected = state == ConnectionState.Connected

    // Displej nezhasne, dokud je aplikace připojená.
    val view = LocalView.current
    DisposableEffect(connected) {
        view.keepScreenOn = connected
        onDispose { view.keepScreenOn = false }
    }

    var tab by rememberSaveable { mutableIntStateOf(0) }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .padding(horizontal = 12.dp, vertical = 8.dp),
        ) {
            ConnectionPanel(vm, state)
            Spacer(Modifier.height(8.dp))
            TabRow(selectedTabIndex = tab) {
                Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("Myš") })
                Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("Klávesnice") })
            }
            Spacer(Modifier.height(8.dp))
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                when (tab) {
                    0 -> MousePanel(vm, connected)
                    else -> KeyboardPanel(vm, connected)
                }
            }
        }
    }
}

// ---------------------------------------------------------------- Připojení

@Composable
private fun ConnectionPanel(vm: RemoteViewModel, state: ConnectionState) {
    val busy = state == ConnectionState.Connecting || state == ConnectionState.Connected
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                StatusDot(state)
                Spacer(Modifier.width(8.dp))
                Text(
                    text = when (state) {
                        ConnectionState.Disconnected -> "Odpojeno"
                        ConnectionState.Connecting -> "Připojuji se…"
                        ConnectionState.Connected -> "Připojeno k ${vm.host}:${vm.port}"
                        is ConnectionState.Error -> "Chyba"
                    },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                if (busy) {
                    OutlinedButton(onClick = vm::disconnect) {
                        Text(if (state == ConnectionState.Connecting) "Zrušit" else "Odpojit")
                    }
                }
            }
            if (state is ConnectionState.Error) {
                Text(
                    text = state.message,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }

            if (!busy) {
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = vm.host,
                        onValueChange = { vm.host = it },
                        label = { Text("IP adresa PC") },
                        placeholder = { Text("192.168.1.50") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Uri,
                            imeAction = ImeAction.Next,
                        ),
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = vm.port,
                        onValueChange = { v -> vm.port = v.filter { it.isDigit() }.take(5) },
                        label = { Text("Port") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Number,
                            imeAction = ImeAction.Next,
                        ),
                        modifier = Modifier.width(96.dp),
                    )
                }
                Spacer(Modifier.height(4.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = vm.token,
                        onValueChange = { vm.token = it },
                        label = { Text("PIN (volitelný)") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Password,
                            imeAction = ImeAction.Done,
                        ),
                        keyboardActions = KeyboardActions(onDone = { vm.connect() }),
                        modifier = Modifier.weight(1f),
                    )
                    Button(onClick = vm::connect) { Text("Připojit") }
                }
                vm.inputError?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

@Composable
private fun StatusDot(state: ConnectionState) {
    val color = when (state) {
        ConnectionState.Connected -> Color(0xFF43A047)
        ConnectionState.Connecting -> Color(0xFFFFB300)
        ConnectionState.Disconnected -> Color(0xFF9E9E9E)
        is ConnectionState.Error -> Color(0xFFE53935)
    }
    Box(Modifier.size(12.dp).background(color, CircleShape))
}

// ---------------------------------------------------------------- Myš

@Composable
private fun MousePanel(vm: RemoteViewModel, connected: Boolean) {
    val haptic = LocalHapticFeedback.current
    fun clickWithHaptic(button: String) {
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        vm.click(button)
    }

    Column(Modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Citlivost", style = MaterialTheme.typography.bodyMedium)
            Slider(
                value = vm.sensitivity,
                onValueChange = vm::updateSensitivity,
                valueRange = 0.3f..5f,
                modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
            )
            Text(String.format(Locale.US, "%.1f×", vm.sensitivity), style = MaterialTheme.typography.bodyMedium)
        }

        Touchpad(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            enabled = connected,
            onMove = vm::onMove,
            onScroll = vm::onScroll,
            onTap = { fingers ->
                when (fingers) {
                    1 -> clickWithHaptic("left")
                    2 -> clickWithHaptic("right")
                    else -> clickWithHaptic("middle")
                }
            },
            onGestureEnd = vm::onGestureEnd,
        )

        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(
                onClick = { clickWithHaptic("left") },
                enabled = connected,
                modifier = Modifier.weight(2f).height(56.dp),
            ) { Text("Levé") }
            FilledTonalButton(
                onClick = { clickWithHaptic("middle") },
                enabled = connected,
                modifier = Modifier.weight(1f).height(56.dp),
            ) { Text("Střed") }
            FilledTonalButton(
                onClick = { clickWithHaptic("right") },
                enabled = connected,
                modifier = Modifier.weight(2f).height(56.dp),
            ) { Text("Pravé") }
        }
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val dragColors = if (vm.dragHeld) {
                ButtonDefaults.buttonColors()
            } else {
                ButtonDefaults.outlinedButtonColors()
            }
            Button(
                onClick = vm::toggleDrag,
                enabled = connected,
                colors = dragColors,
                modifier = Modifier.weight(1f),
            ) { Text(if (vm.dragHeld) "Pustit tažení" else "Držet levé (tažení)") }
            OutlinedButton(onClick = { vm.combo("alt", "tab") }, enabled = connected) { Text("Alt+Tab") }
        }
    }
}

// ---------------------------------------------------------------- Klávesnice

private data class QuickKey(val label: String, val action: (RemoteViewModel) -> Unit)

private val navigationKeys = listOf(
    QuickKey("Esc") { it.key("esc") },
    QuickKey("Tab") { it.key("tab") },
    QuickKey("Enter") { it.key("enter") },
    QuickKey("⌫ Backspace") { it.key("backspace") },
    QuickKey("Del") { it.key("delete") },
    QuickKey("Mezera") { it.key("space") },
    QuickKey("←") { it.key("left") },
    QuickKey("↑") { it.key("up") },
    QuickKey("↓") { it.key("down") },
    QuickKey("→") { it.key("right") },
    QuickKey("Home") { it.key("home") },
    QuickKey("End") { it.key("end") },
    QuickKey("PgUp") { it.key("page_up") },
    QuickKey("PgDn") { it.key("page_down") },
)

private val shortcutKeys = listOf(
    QuickKey("Ctrl+C") { it.combo("ctrl", "c") },
    QuickKey("Ctrl+V") { it.combo("ctrl", "v") },
    QuickKey("Ctrl+A") { it.combo("ctrl", "a") },
)

private val mediaKeys = listOf(
    QuickKey("Hlasitost −") { it.key("volume_down") },
    QuickKey("Hlasitost +") { it.key("volume_up") },
    QuickKey("Ztlumit") { it.key("volume_mute") },
    QuickKey("▶︎ / ❚❚") { it.key("play_pause") },
    QuickKey("⏮") { it.key("prev_track") },
    QuickKey("⏭") { it.key("next_track") },
)

@Composable
private fun KeyboardPanel(vm: RemoteViewModel, connected: Boolean) {
    var useSystem by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = !useSystem,
                onClick = { useSystem = false },
                label = { Text("Na obrazovce") },
            )
            FilterChip(
                selected = useSystem,
                onClick = { useSystem = true },
                label = { Text("Systémová klávesnice") },
            )
        }
        Spacer(Modifier.height(4.dp))
        if (useSystem) {
            Box(Modifier.weight(1f).fillMaxWidth()) { SystemKeyboardPanel(vm, connected) }
        } else {
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
            ) {
                KeyGroup("Zkratky", shortcutKeys, vm, connected)
                KeyGroup("Média", mediaKeys, vm, connected)
                Spacer(Modifier.height(8.dp))
            }
            OnScreenKeyboard(vm, connected)
        }
    }
}

@Composable
private fun SystemKeyboardPanel(vm: RemoteViewModel, connected: Boolean) {
    var field by remember { mutableStateOf(TextFieldValue("")) }
    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current

    fun sendAndClear() {
        if (field.text.isNotEmpty()) {
            vm.sendText(field.text)
            field = TextFieldValue("")
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .imePadding()
            .verticalScroll(rememberScrollState()),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Switch(checked = vm.liveTyping, onCheckedChange = vm::updateLiveTyping)
            Spacer(Modifier.width(8.dp))
            Text(
                if (vm.liveTyping) "Živé psaní – každý znak se posílá hned" else "Psaní a odeslání tlačítkem",
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        Spacer(Modifier.height(6.dp))
        OutlinedTextField(
            value = field,
            onValueChange = { new ->
                if (vm.liveTyping && connected) vm.onLiveTextChanged(field.text, new.text)
                field = new
            },
            label = { Text(if (vm.liveTyping) "Piš – text jde rovnou do PC" else "Text pro PC") },
            enabled = connected,
            minLines = 2,
            maxLines = 4,
            keyboardOptions = KeyboardOptions(imeAction = if (vm.liveTyping) ImeAction.Default else ImeAction.Send),
            keyboardActions = KeyboardActions(onSend = { sendAndClear() }),
            modifier = Modifier.fillMaxWidth().focusRequester(focusRequester),
        )
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = {
                    focusRequester.requestFocus()
                    keyboard?.show()
                },
                enabled = connected,
            ) { Text("Klávesnice") }
            if (vm.liveTyping) {
                OutlinedButton(onClick = { field = TextFieldValue("", TextRange(0)) }) { Text("Vyčistit pole") }
            } else {
                Button(onClick = { sendAndClear() }, enabled = connected && field.text.isNotEmpty()) {
                    Text("Odeslat")
                }
                OutlinedButton(
                    onClick = {
                        sendAndClear()
                        vm.key("enter")
                    },
                    enabled = connected,
                ) { Text("Odeslat + Enter") }
            }
        }

        KeyGroup("Navigace", navigationKeys, vm, connected)
        KeyGroup("Zkratky", shortcutKeys, vm, connected)
        KeyGroup("Média", mediaKeys, vm, connected)
        Spacer(Modifier.height(12.dp))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun KeyGroup(title: String, keys: List<QuickKey>, vm: RemoteViewModel, connected: Boolean) {
    Text(
        title,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 12.dp, bottom = 4.dp),
    )
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        keys.forEach { k ->
            FilledTonalButton(onClick = { k.action(vm) }, enabled = connected) { Text(k.label) }
        }
    }
}

