package com.tencongty.autobottiktok.websocket

import android.util.Log
import com.tencongty.autobottiktok.AutoBotTikTokApp.Companion.logger
import org.java_websocket.client.WebSocketClient
import org.java_websocket.handshake.ServerHandshake
import java.net.URI
import java.util.concurrent.LinkedBlockingQueue

object WebSocketManager {
    private const val TAG = "WebSocketManager"
    private lateinit var client: WebSocketClient
    private var isConnected = false
    private val logQueue = LinkedBlockingQueue<String>()

    fun connect(serverUri: String, token: String) {
        try {
            client = object : WebSocketClient(URI(serverUri)) {
                override fun onOpen(handshakedata: ServerHandshake?) {
                    send("AUTH $token")
                    isConnected = true
                    //Log.d(TAG, "WebSocket connected to $serverUri")
                    //logger.log("WebSocket connected to $serverUri")
                    sendQueuedLogs()
                }

                override fun onMessage(message: String?) {
                    //Log.d(TAG, "Received: $message")
                    //logger.log("WebSocket received: $message")
                }

                override fun onClose(code: Int, reason: String?, remote: Boolean) {
                    isConnected = false
                    //Log.d(TAG, "WebSocket closed: $reason")
                    //TODO: logger.log("WebSocket closed: $reason")
                    reconnect(serverUri, token)
                }

                override fun onError(ex: Exception?) {
                    //Log.e(TAG, "WebSocket error: ${ex?.message}")
                    //TODO: logger.log("WebSocket error: ${ex?.message}")
                }
            }
            client.connect()
        } catch (e: Exception) {
            //Log.e(TAG, "WebSocket connect error: ${e.message}")
            //TODO: logger.log("WebSocket connect error: ${e.message}")
        }
    }

    fun sendLog(message: String) {
        try {
            if (!isConnected) {
                //Log.w(TAG, "WebSocket not connected, queuing log: $message")
                //TODO: logger.log("WebSocket not connected, queuing log: $message")
                logQueue.offer(message)
                return
            }
            client.send("LOG $message")
            //Log.d(TAG, "Sent log: $message")
            //logger.log("Sent log: $message")
        } catch (e: Exception) {
            //Log.e(TAG, "Send log error: ${e.message}")
            //logger.log("Send log error: ${e.message}")
            logQueue.offer(message)
        }
    }

    private fun sendQueuedLogs() {
        while (logQueue.isNotEmpty()) {
            val message = logQueue.poll()
            client.send("LOG $message")
            //Log.d(TAG, "Sent queued log: $message")
            //logger.log("Sent queued log: $message")
        }
    }

    private fun reconnect(serverUri: String, token: String) {
        try {
            Thread.sleep(5000)
            connect(serverUri, token)
        } catch (e: Exception) {
            //Log.e(TAG, "Reconnect error: ${e.message}")
            //logger.log("Reconnect error: ${e.message}")
        }
    }
}