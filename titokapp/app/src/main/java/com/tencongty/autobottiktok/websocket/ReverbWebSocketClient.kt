// file: ReverbWebSocketClient.kt
package com.tencongty.autobottiktok.websocket

import android.util.Log
import com.tencongty.autobottiktok.config.PusherConfig
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import org.json.JSONObject
import java.util.concurrent.TimeUnit

class ReverbWebSocketClient(
    private val bearerToken: String,
    private val listener: ReverbWebSocketListener
) {
    companion object {
        private const val TAG = "ReverbWS"
        private const val PING_INTERVAL = 20L  // Giảm xuống 20 giây để tránh timeout
        private const val PING_MESSAGE = "{\"event\":\"pusher:ping\"}"
    }

    private var webSocket: WebSocket? = null
    private var socketId: String?     = null
    private var reconnectAttempts = 0
    private var pingTimer: Thread? = null

    fun connect() {
        disconnect()

        val wsUrl = PusherConfig.getWebSocketUrl()
        Log.d(TAG, "Connecting to $wsUrl")

        val request = Request.Builder().url(wsUrl).build()
        val client  = OkHttpClient.Builder()
            .pingInterval(PING_INTERVAL, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()

        client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(ws: WebSocket, response: okhttp3.Response) {
                Log.d(TAG, "WebSocket opened")
                webSocket = ws
                reconnectAttempts = 0
                startPingTimer()
                listener.onConnected()
            }
            override fun onMessage(ws: WebSocket, text: String) {
                handleMessage(text)
            }
            override fun onMessage(ws: WebSocket, bytes: ByteString) {
                handleMessage(bytes.utf8())
            }
            override fun onFailure(ws: WebSocket, t: Throwable, response: okhttp3.Response?) {
                Log.e(TAG, "WebSocket failure", t)
                stopPingTimer()
                listener.onError(t)
                scheduleReconnect()
            }
            override fun onClosing(ws: WebSocket, code: Int, reason: String) {
                Log.d(TAG, "WebSocket closing: $code / $reason")
                stopPingTimer()
                listener.onDisconnected()
            }
            override fun onClosed(ws: WebSocket, code: Int, reason: String) {
                Log.d(TAG, "WebSocket closed: $code / $reason")
                stopPingTimer()
                listener.onDisconnected()
            }
        })
    }

    private fun handleMessage(raw: String) {
        Log.d(TAG, "📨 Received raw message: $raw")
        try {
            val json = JSONObject(raw)
            val event = json.optString("event")
            Log.d(TAG, "📡 Parsed event: $event")
            
            when (event) {
            "pusher:connection_established" -> {
                socketId = JSONObject(json.optString("data")).optString("socket_id")
                Log.d(TAG, "🔗 Connection established with Socket ID: $socketId")
                listener.onReadyToSubscribe()
            }
            "pusher_internal:subscription_succeeded" -> {
                val channel = json.optString("channel")
                Log.d(TAG, "✅ Successfully subscribed to channel: $channel")
                listener.onSubscribed(channel)
            }
            "pusher_internal:subscription_error" -> {
                val channel = json.optString("channel")
                val data = json.optString("data", "{}")
                Log.e(TAG, "❌ Subscription error for channel $channel: $data")
                listener.onError(Exception("Subscription failed for channel: $channel"))
            }
            "pusher:error" -> {
                val data = json.optString("data", "{}")
                Log.e(TAG, "❌ Pusher error: $data")
                listener.onError(Exception("Pusher error: $data"))
            }
            "pusher:pong" -> {
                Log.d(TAG, "🏓 Received pong from server")
                // Server đã nhận được ping, reset reconnect attempts
                reconnectAttempts = 0
            }
            else -> {
                val channel = json.optString("channel")
                val data = json.optString("data")
                Log.d(TAG, "📡 Event: $event on channel: $channel")
                Log.d(TAG, "📄 Event data: $data")
                listener.onEvent(channel, event, data)
            }
        }
        } catch (e: Exception) {
            Log.e(TAG, "❌ Error parsing WebSocket message: ${e.message}")
            Log.e(TAG, "📄 Raw message: $raw")
        }
    }

    fun subscribe(rawChannel: String) {
        val sid = socketId ?: run {
            Log.e(TAG, "❌ Socket ID not ready, cannot subscribe to $rawChannel")
            return
        }

        // Xác định loại channel và xử lý tương ứng
        val isPrivateChannel = rawChannel.startsWith("private-")
        val channelName = if (isPrivateChannel) rawChannel else rawChannel
        
        Log.d(TAG, "🔐 Attempting to subscribe to channel: $channelName (${if (isPrivateChannel) "private" else "public"})")

        if (isPrivateChannel) {
            // Private channels cần auth signature
            val auth = AuthService.getAuthHeader(bearerToken, channelName, sid)
            
            if (auth.isNullOrBlank()) {
                Log.e(TAG, "❌ Auth failed for channel $channelName - no signature received")
                Log.e(TAG, "🚫 Không thể subscribe private channel do auth thất bại")
                
                // Thông báo lỗi cụ thể
                val errorMsg = "Channel authentication failed for: $channelName"
                listener.onError(Exception(errorMsg))
                return
            }

            Log.d(TAG, "✅ Auth successful for channel $channelName")
            Log.d(TAG, "🔑 Auth signature: ${auth.take(20)}...")

            // Gửi pusher:subscribe với auth signature
            val payload = JSONObject().apply {
                put("event", "pusher:subscribe")
                put("data", JSONObject().apply {
                    put("channel", channelName)
                    put("auth", auth)
                })
            }
            
            val payloadString = payload.toString()
            Log.d(TAG, "📤 Sending subscribe payload: $payloadString")
            webSocket?.send(payloadString)
            Log.d(TAG, "➡️ Sent subscribe request for private channel: $channelName")
        } else {
            // Public channels không cần auth
            Log.d(TAG, "🌐 Subscribing to public channel: $channelName")
            
            val payload = JSONObject().apply {
                put("event", "pusher:subscribe")
                put("data", JSONObject().apply {
                    put("channel", channelName)
                })
            }
            
            webSocket?.send(payload.toString())
            Log.d(TAG, "➡️ Sent subscribe request for public channel: $channelName")
        }
    }


    fun disconnect() {
        stopPingTimer()
        webSocket?.close(1000, null)
        webSocket = null
    }
    
    fun isConnected(): Boolean {
        return webSocket != null
    }

    private fun scheduleReconnect() {
        reconnectAttempts++
        val delay = (reconnectAttempts * 2000L).coerceAtMost(10_000L)
        Thread {
            Thread.sleep(delay)
            connect()
        }.start()
    }
    
    private fun startPingTimer() {
        stopPingTimer()
        pingTimer = Thread {
            while (webSocket != null && !Thread.currentThread().isInterrupted) {
                try {
                    Thread.sleep(PING_INTERVAL * 1000)
                    if (webSocket != null) {
                        Log.d(TAG, "🏓 Sending ping to server")
                        webSocket?.send(PING_MESSAGE)
                    }
                } catch (e: InterruptedException) {
                    Log.d(TAG, "Ping timer interrupted")
                    break
                } catch (e: Exception) {
                    Log.e(TAG, "Error sending ping: ${e.message}")
                }
            }
        }
        pingTimer?.start()
    }
    
    private fun stopPingTimer() {
        pingTimer?.interrupt()
        pingTimer = null
    }
}
