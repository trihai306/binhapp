package com.tencongty.autobottiktok.manager

import android.content.Context
import android.content.Intent
import com.tencongty.autobottiktok.AutoBotTikTokApp.Companion.logger
import com.tencongty.autobottiktok.accessibility.TikTokAccessibilityService
import com.tencongty.autobottiktok.manager.ServiceManager
import com.tencongty.autobottiktok.manager.NetworkControlManager
import com.tencongty.autobottiktok.websocket.WebSocketManager
import org.json.JSONObject
import java.util.concurrent.LinkedBlockingQueue

class CommandDispatcher(private val context: Context) {
    private val commandQueue = LinkedBlockingQueue<JSONObject>()
    private val handlers = mapOf(
        // Map các action với handler tương ứng
        "login" to LoginHandler(context),
        "like_video" to InteractionHandler(context),
        "follow_user" to InteractionHandler(context),
        "comment_video" to InteractionHandler(context),
        // Network control commands (UI Automation)
        "toggle_mobile_data_quick" to NetworkAutomationHandler(context),
        "toggle_mobile_data_settings" to NetworkAutomationHandler(context),
        "toggle_mobile_data" to NetworkAutomationHandler(context),
        "get_network_status" to NetworkAutomationHandler(context)
    )
    private var isProcessing = false

    // Hàm đồng bộ hóa để phân phối lệnh từ message string
    @Synchronized
    fun dispatchCommand(message: String) {
        try {
            if (message.isBlank()) {
                logger?.log("Error: Empty message received")
                WebSocketManager.sendLog("Error: Empty message received")
                return
            }
            val json = JSONObject(message)
            commandQueue.offer(json)
            if (!isProcessing) {
                processQueue()
            }
        } catch (e: Exception) {
            logger?.log("Error: Invalid JSON format - ${e.message}")
            WebSocketManager.sendLog("Error: Invalid JSON format - ${e.message}")
        }
    }

    // Hàm xử lý hàng đợi lệnh theo thứ tự
    private fun processQueue() {
        isProcessing = true
        try {
            while (commandQueue.isNotEmpty()) {
                val command = commandQueue.poll()
                try {
                    if (!command.has("command")) {
                        logger?.log("Error: Missing 'command' key in JSON")
                        WebSocketManager.sendLog("Error: Missing 'command' key")
                        continue
                    }
                    val action = command.getString("command")
                    val handler = handlers[action]
                    if (handler == null) {
                        logger?.log("Error: Unknown command: $action")
                        WebSocketManager.sendLog("Error: Unknown command: $action")
                        continue
                    }
                    logger?.log("Processing command: $action")
                    handler.handle(command)
                } catch (e: Exception) {
                    logger?.log("Error processing command: ${e.message}")
                    WebSocketManager.sendLog("Error processing command: ${e.message}")
                }
            }
        } finally {
            isProcessing = false
        }
    }
}

// Giao diện xử lý lệnh
interface CommandHandler {
    // Hàm xử lý lệnh từ JSONObject
    fun handle(command: JSONObject)
}

// Handler cho lệnh đăng nhập
class LoginHandler(private val context: Context) : CommandHandler {
    override fun handle(command: JSONObject) {
        try {
            val cloneId = command.getString("cloneId")
            val payload = command.getJSONObject("payload")
            val username = payload.getString("username")
            val password = payload.getString("password")

            val accessibilityCommand = TikTokAccessibilityService.Command(
                action = "login",
                cloneId = cloneId,
                payload = mapOf("username" to username, "password" to password)
            )

            // Gửi lệnh đến AccessibilityService
            val intent = Intent(context, TikTokAccessibilityService::class.java)
            intent.putExtra("command", accessibilityCommand)
            context.startService(intent)

            logger?.log("Login command sent for $cloneId")
            WebSocketManager.sendLog("Login command sent for $cloneId")
        } catch (e: Exception) {
            logger?.log("Login error: ${e.message}")
            WebSocketManager.sendLog("Login error: ${e.message}")
        }
    }
}

