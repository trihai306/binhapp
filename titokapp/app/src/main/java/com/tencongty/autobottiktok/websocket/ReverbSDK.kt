package com.tencongty.autobottiktok.websocket

object ReverbSDK {

    private var client: ReverbWebSocketClient? = null

    fun start( authToken: String, listener: ReverbWebSocketListener) {
        client?.disconnect()

        client = ReverbWebSocketClient(authToken, listener)
        client?.connect()
    }

    fun stop() {
        client?.disconnect()
    }
}
