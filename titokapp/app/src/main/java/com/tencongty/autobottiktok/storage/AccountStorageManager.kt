package com.tencongty.autobottiktok.storage

import android.content.Context
import android.content.SharedPreferences
import com.tencongty.autobottiktok.AutoBotTikTokApp.Companion.logger
import com.tencongty.autobottiktok.websocket.WebSocketManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.util.*
import java.util.concurrent.ConcurrentHashMap

/**
 * Manager để quản lý lưu trữ tài khoản đăng nhập
 * Hỗ trợ lưu trữ cho Facebook, TikTok và các platform khác
 */
class AccountStorageManager private constructor(private val context: Context) {
    
    companion object {
        private const val TAG = "AccountStorageManager"
        private const val PREFS_NAME = "account_storage"
        private const val KEY_ACCOUNTS = "accounts"
        private const val KEY_LAST_ACCOUNT_ID = "last_account_id"
        
        @Volatile
        private var INSTANCE: AccountStorageManager? = null
        
        fun getInstance(context: Context): AccountStorageManager {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: AccountStorageManager(context.applicationContext).also { INSTANCE = it }
            }
        }
    }
    
    private val prefs: SharedPreferences = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val accountsCache = ConcurrentHashMap<String, AccountData>()
    var isInitialized = false
        private set
    
    /**
     * Khởi tạo storage manager
     */
    suspend fun initialize(): Boolean {
        return withContext(Dispatchers.IO) {
            try {
                logInfo("🔄 Khởi tạo AccountStorageManager...")
                loadAccountsFromStorage()
                isInitialized = true
                logInfo("✅ AccountStorageManager đã được khởi tạo thành công")
                true
            } catch (e: Exception) {
                logError("❌ Lỗi khi khởi tạo AccountStorageManager", e)
                false
            }
        }
    }
    
    /**
     * Lưu tài khoản mới
     */
    suspend fun saveAccount(account: AccountData): StorageResult {
        return withContext(Dispatchers.IO) {
            try {
                logInfo("💾 Lưu tài khoản: ${account.getDisplayInfo()}")
                
                // Validate tài khoản
                if (!account.isValid()) {
                    return@withContext StorageResult.error("Tài khoản không hợp lệ")
                }
                
                // Kiểm tra trùng lặp
                val existingAccount = findAccountByEmail(account.email, account.platform)
                if (existingAccount != null && existingAccount.id != account.id) {
                    return@withContext StorageResult.error("Tài khoản đã tồn tại")
                }
                
                // Tạo ID nếu chưa có
                val accountWithId = if (account.id.isBlank()) {
                    account.copy(id = generateAccountId())
                } else {
                    account
                }
                
                // Lưu vào cache
                accountsCache[accountWithId.id] = accountWithId
                
                // Lưu vào storage
                saveAccountsToStorage()
                
                logInfo("✅ Lưu tài khoản thành công: ${accountWithId.id}")
                StorageResult.success(accountWithId.id, "Lưu tài khoản thành công")
                
            } catch (e: Exception) {
                logError("❌ Lỗi khi lưu tài khoản", e)
                StorageResult.error("Lỗi khi lưu tài khoản: ${e.message}", e)
            }
        }
    }
    
    /**
     * Lấy tài khoản theo ID
     */
    suspend fun getAccount(accountId: String): AccountData? {
        return withContext(Dispatchers.IO) {
            try {
                accountsCache[accountId]
            } catch (e: Exception) {
                logError("❌ Lỗi khi lấy tài khoản", e)
                null
            }
        }
    }
    
    /**
     * Tìm tài khoản theo email và platform
     */
    suspend fun findAccountByEmail(email: String, platform: Platform): AccountData? {
        return withContext(Dispatchers.IO) {
            try {
                accountsCache.values.find { 
                    it.email.equals(email, ignoreCase = true) && it.platform == platform 
                }
            } catch (e: Exception) {
                logError("❌ Lỗi khi tìm tài khoản theo email", e)
                null
            }
        }
    }
    
    /**
     * Tìm kiếm tài khoản theo tiêu chí
     */
    suspend fun searchAccounts(criteria: AccountSearchCriteria): AccountSearchResult {
        return withContext(Dispatchers.IO) {
            try {
                logInfo("🔍 Tìm kiếm tài khoản với tiêu chí: $criteria")
                
                val filteredAccounts = accountsCache.values.filter { account ->
                    var matches = true
                    
                    criteria.platform?.let { if (account.platform != it) matches = false }
                    criteria.email?.let { if (!account.email.contains(it, ignoreCase = true)) matches = false }
                    criteria.isActive?.let { if (account.isActive != it) matches = false }
                    criteria.userId?.let { if (account.userId != it) matches = false }
                    
                    matches
                }
                
                logInfo("✅ Tìm thấy ${filteredAccounts.size} tài khoản")
                AccountSearchResult(
                    accounts = filteredAccounts,
                    totalCount = filteredAccounts.size
                )
                
            } catch (e: Exception) {
                logError("❌ Lỗi khi tìm kiếm tài khoản", e)
                AccountSearchResult(emptyList(), 0)
            }
        }
    }
    
    /**
     * Lấy tất cả tài khoản của một platform
     */
    suspend fun getAccountsByPlatform(platform: Platform): List<AccountData> {
        return withContext(Dispatchers.IO) {
            try {
                accountsCache.values.filter { it.platform == platform }
            } catch (e: Exception) {
                logError("❌ Lỗi khi lấy tài khoản theo platform", e)
                emptyList()
            }
        }
    }
    
    /**
     * Cập nhật tài khoản
     */
    suspend fun updateAccount(account: AccountData): StorageResult {
        return withContext(Dispatchers.IO) {
            try {
                logInfo("🔄 Cập nhật tài khoản: ${account.getDisplayInfo()}")
                
                if (!accountsCache.containsKey(account.id)) {
                    return@withContext StorageResult.error("Tài khoản không tồn tại")
                }
                
                val updatedAccount = account.copy(updatedAt = Date())
                accountsCache[account.id] = updatedAccount
                saveAccountsToStorage()
                
                logInfo("✅ Cập nhật tài khoản thành công")
                StorageResult.success(account.id, "Cập nhật tài khoản thành công")
                
            } catch (e: Exception) {
                logError("❌ Lỗi khi cập nhật tài khoản", e)
                StorageResult.error("Lỗi khi cập nhật tài khoản: ${e.message}", e)
            }
        }
    }
    
    /**
     * Xóa tài khoản
     */
    suspend fun deleteAccount(accountId: String): StorageResult {
        return withContext(Dispatchers.IO) {
            try {
                logInfo("🗑️ Xóa tài khoản: $accountId")
                
                val account = accountsCache.remove(accountId)
                if (account == null) {
                    return@withContext StorageResult.error("Tài khoản không tồn tại")
                }
                
                saveAccountsToStorage()
                
                logInfo("✅ Xóa tài khoản thành công")
                StorageResult.success(accountId, "Xóa tài khoản thành công")
                
            } catch (e: Exception) {
                logError("❌ Lỗi khi xóa tài khoản", e)
                StorageResult.error("Lỗi khi xóa tài khoản: ${e.message}", e)
            }
        }
    }
    
    /**
     * Cập nhật thời gian đăng nhập cuối
     */
    suspend fun updateLastLogin(accountId: String): StorageResult {
        return withContext(Dispatchers.IO) {
            try {
                val account = accountsCache[accountId]
                if (account == null) {
                    return@withContext StorageResult.error("Tài khoản không tồn tại")
                }
                
                val updatedAccount = account.updateLastLogin()
                accountsCache[accountId] = updatedAccount
                saveAccountsToStorage()
                
                StorageResult.success(accountId, "Cập nhật thời gian đăng nhập thành công")
                
            } catch (e: Exception) {
                logError("❌ Lỗi khi cập nhật thời gian đăng nhập", e)
                StorageResult.error("Lỗi khi cập nhật thời gian đăng nhập: ${e.message}", e)
            }
        }
    }
    
    /**
     * Lấy tài khoản Facebook
     */
    suspend fun getFacebookAccounts(): List<AccountData> {
        return getAccountsByPlatform(Platform.FACEBOOK)
    }
    
    /**
     * Lấy tài khoản TikTok
     */
    suspend fun getTikTokAccounts(): List<AccountData> {
        return getAccountsByPlatform(Platform.TIKTOK)
    }
    
    /**
     * Lấy tài khoản active của platform
     */
    suspend fun getActiveAccounts(platform: Platform): List<AccountData> {
        return withContext(Dispatchers.IO) {
            try {
                accountsCache.values.filter { it.platform == platform && it.isActive }
            } catch (e: Exception) {
                logError("❌ Lỗi khi lấy tài khoản active", e)
                emptyList()
            }
        }
    }
    
    /**
     * Lấy thống kê tài khoản
     */
    suspend fun getAccountStats(): Map<String, Any> {
        return withContext(Dispatchers.IO) {
            try {
                val totalAccounts = accountsCache.size
                val activeAccounts = accountsCache.values.count { it.isActive }
                val platformStats = Platform.values().associateWith { platform ->
                    accountsCache.values.count { it.platform == platform }
                }
                
                mapOf(
                    "totalAccounts" to totalAccounts,
                    "activeAccounts" to activeAccounts,
                    "inactiveAccounts" to (totalAccounts - activeAccounts),
                    "platformStats" to platformStats
                )
            } catch (e: Exception) {
                logError("❌ Lỗi khi lấy thống kê tài khoản", e)
                emptyMap()
            }
        }
    }
    
    /**
     * Xóa tất cả tài khoản
     */
    suspend fun clearAllAccounts(): StorageResult {
        return withContext(Dispatchers.IO) {
            try {
                logInfo("🗑️ Xóa tất cả tài khoản...")
                
                accountsCache.clear()
                prefs.edit().clear().apply()
                
                logInfo("✅ Xóa tất cả tài khoản thành công")
                StorageResult.success("", "Xóa tất cả tài khoản thành công")
                
            } catch (e: Exception) {
                logError("❌ Lỗi khi xóa tất cả tài khoản", e)
                StorageResult.error("Lỗi khi xóa tất cả tài khoản: ${e.message}", e)
            }
        }
    }
    
    // ========== PRIVATE METHODS ==========
    
    /**
     * Tải tài khoản từ storage
     */
    private fun loadAccountsFromStorage() {
        try {
            val accountsJson = prefs.getString(KEY_ACCOUNTS, "[]")
            val jsonArray = JSONArray(accountsJson)
            
            accountsCache.clear()
            
            for (i in 0 until jsonArray.length()) {
                val accountJson = jsonArray.getJSONObject(i)
                val account = parseAccountFromJson(accountJson)
                accountsCache[account.id] = account
            }
            
            logInfo("📂 Đã tải ${accountsCache.size} tài khoản từ storage")
            
        } catch (e: Exception) {
            logError("❌ Lỗi khi tải tài khoản từ storage", e)
        }
    }
    
    /**
     * Lưu tài khoản vào storage
     */
    private fun saveAccountsToStorage() {
        try {
            val jsonArray = JSONArray()
            
            accountsCache.values.forEach { account ->
                val accountJson = convertAccountToJson(account)
                jsonArray.put(accountJson)
            }
            
            prefs.edit()
                .putString(KEY_ACCOUNTS, jsonArray.toString())
                .apply()
            
            logInfo("💾 Đã lưu ${accountsCache.size} tài khoản vào storage")
            
        } catch (e: Exception) {
            logError("❌ Lỗi khi lưu tài khoản vào storage", e)
        }
    }
    
    /**
     * Chuyển AccountData thành JSON
     */
    private fun convertAccountToJson(account: AccountData): JSONObject {
        return JSONObject().apply {
            put("id", account.id)
            put("platform", account.platform.name)
            put("email", account.email)
            put("password", account.password)
            put("twoFactorCode", account.twoFactorCode)
            put("userId", account.userId)
            put("displayName", account.displayName)
            put("isActive", account.isActive)
            put("lastLoginTime", account.lastLoginTime?.time ?: 0)
            put("createdAt", account.createdAt.time)
            put("updatedAt", account.updatedAt.time)
            
            val metadataJson = JSONObject()
            account.metadata.forEach { (key, value) ->
                metadataJson.put(key, value)
            }
            put("metadata", metadataJson)
        }
    }
    
    /**
     * Parse JSON thành AccountData
     */
    private fun parseAccountFromJson(json: JSONObject): AccountData {
        val metadataJson = json.optJSONObject("metadata")
        val metadata = mutableMapOf<String, String>()
        
        metadataJson?.let { meta ->
            meta.keys().forEach { key ->
                metadata[key] = meta.getString(key)
            }
        }
        
        return AccountData(
            id = json.getString("id"),
            platform = Platform.valueOf(json.getString("platform")),
            email = json.getString("email"),
            password = json.getString("password"),
            twoFactorCode = json.optString("twoFactorCode", ""),
            userId = json.optString("userId", ""),
            displayName = json.optString("displayName", ""),
            isActive = json.optBoolean("isActive", true),
            lastLoginTime = if (json.optLong("lastLoginTime", 0) > 0) Date(json.getLong("lastLoginTime")) else null,
            createdAt = Date(json.getLong("createdAt")),
            updatedAt = Date(json.getLong("updatedAt")),
            metadata = metadata
        )
    }
    
    /**
     * Tạo ID mới cho tài khoản
     */
    private fun generateAccountId(): String {
        val lastId = prefs.getInt(KEY_LAST_ACCOUNT_ID, 0)
        val newId = lastId + 1
        prefs.edit().putInt(KEY_LAST_ACCOUNT_ID, newId).apply()
        return "acc_${newId}_${System.currentTimeMillis()}"
    }
    
    // ========== LOGGING METHODS ==========
    
    private fun logInfo(message: String) {
        android.util.Log.d(TAG, message)
        logger?.log(message)
        WebSocketManager.sendLog(message)
    }
    
    private fun logError(message: String, exception: Exception?) {
        val fullMessage = if (exception != null) "$message: ${exception.message}" else message
        android.util.Log.e(TAG, fullMessage, exception)
        logger?.log(fullMessage)
        WebSocketManager.sendLog(fullMessage)
    }
}
