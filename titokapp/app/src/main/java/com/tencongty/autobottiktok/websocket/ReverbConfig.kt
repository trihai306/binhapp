package com.tencongty.autobottiktok.websocket

import com.tencongty.autobottiktok.BuildConfig
import com.tencongty.autobottiktok.config.PusherConfig

object ReverbConfig {
    // Sử dụng cấu hình từ PusherConfig
    const val APP_KEY        = PusherConfig.PUSHER_APP_KEY
    const val APP_ID         = PusherConfig.PUSHER_APP_ID
    const val APP_SECRET     = PusherConfig.PUSHER_APP_SECRET
    const val SERVER_HOST    = PusherConfig.PUSHER_HOST
    const val SERVER_PORT    = PusherConfig.PUSHER_PORT
    const val SERVER_SCHEME  = PusherConfig.PUSHER_SCHEME
    const val APP_CLUSTER    = PusherConfig.PUSHER_APP_CLUSTER
    const val CLIENT_VERSION = PusherConfig.CLIENT_VERSION
    // API host cho Laravel Broadcasting auth
    const val API_HOST = PusherConfig.API_HOST
}