package com.tencongty.autobottiktok.websocket

interface ReverbWebSocketListener {
    fun onConnected()
    fun onReadyToSubscribe()
    fun onDisconnected()
    fun onSubscribed(channel: String)
    fun onEvent(channel: String, eventName: String, data: String)
    fun onError(e: Throwable)
}
