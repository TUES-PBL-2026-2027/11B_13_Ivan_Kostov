package com.wakalrm.android.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/**
 * Process-scoped singleton sharing a single {@link WakAlrmApiClient} and {@link StompWebSocketClient}
 * between the Compose UI ({@code WakAlrmViewModel}) and {@code AlarmForegroundService}, ensuring
 * only one STOMP WebSocket connection is active even when the app moves to the background.
 */
object WakAlrmRuntime {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val apiClient: WakAlrmApiClient = WakAlrmApiClient()

    val stompClient: StompWebSocketClient = StompWebSocketClient(
        okHttpClient = apiClient.okHttpClient,
        json = apiClient.json,
        scope = scope
    )
}
