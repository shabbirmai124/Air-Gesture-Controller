package com.airgesture.controller.actions

import com.airgesture.controller.core.GestureEvent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Optional local Wi-Fi / USB WebSocket companion client that transmits ONLY discrete
 * gesture command events (never video frames) to a paired PC bridge with a 250 ms heartbeat.
 */
class RemoteBridgeClient(
    private val onConnectionChanged: (Boolean, String) -> Unit
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val client = OkHttpClient.Builder()
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .connectTimeout(3, TimeUnit.SECONDS)
        .build()

    private var webSocket: WebSocket? = null
    private var heartbeatJob: Job? = null
    private val connected = AtomicBoolean(false)

    fun connect(url: String, token: String) {
        disconnect()
        val trimmedUrl = url.trim()
        if (!trimmedUrl.startsWith("ws://") && !trimmedUrl.startsWith("wss://")) {
            onConnectionChanged(false, "Invalid ws:// URL")
            return
        }

        val request = Request.Builder()
            .url(trimmedUrl)
            .addHeader("X-AirGesture-Token", token.trim())
            .build()

        onConnectionChanged(false, "Connecting...")
        webSocket = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                connected.set(true)
                val authPayload = """{"type":"auth","token":"${escapeJson(token.trim())}"}"""
                webSocket.send(authPayload)
                onConnectionChanged(true, "Connected")
                startHeartbeat()
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                connected.set(false)
                stopHeartbeat()
                onConnectionChanged(false, t.message ?: "Connection failed")
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                connected.set(false)
                stopHeartbeat()
                onConnectionChanged(false, "Disconnected")
            }
        })
    }

    fun sendEvent(event: GestureEvent) {
        if (!connected.get()) return
        val socket = webSocket ?: return
        val payload = when (event) {
            is GestureEvent.PlayPause -> """{"type":"event","cmd":"play_pause"}"""
            is GestureEvent.SetVolumePercent -> """{"type":"event","cmd":"volume","value":${event.percent}}"""
            is GestureEvent.NextTrack -> """{"type":"event","cmd":"next_track"}"""
            is GestureEvent.PreviousTrack -> """{"type":"event","cmd":"prev_track"}"""
            is GestureEvent.ToggleMute -> """{"type":"event","cmd":"toggle_mute"}"""
            is GestureEvent.NextSlide -> """{"type":"event","cmd":"next_slide"}"""
            is GestureEvent.PreviousSlide -> """{"type":"event","cmd":"prev_slide"}"""
            is GestureEvent.LaserPointer ->
                """{"type":"event","cmd":"laser","x":${event.x},"y":${event.y},"visible":${event.visible}}"""
            is GestureEvent.ToggleClutch -> """{"type":"event","cmd":"toggle_clutch"}"""
            is GestureEvent.GameSteer -> """{"type":"event","cmd":"steer","value":${event.axis}}"""
            is GestureEvent.GameAction -> """{"type":"event","cmd":"action","pressed":${event.pressed}}"""
            is GestureEvent.GameBoost -> """{"type":"event","cmd":"boost"}"""
        }
        socket.send(payload)
    }

    private fun startHeartbeat() {
        stopHeartbeat()
        heartbeatJob = scope.launch {
            while (isActive && connected.get()) {
                webSocket?.send("""{"type":"ping","ts":${System.currentTimeMillis()}}""")
                delay(250L)
            }
        }
    }

    private fun stopHeartbeat() {
        heartbeatJob?.cancel()
        heartbeatJob = null
    }

    fun disconnect() {
        connected.set(false)
        stopHeartbeat()
        webSocket?.close(1000, "Client closed")
        webSocket = null
        onConnectionChanged(false, "Disconnected")
    }

    fun release() {
        disconnect()
        client.dispatcher.executorService.shutdown()
    }

    private fun escapeJson(value: String): String {
        return value.replace("\\", "\\\\").replace("\"", "\\\"")
    }
}
