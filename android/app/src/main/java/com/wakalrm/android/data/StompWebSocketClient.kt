package com.wakalrm.android.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener

enum class SocketConnectionState {
    DISCONNECTED,
    CONNECTING,
    CONNECTED
}

data class StompFrame(
    val command: String,
    val headers: Map<String, String>,
    val body: String
)

/**
 * Lightweight STOMP 1.2 client over OkHttp WebSocket.
 * Authenticates with JWT on STOMP CONNECT, subscribes to {@code /topic/groups/{groupId}},
 * parses incoming {@link GroupEventMessage} payloads, and auto-reconnects on transient drops.
 */
class StompWebSocketClient(
    private val okHttpClient: OkHttpClient,
    private val json: Json,
    private val scope: CoroutineScope
) {

    private val _connectionState = MutableStateFlow(SocketConnectionState.DISCONNECTED)
    val connectionState: StateFlow<SocketConnectionState> = _connectionState.asStateFlow()

    private val _events = MutableSharedFlow<GroupEventMessage>(extraBufferCapacity = 64)
    val events: SharedFlow<GroupEventMessage> = _events.asSharedFlow()

    @Volatile
    private var currentSocket: WebSocket? = null

    @Volatile
    private var activeServerUrl: String? = null

    @Volatile
    private var activeToken: String? = null

    @Volatile
    private var activeGroupId: String? = null

    @Volatile
    private var intentionalDisconnect = false

    private var reconnectJob: Job? = null

    fun connect(serverUrl: String, token: String, groupId: String) {
        if (activeServerUrl == serverUrl && activeToken == token && activeGroupId == groupId
            && _connectionState.value != SocketConnectionState.DISCONNECTED
        ) {
            return
        }
        disconnect()
        intentionalDisconnect = false
        activeServerUrl = serverUrl
        activeToken = token
        activeGroupId = groupId
        openSocket(serverUrl, token, groupId, attempt = 0)
    }

    fun disconnect() {
        intentionalDisconnect = true
        reconnectJob?.cancel()
        reconnectJob = null
        activeGroupId = null
        val socket = currentSocket
        currentSocket = null
        if (socket != null) {
            runCatching {
                socket.send(encodeDisconnectFrame())
                socket.close(1000, "Client disconnect")
            }
        }
        _connectionState.value = SocketConnectionState.DISCONNECTED
    }

    private fun openSocket(serverUrl: String, token: String, groupId: String, attempt: Int) {
        _connectionState.value = SocketConnectionState.CONNECTING
        val wsUrl = toWebSocketUrl(serverUrl)
        val request = Request.Builder().url(wsUrl).build()

        currentSocket = okHttpClient.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                if (webSocket !== currentSocket) return
                webSocket.send(encodeConnectFrame(token))
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                if (webSocket !== currentSocket) return
                val frames = parseStompFrames(text)
                for (frame in frames) {
                    when (frame.command) {
                        "CONNECTED" -> {
                            _connectionState.value = SocketConnectionState.CONNECTED
                            webSocket.send(encodeSubscribeFrame("sub-$groupId", "/topic/groups/$groupId"))
                        }
                        "MESSAGE" -> {
                            if (frame.body.isNotBlank()) {
                                runCatching {
                                    json.decodeFromString<GroupEventMessage>(frame.body)
                                }.onSuccess { event ->
                                    _events.tryEmit(event)
                                }
                            }
                        }
                        "ERROR" -> {
                            scheduleReconnect(attempt + 1)
                        }
                    }
                }
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                if (webSocket !== currentSocket) return
                _connectionState.value = SocketConnectionState.DISCONNECTED
                if (!intentionalDisconnect) {
                    scheduleReconnect(attempt + 1)
                }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                if (webSocket !== currentSocket) return
                _connectionState.value = SocketConnectionState.DISCONNECTED
                if (!intentionalDisconnect) {
                    scheduleReconnect(attempt + 1)
                }
            }
        })
    }

    private fun scheduleReconnect(attempt: Int) {
        if (intentionalDisconnect) return
        val url = activeServerUrl ?: return
        val token = activeToken ?: return
        val groupId = activeGroupId ?: return

        reconnectJob?.cancel()
        reconnectJob = scope.launch {
            val backoffMs = minOf(15_000L, 1_500L * attempt.coerceAtLeast(1))
            delay(backoffMs)
            if (!intentionalDisconnect && activeGroupId == groupId) {
                openSocket(url, token, groupId, attempt)
            }
        }
    }

    companion object {
        fun toWebSocketUrl(httpBaseUrl: String): String {
            val trimmed = httpBaseUrl.trim().trimEnd('/')
            val wsBase = when {
                trimmed.startsWith("https://") -> "wss://" + trimmed.removePrefix("https://")
                trimmed.startsWith("http://") -> "ws://" + trimmed.removePrefix("http://")
                trimmed.startsWith("ws://") || trimmed.startsWith("wss://") -> trimmed
                else -> "ws://$trimmed"
            }
            return "$wsBase/ws"
        }

        fun encodeConnectFrame(token: String): String =
            "CONNECT\naccept-version:1.2\nhost:localhost\nheart-beat:10000,10000\nAuthorization:Bearer $token\n\n\u0000"

        fun encodeSubscribeFrame(subscriptionId: String, destination: String): String =
            "SUBSCRIBE\nid:$subscriptionId\ndestination:$destination\n\n\u0000"

        fun encodeDisconnectFrame(): String = "DISCONNECT\n\n\u0000"

        fun parseStompFrames(rawPayload: String): List<StompFrame> {
            val result = mutableListOf<StompFrame>()
            for (chunk in rawPayload.split('\u0000')) {
                val normalized = chunk.replace("\r\n", "\n").trimStart('\n')
                if (normalized.isBlank()) continue

                val separatorIdx = normalized.indexOf("\n\n")
                val headerBlock: String
                val body: String
                if (separatorIdx >= 0) {
                    headerBlock = normalized.substring(0, separatorIdx)
                    body = normalized.substring(separatorIdx + 2).trim()
                } else {
                    headerBlock = normalized
                    body = ""
                }

                val lines = headerBlock.split('\n')
                val command = lines.firstOrNull()?.trim().orEmpty()
                if (command.isEmpty()) continue

                val headers = LinkedHashMap<String, String>()
                for (i in 1 until lines.size) {
                    val colon = lines[i].indexOf(':')
                    if (colon > 0) {
                        val key = lines[i].substring(0, colon).trim()
                        val value = lines[i].substring(colon + 1).trim()
                        headers[key] = value
                    }
                }
                result.add(StompFrame(command, headers, body))
            }
            return result
        }
    }
}
