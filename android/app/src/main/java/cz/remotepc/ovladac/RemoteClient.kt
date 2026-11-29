package cz.remotepc.ovladac

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit

/** Stav spojení s PC. */
sealed interface ConnectionState {
    data object Disconnected : ConnectionState
    data object Connecting : ConnectionState
    data object Connected : ConnectionState
    data class Error(val message: String) : ConnectionState
}

/**
 * WebSocket klient. Posílá JSON zprávy protokolu (viz README):
 *  hello, move, click, down, up, scroll, text, key, combo.
 */
class RemoteClient {

    private val http = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.SECONDS)
        .pingInterval(10, TimeUnit.SECONDS)
        .build()

    @Volatile
    private var socket: WebSocket? = null

    private val _state = MutableStateFlow<ConnectionState>(ConnectionState.Disconnected)
    val state: StateFlow<ConnectionState> = _state.asStateFlow()

    fun connect(host: String, port: Int, token: String) {
        socket?.cancel()
        socket = null
        _state.value = ConnectionState.Connecting

        val request = Request.Builder().url("ws://$host:$port/").build()
        socket = http.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                if (webSocket !== socket) return
                val hello = JSONObject()
                    .put("t", "hello")
                    .put("token", token)
                    .put("client", "android")
                webSocket.send(hello.toString())
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                if (webSocket !== socket) return
                val msg = runCatching { JSONObject(text) }.getOrNull() ?: return
                when (msg.optString("t")) {
                    "hello_ok" -> _state.value = ConnectionState.Connected
                    "error" -> _state.value =
                        ConnectionState.Error(msg.optString("msg", "Chyba přijímače"))
                }
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(1000, null)
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                if (webSocket !== socket) return
                socket = null
                if (_state.value !is ConnectionState.Error) {
                    _state.value = if (code == 1000 || code == 1001) {
                        ConnectionState.Disconnected
                    } else {
                        ConnectionState.Error(reason.ifBlank { "Spojení ukončeno (kód $code)" })
                    }
                }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                if (webSocket !== socket) return
                socket = null
                _state.value = ConnectionState.Error(describe(t))
            }
        })
    }

    fun disconnect() {
        val ws = socket
        socket = null
        ws?.close(1000, "Odpojeno uživatelem")
        _state.value = ConnectionState.Disconnected
    }

    fun shutdown() {
        disconnect()
        http.dispatcher.executorService.shutdown()
        http.connectionPool.evictAll()
    }

    // ---------- Zprávy protokolu ----------

    fun move(dx: Int, dy: Int) = send(JSONObject().put("t", "move").put("dx", dx).put("dy", dy))

    fun scroll(dx: Int, dy: Int) = send(JSONObject().put("t", "scroll").put("dx", dx).put("dy", dy))

    fun click(button: String, count: Int = 1) =
        send(JSONObject().put("t", "click").put("b", button).put("n", count))

    fun buttonDown(button: String) = send(JSONObject().put("t", "down").put("b", button))

    fun buttonUp(button: String) = send(JSONObject().put("t", "up").put("b", button))

    fun text(value: String) {
        if (value.isNotEmpty()) send(JSONObject().put("t", "text").put("s", value))
    }

    fun key(name: String, count: Int = 1) =
        send(JSONObject().put("t", "key").put("k", name).put("n", count))

    fun combo(keys: List<String>) =
        send(JSONObject().put("t", "combo").put("keys", JSONArray(keys)))

    private fun send(json: JSONObject) {
        if (_state.value != ConnectionState.Connected) return
        socket?.send(json.toString())
    }

    private fun describe(t: Throwable): String = when (t) {
        is ConnectException -> "Spojení odmítnuto – běží na PC přijímač a je správná IP a port?"
        is SocketTimeoutException -> "Vypršel časový limit – zkontroluj IP, Wi-Fi a firewall na PC."
        is NoRouteToHostException -> "PC není v síti dostupné – jste na stejné Wi-Fi?"
        is UnknownHostException -> "Neznámá adresa PC."
        else -> t.message ?: t.javaClass.simpleName
    }
}
