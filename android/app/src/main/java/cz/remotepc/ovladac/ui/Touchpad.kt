package cz.remotepc.ovladac.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlin.math.hypot

/**
 * Dotyková plocha (trackpad).
 *  - tažení 1 prstem  → pohyb myši (relativní delta)
 *  - ťuknutí 1 prstem → levé kliknutí
 *  - ťuknutí 2 prsty  → pravé kliknutí
 *  - ťuknutí 3 prsty  → prostřední kliknutí
 *  - tažení 2 prsty   → rolování svisle i vodorovně
 */
@Composable
fun Touchpad(
    modifier: Modifier = Modifier,
    enabled: Boolean,
    onMove: (Float, Float) -> Unit,
    onScroll: (Float, Float) -> Unit,
    onTap: (fingers: Int) -> Unit,
    onGestureEnd: () -> Unit,
) {
    val move by rememberUpdatedState(onMove)
    val scroll by rememberUpdatedState(onScroll)
    val tap by rememberUpdatedState(onTap)
    val end by rememberUpdatedState(onGestureEnd)

    val shape = RoundedCornerShape(20.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape)
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                awaitEachGesture {
                    val first = awaitFirstDown(requireUnconsumed = false)
                    val startTime = first.uptimeMillis
                    var endTime = startTime
                    var maxFingers = 1
                    var lastCount = 1
                    var travel = 0f
                    var active = false // překročen práh → už to není ťuknutí

                    while (true) {
                        val event = awaitPointerEvent()
                        val pressed = event.changes.filter { it.pressed }
                        if (pressed.isEmpty()) {
                            endTime = event.changes.maxOf { it.uptimeMillis }
                            event.changes.forEach { it.consume() }
                            break
                        }
                        if (pressed.size > maxFingers) maxFingers = pressed.size

                        // Při změně počtu prstů přeskočíme jeden snímek, aby kurzor neposkočil.
                        if (pressed.size != lastCount) {
                            lastCount = pressed.size
                            event.changes.forEach { it.consume() }
                            continue
                        }

                        val tracked = pressed.filter { it.previousPressed }
                        if (tracked.isNotEmpty()) {
                            var sx = 0f
                            var sy = 0f
                            tracked.forEach {
                                val d = it.position - it.previousPosition
                                sx += d.x
                                sy += d.y
                            }
                            val dx = sx / tracked.size
                            val dy = sy / tracked.size
                            travel += hypot(dx, dy)
                            if (!active && travel > viewConfiguration.touchSlop) active = true

                            if (active) {
                                when {
                                    pressed.size == 1 && maxFingers == 1 -> move(dx, dy)
                                    pressed.size == 2 -> scroll(dx, dy)
                                }
                            }
                        }
                        event.changes.forEach { it.consume() }
                    }

                    if (!active && endTime - startTime < TAP_TIMEOUT_MS) tap(maxFingers)
                    end()
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = if (enabled) {
                "Touchpad\n1 prst: pohyb · ťuk = levé\n2 prsty: ťuk = pravé · tah = rolování"
            } else {
                "Nejdřív se připoj k PC"
            },
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
        )
    }
}

private const val TAP_TIMEOUT_MS = 280L
