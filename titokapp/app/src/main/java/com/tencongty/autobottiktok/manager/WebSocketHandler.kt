package com.tencongty.autobottiktok.manager

import android.content.Context
import android.provider.Settings
import android.util.Log
import androidx.lifecycle.LifecycleCoroutineScope
import com.tencongty.autobottiktok.websocket.ReverbWebSocketListener
import com.tencongty.autobottiktok.websocket.WebSocketManager

class WebSocketHandler(
    private val context: Context,
    private val lifecycleScope: LifecycleCoroutineScope,
    private val deviceChannelPrefix: String = "device."
) {
    private val tag = "WebSocketHandler"

    fun connect(bearerToken: String, listener: ReverbWebSocketListener) {
        WebSocketController.disconnect()
        WebSocketController.connect(context, bearerToken, listener)
    }

    fun subscribeDeviceChannel() {
        val deviceId = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ANDROID_ID
        )
        val channelName = "private-" + deviceChannelPrefix + deviceId
        
        // Log chi tiết channel đang lắng nghe
        Log.d(tag, "🔍 Device ID: $deviceId")
        Log.d(tag, "📡 Channel prefix: $deviceChannelPrefix")
        Log.d(tag, "📻 Full channel name: $channelName")
        Log.d(tag, "🎯 Đang subscribe vào channel: $channelName")
        
        WebSocketManager.sendLog("🔍 Device ID: $deviceId")
        WebSocketManager.sendLog("📡 Channel prefix: $deviceChannelPrefix")
        WebSocketManager.sendLog("📻 Full channel name: $channelName")
        WebSocketManager.sendLog("🎯 Đang subscribe vào channel: $channelName")
        
        WebSocketController.subscribe(channelName)
    }

    fun disconnect() {
        WebSocketController.disconnect()
    }
    
    fun isConnected(): Boolean {
        return WebSocketController.isConnected()
    }
}


