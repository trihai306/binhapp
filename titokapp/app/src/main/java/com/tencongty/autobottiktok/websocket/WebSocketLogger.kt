//package com.tencongty.autobottiktok.websocket
//
//import android.util.Log
//import org.java_websocket.client.WebSocketClient
//import org.java_websocket.handshake.ServerHandshake
//import java.net.URI
//import java.util.concurrent.LinkedBlockingQueue
//
//object WebSocketLogger {
//    private const val TAG = "WebSocketLogger"
//    private lateinit var client: WebSocketClient
//    private var isConnected = false
//    private val logQueue = LinkedBlockingQueue<String>()
//
//    fun connect(serverUri: String, token: String) {
//        try {
//            client = object : WebSocketClient(URI(serverUri)) {
//                override fun onOpen(handshakedata: ServerHandshake?) {
//                    send("AUTH $token")
//                    isConnected = true
//                    sendQueuedLogs()
//                }
//
//                override fun onMessage(message: String?) {
//                    Log.d(TAG, "Received: $message")
//                }
//
//                override fun onClose(code: Int, reason: String?, remote: Boolean) {
//                    isConnected = false
//                    reconnect(serverUri, token)
//                }
//
//                override fun onError(ex: Exception?) {
//                    Log.e(TAG, "Error: ${ex?.message}")
//                }
//            }
//            client.connect()
//        } catch (e: Exception) {
//            Log.e(TAG, "Connect error: ${e.message}")
//        }
//    }
//
//    fun sendLog(message: String) {
//        if (!isConnected) {
//            logQueue.offer(message)
//            return
//        }
//        client.send("LOG $message")
//    }
//
//    private fun sendQueuedLogs() {
//        while (logQueue.isNotEmpty()) {
//            val message = logQueue.poll()
//            client.send("LOG $message")
//        }
//    }
//
//    private fun reconnect(serverUri: String, token: String) {
//        Thread.sleep(5000)
//        connect(serverUri, token)
//    }
//}
