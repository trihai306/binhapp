package com.tencongty.autobottiktok.utils

import android.util.Log

/**
 * VersionUtils - Utilities để xử lý version comparison
 */
object VersionUtils {
    
    private const val TAG = "VersionUtils"
    
    /**
     * So sánh 2 version strings theo định dạng semantic versioning (x.y.z)
     * 
     * @param version1 Version thứ nhất (ví dụ: "1.2.3")
     * @param version2 Version thứ hai (ví dụ: "1.2.4")
     * @return -1 nếu version1 < version2, 0 nếu bằng nhau, 1 nếu version1 > version2
     */
    fun compareVersions(version1: String, version2: String): Int {
        try {
            val v1Parts = version1.split(".").map { it.toIntOrNull() ?: 0 }
            val v2Parts = version2.split(".").map { it.toIntOrNull() ?: 0 }
            
            val maxLength = maxOf(v1Parts.size, v2Parts.size)
            
            for (i in 0 until maxLength) {
                val v1Part = v1Parts.getOrElse(i) { 0 }
                val v2Part = v2Parts.getOrElse(i) { 0 }
                
                when {
                    v1Part < v2Part -> return -1
                    v1Part > v2Part -> return 1
                }
            }
            
            return 0
            
        } catch (e: Exception) {
            Log.e(TAG, "❌ Error comparing versions: $version1 vs $version2", e)
            return 0
        }
    }
    
    /**
     * Kiểm tra xem version1 có mới hơn version2 không
     */
    fun isNewerVersion(version1: String, version2: String): Boolean {
        return compareVersions(version1, version2) > 0
    }
    
    /**
     * Kiểm tra xem version string có hợp lệ không
     */
    fun isValidVersion(version: String): Boolean {
        return try {
            val parts = version.split(".")
            parts.isNotEmpty() && parts.all { it.toIntOrNull() != null }
        } catch (e: Exception) {
            false
        }
    }
    
    /**
     * Normalize version string (thêm .0 nếu thiếu)
     * Ví dụ: "1.2" -> "1.2.0"
     */
    fun normalizeVersion(version: String): String {
        return try {
            val parts = version.split(".").toMutableList()
            while (parts.size < 3) {
                parts.add("0")
            }
            parts.joinToString(".")
        } catch (e: Exception) {
            version
        }
    }
}
