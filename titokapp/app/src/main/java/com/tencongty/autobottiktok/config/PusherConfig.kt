package com.tencongty.autobottiktok.config

/**
 * Cấu hình Pusher WebSocket Connection
 * Cập nhật các giá trị này theo cấu hình server mới
 */
object PusherConfig {
    // Cấu hình Pusher từ environment variables
    const val BROADCAST_CONNECTION = "pusher"
    const val PUSHER_APP_ID = "app-id"
    const val PUSHER_APP_KEY = "app-key"
    const val PUSHER_APP_SECRET = "app-secret"
    const val PUSHER_HOST = "api.lionsoftware.vn"
    const val PUSHER_PORT = 443
    const val PUSHER_SCHEME = "https"
    const val PUSHER_APP_CLUSTER = "mt1"
    
    // Client version
    const val CLIENT_VERSION = "8.4.0"
    
    // API host cho Laravel Broadcasting auth
    const val API_HOST = "api.lionsoftware.vn"
    
    /**
     * Tạo WebSocket URL cho Pusher connection
     */
    fun getWebSocketUrl(): String {
        val wsScheme = PUSHER_SCHEME.replaceFirst("https", "wss")
        return buildString {
            append("$wsScheme://$PUSHER_HOST:$PUSHER_PORT")
            append("/app/$PUSHER_APP_KEY")
            append("?protocol=7")
            append("&client=android")
            append("&version=$CLIENT_VERSION")
            append("&flash=false")
        }
    }
    
    /**
     * Tạo API URL cho broadcasting auth
     */
    fun getAuthUrl(): String {
        return "$PUSHER_SCHEME://$API_HOST/api/broadcasting/auth"
    }
}
