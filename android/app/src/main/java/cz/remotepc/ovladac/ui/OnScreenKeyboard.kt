package cz.remotepc.ovladac.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cz.remotepc.ovladac.RemoteViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/*
 * Vlastní klávesnice vykreslená v Compose – posílá klávesy přímo na PC,
 * systémová klávesnice Androidu se vůbec nevyvolá.
 *
 *  - znaky bez modifikátorů jdou jako Unicode text (diakritika funguje nezávisle na rozložení PC),
 *  - s Ctrl/Alt/Win (případně Shift) jdou jako zkratka "combo",
 *  - modifikátory: 1. ťuknutí = jen pro příští klávesu, 2. = zamknout, 3. = vypnout,
 *  - Shift dvakrát = Caps Lock, Backspace/šipky při podržení opakují.
 */

private enum class ModState { OFF, ONCE, LOCK }

private const val MAX_PREVIEW = 200

private fun ModState.next() = when (this) {
    ModState.OFF -> ModState.ONCE
    ModState.ONCE -> ModState.LOCK
    ModState.LOCK -> ModState.OFF
}

private enum class Page { LETTERS, NUMBERS, SYMBOLS, FN }

private sealed interface KeyDef {
    val weight: Float

    /** Tisknutelný znak. Na stránce písmen se Shiftem píše velké písmeno. */
    data class Ch(val c: String, override val weight: Float = 1f) : KeyDef

    /** Speciální klávesa podle názvu v protokolu (enter, f5, left…). */
    data class Special(
        val label: String,
        val name: String,
        override val weight: Float = 1f,
        val repeat: Boolean = false,
    ) : KeyDef

    data class ModKey(val label: String, val name: String, override val weight: Float = 1f) : KeyDef

    data class Switch(val label: String, val page: Page, override val weight: Float = 1f) : KeyDef

    data class Gap(override val weight: Float) : KeyDef
}

private fun chars(s: String): List<KeyDef> = s.split(" ").filter { it.isNotEmpty() }.map { KeyDef.Ch(it) }

private val topRow: List<KeyDef> = listOf(
    KeyDef.Special("Esc", "esc"),
    KeyDef.Special("Tab", "tab"),
    KeyDef.ModKey("Ctrl", "ctrl"),
    KeyDef.ModKey("Alt", "alt"),
    KeyDef.ModKey("Win", "cmd"),
    KeyDef.Special("←", "left", repeat = true),
    KeyDef.Special("↑", "up", repeat = true),
    KeyDef.Special("↓", "down", repeat = true),
    KeyDef.Special("→", "right", repeat = true),
)

private val backspace = KeyDef.Special("⌫", "backspace", weight = 1.5f, repeat = true)
private val shiftKey = KeyDef.ModKey("⇧", "shift", weight = 1.5f)

private fun bottomRow(first: KeyDef.Switch, second: KeyDef.Switch): List<KeyDef> = listOf(
    first,
    second,
    KeyDef.Ch(","),
    KeyDef.Special("mezera", "space", weight = 4f, repeat = true),
    KeyDef.Ch("."),
    KeyDef.Special("Enter", "enter", weight = 2f),
)

