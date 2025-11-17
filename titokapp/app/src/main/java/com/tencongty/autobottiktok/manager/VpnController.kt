package com.tencongty.autobottiktok.manager

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.VpnService
import android.util.Log
import android.widget.Toast
import com.tencongty.autobottiktok.manager.ProxyManager.ProxyInfo
import com.tencongty.autobottiktok.manager.TikTokVpnService
import com.tencongty.autobottiktok.websocket.WebSocketManager

/**
 * Controller quản lý VPN/proxy cho TikTok qua VpnService.
 * Tách khỏi MainActivity để giảm độ phức tạp và dùng lại dễ dàng.
 */
object VpnController {
    private const val TAG = "VpnController"

    @Volatile
    private var isVpnConnected: Boolean = false

    @Volatile
    private var currentProxyInfo: ProxyInfo? = null

    /**
     * Khởi động VPN với cấu hình proxy.
     * Trả về true nếu đã gửi yêu cầu start service thành công.
     * Lưu ý: Nếu chưa có quyền VPN, hàm sẽ yêu cầu quyền qua Activity và trả về false.
     */
    fun startVpnWithProxy(activity: Activity, proxyInfo: ProxyInfo?): Boolean {
        return try {
            if (proxyInfo == null) {
                Log.e(TAG, "❌ Cannot start VPN: proxy info is null")
                WebSocketManager.sendLog("❌ Cannot start VPN: proxy info is null")
                Toast.makeText(activity, "Không thể khởi động VPN: thiếu thông tin proxy", Toast.LENGTH_SHORT).show()
                return false
            }

            if (proxyInfo.ip.isBlank() || proxyInfo.port <= 0) {
                Log.e(TAG, "❌ Cannot start VPN: invalid proxy parameters (ip=${proxyInfo.ip}, port=${proxyInfo.port})")
                WebSocketManager.sendLog("❌ Cannot start VPN: invalid proxy parameters")
                Toast.makeText(activity, "Không thể khởi động VPN: thông tin proxy không hợp lệ", Toast.LENGTH_SHORT).show()
                return false
            }

            Log.d(TAG, "🚀 Starting VPN with proxy: ${proxyInfo.ip}:${proxyInfo.port}")
            WebSocketManager.sendLog("🚀 Starting VPN with proxy: ${proxyInfo.ip}:${proxyInfo.port}")

            val intent = VpnService.prepare(activity)
            if (intent != null) {
                // Cần quyền từ user – caller nên handle kết quả trong onActivityResult
                Log.w(TAG, "⚠️ VPN permission not granted, cannot start VPN")
                WebSocketManager.sendLog("⚠️ VPN permission not granted, cannot start VPN")
                Toast.makeText(activity, "Cần cấp quyền VPN để sử dụng proxy", Toast.LENGTH_SHORT).show()
                activity.startActivityForResult(intent, 0xF00D)
                return false
            }

            // Lưu config và cập nhật state
            saveProxyConfig(activity.applicationContext, proxyInfo)
            currentProxyInfo = proxyInfo

            val vpnIntent = Intent(activity, TikTokVpnService::class.java).apply {
                action = "SETUP_VPN"
                putExtra("ip", proxyInfo.ip)
                putExtra("port", proxyInfo.port)
                putExtra("user", proxyInfo.username)
                putExtra("pass", proxyInfo.password)
            }
            activity.startService(vpnIntent)

            isVpnConnected = true
            Log.d(TAG, "✅ VPN service started successfully")
            WebSocketManager.sendLog("✅ VPN service started successfully")
            Toast.makeText(activity, "VPN đã được khởi động với proxy ${proxyInfo.ip}:${proxyInfo.port}", Toast.LENGTH_SHORT).show()
            true
        } catch (e: Exception) {
            Log.e(TAG, "❌ Error starting VPN", e)
            WebSocketManager.sendLog("❌ Error starting VPN: ${e.message}")
            Toast.makeText(activity, "Lỗi khởi động VPN: ${e.message}", Toast.LENGTH_SHORT).show()
            false
        }
    }

    /** Dừng VPN service. */
    fun stopVpn(context: Context): Boolean {
        return try {
            Log.d(TAG, "🛑 Stopping VPN service...")
            WebSocketManager.sendLog("🛑 Stopping VPN service...")

            val vpnIntent = Intent(context, TikTokVpnService::class.java).apply {
                action = "STOP_VPN"
            }
            context.startService(vpnIntent)

            isVpnConnected = false
            Log.d(TAG, "✅ VPN service stopped")
            WebSocketManager.sendLog("✅ VPN service stopped")
            Toast.makeText(context, "VPN đã được dừng", Toast.LENGTH_SHORT).show()
            true
        } catch (e: Exception) {
            Log.e(TAG, "❌ Error stopping VPN", e)
            WebSocketManager.sendLog("❌ Error stopping VPN: ${e.message}")
            Toast.makeText(context, "Lỗi dừng VPN: ${e.message}", Toast.LENGTH_SHORT).show()
            false
        }
    }

    /** Tiện ích: tạo proxy info từ task và start VPN. */
    fun setupVpnFromTask(activity: Activity, proxyIp: String, proxyPort: Int, proxyUser: String?, proxyPass: String?): Boolean {
        Log.d(TAG, "📋 Setting up VPN from task: $proxyIp:$proxyPort")
        WebSocketManager.sendLog("📋 Setting up VPN from task: $proxyIp:$proxyPort")
        val proxyInfo = ProxyInfo(
            ip = proxyIp,
            port = proxyPort,
            username = proxyUser,
            password = proxyPass
        )
        return startVpnWithProxy(activity, proxyInfo)
    }

    /** Lưu proxy config vào SharedPreferences. */
    private fun saveProxyConfig(context: Context, proxyInfo: ProxyInfo) {
        val sharedPrefs = context.getSharedPreferences("MyAppPreferences", Context.MODE_PRIVATE)
        sharedPrefs.edit().apply {
            putString("proxy_ip", proxyInfo.ip)
            putInt("proxy_port", proxyInfo.port)
            putString("proxy_username", proxyInfo.username)
            putString("proxy_password", proxyInfo.password)
            apply()
        }
        Log.d(TAG, "💾 Proxy config saved to SharedPreferences")
        WebSocketManager.sendLog("💾 Proxy config saved to SharedPreferences")
    }

    fun isVpnActive(): Boolean = isVpnConnected && currentProxyInfo != null

    fun getCurrentProxyInfo(): ProxyInfo? = currentProxyInfo
}