// Handler cho các lệnh tương tác (like, follow, comment)
class InteractionHandler(private val context: Context) : CommandHandler {
    override fun handle(command: JSONObject) {
        val action = command.getString("command")
        try {
            val cloneId = command.getString("cloneId")
            val payload = command.getJSONObject("payload")
            val accessibilityCommand = when (action) {
                "like_video" -> TikTokAccessibilityService.Command(action, cloneId, emptyMap())
                "follow_user" -> TikTokAccessibilityService.Command(action, cloneId, mapOf("userId" to payload.getString("userId")))
                "comment_video" -> TikTokAccessibilityService.Command(action, cloneId, mapOf("comment" to payload.getString("comment")))
                else -> throw IllegalArgumentException("Invalid action: $action")
            }

            val intent = Intent(context, TikTokAccessibilityService::class.java)
            intent.putExtra("command", accessibilityCommand)
            context.startService(intent)

            logger?.log("$action command sent for $cloneId")
            WebSocketManager.sendLog("$action command sent for $cloneId")
        } catch (e: Exception) {
            logger?.log("$action error: ${e.message}")
            WebSocketManager.sendLog("action error: ${e.message}")
        }
    }
}

// Handler cho các lệnh điều khiển mạng qua UI Automation
class NetworkAutomationHandler(private val context: Context) : CommandHandler {
    override fun handle(command: JSONObject) {
        val action = command.getString("command")
        
        try {
            logger?.log("Processing network automation command: $action")
            WebSocketManager.sendLog("Processing network automation command: $action")
            
            // Kiểm tra Accessibility Service
            val accessibilityService = ServiceManager.getAccessibilityService()
            if (accessibilityService == null) {
                val errorMsg = "❌ Accessibility Service chưa được bật"
                logger?.log(errorMsg)
                WebSocketManager.sendLog(errorMsg)
                return
            }
            
            when (action) {
                "toggle_mobile_data_quick" -> {
                    logger?.log("📱 Executing toggle Mobile Data via Quick Settings")
                    WebSocketManager.sendLog("📱 Executing toggle Mobile Data via Quick Settings")
                    
                    val automationCommand = TikTokAccessibilityService.Command(
                        action = "toggle_mobile_data_quick",
                        cloneId = "network_automation",
                        payload = emptyMap()
                    )
                    
                    val intent = Intent(context, TikTokAccessibilityService::class.java).apply {
                        putExtra("command", automationCommand)
                    }
                    context.startService(intent)
                }
                
                "toggle_mobile_data_settings" -> {
                    logger?.log("⚙️ Executing toggle Mobile Data via Settings")
                    WebSocketManager.sendLog("⚙️ Executing toggle Mobile Data via Settings")
                    
                    val automationCommand = TikTokAccessibilityService.Command(
                        action = "toggle_mobile_data_settings",
                        cloneId = "network_automation",
                        payload = emptyMap()
                    )
                    
                    val intent = Intent(context, TikTokAccessibilityService::class.java).apply {
                        putExtra("command", automationCommand)
                    }
                    context.startService(intent)
                }
                
                "toggle_mobile_data" -> {
                    // Default to Quick Settings method
                    logger?.log("📱 Executing toggle Mobile Data (default: Quick Settings)")
                    WebSocketManager.sendLog("📱 Executing toggle Mobile Data (default: Quick Settings)")
                    
                    val automationCommand = TikTokAccessibilityService.Command(
                        action = "toggle_mobile_data_quick",
                        cloneId = "network_automation",
                        payload = emptyMap()
                    )
                    
                    val intent = Intent(context, TikTokAccessibilityService::class.java).apply {
                        putExtra("command", automationCommand)
                    }
                    context.startService(intent)
                }
                
                "get_network_status" -> {
                    val isEnabled = NetworkControlManager.isMobileDataEnabled(context)
                    val networkInfo = NetworkControlManager.getNetworkInfo(context)
                    val isAccessibilityEnabled = ServiceManager.getAccessibilityService() != null
                    
                    val statusMessage = """
                        📱 Network Status Report:
                        - Mobile Data: ${if (isEnabled) "Enabled" else "Disabled"}
                        - Network Info: $networkInfo
                        - Accessibility Service: ${if (isAccessibilityEnabled) "Active" else "Inactive"}
                        - Control Method: UI Automation
                    """.trimIndent()
                    
                    logger?.log(statusMessage)
                    WebSocketManager.sendLog(statusMessage)
                }
                
                else -> {
                    val errorMsg = "❌ Unknown network automation command: $action"
                    logger?.log(errorMsg)
                    WebSocketManager.sendLog(errorMsg)
                }
            }
            
        } catch (e: Exception) {
            val errorMsg = "❌ Network automation command error: ${e.message}"
            logger?.log(errorMsg)
            WebSocketManager.sendLog(errorMsg)
        }
    }
}