private val pages: Map<Page, List<List<KeyDef>>> = mapOf(
    Page.LETTERS to listOf(
        chars("ě š č ř ž ý á í é ú ů"),
        chars("q w e r t z u i o p"),
        listOf(KeyDef.Gap(0.5f)) + chars("a s d f g h j k l") + listOf(KeyDef.Gap(0.5f)),
        listOf(shiftKey) + chars("y x c v b n m") + listOf(backspace),
        bottomRow(KeyDef.Switch("123", Page.NUMBERS, 1.5f), KeyDef.Switch("Fn", Page.FN, 1.2f)),
    ),
    Page.NUMBERS to listOf(
        chars("1 2 3 4 5 6 7 8 9 0"),
        chars("- / : ; ( ) & @ \" '"),
        chars("? ! # % + = * _ ď ť"),
        listOf(KeyDef.Switch("#+=", Page.SYMBOLS, 1.5f)) + chars("ň ó ü ö ä €") + listOf(backspace),
        bottomRow(KeyDef.Switch("ABC", Page.LETTERS, 1.5f), KeyDef.Switch("Fn", Page.FN, 1.2f)),
    ),
    Page.SYMBOLS to listOf(
        chars("[ ] { } < > \\ | ~ ^"),
        chars("` $ £ § ° ¨ ´ ˇ × ÷"),
        chars("„ “ « » … – © ® ™ µ"),
        listOf(KeyDef.Switch("123", Page.NUMBERS, 1.5f)) + chars("ß ± ¿ ¡ ¤ ¶") + listOf(backspace),
        bottomRow(KeyDef.Switch("ABC", Page.LETTERS, 1.5f), KeyDef.Switch("Fn", Page.FN, 1.2f)),
    ),
    Page.FN to listOf(
        (1..6).map { KeyDef.Special("F$it", "f$it") },
        (7..12).map { KeyDef.Special("F$it", "f$it") },
        listOf(
            KeyDef.Special("Ins", "insert"),
            KeyDef.Special("Del", "delete", repeat = true),
            KeyDef.Special("Home", "home"),
            KeyDef.Special("End", "end"),
            KeyDef.Special("PgUp", "page_up", repeat = true),
            KeyDef.Special("PgDn", "page_down", repeat = true),
        ),
        listOf(
            shiftKey,
            KeyDef.Special("Start", "cmd", weight = 1.3f),
            KeyDef.Special("PrtSc", "print_screen", weight = 1.3f),
            KeyDef.Special("Menu", "menu", weight = 1.3f),
            KeyDef.Special("Caps", "caps_lock", weight = 1.3f),
            backspace,
        ),
        bottomRow(KeyDef.Switch("ABC", Page.LETTERS, 1.5f), KeyDef.Switch("123", Page.NUMBERS, 1.2f)),
    ),
)

