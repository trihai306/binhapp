package com.tencongty.autobottiktok

import android.accessibilityservice.AccessibilityServiceInfo
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.os.Bundle
import android.provider.Settings
import android.util.Log
import android.view.View
import android.view.accessibility.AccessibilityManager
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import com.google.android.material.button.MaterialButton
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.withContext
import kotlinx.coroutines.ensureActive
import kotlin.coroutines.coroutineContext
import androidx.activity.result.contract.ActivityResultContracts
import org.json.JSONArray
import org.json.JSONObject
import com.tencongty.autobottiktok.workflows.Tiktok.CheckAccountWorkflow

/**
 * MainActivity - Main screen for TikTok AutoBot application
 * 
 * Features:
 * - Device information display
 * - Permission status management
 * - Account and script management
 * - Script configuration and execution
 */
class MainActivity : AppCompatActivity() {
    companion object {
        private const val TAG = "MainActivity"
        private const val REQUEST_OVERLAY_PERMISSION = 1001
        private const val DELAY_UI_LOAD = 1000L
        private const val DELAY_PERMISSION_UPDATE = 500L
        private const val PERMISSION_CHECK_INTERVAL = 2000L
        
        // Script names
        private const val SCRIPT_1_NAME = "Script 1: Random Videos"
        private const val SCRIPT_2_NAME = "Script 2: Keyword Search"
        private const val SCRIPT_3_NAME = "Script 3: Live Streams"
    }

    // ========== UI Elements ==========
    private lateinit var phoneIdTextView: TextView
    private lateinit var accessibilityStatus: TextView
    private lateinit var overlayStatus: TextView
    private lateinit var statusTextView: TextView
    private lateinit var accessibilityIndicator: View
    private lateinit var overlayIndicator: View
    private lateinit var permissionStatusIndicator: View
    private lateinit var scriptStatus: TextView
    private lateinit var headerStatsText: TextView
    private lateinit var btnScript1Config: MaterialButton
    private lateinit var btnScript1Run: MaterialButton
    private lateinit var btnScript2Config: MaterialButton
    private lateinit var btnScript2Run: MaterialButton
    private lateinit var btnScript3Config: MaterialButton
    private lateinit var btnScript3Run: MaterialButton
    private lateinit var btnRunAllScripts: MaterialButton
    private lateinit var btnManageAccounts: MaterialButton
    private lateinit var btnCopyDeviceId: MaterialButton
    private lateinit var accessibilityButton: MaterialButton
    private lateinit var btnRandomScript: MaterialButton
    private lateinit var randomModeStatus: TextView
    
    // ========== Data Management ==========
    private lateinit var accountsSharedPreferences: SharedPreferences
    private val accounts = mutableListOf<Account>()

    // ========== State Management ==========
    private var isWorkflowRunning = false
    private val activeWorkflowJobs = mutableListOf<Job>()
    private var hasShownPermissionDialog = false
    
    // Random mode state
    private var isRandomModeRunning = false
    private var randomModeJob: Job? = null
    private var stopTime: Long? = null // Timestamp khi nào dừng (null = không set)
    private val handler = android.os.Handler(android.os.Looper.getMainLooper())
    private var stopTimeRunnable: Runnable? = null
    
    // Main workflow job để track job chính
    private var mainWorkflowJob: Job? = null

