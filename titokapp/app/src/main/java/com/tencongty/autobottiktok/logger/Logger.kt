package com.tencongty.autobottiktok.logger

import android.content.Context
import android.util.Log
import java.io.File
import java.io.FileWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class Logger(private val context: Context) {
    private val TAG = "AutoBotTikTok"
    private val logFile = File("/sdcard/AutoBotTikTok/log.txt")

    init {
        logFile.parentFile?.mkdirs()
        Log.d(TAG, "Logger initialized")
    }

    fun log(message: String) {
        try {
            Log.d(TAG, message)
            val timestamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
            FileWriter(logFile, true).use { writer ->
                writer.append("[$timestamp] $message\n")
            }
        } catch (e: Exception) {
            //TODO: Log.e(TAG, "Logger error: ${e.message}")
        }
    }
}