@Composable
fun OnScreenKeyboard(vm: RemoteViewModel, enabled: Boolean, modifier: Modifier = Modifier) {
    var page by rememberSaveable { mutableStateOf(Page.LETTERS) }
    var shift by remember { mutableStateOf(ModState.OFF) }
    var ctrl by remember { mutableStateOf(ModState.OFF) }
    var alt by remember { mutableStateOf(ModState.OFF) }
    var win by remember { mutableStateOf(ModState.OFF) }
    var typed by rememberSaveable { mutableStateOf("") }

    fun modState(name: String) = when (name) {
        "shift" -> shift
        "ctrl" -> ctrl
        "alt" -> alt
        else -> win
    }

    fun toggleMod(name: String) {
        when (name) {
            "shift" -> shift = shift.next()
            "ctrl" -> ctrl = ctrl.next()
            "alt" -> alt = alt.next()
            else -> win = win.next()
        }
    }

    /** Aktivní modifikátory kromě Shiftu, v pořadí vhodném pro zkratky. */
    fun heldMods(): List<String> = buildList {
        if (ctrl != ModState.OFF) add("ctrl")
        if (alt != ModState.OFF) add("alt")
        if (win != ModState.OFF) add("cmd")
    }

    fun releaseOnceMods() {
        if (shift == ModState.ONCE) shift = ModState.OFF
        if (ctrl == ModState.ONCE) ctrl = ModState.OFF
        if (alt == ModState.ONCE) alt = ModState.OFF
        if (win == ModState.ONCE) win = ModState.OFF
    }

    val upper = page == Page.LETTERS && shift != ModState.OFF

    fun press(key: KeyDef) {
        when (key) {
            is KeyDef.Ch -> {
                val mods = heldMods()
                if (mods.isEmpty()) {
                    val s = if (upper) key.c.uppercase() else key.c
                    vm.sendText(s)
                    typed = (typed + s).takeLast(MAX_PREVIEW)
                } else {
                    val withShift = if (shift != ModState.OFF) mods + "shift" else mods
                    vm.combo(*(withShift + key.c.lowercase()).toTypedArray())
                }
                releaseOnceMods()
            }
            is KeyDef.Special -> {
                val mods = heldMods() + if (shift != ModState.OFF) listOf("shift") else emptyList()
                if (mods.isEmpty()) vm.key(key.name) else vm.combo(*(mods + key.name).toTypedArray())
                if (mods.isEmpty()) {
                    // Náhled psaného textu sleduje jen jednoduché úpravy na konci řádku.
                    when (key.name) {
                        "space" -> typed = (typed + " ").takeLast(MAX_PREVIEW)
                        "backspace" -> typed = typed.dropLast(1)
                        "enter", "esc" -> typed = ""
                    }
                } else if (mods == listOf("ctrl") && key.name == "backspace") {
                    typed = typed.trimEnd().substringBeforeLast(' ', "").let { if (it.isEmpty()) it else "$it " }
                }
                releaseOnceMods()
            }
            is KeyDef.ModKey -> toggleMod(key.name)
            is KeyDef.Switch -> page = key.page
            is KeyDef.Gap -> Unit
        }
    }

    val rows = listOf(topRow) + pages.getValue(page)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(3.dp)
            .alpha(if (enabled) 1f else 0.45f),
    ) {
        // Řádek s náhledem právě psaného textu.
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(2.dp)
                .height(40.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(MaterialTheme.colorScheme.surface)
                .padding(start = 10.dp),
        ) {
            Box(
                contentAlignment = Alignment.CenterEnd,
                modifier = Modifier.weight(1f).clipToBounds(),
            ) {
            Text(
                text = if (typed.isEmpty()) "Píšeš…" else typed + "▏",
                color = if (typed.isEmpty()) {
                    MaterialTheme.colorScheme.onSurfaceVariant
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
                fontSize = 17.sp,
                maxLines = 1,
                softWrap = false,
                textAlign = TextAlign.End,
                overflow = TextOverflow.Clip,
                modifier = Modifier.wrapContentWidth(Alignment.End, unbounded = true),
            )
            }
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .padding(start = 6.dp)
                    .height(40.dp)
                    .width(44.dp)
                    .background(MaterialTheme.colorScheme.surface)
                    .pointerInput(Unit) { detectTapGestures { typed = "" } },
            ) {
                Text("✕", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 16.sp)
            }
        }
        rows.forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                row.forEach { key ->
                    when (key) {
                        is KeyDef.Gap -> Spacer(Modifier.weight(key.weight))
                        else -> {
                            val mod = (key as? KeyDef.ModKey)?.let { modState(it.name) } ?: ModState.OFF
                            KeyCap(
                                label = when (key) {
                                    is KeyDef.Ch -> if (upper) key.c.uppercase() else key.c
                                    is KeyDef.Special -> key.label
                                    is KeyDef.ModKey -> if (key.name == "shift" && mod == ModState.LOCK) "⇪" else key.label
                                    is KeyDef.Switch -> key.label
                                    is KeyDef.Gap -> ""
                                },
                                modifier = Modifier.weight(key.weight),
                                enabled = enabled,
                                state = mod,
                                functional = key !is KeyDef.Ch,
                                repeat = (key as? KeyDef.Special)?.repeat == true,
                                onPress = { press(key) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun KeyCap(
    label: String,
    modifier: Modifier,
    enabled: Boolean,
    state: ModState,
    functional: Boolean,
    repeat: Boolean,
    onPress: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val currentOnPress by rememberUpdatedState(onPress)
    var pressed by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme

    val bg = when {
        pressed -> colors.primary
        state == ModState.LOCK -> colors.primary
        state == ModState.ONCE -> colors.primaryContainer
        functional -> colors.secondaryContainer
        else -> colors.surface
    }
    val fg = when {
        pressed || state == ModState.LOCK -> colors.onPrimary
        state == ModState.ONCE -> colors.onPrimaryContainer
        functional -> colors.onSecondaryContainer
        else -> colors.onSurface
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .padding(2.dp)
            .height(44.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(bg)
            .pointerInput(enabled, repeat) {
                if (!enabled) return@pointerInput
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    pressed = true
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    currentOnPress()
                    val repeater = if (repeat) {
                        scope.launch {
                            delay(420)
                            while (isActive) {
                                currentOnPress()
                                delay(55)
                            }
                        }
                    } else {
                        null
                    }
                    waitForUpOrCancellation()
                    repeater?.cancel()
                    pressed = false
                }
            },
    ) {
        Text(
            text = label,
            color = fg,
            fontSize = if (label.length > 3) 13.sp else 18.sp,
            fontWeight = if (functional) FontWeight.Medium else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Clip,
        )
    }
}
