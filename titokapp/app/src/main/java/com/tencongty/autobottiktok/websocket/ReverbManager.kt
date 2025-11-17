//package com.tencongty.autobottiktok.websocket
//
//import android.util.Log
//
//object ReverbManager {
//
//    private var client: ReverbWebSocketClient? = null
//
//    fun initialize(userId: String, accessToken: String) {
//        if (client != null) {
//            Log.d("ReverbManager", "SDK already initialized")
//            return
//        }
//        client = ReverbWebSocketClient(userId, accessToken, object : ReverbEventListener {
//            override fun onConnected() {
//                Log.d("ReverbManager", "Connected")
//                subscribeDefaultChannels()
//            }
//
//            override fun onDisconnected() {
//                Log.d("ReverbManager", "Disconnected")
//            }
//
//            override fun onSubscribed(channel: String) {
//                Log.d("ReverbManager", "Subscribed: $channel")
//            }
//
//            override fun onEvent(channel: String, eventName: String, data: String) {
//                Log.d("ReverbManager", "Event [$channel] - $eventName: $data")
//                // Business logic ở đây: bạn có thể truyền về ViewModel, xử lý workflow tại đây
//            }
//
//            override fun onError(e: Throwable) {
//                Log.e("ReverbManager", "Error: ${e.message}")
//            }
//        })
//
//        client?.connect()
//    }
//
//    private fun subscribeDefaultChannels() {
//        client?.subscribe("private-user-channel")
//    }
//
//    fun sendEvent(event: String, data: JSONObject) {
//        client?.send(event, data)
//    }
//
//    fun disconnect() {
//        client?.disconnect()
//        client = null
//    }
//}