    // ========== Activity Result Launchers ==========
    private val scriptLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == RESULT_OK) {
            result.data?.let { handleScriptResult(it) }
        }
    }

    @SuppressLint("HardwareIds", "SetTextI18n")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        initializeViews()
        setupClickListeners()
        initializeData()
        
        // Check permissions on startup
        lifecycleScope.launch {
            delay(DELAY_UI_LOAD)
            checkPermissions()
        }
    }

    // ========== Initialization Methods ==========

    private fun initializeViews() {
        phoneIdTextView = findViewById(R.id.PhoneID)
        accessibilityStatus = findViewById(R.id.accessibilityStatus)
        overlayStatus = findViewById(R.id.overlayStatus)
        statusTextView = findViewById(R.id.statusTextView)
        scriptStatus = findViewById(R.id.scriptStatus)
        headerStatsText = findViewById(R.id.headerStatsText)
        accessibilityIndicator = findViewById(R.id.accessibilityIndicator)
        overlayIndicator = findViewById(R.id.overlayIndicator)
        permissionStatusIndicator = findViewById(R.id.permissionStatusIndicator)
        btnScript1Config = findViewById(R.id.btnScript1Config)
        btnScript1Run = findViewById(R.id.btnScript1Run)
        btnScript2Config = findViewById(R.id.btnScript2Config)
        btnScript2Run = findViewById(R.id.btnScript2Run)
        btnScript3Config = findViewById(R.id.btnScript3Config)
        btnScript3Run = findViewById(R.id.btnScript3Run)
        btnRunAllScripts = findViewById(R.id.btnRunAllScripts)
        btnManageAccounts = findViewById(R.id.btnManageAccounts)
        btnCopyDeviceId = findViewById(R.id.btnCopyDeviceId)
        accessibilityButton = findViewById(R.id.accessibilityButton)
        scriptStatus = findViewById(R.id.scriptStatus)
        btnRandomScript = findViewById(R.id.btnRandomScript)
        randomModeStatus = findViewById(R.id.randomModeStatus)
    }
        
    /**
     * Initialize data and load initial state
     */
    private fun initializeData() {
        accountsSharedPreferences = getSharedPreferences("TikTokAccounts", Context.MODE_PRIVATE)
        updateDeviceInfo()
        loadAccounts()
        updateScriptButtonsStatus()
        updateHeaderStats()
    }
    
    /**
     * Cập nhật stats trong header
     */
    private fun updateHeaderStats() {
        val accountCount = accounts.size
        headerStatsText.text = "👥 $accountCount accounts"
    }
    
    
    private fun loadAccounts() {
        val accountsJson = accountsSharedPreferences.getString("accounts", "[]")
        val jsonArray = JSONArray(accountsJson)
        
        accounts.clear()
        for (i in 0 until jsonArray.length()) {
            val jsonObject = jsonArray.getJSONObject(i)
            val account = Account(
                username = jsonObject.getString("username")
            )
            accounts.add(account)
        }
        
        updateHeaderStats()
    }

    private fun setupClickListeners() {
        // Script 1 button
        btnScript1Config.setOnClickListener {
            openScriptConfig(1)
        }

        // Script 2 button
        btnScript2Config.setOnClickListener {
            openScriptConfig(2)
        }

        // Script 3 button
        btnScript3Config.setOnClickListener {
            openScriptConfig(3)
        }
        
        // Run buttons
        btnScript1Run.setOnClickListener {
            runScriptFromConfig(1)
        }
        
        btnScript2Run.setOnClickListener {
            runScriptFromConfig(2)
        }
        
        btnScript3Run.setOnClickListener {
            runScriptFromConfig(3)
        }
        
        // Run all scripts button
        btnRunAllScripts.setOnClickListener {
            runAllScripts()
        }

        btnManageAccounts.setOnClickListener {
            openAccountManager()
        }

        // Button copy Device ID
        btnCopyDeviceId.setOnClickListener {
            copyDeviceIdToClipboard()
        }

        accessibilityButton.setOnClickListener {
            openAccessibilitySettings()
        }
        
        btnRandomScript.setOnClickListener {
            if (isRandomModeRunning) {
                stopRandomMode()
            } else {
                showRandomModeStartDialog()
            }
        }
    }
    
    /**
     * Mở màn hình cấu hình cho script
     */
    private fun openScriptConfig(scriptType: Int) {
        val scriptClass = when (scriptType) {
            1 -> Script1Activity::class.java
            2 -> Script2Activity::class.java
            3 -> Script3Activity::class.java
            else -> return
        }
        
        val intent = Intent(this, scriptClass)
        startActivity(intent)
    }
    
    /**
     * Chạy script với các tài khoản đã chọn trong config
     */
    private fun runScriptFromConfig(scriptType: Int) {
        // Kiểm tra accessibility service
        if (!isAccessibilityServiceEnabled()) {
            showToast("⚠ Vui lòng bật dịch vụ Accessibility trước", Toast.LENGTH_SHORT)
            openAccessibilitySettings()
            return
        }
        
        // Kiểm tra xem có workflow nào đang chạy không
        if (isWorkflowRunning) {
            showToast("⚠ Đang có kịch bản khác đang chạy. Vui lòng đợi.", Toast.LENGTH_SHORT)
            return
        }
        
        // Không cho phép chạy script thủ công khi đang chạy random mode
        if (isRandomModeRunning) {
            showToast("⚠ Đang chạy chế độ ngẫu nhiên. Vui lòng dừng chế độ ngẫu nhiên trước.", Toast.LENGTH_LONG)
            return
        }
        
        // Đọc config và selected accounts
        val configPrefs = getSharedPreferences("Script${scriptType}Config", Context.MODE_PRIVATE)
        val configJson = configPrefs.getString("config", null)
        
        if (configJson == null) {
            showToast("⚠ Chưa cấu hình Script $scriptType. Vui lòng cấu hình trước.", Toast.LENGTH_LONG)
            return
        }
        
        try {
            val config = JSONObject(configJson)
            val selectedAccountsArray = config.optJSONArray("selected_accounts")
            
            if (selectedAccountsArray == null || selectedAccountsArray.length() == 0) {
                showToast("⚠ Chưa chọn tài khoản nào trong cấu hình Script $scriptType. Vui lòng chọn tài khoản trong phần Config.", Toast.LENGTH_LONG)
                return
            }
            
            // Load accounts
            loadAccounts()
            
            // Lấy danh sách tài khoản đã chọn
            val selectedUsernames = mutableListOf<String>()
            for (i in 0 until selectedAccountsArray.length()) {
                selectedUsernames.add(selectedAccountsArray.getString(i))
            }
            
            // Tìm các Account object từ selectedUsernames
            val accountsToRun = accounts.filter { it.username in selectedUsernames }
            
            if (accountsToRun.isEmpty()) {
                showToast("⚠ Không tìm thấy tài khoản đã chọn. Vui lòng kiểm tra lại.", Toast.LENGTH_LONG)
                return
            }
            
            // Chạy script cho từng tài khoản - TUẦN TỰ (chạy xong từng tài khoản mới chạy tiếp)
            // Cancel job cũ nếu có
            mainWorkflowJob?.cancel()
            mainWorkflowJob = lifecycleScope.launch {
                try {
                    isWorkflowRunning = true
                    showScriptStatus(true)
                    
                    scriptStatus.text = "🚀 Bắt đầu chạy Script $scriptType cho ${accountsToRun.size} tài khoản..."
                    Log.d(TAG, "🚀 [SCRIPT $scriptType] Bắt đầu chạy cho ${accountsToRun.size} tài khoản: ${accountsToRun.joinToString(", ") { it.username }}")
                    
                    var successCount = 0
                    var failCount = 0
                    
                    for ((index, account) in accountsToRun.withIndex()) {
                        if (isDestroyed || isFinishing || !isWorkflowRunning) {
                            Log.w(TAG, "⚠️ [SCRIPT $scriptType] Dừng lại vì activity destroyed hoặc workflow stopped")
                            break
                        }
                        
                        // Cập nhật status trước khi chạy
                        withContext(Dispatchers.Main) {
                            scriptStatus.text = "📝 [${index + 1}/${accountsToRun.size}] Đang chạy Script $scriptType cho ${account.username}..."
                        }
                        
                        Log.d(TAG, "📝 [SCRIPT $scriptType] Bắt đầu chạy cho tài khoản: ${account.username} (${index + 1}/${accountsToRun.size})")
                        
                        try {
                            // Chạy script và ĐỢI cho đến khi hoàn thành
                            when (scriptType) {
                                1 -> {
                                    Log.d(TAG, "▶️ [SCRIPT $scriptType] Đang executeScript1 cho ${account.username}...")
                                    executeScript1(account)
                                    Log.d(TAG, "✅ [SCRIPT $scriptType] Hoàn thành executeScript1 cho ${account.username}")
                                }
                                2 -> {
                                    Log.d(TAG, "▶️ [SCRIPT $scriptType] Đang executeScript2 cho ${account.username}...")
                                    executeScript2(account)
                                    Log.d(TAG, "✅ [SCRIPT $scriptType] Hoàn thành executeScript2 cho ${account.username}")
                                }
                                3 -> {
                                    Log.d(TAG, "▶️ [SCRIPT $scriptType] Đang executeScript3 cho ${account.username}...")
                                    executeScript3(account)
                                    Log.d(TAG, "✅ [SCRIPT $scriptType] Hoàn thành executeScript3 cho ${account.username}")
                                }
                            }
                            
                            successCount++
                            Log.d(TAG, "✅ [SCRIPT $scriptType] Thành công cho ${account.username} (${successCount}/${accountsToRun.size})")
                            
                            // Cập nhật status sau khi hoàn thành
                            withContext(Dispatchers.Main) {
                                scriptStatus.text = "✅ [${index + 1}/${accountsToRun.size}] Hoàn thành Script $scriptType cho ${account.username}"
                            }
                            
                        } catch (e: Exception) {
                            failCount++
                            Log.e(TAG, "❌ [SCRIPT $scriptType] Lỗi chạy cho ${account.username}", e)
                            withContext(Dispatchers.Main) {
                                scriptStatus.text = "❌ [${index + 1}/${accountsToRun.size}] Lỗi ${account.username}: ${e.message?.take(50) ?: "Unknown error"}"
                                showToast("❌ Lỗi ${account.username}: ${e.message?.take(30)}", Toast.LENGTH_SHORT)
                            }
                        }
                        
                        // Delay giữa các tài khoản (chỉ delay nếu không phải tài khoản cuối cùng)
                        if (index < accountsToRun.size - 1) {
                            Log.d(TAG, "⏳ [SCRIPT $scriptType] Chờ 2 giây trước khi chuyển sang tài khoản tiếp theo...")
                            delay(2000L)
                        }
                    }
                    
                    // Hoàn thành
                    val resultMessage = if (failCount == 0) {
                        "✅ Hoàn thành Script $scriptType: ${successCount}/${accountsToRun.size} thành công"
                    } else {
                        "⚠️ Hoàn thành Script $scriptType: ${successCount} thành công, $failCount thất bại"
                    }
                    
                    if (!isDestroyed && !isFinishing) {
                        scriptStatus.text = resultMessage
                        showToast(resultMessage, Toast.LENGTH_SHORT)
                        Log.d(TAG, "🏁 [SCRIPT $scriptType] Kết thúc: $resultMessage")
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "❌ [SCRIPT $scriptType] Lỗi nghiêm trọng", e)
                    if (!isDestroyed && !isFinishing) {
                        scriptStatus.text = "❌ Lỗi: ${e.message ?: "Unknown error"}"
                        showToast("❌ Lỗi: ${e.message ?: "Unknown error"}", Toast.LENGTH_LONG)
                    }
                } catch (e: kotlinx.coroutines.CancellationException) {
                    Log.d(TAG, "🔚 [SCRIPT $scriptType] Đã bị cancel")
                    throw e // Re-throw cancellation để coroutine có thể cleanup đúng cách
                } finally {
                    isWorkflowRunning = false
                    if (!isDestroyed && !isFinishing) {
                        delay(3000L)
                        showScriptStatus(false)
                    }
                    mainWorkflowJob = null
                    Log.d(TAG, "🔚 [SCRIPT $scriptType] Cleanup hoàn tất")
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "❌ Lỗi đọc config Script $scriptType", e)
            showToast("❌ Lỗi đọc config: ${e.message}", Toast.LENGTH_LONG)
        }
    }
    
    /**
     * Chạy tất cả script cho tất cả tài khoản đã chọn trong config
     */
    private fun runAllScripts() {
        // Kiểm tra accessibility service
        if (!isAccessibilityServiceEnabled()) {
            showToast("⚠ Vui lòng bật dịch vụ Accessibility trước", Toast.LENGTH_SHORT)
            openAccessibilitySettings()
            return
        }
        
        // Kiểm tra xem có workflow nào đang chạy không
        if (isWorkflowRunning) {
            showToast("⚠ Đang có kịch bản khác đang chạy. Vui lòng đợi.", Toast.LENGTH_SHORT)
            return
        }
        
        // Không cho phép chạy script thủ công khi đang chạy random mode
        if (isRandomModeRunning) {
            showToast("⚠ Đang chạy chế độ ngẫu nhiên. Vui lòng dừng chế độ ngẫu nhiên trước.", Toast.LENGTH_LONG)
            return
        }
        
        // Load accounts
        loadAccounts()
        
        // Thu thập tất cả tài khoản đã chọn từ tất cả các script config
        val allAccountsToRun = mutableMapOf<Account, MutableSet<Int>>() // Account -> Set of script types
        
        for (scriptType in 1..3) {
            val configPrefs = getSharedPreferences("Script${scriptType}Config", Context.MODE_PRIVATE)
            val configJson = configPrefs.getString("config", null) ?: continue
            
            try {
                val config = JSONObject(configJson)
                val selectedAccountsArray = config.optJSONArray("selected_accounts") ?: continue
                
                if (selectedAccountsArray.length() == 0) continue
                
                // Lấy danh sách tài khoản đã chọn cho script này
                val selectedUsernames = mutableListOf<String>()
                for (i in 0 until selectedAccountsArray.length()) {
                    selectedUsernames.add(selectedAccountsArray.getString(i))
                }
                
                // Tìm các Account object và thêm vào map
                accounts.filter { it.username in selectedUsernames }.forEach { account ->
                    if (!allAccountsToRun.containsKey(account)) {
                        allAccountsToRun[account] = mutableSetOf()
                    }
                    allAccountsToRun[account]?.add(scriptType)
                }
            } catch (e: Exception) {
                Log.e(TAG, "❌ Lỗi đọc config Script $scriptType", e)
            }
        }
        
        if (allAccountsToRun.isEmpty()) {
            showToast("⚠ Không có tài khoản nào được chọn trong bất kỳ script nào. Vui lòng chọn tài khoản trong phần Config.", Toast.LENGTH_LONG)
            return
        }
        
        // Chạy tất cả script cho tất cả tài khoản
        // Logic: Mỗi tài khoản sẽ chạy xong TẤT CẢ config (1, 2, 3) nếu có, rồi mới chuyển sang tài khoản tiếp theo
        // Cancel job cũ nếu có
        mainWorkflowJob?.cancel()
        mainWorkflowJob = lifecycleScope.launch {
            try {
                isWorkflowRunning = true
                showScriptStatus(true)
                
                // Tính tổng số task: mỗi account sẽ chạy tất cả script có trong config của nó
                val totalTasks = allAccountsToRun.values.sumOf { it.size }
                var currentTask = 0
                
                scriptStatus.text = "🚀 Bắt đầu chạy tất cả script cho ${allAccountsToRun.size} tài khoản (tổng ${totalTasks} task)..."
                
                // Với mỗi tài khoản, chạy TẤT CẢ config theo thứ tự 1, 2, 3 - TUẦN TỰ
                // Logic: Chạy xong TẤT CẢ script của tài khoản này, rồi mới chuyển sang tài khoản tiếp theo
                for ((accountIndex, accountEntry) in allAccountsToRun.entries.withIndex()) {
                    val (account, scriptTypes) = accountEntry
                    
                    if (isDestroyed || isFinishing || !isWorkflowRunning) {
                        Log.w(TAG, "⚠️ [ALL SCRIPTS] Dừng lại vì activity destroyed hoặc workflow stopped")
                        break
                    }
                    
                    Log.d(TAG, "👤 [ALL SCRIPTS] Bắt đầu xử lý tài khoản: ${account.username} (${accountIndex + 1}/${allAccountsToRun.size})")
                    withContext(Dispatchers.Main) {
                        scriptStatus.text = "👤 [${accountIndex + 1}/${allAccountsToRun.size}] Đang xử lý ${account.username}..."
                    }
                    
                    // Chạy TẤT CẢ script cho account này theo thứ tự 1, 2, 3
                    // Chỉ chạy các script có trong config của account này
                    for (scriptType in 1..3) {
                        if (!scriptTypes.contains(scriptType)) {
                            Log.d(TAG, "⏭️ [ALL SCRIPTS] Bỏ qua Script $scriptType cho ${account.username} (không có trong config)")
                            continue // Bỏ qua script không có trong config của account này
                        }
                        
                        if (isDestroyed || isFinishing || !isWorkflowRunning) {
                            Log.w(TAG, "⚠️ [ALL SCRIPTS] Dừng lại trong khi chạy Script $scriptType cho ${account.username}")
                            break
                        }
                        
                        currentTask++
                        Log.d(TAG, "▶️ [ALL SCRIPTS] [${currentTask}/${totalTasks}] Bắt đầu Script $scriptType cho ${account.username}...")
                        
                        withContext(Dispatchers.Main) {
                            scriptStatus.text = "📝 [${currentTask}/${totalTasks}] ${account.username} - Script $scriptType (${accountIndex + 1}/${allAccountsToRun.size} account)..."
                        }
                        
                        try {
                            // Chạy script và ĐỢI cho đến khi hoàn thành
                            when (scriptType) {
                                1 -> {
                                    Log.d(TAG, "▶️ [ALL SCRIPTS] Đang executeScript1 cho ${account.username}...")
                                    executeScript1(account)
                                    Log.d(TAG, "✅ [ALL SCRIPTS] Hoàn thành executeScript1 cho ${account.username}")
                                }
                                2 -> {
                                    Log.d(TAG, "▶️ [ALL SCRIPTS] Đang executeScript2 cho ${account.username}...")
                                    executeScript2(account)
                                    Log.d(TAG, "✅ [ALL SCRIPTS] Hoàn thành executeScript2 cho ${account.username}")
                                }
                                3 -> {
                                    Log.d(TAG, "▶️ [ALL SCRIPTS] Đang executeScript3 cho ${account.username}...")
                                    executeScript3(account)
                                    Log.d(TAG, "✅ [ALL SCRIPTS] Hoàn thành executeScript3 cho ${account.username}")
                                }
                            }
                            
                            Log.d(TAG, "✅ [ALL SCRIPTS] Thành công Script $scriptType cho ${account.username} (${currentTask}/${totalTasks})")
                            
                            withContext(Dispatchers.Main) {
                                scriptStatus.text = "✅ [${currentTask}/${totalTasks}] Hoàn thành ${account.username} - Script $scriptType"
                            }
                            
                        } catch (e: Exception) {
                            Log.e(TAG, "❌ [ALL SCRIPTS] Lỗi Script $scriptType cho ${account.username}", e)
                            withContext(Dispatchers.Main) {
                                scriptStatus.text = "❌ [${currentTask}/${totalTasks}] Lỗi ${account.username} - Script $scriptType: ${e.message?.take(50) ?: "Unknown error"}"
                                showToast("❌ Lỗi ${account.username} - Script $scriptType: ${e.message?.take(30)}", Toast.LENGTH_SHORT)
                            }
                        }
                        
                        // Delay giữa các script (chỉ delay nếu không phải script cuối của account cuối)
                        if (scriptType < 3 || accountIndex < allAccountsToRun.size - 1) {
                            Log.d(TAG, "⏳ [ALL SCRIPTS] Chờ 2 giây trước khi chuyển script tiếp theo...")
                            delay(2000L)
                        }
                    }
                    
                    // Hoàn thành tất cả script cho account này
                    Log.d(TAG, "✅ [ALL SCRIPTS] Hoàn thành TẤT CẢ script cho ${account.username} (${accountIndex + 1}/${allAccountsToRun.size})")
                    withContext(Dispatchers.Main) {
                        scriptStatus.text = "✅ [${accountIndex + 1}/${allAccountsToRun.size}] Hoàn thành tất cả script cho ${account.username}"
                    }
                    
                    // Delay giữa các tài khoản (chỉ delay nếu không phải account cuối)
                    if (accountIndex < allAccountsToRun.size - 1) {
                        Log.d(TAG, "⏳ [ALL SCRIPTS] Chờ 3 giây trước khi chuyển sang tài khoản tiếp theo...")
                        delay(3000L)
                    }
                }
                
                Log.d(TAG, "🏁 [ALL SCRIPTS] Hoàn thành tất cả script cho ${allAccountsToRun.size} tài khoản")
                
                if (!isDestroyed && !isFinishing) {
                    scriptStatus.text = "✅ Hoàn thành tất cả script cho ${allAccountsToRun.size} tài khoản (${totalTasks} task)"
                    showToast("✅ Hoàn thành tất cả script!", Toast.LENGTH_SHORT)
                }
            } catch (e: Exception) {
                Log.e(TAG, "❌ Lỗi nghiêm trọng khi chạy tất cả script", e)
                if (!isDestroyed && !isFinishing) {
                    scriptStatus.text = "❌ Lỗi: ${e.message ?: "Unknown error"}"
                    showToast("❌ Lỗi: ${e.message ?: "Unknown error"}", Toast.LENGTH_LONG)
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                Log.d(TAG, "🔚 [ALL SCRIPTS] Đã bị cancel")
                throw e // Re-throw cancellation để coroutine có thể cleanup đúng cách
            } finally {
                isWorkflowRunning = false
                if (!isDestroyed && !isFinishing) {
                    delay(3000L)
                    showScriptStatus(false)
                }
                mainWorkflowJob = null
            }
        }
    }
    
    /**
     * Update script button statuses based on configuration state
     * Note: Chỉ update visual indicators, không thay đổi button text vì giờ có 2 buttons riêng
     */
    private fun updateScriptButtonsStatus() {
        // Check config status cho mỗi script
        val script1Configured = getSharedPreferences("Script1Config", Context.MODE_PRIVATE)
            .getString("config", null) != null
        val script2Configured = getSharedPreferences("Script2Config", Context.MODE_PRIVATE)
            .getString("config", null) != null
        val script3Configured = getSharedPreferences("Script3Config", Context.MODE_PRIVATE)
            .getString("config", null) != null
        
        // Update Run buttons - có thể thêm visual indicator nếu muốn
        // Hiện tại Run button luôn enabled, chỉ disable khi đang chạy (được handle trong startScript)
        
        // Có thể thêm badges hoặc indicators trên cards để hiển thị trạng thái "Configured"
        // Hoặc thay đổi màu card khi configured
    }

    private fun openAccountManager() {
        val intent = Intent(this, AccountManagerActivity::class.java)
        startActivity(intent)
    }

    // ========== UI Update Methods ==========

    private fun updateDeviceInfo() {
        val deviceId = Settings.Secure.getString(contentResolver, Settings.Secure.ANDROID_ID)
        phoneIdTextView.text = "Device ID: $deviceId"
        phoneIdTextView.textSize = 14f
    }
    
    /**
     * Copy Device ID to clipboard
     */
    private fun copyDeviceIdToClipboard() {
        val deviceId = Settings.Secure.getString(contentResolver, Settings.Secure.ANDROID_ID)
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
        val clip = android.content.ClipData.newPlainText("Device ID", deviceId)
        clipboard.setPrimaryClip(clip)
        
        showToast("✅ Đã copy Device ID vào clipboard", Toast.LENGTH_SHORT)
        
        // Animate button
        btnCopyDeviceId.animate()
            .scaleX(0.9f)
            .scaleY(0.9f)
            .setDuration(100)
            .withEndAction {
                btnCopyDeviceId.animate()
                    .scaleX(1f)
                    .scaleY(1f)
                    .setDuration(100)
                    .start()
            }
            .start()
    }

    // ========== Permission Management ==========

    private suspend fun checkPermissions() {
        withContext(Dispatchers.Main) {
            val accessibilityEnabled = isAccessibilityServiceEnabled()
            val overlayEnabled = Settings.canDrawOverlays(this@MainActivity)
            
            updatePermissionStatus(accessibilityStatus, accessibilityEnabled, "Accessibility")
            updatePermissionStatus(overlayStatus, overlayEnabled, "Overlay")
            
            val allPermissionsGranted = accessibilityEnabled && overlayEnabled
            updatePermissionStatusText(allPermissionsGranted)
            updatePermissionIndicator(allPermissionsGranted)
            
            // Show permission dialog only once on startup if not all granted
            if (!allPermissionsGranted && !hasShownPermissionDialog) {
                hasShownPermissionDialog = true
                showPermissionRequestDialog(accessibilityEnabled, overlayEnabled)
            }
        }
    }
    
    /**
     * Update individual permission status UI
     */
    private fun updatePermissionStatus(
        statusView: TextView,
        isEnabled: Boolean,
        permissionName: String
    ) {
        statusView.text = if (isEnabled) "Enabled" else "Disabled"
        statusView.setTextColor(
            if (isEnabled) {
                getColor(android.R.color.holo_green_dark)
            } else {
                getColor(android.R.color.holo_red_dark)
            }
        )
        
        // Update indicator color
        val indicator = when (permissionName) {
            "Accessibility" -> accessibilityIndicator
            "Overlay" -> overlayIndicator
            else -> null
        }
        
        indicator?.let { view ->
            val color = if (isEnabled) {
                android.graphics.Color.parseColor("#10B981") // Green
            } else {
                android.graphics.Color.parseColor("#EF4444") // Red
            }
            (view.background as? android.graphics.drawable.GradientDrawable)?.setColor(color)
            
            // Pulse animation
            view.animate()
                .scaleX(1.3f)
                .scaleY(1.3f)
                .setDuration(200)
                .withEndAction {
                    view.animate()
                        .scaleX(1f)
                        .scaleY(1f)
                        .setDuration(200)
                        .start()
                }
                .start()
        }
        
        // Animate status change
        statusView.animate()
            .scaleX(1.1f)
            .scaleY(1.1f)
            .setDuration(200)
            .withEndAction {
                statusView.animate()
                    .scaleX(1f)
                    .scaleY(1f)
                    .setDuration(200)
                    .start()
            }
            .start()
    }
    
    /**
     * Update overall permission indicator
     */
    private fun updatePermissionIndicator(allGranted: Boolean) {
        val color = if (allGranted) {
            android.graphics.Color.parseColor("#10B981")
        } else {
            android.graphics.Color.parseColor("#F59E0B")
        }
        (permissionStatusIndicator.background as? android.graphics.drawable.GradientDrawable)?.setColor(color)
    }
    
    /**
     * Update overall permission status text
     */
    private fun updatePermissionStatusText(allGranted: Boolean) {
        statusTextView.text = if (allGranted) {
            "✓ Tất cả quyền đã được cấp. Sẵn sàng chạy kịch bản."
        } else {
            "⚠ Vui lòng cấp quyền để sử dụng các tính năng."
        }
        
        statusTextView.setTextColor(
            if (allGranted) {
                getColor(android.R.color.holo_green_dark)
            } else {
                getColor(android.R.color.holo_orange_dark)
            }
        )
    }
    
    /**
     * Show permission request dialog with better UX
     */
    private fun showPermissionRequestDialog(
        accessibilityEnabled: Boolean,
        overlayEnabled: Boolean
    ) {
        val missingPermissions = mutableListOf<String>()
        if (!accessibilityEnabled) missingPermissions.add("✓ Accessibility Service")
        if (!overlayEnabled) missingPermissions.add("✓ Overlay Permission")
        
        val message = buildString {
            append("Ứng dụng cần các quyền sau để hoạt động:\n\n")
            append(missingPermissions.joinToString("\n"))
            append("\n\nVui lòng cấp quyền để sử dụng các tính năng tự động.")
        }
        
        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle("🔐 Yêu cầu quyền truy cập")
            .setMessage(message)
            .setCancelable(false)
            .apply {
        if (!accessibilityEnabled) {
                    setPositiveButton("Bật Accessibility") { dialog, _ ->
                openAccessibilitySettings()
                dialog.dismiss()
            }
        }
        
        if (!overlayEnabled) {
                    val buttonText = if (!accessibilityEnabled) "Bật Overlay" else "Bật Overlay"
                    setNeutralButton(buttonText) { dialog, _ ->
                requestOverlayPermission()
                dialog.dismiss()
            }
        }
        
                setNegativeButton("Để sau") { dialog, _ ->
            dialog.dismiss()
        }
            }
            .show()
    }
    
    /**
     * Request overlay permission with better UX
     */
    private fun requestOverlayPermission() {
        if (!Settings.canDrawOverlays(this)) {
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                android.net.Uri.parse("package:$packageName")
            )
            startActivityForResult(intent, REQUEST_OVERLAY_PERMISSION)
            showToast("📱 Vui lòng bật quyền Overlay trong cài đặt", Toast.LENGTH_LONG)
        }
    }

    private fun isAccessibilityServiceEnabled(): Boolean {
        val accessibilityManager = getSystemService(Context.ACCESSIBILITY_SERVICE) as AccessibilityManager
        val enabledServices = accessibilityManager.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
        
        for (service in enabledServices) {
            if (service.resolveInfo.serviceInfo.packageName == packageName) {
                return true
            }
        }
        return false
    }

    /**
     * Open accessibility settings with user-friendly message
     */
    private fun openAccessibilitySettings() {
        val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
        startActivity(intent)
        showToast("📱 Vui lòng bật dịch vụ TikTok AutoBot trong cài đặt", Toast.LENGTH_LONG)
    }

    // ========== Script Management ==========
    
    /**
     * Animate button click for better feedback
     */
    private fun animateButtonClick(button: MaterialButton) {
        button.animate()
            .scaleX(0.95f)
            .scaleY(0.95f)
            .setDuration(100)
            .withEndAction {
                button.animate()
                    .scaleX(1f)
                    .scaleY(1f)
                    .setDuration(100)
                    .start()
            }
            .start()
    }
    
    /**
     * Show toast with consistent styling
     */
    private fun showToast(message: String, duration: Int = Toast.LENGTH_SHORT) {
        Toast.makeText(this, message, duration).show()
    }

    private fun handleScriptResult(data: Intent) {
        val scriptType = data.getIntExtra("script_type", 0)
        
        when (scriptType) {
            1 -> handleScript1Result(data)
            2 -> handleScript2Result(data)
            3 -> handleScript3Result(data)
        }
    }

    private fun handleScript1Result(data: Intent) {
        val scrollCount = data.getIntExtra("scroll_count", 10)
        val likeProbability = data.getFloatExtra("like_probability", 0.2f)
        val commentProbability = data.getFloatExtra("comment_probability", 0.1f)
        val saveProbability = data.getFloatExtra("save_probability", 0.15f)

        scriptStatus.text = "Running Script 1: Lướt tường + tương tác"
        isWorkflowRunning = true

        lifecycleScope.launch {
            try {
                Log.d(TAG, "Starting Script 1: Feed scrolling with interactions")
                Log.d(TAG, "Scroll count: $scrollCount, Like: ${likeProbability * 100}%, Comment: ${commentProbability * 100}%, Save: ${saveProbability * 100}%")
                Toast.makeText(this@MainActivity, "Starting Script 1: Feed scrolling", Toast.LENGTH_SHORT).show()
                
                // Simulate workflow execution
                delay(5000L) // Simulate 5 seconds of work
                
            } catch (e: kotlinx.coroutines.CancellationException) {
                Log.d(TAG, "Script 1 cancelled")
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Error running script 1", e)
                if (!isDestroyed && !isFinishing) {
                    Toast.makeText(this@MainActivity, "Error running script 1: ${e.message}", Toast.LENGTH_SHORT).show()
                }
            } finally {
                isWorkflowRunning = false
                if (!isDestroyed && !isFinishing) {
                    scriptStatus.text = "Script 1 completed"
                    Toast.makeText(this@MainActivity, "Script 1 completed", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun handleScript2Result(data: Intent) {
        val keyword = data.getStringExtra("keyword") ?: "funny"
        val maxUsers = data.getIntExtra("max_users", 5)
        val likeProbability = data.getFloatExtra("like_probability", 0.25f)
        val commentProbability = data.getFloatExtra("comment_probability", 0.15f)
        val saveProbability = data.getFloatExtra("save_probability", 0.2f)

        scriptStatus.text = "Running Script 2: Xem từ khóa + tương tác"
        isWorkflowRunning = true

        lifecycleScope.launch {
            try {
                Log.d(TAG, "Starting Script 2: Keyword search with interactions")
                Log.d(TAG, "Keyword: $keyword, Max users: $maxUsers, Like: ${likeProbability * 100}%, Comment: ${commentProbability * 100}%, Save: ${saveProbability * 100}%")
                Toast.makeText(this@MainActivity, "Starting Script 2: Searching '$keyword'", Toast.LENGTH_SHORT).show()
                
                // Simulate workflow execution
                delay(8000L) // Simulate 8 seconds of work
                
            } catch (e: kotlinx.coroutines.CancellationException) {
                Log.d(TAG, "Script 2 cancelled")
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Error running script 2", e)
                if (!isDestroyed && !isFinishing) {
                    Toast.makeText(this@MainActivity, "Error running script 2: ${e.message}", Toast.LENGTH_SHORT).show()
                }
            } finally {
                isWorkflowRunning = false
                if (!isDestroyed && !isFinishing) {
                    scriptStatus.text = "Script 2 completed"
                    Toast.makeText(this@MainActivity, "Script 2 completed", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun handleScript3Result(data: Intent) {
        val maxLiveStreams = data.getIntExtra("max_live_streams", 3)
        val watchDuration = data.getIntExtra("watch_duration", 60)
        val likeProbability = data.getFloatExtra("like_probability", 0.3f)
        val commentProbability = data.getFloatExtra("comment_probability", 0.2f)

        scriptStatus.text = "Running Script 3: Xem livestream + tương tác"
        isWorkflowRunning = true

            lifecycleScope.launch {
                try {
                Log.d(TAG, "Starting Script 3: Live stream watching with interactions")
                Log.d(TAG, "Max streams: $maxLiveStreams, Watch duration: ${watchDuration}s, Like: ${likeProbability * 100}%, Comment: ${commentProbability * 100}%")
                Toast.makeText(this@MainActivity, "Starting Script 3: Live stream watching", Toast.LENGTH_SHORT).show()
                
                // Simulate workflow execution
                delay(10000L) // Simulate 10 seconds of work
                
            } catch (e: kotlinx.coroutines.CancellationException) {
                Log.d(TAG, "Script 3 cancelled")
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Error running script 3", e)
                if (!isDestroyed && !isFinishing) {
                    Toast.makeText(this@MainActivity, "Error running script 3: ${e.message}", Toast.LENGTH_SHORT).show()
                }
            } finally {
                isWorkflowRunning = false
                if (!isDestroyed && !isFinishing) {
                    scriptStatus.text = "Script 3 completed"
                    Toast.makeText(this@MainActivity, "Script 3 completed", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    /**
     * Chạy kịch bản ngay lập tức (immediate execution) khi user ấn button "Chạy"
     */
    
    /**
     * Show/hide script status with animation
     */
    private fun showScriptStatus(show: Boolean) {
        if (show) {
            scriptStatus.isVisible = true
            scriptStatus.alpha = 0f
            scriptStatus.animate()
                .alpha(1f)
                .setDuration(300)
                .start()
        } else {
            scriptStatus.animate()
                .alpha(0f)
                .setDuration(300)
                .withEndAction {
                    scriptStatus.isVisible = false
                }
                .start()
        }
    }
    
    /**
     * Check account trước khi chạy script
     * @return true nếu check thành công, false nếu thất bại
     */
    private suspend fun checkAccountBeforeScript(username: String): Boolean {
        // Kiểm tra cancellation trước khi bắt đầu
        coroutineContext.ensureActive()
        
        return withContext(Dispatchers.IO) {
            try {
                // Kiểm tra cancellation trong IO context
                coroutineContext.ensureActive()
                val service = com.tencongty.autobottiktok.manager.ServiceManager.getAccessibilityService()
                if (service == null) {
                    withContext(Dispatchers.Main) {
                        Toast.makeText(this@MainActivity, "Không thể truy cập Accessibility Service", Toast.LENGTH_SHORT).show()
                    }
                    return@withContext false
                }
                
                val tikTokService = com.tencongty.autobottiktok.service.TikTokBaseService(service)
                
                // Bước 1: Đóng và mở lại TikTok
                withContext(Dispatchers.Main) {
                    scriptStatus.text = "Đang khởi động TikTok để check account..."
                }
                
                if (!tikTokService.startTikTokApp(forceRestart = true)) {
                    withContext(Dispatchers.Main) {
                        Toast.makeText(this@MainActivity, "Không thể khởi động TikTok", Toast.LENGTH_SHORT).show()
                    }
                    return@withContext false
                }
                
                delay(3000L) // Đợi TikTok khởi động
                
                // Bước 2: Chạy CheckAccountWorkflow
                withContext(Dispatchers.Main) {
                    scriptStatus.text = "Đang check account: $username..."
                }
                
                val checkWorkflow = CheckAccountWorkflow(service, username)
                val result = checkWorkflow.run()
                
                Log.d(TAG, "Check account result: status=${result.status}, error=${result.errorMessage}")
                
                // Kiểm tra nếu check account thành công (status không chứa "Failed")
                val isSuccess = !result.status.contains("Failed", ignoreCase = true) && 
                                result.errorMessage == null &&
                                result.status.contains("Checked successfully", ignoreCase = true)
                
                if (!isSuccess) {
                    // Kiểm tra cụ thể nếu không tìm thấy tài khoản (không click được username button)
                    val isAccountNotFound = result.status.contains("Failed to click username button", ignoreCase = true) ||
                                           result.errorMessage?.contains("không thể click vào Button có name", ignoreCase = true) == true ||
                                           result.errorMessage?.contains("username", ignoreCase = true) == true
                    
                    if (isAccountNotFound) {
                        // Dừng script và báo chưa có tài khoản
                        withContext(Dispatchers.Main) {
                            val errorMsg = "⚠ Chưa có tài khoản '$username' trong TikTok. Vui lòng thêm tài khoản trước."
                            Toast.makeText(this@MainActivity, errorMsg, Toast.LENGTH_LONG).show()
                            scriptStatus.text = "❌ Không tìm thấy tài khoản '$username'"
                            Log.e(TAG, "❌ Check account failed: Tài khoản '$username' không tồn tại hoặc không thể chuyển đổi")
                        }
                        return@withContext false
                    } else {
                        // Các lỗi khác
                        withContext(Dispatchers.Main) {
                            val errorMsg = "❌ Lỗi check account: ${result.errorMessage ?: result.status}"
                            Toast.makeText(this@MainActivity, errorMsg, Toast.LENGTH_LONG).show()
                            scriptStatus.text = "❌ Lỗi check account: ${result.errorMessage ?: result.status}"
                            Log.e(TAG, "❌ Check account failed: status=${result.status}, error=${result.errorMessage}")
                        }
                        return@withContext false
                    }
                }
                
                // Bước 3: Đóng và mở lại TikTok (để reset về trạng thái sạch)
                withContext(Dispatchers.Main) {
                    scriptStatus.text = "Đang khởi động lại TikTok..."
                }
                
                if (!tikTokService.startTikTokApp(forceRestart = true)) {
                    withContext(Dispatchers.Main) {
                        Toast.makeText(this@MainActivity, "Không thể khởi động lại TikTok", Toast.LENGTH_SHORT).show()
                    }
                    return@withContext false
                }
                
                withContext(Dispatchers.Main) {
                    Toast.makeText(this@MainActivity, "✅ Check account thành công: ${result.status}", Toast.LENGTH_SHORT).show()
                }
                
                return@withContext true
                
            } catch (e: Exception) {
                Log.e(TAG, "Error checking account", e)
                withContext(Dispatchers.Main) {
                    Toast.makeText(this@MainActivity, "Lỗi check account: ${e.message}", Toast.LENGTH_SHORT).show()
                }
                return@withContext false
            }
        }
    }
    
    private suspend fun executeScript1(account: Account) {
        // Kiểm tra cancellation trước khi bắt đầu
        coroutineContext.ensureActive()
        
        try {
            // Đọc config trên Main thread (nhanh)
            val configPrefs = getSharedPreferences("Script1Config", Context.MODE_PRIVATE)
            val configJson = configPrefs.getString("config", null)
            
            if (configJson == null) {
                withContext(Dispatchers.Main) {
                    if (!isDestroyed && !isFinishing) {
                        Toast.makeText(this@MainActivity, "Chưa cấu hình Script 1", Toast.LENGTH_SHORT).show()
                    }
                }
                return
            }
            
            // ===== CHECK ACCOUNT TRƯỚC KHI CHẠY SCRIPT =====
            Log.d(TAG, "🔍 Bắt đầu check account cho ${account.username}")
            val checkSuccess = try {
                checkAccountBeforeScript(account.username)
            } catch (e: Exception) {
                Log.e(TAG, "Error in checkAccountBeforeScript", e)
                withContext(Dispatchers.Main) {
                    if (!isDestroyed && !isFinishing) {
                        Toast.makeText(this@MainActivity, "Lỗi check account: ${e.message}", Toast.LENGTH_SHORT).show()
                        scriptStatus.text = "Lỗi check account"
                    }
                }
                return
            }
            
            if (!checkSuccess) {
                withContext(Dispatchers.Main) {
                    if (!isDestroyed && !isFinishing) {
                        Toast.makeText(this@MainActivity, "❌ Check account thất bại, dừng script", Toast.LENGTH_SHORT).show()
                        scriptStatus.text = "Check account thất bại"
                    }
                }
                return
            }
            Log.d(TAG, "✅ Check account thành công, tiếp tục script")
            
            // Parse config
            val config = JSONObject(configJson)
            val limitMode = config.optString("limit_mode", "video")
            val scrollCount = config.optString("scroll_count", "10").toIntOrNull() ?: 10
            val totalTime = config.optString("total_time", "5").toIntOrNull() ?: 5
            val minWatchTime = config.optString("min_watch_time", "5").toIntOrNull() ?: 5
            val maxWatchTime = config.optString("max_watch_time", "15").toIntOrNull() ?: 15
            val commentContentStr = config.optString("comment_content", "Nice!\nLove this!\nAmazing!\nGreat!")
            val commentList = commentContentStr.split("\n").filter { it.isNotBlank() }
            
            // ✅ ĐỌC ĐÚNG GIÁ TRỊ TỪ CONFIG ĐÃ LƯU (không dùng giá trị mặc định)
            // Nếu config không có key này, sẽ trả về 0, nhưng nên có vì Script1Activity đã lưu
            val likeProbability = if (config.has("like_probability")) {
                config.getInt("like_probability")
            } else {
                Log.w(TAG, "⚠️ Config không có 'like_probability', dùng giá trị mặc định 20")
                20
            }
            val commentProbability = if (config.has("comment_probability")) {
                config.getInt("comment_probability")
            } else {
                Log.w(TAG, "⚠️ Config không có 'comment_probability', dùng giá trị mặc định 10")
                10
            }
            val saveProbability = if (config.has("save_probability")) {
                config.getInt("save_probability")
            } else {
                Log.w(TAG, "⚠️ Config không có 'save_probability', dùng giá trị mặc định 15")
                15
            }
            
            Log.d(TAG, "Running Script 1 for ${account.username}")
            Log.d(TAG, "📋 Config đọc từ SharedPreferences: limitMode=$limitMode, scroll/time=$scrollCount/$totalTime, watch=$minWatchTime-$maxWatchTime")
            Log.d(TAG, "📋 Probabilities từ config (Int 0-100): like=$likeProbability%, comment=$commentProbability%, save=$saveProbability%")
            Log.d(TAG, "📋 Raw config JSON: $configJson")
            
            // ✅ Tính toán Float values trước để log
            val likeProbabilityFloat = likeProbability / 100f
            val commentProbabilityFloat = commentProbability / 100f
            val saveProbabilityFloat = saveProbability / 100f
            
            Log.d(TAG, "📋 Probabilities sau khi convert sang Float (0.0-1.0): like=$likeProbabilityFloat, comment=$commentProbabilityFloat, save=$saveProbabilityFloat")
            Log.d(TAG, "📋 Probabilities check >= 0.99f (100%): like=${likeProbabilityFloat >= 0.99f}, comment=${commentProbabilityFloat >= 0.99f}, save=${saveProbabilityFloat >= 0.99f}")
            
            withContext(Dispatchers.Main) {
                if (!isDestroyed && !isFinishing) {
                    Toast.makeText(this@MainActivity, "Script 1: Bắt đầu cho ${account.username}", Toast.LENGTH_SHORT).show()
                    scriptStatus.text = "Đang chuẩn bị..."
                }
            }
        
            // Chạy logic nặng trên background thread
            withContext(Dispatchers.IO) {
                try {
                    // TikTok đã được mở lại sau khi check account, không cần restart lại
                    val service = com.tencongty.autobottiktok.manager.ServiceManager.getAccessibilityService()
                    if (service == null) {
                        withContext(Dispatchers.Main) {
                            if (!isDestroyed && !isFinishing) {
                                Toast.makeText(this@MainActivity, "Không thể truy cập Accessibility Service", Toast.LENGTH_SHORT).show()
                            }
                        }
                        return@withContext
                    }
                    
                    // Tạo config cho workflow
                    val targetVideoCount = if (limitMode == "video") scrollCount else (totalTime * 60 / maxWatchTime)
                    val workflowConfig = com.tencongty.autobottiktok.workflows.Tiktok.VideoInteractionConfig(
                        name = "Random Video - ${account.username}",
                        suggestionType = "suggest",
                        limitMode = limitMode,
                        minVideoIndex = targetVideoCount, // Set min = max để chạy đúng số lượng
                        maxVideoIndex = targetVideoCount,
                        minWatchTime = minWatchTime,
                        maxWatchTime = maxWatchTime,
                        likeEnabled = likeProbability > 0,
                        likeProbability = likeProbabilityFloat,
                        likeDelayMin = 1,
                        likeDelayMax = 3,
                        favoriteEnabled = saveProbability > 0,
                        favoriteProbability = saveProbabilityFloat,
                        favoriteDelayMin = 1,
                        favoriteDelayMax = 3,
                        commentEnabled = commentProbability > 0,
                        commentProbability = commentProbabilityFloat,
                        commentDelayMin = 3,
                        commentDelayMax = 7,
                        commentContent = commentList
                    )
                    
                    Log.d(TAG, "✅ WorkflowConfig created: likeProbability=${workflowConfig.likeProbability}, commentProbability=${workflowConfig.commentProbability}, favoriteProbability=${workflowConfig.favoriteProbability}")
                    
                    // Chạy workflow
                    withContext(Dispatchers.Main) {
                        if (!isDestroyed && !isFinishing) {
                            scriptStatus.text = "Đang chạy workflow cho ${account.username}..."
                        }
                    }
                    
                    val workflowRunner = com.tencongty.autobottiktok.workflows.Tiktok.WorkflowRunner(this@MainActivity)
                    
                    // Wrap workflow execution trong try-catch riêng
                    // Lưu ý: runRandomVideoInteractionWorkflow là suspend function, sẽ ĐỢI đến khi hoàn thành
                    Log.d(TAG, "▶️ [SCRIPT 1] Bắt đầu chạy workflow cho ${account.username}...")
                    try {
                        workflowRunner.runRandomVideoInteractionWorkflow(workflowConfig)
                        Log.d(TAG, "✅ [SCRIPT 1] Workflow hoàn thành cho ${account.username}")
                    } catch (e: Exception) {
                        Log.e(TAG, "❌ [SCRIPT 1] Error trong workflow execution cho ${account.username}", e)
                        e.printStackTrace()
                        throw e // Re-throw để catch bên ngoài xử lý
                    }
                    
                    // Delay nhỏ để đảm bảo cleanup hoàn tất
                    delay(500L)
                    
                    withContext(Dispatchers.Main) {
                        if (!isDestroyed && !isFinishing) {
                            Toast.makeText(this@MainActivity, "Hoàn thành Script 1 cho ${account.username}", Toast.LENGTH_SHORT).show()
                            Log.d(TAG, "✅ [SCRIPT 1] Đã hiển thị toast hoàn thành cho ${account.username}")
                        }
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Error running Script 1", e)
                    e.printStackTrace()
                    withContext(Dispatchers.Main) {
                        if (!isDestroyed && !isFinishing) {
                            Toast.makeText(this@MainActivity, "Lỗi Script 1: ${e.message ?: "Unknown error"}", Toast.LENGTH_LONG).show()
                            scriptStatus.text = "Lỗi Script 1: ${e.message ?: "Unknown error"}"
                        }
                    }
                    throw e // Re-throw để runScriptsForAccount có thể catch
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Critical error in executeScript1", e)
            e.printStackTrace()
            withContext(Dispatchers.Main) {
                if (!isDestroyed && !isFinishing) {
                    Toast.makeText(this@MainActivity, "Lỗi nghiêm trọng Script 1: ${e.message ?: "Unknown error"}", Toast.LENGTH_LONG).show()
                }
            }
            throw e // Re-throw để runScriptsForAccount có thể catch
        }
    }
    
    private suspend fun executeScript2(account: Account) {
        // Kiểm tra cancellation trước khi bắt đầu
        coroutineContext.ensureActive()
        
        try {
            // Đọc config trên Main thread (nhanh)
            val configPrefs = getSharedPreferences("Script2Config", Context.MODE_PRIVATE)
            val configJson = configPrefs.getString("config", null)
            
            if (configJson == null) {
                withContext(Dispatchers.Main) {
                    if (!isDestroyed && !isFinishing) {
                        Toast.makeText(this@MainActivity, "Chưa cấu hình Script 2", Toast.LENGTH_SHORT).show()
                    }
                }
                return
            }
            
            // ===== CHECK ACCOUNT TRƯỚC KHI CHẠY SCRIPT =====
            Log.d(TAG, "🔍 Bắt đầu check account cho ${account.username}")
            val checkSuccess = try {
                checkAccountBeforeScript(account.username)
            } catch (e: Exception) {
                Log.e(TAG, "Error in checkAccountBeforeScript", e)
                withContext(Dispatchers.Main) {
                    if (!isDestroyed && !isFinishing) {
                        Toast.makeText(this@MainActivity, "Lỗi check account: ${e.message}", Toast.LENGTH_SHORT).show()
                        scriptStatus.text = "Lỗi check account"
                    }
                }
                return
            }
            
            if (!checkSuccess) {
                withContext(Dispatchers.Main) {
                    if (!isDestroyed && !isFinishing) {
                        Toast.makeText(this@MainActivity, "❌ Check account thất bại, dừng script", Toast.LENGTH_SHORT).show()
                        scriptStatus.text = "Check account thất bại"
                    }
                }
                return
            }
            Log.d(TAG, "✅ Check account thành công, tiếp tục script")
            
            // Parse config
            val config = JSONObject(configJson)
            
            // Load keywords - support both new format (keywords array) and old format (keyword string)
            val keywordsArray = config.optJSONArray("keywords")
            val keywordList = if (keywordsArray != null && keywordsArray.length() > 0) {
                // New format: multiple keywords as array
                val keywords = mutableListOf<String>()
                for (i in 0 until keywordsArray.length()) {
                    keywords.add(keywordsArray.getString(i))
                }
                keywords
            } else {
                // Old format: single keyword as string (backward compatibility)
                val keyword = config.optString("keyword", "funny")
                listOf(keyword)
            }
            
            val limitMode = config.optString("limit_mode", "video")
            val maxVideosPerKeyword = config.optString("max_users", "5").toIntOrNull() ?: 5
            val totalTime = config.optString("total_time", "5").toIntOrNull() ?: 5
            val minWatchTime = config.optString("min_watch_time", "5").toIntOrNull() ?: 5
            val maxWatchTime = config.optString("max_watch_time", "15").toIntOrNull() ?: 15
            val commentContentStr = config.optString("comment_content", "Nice!\nLove this!\nAmazing!\nGreat!")
            val commentList = commentContentStr.split("\n").filter { it.isNotBlank() }
            val likeProbability = config.optInt("like_probability", 25)
            val commentProbability = config.optInt("comment_probability", 15)
            val saveProbability = config.optInt("save_probability", 20)
            
            Log.d(TAG, "Running Script 2 for ${account.username}")
            Log.d(TAG, "Config: keywords=${keywordList.joinToString(", ")}, limitMode=$limitMode, maxVideos=$maxVideosPerKeyword, watch=$minWatchTime-$maxWatchTime")
            
            withContext(Dispatchers.Main) {
                if (!isDestroyed && !isFinishing) {
                    Toast.makeText(this@MainActivity, "Script 2: Bắt đầu cho ${account.username}", Toast.LENGTH_SHORT).show()
                    scriptStatus.text = "Đang chuẩn bị..."
                }
            }
            
            // Chạy logic nặng trên background thread
            withContext(Dispatchers.IO) {
                try {
                    // TikTok đã được mở lại sau khi check account, không cần restart lại
                    val service = com.tencongty.autobottiktok.manager.ServiceManager.getAccessibilityService()
                    if (service == null) {
                        withContext(Dispatchers.Main) {
                            if (!isDestroyed && !isFinishing) {
                                Toast.makeText(this@MainActivity, "Không thể truy cập Accessibility Service", Toast.LENGTH_SHORT).show()
                            }
                        }
                        return@withContext
                    }
                    
                    // Tạo config cho workflow
                    val targetVideoCount = if (limitMode == "video") maxVideosPerKeyword else (totalTime * 60 / maxWatchTime)
                    val workflowConfig = com.tencongty.autobottiktok.workflows.Tiktok.VideoKeywordInteractionConfig(
                    isEnabled = true,
                    actionName = "Keyword Video Interaction - ${account.username}",
                    limitMode = limitMode,
                    maxVideosPerKeyword = targetVideoCount,
                    keywordList = keywordList, // Use keyword list (can be multiple keywords)
                    minVideoIndex = targetVideoCount, // Set min = max để chạy đúng số lượng
                    maxVideoIndex = targetVideoCount,
                    minWatchTime = minWatchTime,
                    maxWatchTime = maxWatchTime,
                    likeEnabled = likeProbability > 0,
                    likeProbability = likeProbability / 100f,
                    likeDelayMin = 1,
                    likeDelayMax = 3,
                    favoriteEnabled = saveProbability > 0,
                    favoriteProbability = saveProbability / 100f,
                    favoriteDelayMin = 1,
                    favoriteDelayMax = 3,
                    commentEnabled = commentProbability > 0,
                    commentProbability = commentProbability / 100f,
                    commentDelayMin = 3,
                    commentDelayMax = 7,
                    commentContent = commentList
                )
                
                // Chạy workflow
                withContext(Dispatchers.Main) {
                    scriptStatus.text = "Đang chạy workflow cho ${account.username}..."
                }
                
                val workflowRunner = com.tencongty.autobottiktok.workflows.Tiktok.WorkflowRunner(this@MainActivity)
                
                // Wrap workflow execution trong try-catch riêng
                // Lưu ý: runVideoKeywordInteraction là suspend function, sẽ ĐỢI đến khi hoàn thành
                Log.d(TAG, "▶️ [SCRIPT 2] Bắt đầu chạy workflow cho ${account.username}...")
                try {
                    workflowRunner.runVideoKeywordInteraction(workflowConfig)
                    Log.d(TAG, "✅ [SCRIPT 2] Workflow hoàn thành cho ${account.username}")
                } catch (e: Exception) {
                    Log.e(TAG, "❌ [SCRIPT 2] Error trong workflow execution cho ${account.username}", e)
                    e.printStackTrace()
                    throw e // Re-throw để catch bên ngoài xử lý
                }
                
                // Delay nhỏ để đảm bảo cleanup hoàn tất
                delay(500L)
                
                withContext(Dispatchers.Main) {
                    if (!isDestroyed && !isFinishing) {
                        Toast.makeText(this@MainActivity, "Hoàn thành Script 2 cho ${account.username}", Toast.LENGTH_SHORT).show()
                        Log.d(TAG, "✅ [SCRIPT 2] Đã hiển thị toast hoàn thành cho ${account.username}")
                    }
                }
                } catch (e: Exception) {
                    Log.e(TAG, "❌ [SCRIPT 2] Error running Script 2 cho ${account.username}", e)
                    e.printStackTrace()
                    withContext(Dispatchers.Main) {
                        if (!isDestroyed && !isFinishing) {
                            Toast.makeText(this@MainActivity, "Lỗi Script 2: ${e.message ?: "Unknown error"}", Toast.LENGTH_LONG).show()
                            scriptStatus.text = "Lỗi Script 2: ${e.message ?: "Unknown error"}"
                        }
                    }
                    throw e // Re-throw để catch bên ngoài xử lý
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "❌ [SCRIPT 2] Critical error in executeScript2 cho ${account.username}", e)
            e.printStackTrace()
            withContext(Dispatchers.Main) {
                if (!isDestroyed && !isFinishing) {
                    Toast.makeText(this@MainActivity, "Lỗi nghiêm trọng Script 2: ${e.message ?: "Unknown error"}", Toast.LENGTH_LONG).show()
                }
            }
            throw e // Re-throw để runScriptFromConfig có thể catch
        }
    }
    
    private suspend fun executeScript3(account: Account) {
        // Kiểm tra cancellation trước khi bắt đầu
        coroutineContext.ensureActive()
        
        try {
            // Đọc config trên Main thread (nhanh)
            val configPrefs = getSharedPreferences("Script3Config", Context.MODE_PRIVATE)
            val configJson = configPrefs.getString("config", null)
            
            if (configJson == null) {
                withContext(Dispatchers.Main) {
                    if (!isDestroyed && !isFinishing) {
                        Toast.makeText(this@MainActivity, "Chưa cấu hình Script 3", Toast.LENGTH_SHORT).show()
                    }
                }
                return
            }
            
            // ===== CHECK ACCOUNT TRƯỚC KHI CHẠY SCRIPT =====
            Log.d(TAG, "🔍 Bắt đầu check account cho ${account.username}")
            val checkSuccess = try {
                checkAccountBeforeScript(account.username)
            } catch (e: Exception) {
                Log.e(TAG, "Error in checkAccountBeforeScript", e)
                withContext(Dispatchers.Main) {
                    if (!isDestroyed && !isFinishing) {
                        Toast.makeText(this@MainActivity, "Lỗi check account: ${e.message}", Toast.LENGTH_SHORT).show()
                        scriptStatus.text = "Lỗi check account"
                    }
                }
                return
            }
            
            if (!checkSuccess) {
                withContext(Dispatchers.Main) {
                    if (!isDestroyed && !isFinishing) {
                        Toast.makeText(this@MainActivity, "❌ Check account thất bại, dừng script", Toast.LENGTH_SHORT).show()
                        scriptStatus.text = "Check account thất bại"
                    }
                }
                return
            }
            Log.d(TAG, "✅ Check account thành công, tiếp tục script")
            
            // Parse config
            val config = JSONObject(configJson)
            val limitMode = config.optString("limit_mode", "video")
            val maxLiveStreams = config.optString("max_live_streams", "3").toIntOrNull() ?: 3
            val totalTime = config.optString("total_time", "5").toIntOrNull() ?: 5
            val minWatchTime = config.optString("min_watch_time", "30").toIntOrNull() ?: 30
            val maxWatchTime = config.optString("max_watch_time", "60").toIntOrNull() ?: 60
            val commentContentStr = config.optString("comment_content", "Nice stream!\nLove it!\nAmazing!\nGreat!")
            val commentList = commentContentStr.split("\n").filter { it.isNotBlank() }
            val likeProbability = config.optInt("like_probability", 30)
            val commentProbability = config.optInt("comment_probability", 20)
            
            Log.d(TAG, "Running Script 3 for ${account.username}")
            Log.d(TAG, "Config: limitMode=$limitMode, maxLives=$maxLiveStreams, totalTime=$totalTime, watch=$minWatchTime-$maxWatchTime sec")
            
            withContext(Dispatchers.Main) {
                if (!isDestroyed && !isFinishing) {
                    Toast.makeText(this@MainActivity, "Script 3: Bắt đầu cho ${account.username}", Toast.LENGTH_SHORT).show()
                    scriptStatus.text = "Đang chuẩn bị..."
                }
            }
            
            // Chạy logic nặng trên background thread
            withContext(Dispatchers.IO) {
                try {
                    // TikTok đã được mở lại sau khi check account, không cần restart lại
                    val service = com.tencongty.autobottiktok.manager.ServiceManager.getAccessibilityService()
                    if (service == null) {
                        withContext(Dispatchers.Main) {
                            if (!isDestroyed && !isFinishing) {
                                Toast.makeText(this@MainActivity, "Không thể truy cập Accessibility Service", Toast.LENGTH_SHORT).show()
                            }
                        }
                        return@withContext
                    }
                    
                    // Tạo config cho workflow
                    val workflowConfig = com.tencongty.autobottiktok.workflows.Tiktok.RandomLiveInteractionConfig(
                    name = "Live Stream Interaction - ${account.username}",
                    limitMode = limitMode,
                    limitVideoFrom = if (limitMode == "video") maxLiveStreams else (totalTime * 60 / maxWatchTime),
                    limitVideoTo = if (limitMode == "video") maxLiveStreams else (totalTime * 60 / maxWatchTime),
                    viewFrom = minWatchTime,
                    viewTo = maxWatchTime,
                    enableFollow = false,
                    followRate = 0,
                    followGapFrom = 1,
                    followGapTo = 3,
                    enableEmotion = likeProbability > 0,
                    emotionRate = likeProbability,
                    emotionGapFrom = 1,
                    emotionGapTo = 3,
                    enableShare = false,
                    shareRate = 0,
                    shareGapFrom = 1,
                    shareGapTo = 3,
                    enableComment = commentProbability > 0,
                    commentRate = commentProbability,
                    commentGapFrom = 3,
                    commentGapTo = 7,
                    commentContent = commentList
                )
                
                // Chạy workflow
                withContext(Dispatchers.Main) {
                    scriptStatus.text = "Đang chạy workflow cho ${account.username}..."
                }
                
                val workflowRunner = com.tencongty.autobottiktok.workflows.Tiktok.WorkflowRunner(this@MainActivity)
                
                // Wrap workflow execution trong try-catch riêng
                // Lưu ý: runWorkflowSetupRandomLive là suspend function, sẽ ĐỢI đến khi hoàn thành
                Log.d(TAG, "▶️ [SCRIPT 3] Bắt đầu chạy workflow cho ${account.username}...")
                try {
                    workflowRunner.runWorkflowSetupRandomLive(workflowConfig)
                    Log.d(TAG, "✅ [SCRIPT 3] Workflow hoàn thành cho ${account.username}")
                } catch (e: Exception) {
                    Log.e(TAG, "❌ [SCRIPT 3] Error trong workflow execution cho ${account.username}", e)
                    e.printStackTrace()
                    throw e // Re-throw để catch bên ngoài xử lý
                }
                
                // Delay nhỏ để đảm bảo cleanup hoàn tất
                delay(500L)
                
                withContext(Dispatchers.Main) {
                    if (!isDestroyed && !isFinishing) {
                        Toast.makeText(this@MainActivity, "Hoàn thành Script 3 cho ${account.username}", Toast.LENGTH_SHORT).show()
                        Log.d(TAG, "✅ [SCRIPT 3] Đã hiển thị toast hoàn thành cho ${account.username}")
                    }
                }
                } catch (e: Exception) {
                    Log.e(TAG, "❌ [SCRIPT 3] Error running Script 3 cho ${account.username}", e)
                    e.printStackTrace()
                    withContext(Dispatchers.Main) {
                        if (!isDestroyed && !isFinishing) {
                            Toast.makeText(this@MainActivity, "Lỗi Script 3: ${e.message ?: "Unknown error"}", Toast.LENGTH_LONG).show()
                            scriptStatus.text = "Lỗi Script 3: ${e.message ?: "Unknown error"}"
                        }
                    }
                    throw e // Re-throw để catch bên ngoài xử lý
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "❌ [SCRIPT 3] Critical error in executeScript3 cho ${account.username}", e)
            e.printStackTrace()
            withContext(Dispatchers.Main) {
                if (!isDestroyed && !isFinishing) {
                    Toast.makeText(this@MainActivity, "Lỗi nghiêm trọng Script 3: ${e.message ?: "Unknown error"}", Toast.LENGTH_LONG).show()
                }
            }
            throw e // Re-throw để runScriptFromConfig có thể catch
        }
    }

    // ========== Lifecycle Methods ==========

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST_OVERLAY_PERMISSION) {
            lifecycleScope.launch {
                delay(DELAY_PERMISSION_UPDATE)
                checkPermissions()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // Refresh UI when returning to the app
        lifecycleScope.launch {
            checkPermissions()
            loadAccounts()
            updateScriptButtonsStatus()
            updateHeaderStats()
            
            // Cập nhật trạng thái random mode nếu đang chạy
            if (isRandomModeRunning) {
                val stopTimeText = if (stopTime != null) {
                    val cal = java.util.Calendar.getInstance()
                    cal.timeInMillis = stopTime!!
                    val timeStr = String.format("%02d:%02d", cal.get(java.util.Calendar.HOUR_OF_DAY), cal.get(java.util.Calendar.MINUTE))
                    " | Dừng lúc: $timeStr"
                } else {
                    ""
                }
                randomModeStatus.text = "🔄 Đang chạy$stopTimeText"
                btnRandomScript.text = "⏹ Dừng chạy ngẫu nhiên"
                btnRandomScript.setBackgroundTintList(android.content.res.ColorStateList.valueOf(getColor(android.R.color.holo_red_dark)))
            }
        }
    }

    override fun onPause() {
        super.onPause()
        // Pause operations khi activity bị pause để tránh memory issues
        Log.d(TAG, "onPause: Activity paused")
    }
    
    override fun onStop() {
        super.onStop()
        // Cleanup khi activity bị stop
        Log.d(TAG, "onStop: Activity stopped")
    }
    
    override fun onDestroy() {
        super.onDestroy()
        Log.d(TAG, "onDestroy: Cleaning up resources")
        
        try {
            // Cancel main workflow job
            mainWorkflowJob?.cancel()
            mainWorkflowJob = null
            
            // Cancel any running workflows
            activeWorkflowJobs.forEach { job ->
                try {
                    job.cancel()
                } catch (e: Exception) {
                    Log.e(TAG, "Error canceling job", e)
                }
            }
            activeWorkflowJobs.clear()
            
            // Stop random mode if running
            stopRandomMode()
            
            // Cleanup handler để tránh memory leak
            stopTimeRunnable?.let { handler.removeCallbacks(it) }
            stopTimeRunnable = null
            handler.removeCallbacksAndMessages(null)
            
            Log.d(TAG, "onDestroy: Cleanup completed")
        } catch (e: Exception) {
            Log.e(TAG, "Error in onDestroy cleanup", e)
        }
    }
    
    // ========== Random Mode Methods ==========
    
    /**
     * Hiển thị dialog để chọn giờ tắt (tùy chọn)
     */
    private fun showRandomModeStartDialog() {
        // Kiểm tra accessibility service
        if (!isAccessibilityServiceEnabled()) {
            showToast("⚠ Vui lòng bật dịch vụ Accessibility trước", Toast.LENGTH_SHORT)
            openAccessibilitySettings()
            return
        }
        
        // Kiểm tra xem có workflow nào đang chạy không
        if (isWorkflowRunning) {
            showToast("⚠ Đang có kịch bản khác đang chạy. Vui lòng đợi hoặc dừng kịch bản đó trước.", Toast.LENGTH_LONG)
            return
        }
        
        // Reload accounts để đảm bảo có danh sách mới nhất
        loadAccounts()
        
        if (accounts.isEmpty()) {
            showToast("⚠ Chưa có tài khoản nào. Vui lòng thêm tài khoản trước.", Toast.LENGTH_LONG)
            return
        }
        
        // Kiểm tra có config nào không
        val hasConfig1 = getSharedPreferences("Script1Config", Context.MODE_PRIVATE).getString("config", null) != null
        val hasConfig2 = getSharedPreferences("Script2Config", Context.MODE_PRIVATE).getString("config", null) != null
        val hasConfig3 = getSharedPreferences("Script3Config", Context.MODE_PRIVATE).getString("config", null) != null
        
        if (!hasConfig1 && !hasConfig2 && !hasConfig3) {
            showToast("⚠ Chưa có kịch bản nào được cấu hình. Vui lòng cấu hình ít nhất một kịch bản.", Toast.LENGTH_LONG)
            return
        }
        
        val dialogView = layoutInflater.inflate(R.layout.dialog_random_mode, null)
        val timePicker = dialogView.findViewById<android.widget.TimePicker>(R.id.timePicker)
        val checkboxSetStopTime = dialogView.findViewById<android.widget.CheckBox>(R.id.checkboxSetStopTime)
        
        // Set default time to 1 hour from now
        val calendar = java.util.Calendar.getInstance()
        calendar.add(java.util.Calendar.HOUR_OF_DAY, 1)
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.M) {
            timePicker.hour = calendar.get(java.util.Calendar.HOUR_OF_DAY)
            timePicker.minute = calendar.get(java.util.Calendar.MINUTE)
        } else {
            @Suppress("DEPRECATION")
            timePicker.currentHour = calendar.get(java.util.Calendar.HOUR_OF_DAY)
            @Suppress("DEPRECATION")
            timePicker.currentMinute = calendar.get(java.util.Calendar.MINUTE)
        }
        
        // Enable/disable time picker based on checkbox
        checkboxSetStopTime.setOnCheckedChangeListener { _: android.widget.CompoundButton, isChecked: Boolean ->
            timePicker.isEnabled = isChecked
        }
        
        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle("🎲 Chạy ngẫu nhiên")
            .setView(dialogView)
            .setPositiveButton("Bắt đầu") { _: android.content.DialogInterface, _: Int ->
                val stopTimeSet = checkboxSetStopTime.isChecked
                val stopHour = if (stopTimeSet) {
                    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.M) {
                        timePicker.hour
                    } else {
                        @Suppress("DEPRECATION")
                        timePicker.currentHour
                    }
                } else null
                val stopMinute = if (stopTimeSet) {
                    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.M) {
                        timePicker.minute
                    } else {
                        @Suppress("DEPRECATION")
                        timePicker.currentMinute
                    }
                } else null
                startRandomMode(stopHour, stopMinute)
            }
            .setNegativeButton("Hủy", null)
            .show()
    }
    
    /**
     * Bắt đầu chế độ chạy ngẫu nhiên
     */
    private fun startRandomMode(stopHour: Int?, stopMinute: Int?) {
        if (isRandomModeRunning) {
            showToast("⚠ Chế độ ngẫu nhiên đang chạy", Toast.LENGTH_SHORT)
            return
        }
        
        // Tính toán stopTime nếu có set
        if (stopHour != null && stopMinute != null) {
            val calendar = java.util.Calendar.getInstance()
            val currentHour = calendar.get(java.util.Calendar.HOUR_OF_DAY)
            val currentMinute = calendar.get(java.util.Calendar.MINUTE)
            
            calendar.set(java.util.Calendar.HOUR_OF_DAY, stopHour)
            calendar.set(java.util.Calendar.MINUTE, stopMinute)
            calendar.set(java.util.Calendar.SECOND, 0)
            
            // Nếu giờ đã qua trong ngày, set cho ngày mai
            if (stopHour < currentHour || (stopHour == currentHour && stopMinute <= currentMinute)) {
                calendar.add(java.util.Calendar.DAY_OF_MONTH, 1)
            }
            
            stopTime = calendar.timeInMillis
            val timeStr = String.format("%02d:%02d", stopHour, stopMinute)
            randomModeStatus.text = "⏰ Sẽ dừng lúc $timeStr"
            
            // Schedule stop check
            scheduleStopTimeCheck()
        } else {
            stopTime = null
            randomModeStatus.text = "🔄 Đang chạy (không giới hạn)"
        }
        
        isRandomModeRunning = true
        // Set isWorkflowRunning = true để block các script thủ công khác
        isWorkflowRunning = true
        
        btnRandomScript.text = "⏹ Dừng chạy ngẫu nhiên"
        btnRandomScript.setBackgroundTintList(android.content.res.ColorStateList.valueOf(getColor(android.R.color.holo_red_dark)))
        
        // Bắt đầu vòng lặp chạy ngẫu nhiên
        randomModeJob = lifecycleScope.launch {
            runRandomScriptLoop()
        }
        
        showToast("🚀 Đã bắt đầu chế độ chạy ngẫu nhiên", Toast.LENGTH_SHORT)
        Log.d(TAG, "🎲 [RANDOM MODE] Started random mode. Stop time: ${if (stopTime != null) java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(java.util.Date(stopTime!!)) else "Không giới hạn"}")
    }
    
    /**
     * Dừng chế độ chạy ngẫu nhiên
     */
    private fun stopRandomMode() {
        if (!isRandomModeRunning) return
        
        Log.d(TAG, "🎲 [RANDOM MODE] Stopping random mode")
        
        isRandomModeRunning = false
        // Reset isWorkflowRunning để cho phép chạy script thủ công lại
        isWorkflowRunning = false
        randomModeJob?.cancel()
        randomModeJob = null
        stopTime = null
        
        // Cancel stop time check
        stopTimeRunnable?.let { handler.removeCallbacks(it) }
        stopTimeRunnable = null
        
        btnRandomScript.text = "🚀 Bắt đầu chạy ngẫu nhiên"
        btnRandomScript.setBackgroundTintList(android.content.res.ColorStateList.valueOf(android.graphics.Color.parseColor("#FF6B9E")))
        randomModeStatus.text = "Chưa chạy"
        
        showToast("⏹ Đã dừng chế độ chạy ngẫu nhiên", Toast.LENGTH_SHORT)
    }
    
    /**
     * Vòng lặp chạy script ngẫu nhiên
     */
    private suspend fun runRandomScriptLoop() {
        var runCount = 0
        while (isRandomModeRunning && !isDestroyed && !isFinishing) {
            try {
                // Kiểm tra xem đã đến giờ dừng chưa
                if (shouldStopByTime()) {
                    withContext(Dispatchers.Main) {
                        stopRandomMode()
                        showToast("⏰ Đã đến giờ dừng. Đã chạy $runCount lần.", Toast.LENGTH_LONG)
                    }
                    break
                }
                
                // Reload accounts để đảm bảo có danh sách mới nhất
                withContext(Dispatchers.Main) {
                    loadAccounts()
                }
                
                // Chọn ngẫu nhiên tài khoản
                if (accounts.isEmpty()) {
                    withContext(Dispatchers.Main) {
                        showToast("⚠ Không có tài khoản nào", Toast.LENGTH_SHORT)
                        stopRandomMode()
                    }
                    break
                }
                
                // Chọn ngẫu nhiên script (chỉ chọn script đã có config và có tài khoản được chọn)
                val availableScriptsWithAccounts = mutableListOf<Pair<Int, List<Account>>>()
                
                for (scriptType in 1..3) {
                    val configPrefs = getSharedPreferences("Script${scriptType}Config", Context.MODE_PRIVATE)
                    val configJson = configPrefs.getString("config", null) ?: continue
                    
                    try {
                        val config = org.json.JSONObject(configJson)
                        val selectedAccountsArray = config.optJSONArray("selected_accounts") ?: continue
                        
                        if (selectedAccountsArray.length() == 0) continue
                        
                        // Lấy danh sách tài khoản đã chọn cho script này
                        val selectedUsernames = mutableListOf<String>()
                        for (i in 0 until selectedAccountsArray.length()) {
                            selectedUsernames.add(selectedAccountsArray.getString(i))
                        }
                        
                        // Tìm các Account object từ selectedUsernames
                        val accountsForScript = accounts.filter { it.username in selectedUsernames }
                        
                        if (accountsForScript.isNotEmpty()) {
                            availableScriptsWithAccounts.add(Pair(scriptType, accountsForScript))
                        }
                    } catch (e: Exception) {
                        Log.e(TAG, "❌ Lỗi đọc config Script $scriptType trong random mode", e)
                    }
                }
                
                if (availableScriptsWithAccounts.isEmpty()) {
                    withContext(Dispatchers.Main) {
                        showToast("⚠ Không có kịch bản nào được cấu hình hoặc không có tài khoản nào được chọn", Toast.LENGTH_SHORT)
                        stopRandomMode()
                    }
                    break
                }
                
                // Chọn ngẫu nhiên 1 script và 1 tài khoản từ script đó
                val randomScriptEntry = availableScriptsWithAccounts.random()
                val randomScript = randomScriptEntry.first
                val randomAccount = randomScriptEntry.second.random()
                
                // Cập nhật status
                withContext(Dispatchers.Main) {
                    val stopTimeText = if (stopTime != null) {
                        val cal = java.util.Calendar.getInstance()
                        cal.timeInMillis = stopTime!!
                        val timeStr = String.format("%02d:%02d", cal.get(java.util.Calendar.HOUR_OF_DAY), cal.get(java.util.Calendar.MINUTE))
                        " | Dừng lúc: $timeStr"
                    } else {
                        ""
                    }
                    randomModeStatus.text = "🔄 Đang chạy: ${randomAccount.username} - Script $randomScript$stopTimeText"
                }
                
                runCount++
                Log.d(TAG, "🎲 [RANDOM MODE] Lần chạy thứ $runCount: Account=${randomAccount.username}, Script=$randomScript")
                
                // Chạy script (random mode tự quản lý, không cần check isWorkflowRunning)
                try {
                    // Tạm thời set isWorkflowRunning = false để executeScript có thể chạy
                    // Sau đó set lại = true để block script thủ công
                    val wasWorkflowRunning = isWorkflowRunning
                    isWorkflowRunning = false
                    
                    // Kiểm tra lại trước khi chạy
                    if (!isRandomModeRunning || isDestroyed || isFinishing) {
                        Log.d(TAG, "🎲 [RANDOM MODE] Dừng lại vì activity destroyed hoặc random mode stopped")
                        break
                    }
                    
                    when (randomScript) {
                        1 -> executeScript1(randomAccount)
                        2 -> executeScript2(randomAccount)
                        3 -> executeScript3(randomAccount)
                    }
                    
                    // Restore lại để block script thủ công
                    isWorkflowRunning = wasWorkflowRunning
                    
                    // Cập nhật status sau khi chạy xong
                    withContext(Dispatchers.Main) {
                        val stopTimeText = if (stopTime != null) {
                            val cal = java.util.Calendar.getInstance()
                            cal.timeInMillis = stopTime!!
                            val timeStr = String.format("%02d:%02d", cal.get(java.util.Calendar.HOUR_OF_DAY), cal.get(java.util.Calendar.MINUTE))
                            " | Dừng lúc: $timeStr"
                        } else {
                            ""
                        }
                        randomModeStatus.text = "✅ Hoàn thành lần $runCount | Chờ chạy tiếp$stopTimeText"
                    }
                    
                } catch (e: Exception) {
                    Log.e(TAG, "❌ [RANDOM MODE] Lỗi chạy script $randomScript cho ${randomAccount.username}", e)
                    withContext(Dispatchers.Main) {
                        randomModeStatus.text = "❌ Lỗi lần $runCount: ${e.message?.take(30)}..."
                        showToast("❌ Lỗi: ${e.message}", Toast.LENGTH_SHORT)
                    }
                }
                
                // Delay giữa các lần chạy (5-10 giây) - chỉ delay nếu vẫn đang chạy
                if (isRandomModeRunning) {
                    delay((5000..10000).random().toLong())
                }
                
            } catch (e: kotlinx.coroutines.CancellationException) {
                Log.d(TAG, "🎲 [RANDOM MODE] Vòng lặp đã bị cancel")
                throw e // Re-throw để coroutine có thể cleanup đúng cách
            } catch (e: Exception) {
                Log.e(TAG, "❌ [RANDOM MODE] Lỗi trong vòng lặp", e)
                // Chỉ delay nếu vẫn đang chạy và activity chưa bị destroy
                if (isRandomModeRunning && !isDestroyed && !isFinishing) {
                    delay(5000)
                } else {
                    break
                }
            }
        }
    }
    
    /**
     * Kiểm tra xem đã đến giờ dừng chưa
     */
    private fun shouldStopByTime(): Boolean {
        if (stopTime == null) return false
        return System.currentTimeMillis() >= stopTime!!
    }
    
    /**
     * Lên lịch kiểm tra giờ dừng
     */
    private fun scheduleStopTimeCheck() {
        stopTimeRunnable?.let { handler.removeCallbacks(it) }
        
        stopTimeRunnable = Runnable {
            if (shouldStopByTime() && isRandomModeRunning) {
                lifecycleScope.launch {
                    stopRandomMode()
                    showToast("⏰ Đã đến giờ dừng", Toast.LENGTH_LONG)
                }
            } else if (isRandomModeRunning && stopTime != null) {
                // Check lại sau 1 phút
                handler.postDelayed(stopTimeRunnable!!, 60000)
            }
        }
        
        // Check ngay lập tức, sau đó check mỗi phút
        handler.post(stopTimeRunnable!!)
    }
}
