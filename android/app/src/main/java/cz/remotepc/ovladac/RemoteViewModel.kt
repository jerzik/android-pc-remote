package cz.remotepc.ovladac

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.hypot
import kotlin.math.min

class RemoteViewModel(app: Application) : AndroidViewModel(app) {

    private val repo = SettingsRepository(app)
    private val client = RemoteClient()

    val connectionState: StateFlow<ConnectionState> = client.state

    // Pole formuláře připojení
    var host by mutableStateOf("")
    var port by mutableStateOf(Settings.DEFAULT_PORT.toString())
    var token by mutableStateOf("")
    var inputError by mutableStateOf<String?>(null)
        private set

    var sensitivity by mutableFloatStateOf(1.5f)
        private set
    var liveTyping by mutableStateOf(false)
        private set

    /** Levé tlačítko držené pro tažení (drag & drop). */
    var dragHeld by mutableStateOf(false)
        private set

    private var moveRestX = 0f
    private var moveRestY = 0f
    private var scrollRestX = 0f
    private var scrollRestY = 0f

    init {
        viewModelScope.launch {
            val s = repo.settings.first()
            host = s.host
            port = s.port.toString()
            token = s.token
            sensitivity = s.sensitivity
            liveTyping = s.liveTyping
            // Po spuštění aplikace se automaticky připoj k naposledy použité adrese.
            if (s.host.isNotBlank() && connectionState.value == ConnectionState.Disconnected) {
                connect()
            }
        }
    }

    // ---------- Připojení ----------

    fun connect() {
        val h = host.trim()
        val p = port.trim().toIntOrNull()
        inputError = when {
            h.isEmpty() -> "Zadej IP adresu PC."
            !isValidHost(h) -> "Neplatná IP adresa (např. 192.168.1.50)."
            p == null || p !in 1..65535 -> "Port musí být číslo 1–65535."
            else -> null
        }
        if (inputError != null || p == null) return

        host = h
        viewModelScope.launch { repo.saveConnection(h, p, token) }
        client.connect(h, p, token)
    }

    fun disconnect() {
        if (dragHeld) toggleDrag()
        client.disconnect()
    }

    private fun isValidHost(h: String): Boolean {
        val parts = h.split(".")
        if (parts.size == 4 && parts.all { it.toIntOrNull() in 0..255 && it.isNotEmpty() }) return true
        // Povolit i název počítače v síti (např. "mujpc.local")
        return h.matches(Regex("^[A-Za-z0-9]([A-Za-z0-9.-]*[A-Za-z0-9])?$")) && !h.all { it.isDigit() || it == '.' }
    }

    // ---------- Myš ----------

    fun updateSensitivity(value: Float) {
        sensitivity = value
        viewModelScope.launch { repo.saveSensitivity(value) }
    }

    /** Relativní pohyb prstu v pixelech displeje telefonu. */
    fun onMove(dx: Float, dy: Float) {
        val speed = hypot(dx, dy)
        // Mírná akcelerace: rychlý pohyb = větší přesun, pomalý = přesné míření.
        val accel = 1f + min(speed / 30f, 1.5f)
        moveRestX += dx * sensitivity * accel
        moveRestY += dy * sensitivity * accel
        val ix = moveRestX.toInt()
        val iy = moveRestY.toInt()
        if (ix != 0 || iy != 0) {
            moveRestX -= ix
            moveRestY -= iy
            client.move(ix, iy)
        }
    }

    /**
     * Rolování dvěma prsty. Přirozený směr jako na touchpadu ve Windows:
     * prsty nahoru = obsah jede nahoru (stránka roluje dolů).
     */
    fun onScroll(dx: Float, dy: Float) {
        scrollRestY += dy
        scrollRestX += -dx
        val stepY = (scrollRestY / SCROLL_STEP_PX).toInt()
        val stepX = (scrollRestX / SCROLL_STEP_PX).toInt()
        if (stepX != 0 || stepY != 0) {
            scrollRestY -= stepY * SCROLL_STEP_PX
            scrollRestX -= stepX * SCROLL_STEP_PX
            client.scroll(stepX, stepY)
        }
    }

    fun onGestureEnd() {
        moveRestX = 0f; moveRestY = 0f
        scrollRestX = 0f; scrollRestY = 0f
    }

    fun click(button: String) = client.click(button)

    fun toggleDrag() {
        dragHeld = !dragHeld
        if (dragHeld) client.buttonDown("left") else client.buttonUp("left")
    }

    // ---------- Klávesnice ----------

    fun updateLiveTyping(value: Boolean) {
        liveTyping = value
        viewModelScope.launch { repo.saveLiveTyping(value) }
    }

    fun sendText(text: String) = client.text(text)

    fun key(name: String) = client.key(name)

    fun combo(vararg keys: String) = client.combo(keys.toList())

    /**
     * Živé psaní: porovná předchozí a nový obsah pole a pošle jen rozdíl
     * (Backspace za smazané znaky + nově napsaný text). Zvládne i autokorekci.
     */
    fun onLiveTextChanged(old: String, new: String) {
        var prefix = 0
        val max = min(old.length, new.length)
        while (prefix < max && old[prefix] == new[prefix]) prefix++
        val deleted = old.length - prefix
        if (deleted > 0) client.key("backspace", deleted)
        client.text(new.substring(prefix))
    }

    override fun onCleared() {
        client.shutdown()
        super.onCleared()
    }

    private companion object {
        const val SCROLL_STEP_PX = 45f
    }
}
