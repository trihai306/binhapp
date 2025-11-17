package com.tencongty.autobottiktok.manager

import android.content.Context
import android.provider.Settings
import android.util.Log
import com.tencongty.autobottiktok.websocket.ReverbWebSocketClient
import com.tencongty.autobottiktok.websocket.ReverbWebSocketListener
import com.tencongty.autobottiktok.websocket.WebSocketManager

/**
 * Controller quản lý WebSocket (Reverb) tách khỏi MainActivity.
 */
object WebSocketController {
    private const val TAG = "WebSocketController"

    private var wsClient: ReverbWebSocketClient? = null

    fun connect(context: Context, bearerToken: String, listener: ReverbWebSocketListener) {
        disconnect()
        Log.d(TAG, "🏗️ Creating new ReverbWebSocketClient...")
        WebSocketManager.sendLog("🏗️ Creating new ReverbWebSocketClient...")
        wsClient = ReverbWebSocketClient(bearerToken, listener)

        Log.d(TAG, "🚀 Starting WebSocket connection...")
        WebSocketManager.sendLog("🚀 Starting WebSocket connection...")
        wsClient?.connect()
    }

    fun subscribe(channelName: String) {
        wsClient?.subscribe(channelName)
    }

    fun disconnect() {
        wsClient?.let {
            Log.d(TAG, "🔄 Disconnecting existing WebSocket...")
            WebSocketManager.sendLog("🔄 Disconnecting existing WebSocket...")
            it.disconnect()
        }
        wsClient = null
    }

    fun isConnected(): Boolean = wsClient?.isConnected() == true

    fun debugStatus(context: Context) {
        Log.d(TAG, "🔍 Debugging WebSocket status...")
        WebSocketManager.sendLog("🔍 Debugging WebSocket status...")
        if (wsClient == null) {
            Log.d(TAG, "❌ WebSocket client not initialized")
            WebSocketManager.sendLog("❌ WebSocket client not initialized")
            return
        }
        Log.d(TAG, "✅ WebSocket client is initialized")
        WebSocketManager.sendLog("✅ WebSocket client is initialized")
        if (isConnected()) {
            Log.d(TAG, "✅ WebSocket is connected")
            WebSocketManager.sendLog("✅ WebSocket is connected")
        } else {
            Log.d(TAG, "❌ WebSocket is not connected")
            WebSocketManager.sendLog("❌ WebSocket is not connected")
        }

        val bearer = getBearerToken(context)
        if (bearer.isNullOrBlank()) {
            Log.d(TAG, "❌ No bearer token available")
            WebSocketManager.sendLog("❌ No bearer token available")
        } else {
            Log.d(TAG, "✅ Bearer token available: ${bearer.take(10)}...")
            WebSocketManager.sendLog("✅ Bearer token available: ${bearer.take(10)}...")
        }
    }

    private fun getBearerToken(context: Context): String? {
        val prefs = context.getSharedPreferences("MyAppPreferences", Context.MODE_PRIVATE)
        return prefs.getString("BearerToken", null)
    }
}


