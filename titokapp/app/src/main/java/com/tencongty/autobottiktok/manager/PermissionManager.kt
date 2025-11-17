package com.tencongty.autobottiktok.manager

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.VpnService
import android.os.Build
import android.provider.Settings
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.tencongty.autobottiktok.AutoBotTikTokApp.Companion.logger
import com.tencongty.autobottiktok.websocket.WebSocketManager

class PermissionManager(private val activity: Activity) {
    
    companion object {
        private const val REQUEST_VPN = 0xF00D
        private const val REQUEST_PERMISSIONS = 0x1001
        private const val REQUEST_ACCESSIBILITY = 0x1002
    }
    
    fun checkAndRequestSystemPermissions() {
        logger?.log("PermissionManager: Checking system permissions...")
        WebSocketManager.sendLog("PermissionManager: Checking system permissions...")
        
        val permissions = mutableListOf<String>()
        
        // Check storage permission
        if (ContextCompat.checkSelfPermission(activity, Manifest.permission.READ_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
            permissions.add(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
        
        if (ContextCompat.checkSelfPermission(activity, Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
            permissions.add(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        }
        
        // Check notification permission for Android 13+
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(activity, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                permissions.add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        
        if (permissions.isNotEmpty()) {
            logger?.log("PermissionManager: Requesting permissions: $permissions")
            WebSocketManager.sendLog("PermissionManager: Requesting permissions: $permissions")
            ActivityCompat.requestPermissions(activity, permissions.toTypedArray(), REQUEST_PERMISSIONS)
        } else {
            logger?.log("PermissionManager: All permissions granted")
            WebSocketManager.sendLog("PermissionManager: All permissions granted")
        }
    }
    
    fun checkAccessibilityPermission(): Boolean {
        val accessibilityManager = activity.getSystemService(Context.ACCESSIBILITY_SERVICE) as android.view.accessibility.AccessibilityManager
        val enabledServices = Settings.Secure.getString(
            activity.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        )
        
        val isEnabled = enabledServices?.contains(activity.packageName) == true
        logger?.log("PermissionManager: Accessibility service enabled: $isEnabled")
        WebSocketManager.sendLog("PermissionManager: Accessibility service enabled: $isEnabled")
        
        return isEnabled
    }
    
    fun requestAccessibilityPermission() {
        if (!checkAccessibilityPermission()) {
            logger?.log("PermissionManager: Requesting accessibility permission")
            WebSocketManager.sendLog("PermissionManager: Requesting accessibility permission")
            
            AlertDialog.Builder(activity)
                .setTitle("Cần quyền Accessibility")
                .setMessage("Ứng dụng cần quyền Accessibility để tự động hóa TikTok. Vui lòng bật quyền này trong cài đặt.")
                .setPositiveButton("Mở cài đặt") { _, _ ->
                    val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                    activity.startActivity(intent)
                }
                .setNegativeButton("Hủy", null)
                .show()
        }
    }
    
    fun checkVpnPermission(): Boolean {
        val intent = VpnService.prepare(activity)
        val isVpnPermissionGranted = intent == null
        
        logger?.log("PermissionManager: VPN permission granted: $isVpnPermissionGranted")
        WebSocketManager.sendLog("PermissionManager: VPN permission granted: $isVpnPermissionGranted")
        
        return isVpnPermissionGranted
    }
    
    fun requestVpnPermission() {
        if (!checkVpnPermission()) {
            logger?.log("PermissionManager: Requesting VPN permission")
            WebSocketManager.sendLog("PermissionManager: Requesting VPN permission")
            
            val intent = VpnService.prepare(activity)
            intent?.let {
                activity.startActivityForResult(it, REQUEST_VPN)
            }
        }
    }
    
    fun openAccessibilitySettings() {
        val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
        activity.startActivity(intent)
    }
    
    fun handlePermissionResult(requestCode: Int, permissions: Array<String>, grantResults: IntArray): Boolean {
        return when (requestCode) {
            REQUEST_PERMISSIONS -> {
                val allGranted = grantResults.all { it == PackageManager.PERMISSION_GRANTED }
                logger?.log("PermissionManager: Permission request result: $allGranted")
                WebSocketManager.sendLog("PermissionManager: Permission request result: $allGranted")
                allGranted
            }
            REQUEST_VPN -> {
                val vpnGranted = grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED
                logger?.log("PermissionManager: VPN permission result: $vpnGranted")
                WebSocketManager.sendLog("PermissionManager: VPN permission result: $vpnGranted")
                vpnGranted
            }
            else -> false
        }
    }
}
