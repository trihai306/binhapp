package com.tencongty.autobottiktok

import android.content.Context
import android.content.SharedPreferences
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity

class Script2Activity : AppCompatActivity() {
    
    private lateinit var keywordInput: EditText
    private lateinit var maxUsersInput: EditText
    private lateinit var totalTimeInput: EditText
    private lateinit var minWatchTimeInput: EditText
    private lateinit var maxWatchTimeInput: EditText
    private lateinit var commentContentInput: EditText
    private lateinit var limitModeRadioGroup: android.widget.RadioGroup
    private lateinit var limitModeVideoRadio: android.widget.RadioButton
    private lateinit var limitModeTimeRadio: android.widget.RadioButton
    private lateinit var videoCountLayout: com.google.android.material.card.MaterialCardView
    private lateinit var timeCountLayout: com.google.android.material.card.MaterialCardView
    private lateinit var likeProbabilitySeekBar: SeekBar
    private lateinit var commentProbabilitySeekBar: SeekBar
    private lateinit var saveProbabilitySeekBar: SeekBar
    private lateinit var likeProbabilityText: TextView
    private lateinit var commentProbabilityText: TextView
    private lateinit var saveProbabilityText: TextView
    private lateinit var startButton: Button
    private lateinit var backButton: Button
    private lateinit var recyclerViewAccounts: androidx.recyclerview.widget.RecyclerView
    private lateinit var selectedAccountsText: TextView
    private lateinit var accountAdapter: AccountCheckboxAdapter
    
    private lateinit var configPreferences: SharedPreferences
    private lateinit var accountsSharedPreferences: SharedPreferences
    private val accounts = mutableListOf<Account>()
    private val selectedAccounts = mutableSetOf<String>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_script2)
        
        setupToolbar()
        initializeSharedPreferences()
        initializeViews()
        setupSeekBars()
        setupClickListeners()
        loadConfiguration()
        
        // Load selected accounts after loading config
        loadSelectedAccountsFromConfig()
    }
    
    private fun setupToolbar() {
        val toolbar = findViewById<com.google.android.material.appbar.MaterialToolbar>(R.id.toolbar)
        toolbar?.setNavigationOnClickListener {
            finish()
        }
    }
    
    private fun initializeSharedPreferences() {
        configPreferences = getSharedPreferences("Script2Config", Context.MODE_PRIVATE)
        accountsSharedPreferences = getSharedPreferences("TikTokAccounts", Context.MODE_PRIVATE)
    }

    private fun initializeViews() {
        keywordInput = findViewById(R.id.keywordInput)
        maxUsersInput = findViewById(R.id.maxUsersInput)
        totalTimeInput = findViewById(R.id.totalTimeInput)
        minWatchTimeInput = findViewById(R.id.minWatchTimeInput)
        maxWatchTimeInput = findViewById(R.id.maxWatchTimeInput)
        commentContentInput = findViewById(R.id.commentContentInput)
        limitModeRadioGroup = findViewById(R.id.limitModeRadioGroup)
        limitModeVideoRadio = findViewById(R.id.limitModeVideoRadio)
        limitModeTimeRadio = findViewById(R.id.limitModeTimeRadio)
        videoCountLayout = findViewById(R.id.videoCountLayout)
        timeCountLayout = findViewById(R.id.timeCountLayout)
        likeProbabilitySeekBar = findViewById(R.id.likeProbabilitySeekBar)
        commentProbabilitySeekBar = findViewById(R.id.commentProbabilitySeekBar)
        saveProbabilitySeekBar = findViewById(R.id.saveProbabilitySeekBar)
        likeProbabilityText = findViewById(R.id.likeProbabilityText)
        commentProbabilityText = findViewById(R.id.commentProbabilityText)
        saveProbabilityText = findViewById(R.id.saveProbabilityText)
        startButton = findViewById(R.id.startButton)
        backButton = findViewById(R.id.backButton)
        recyclerViewAccounts = findViewById(R.id.recyclerViewAccounts)
        selectedAccountsText = findViewById(R.id.selectedAccountsText)
        
        // Setup accounts RecyclerView
        setupAccountsRecyclerView()
        loadAccounts()
        
        // Set default values
        keywordInput.setText("funny")
        maxUsersInput.setText("5")
        totalTimeInput.setText("5")
        minWatchTimeInput.setText("5")
        maxWatchTimeInput.setText("15")
        commentContentInput.setText("Nice!\nLove this!\nAmazing!\nGreat!")
        limitModeVideoRadio.isChecked = true
        likeProbabilitySeekBar.progress = 25
        commentProbabilitySeekBar.progress = 15
        saveProbabilitySeekBar.progress = 20
        updateProbabilityTexts()
        updateLimitModeVisibility()
    }
    
    private fun setupAccountsRecyclerView() {
        accountAdapter = AccountCheckboxAdapter(
            accounts = accounts,
            selectedAccounts = selectedAccounts,
            onSelectionChanged = { updateSelectedAccountsText() }
        )
        recyclerViewAccounts.layoutManager = androidx.recyclerview.widget.LinearLayoutManager(this)
        recyclerViewAccounts.adapter = accountAdapter
    }
    
    private fun loadAccounts() {
        val accountsJson = accountsSharedPreferences.getString("accounts", "[]")
        val jsonArray = org.json.JSONArray(accountsJson)
        
        accounts.clear()
        for (i in 0 until jsonArray.length()) {
            val jsonObject = jsonArray.getJSONObject(i)
            val account = Account(
                username = jsonObject.getString("username")
            )
            accounts.add(account)
        }
        
        accountAdapter.notifyDataSetChanged()
        updateSelectedAccountsText()
        
        // Load selected accounts from config
        loadSelectedAccountsFromConfig()
    }
    
    private fun updateSelectedAccountsText() {
        if (selectedAccounts.isEmpty()) {
            selectedAccountsText.text = "Chưa chọn tài khoản nào"
            selectedAccountsText.setTextColor(getColor(android.R.color.darker_gray))
        } else {
            selectedAccountsText.text = "Đã chọn ${selectedAccounts.size} tài khoản: ${selectedAccounts.joinToString(", ")}"
            selectedAccountsText.setTextColor(getColor(android.R.color.holo_green_dark))
        }
    }

    private fun setupSeekBars() {
        likeProbabilitySeekBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                updateProbabilityTexts()
                if (fromUser) saveConfiguration()
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })

        commentProbabilitySeekBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                updateProbabilityTexts()
                if (fromUser) saveConfiguration()
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })

        saveProbabilitySeekBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                updateProbabilityTexts()
                if (fromUser) saveConfiguration()
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })
        
        // Radio group listener
        limitModeRadioGroup.setOnCheckedChangeListener { _, _ ->
            updateLimitModeVisibility()
            saveConfiguration()
        }
        
        // Text watchers
        val textWatcher = object : android.text.TextWatcher {
            override fun afterTextChanged(s: android.text.Editable?) {
                saveConfiguration()
            }
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
        }
        
        keywordInput.addTextChangedListener(textWatcher)
        maxUsersInput.addTextChangedListener(textWatcher)
        totalTimeInput.addTextChangedListener(textWatcher)
        minWatchTimeInput.addTextChangedListener(textWatcher)
        maxWatchTimeInput.addTextChangedListener(textWatcher)
        commentContentInput.addTextChangedListener(textWatcher)
    }
    
    private fun updateLimitModeVisibility() {
        if (limitModeVideoRadio.isChecked) {
            videoCountLayout.visibility = android.view.View.VISIBLE
            timeCountLayout.visibility = android.view.View.GONE
        } else {
            videoCountLayout.visibility = android.view.View.GONE
            timeCountLayout.visibility = android.view.View.VISIBLE
        }
    }

    private fun updateProbabilityTexts() {
        likeProbabilityText.text = "Like: ${likeProbabilitySeekBar.progress}%"
        commentProbabilityText.text = "Comment: ${commentProbabilitySeekBar.progress}%"
        saveProbabilityText.text = "Save: ${saveProbabilitySeekBar.progress}%"
    }

    private fun setupClickListeners() {
        startButton.setOnClickListener {
            if (validateInputs()) {
                saveConfiguration()
                Toast.makeText(this, "Script 2 configuration saved successfully", Toast.LENGTH_SHORT).show()
            }
        }

        backButton.setOnClickListener {
            finish()
        }
    }

    private fun validateInputs(): Boolean {
        val keywordsText = keywordInput.text.toString().trim()
        val minWatchTime = minWatchTimeInput.text.toString().toIntOrNull()
        val maxWatchTime = maxWatchTimeInput.text.toString().toIntOrNull()
        
        // Parse keywords - support both comma-separated and line-separated
        val keywords = parseKeywords(keywordsText)
        
        if (keywords.isEmpty()) {
            Toast.makeText(this, "Vui lòng nhập ít nhất một từ khóa tìm kiếm", Toast.LENGTH_SHORT).show()
            return false
        }
        
        if (keywords.size > 20) {
            Toast.makeText(this, "Số lượng từ khóa tối đa là 20", Toast.LENGTH_SHORT).show()
            return false
        }
        
        if (minWatchTime == null || minWatchTime < 3) {
            Toast.makeText(this, "Minimum watch time must be >= 3 seconds", Toast.LENGTH_SHORT).show()
            return false
        }
        
        if (maxWatchTime == null || maxWatchTime < minWatchTime) {
            Toast.makeText(this, "Maximum watch time must be >= minimum watch time", Toast.LENGTH_SHORT).show()
            return false
        }
        
        if (maxWatchTime > 60) {
            Toast.makeText(this, "Maximum watch time must not exceed 60 seconds", Toast.LENGTH_SHORT).show()
            return false
        }
        
        if (limitModeVideoRadio.isChecked) {
            val maxUsers = maxUsersInput.text.toString().toIntOrNull()
            if (maxUsers == null || maxUsers <= 0) {
                Toast.makeText(this, "Please enter a valid video count", Toast.LENGTH_SHORT).show()
                return false
            }
            // Không giới hạn số lần tương tác - cho phép nhập không giới hạn
        } else {
            val totalTime = totalTimeInput.text.toString().toIntOrNull()
            if (totalTime == null || totalTime <= 0) {
                Toast.makeText(this, "Please enter a valid total time", Toast.LENGTH_SHORT).show()
                return false
            }
            // Không giới hạn tổng thời gian - cho phép nhập không giới hạn
        }

        return true
    }
    
    /**
     * Parse keywords from text input - support both comma-separated and line-separated
     * Examples:
     * - "funny\ndance\nmusic" -> ["funny", "dance", "music"]
     * - "funny, dance, music" -> ["funny", "dance", "music"]
     * - "funny, dance\nmusic, cooking" -> ["funny", "dance", "music", "cooking"]
     */
    private fun parseKeywords(keywordsText: String): List<String> {
        if (keywordsText.isBlank()) return emptyList()
        
        // First split by newlines, then split each line by commas
        val keywords = mutableListOf<String>()
        val lines = keywordsText.split("\n")
        
        for (line in lines) {
            // Split each line by comma
            val commaSeparated = line.split(",")
            for (keyword in commaSeparated) {
                val trimmed = keyword.trim()
                if (trimmed.isNotBlank()) {
                    keywords.add(trimmed)
                }
            }
        }
        
        // Remove duplicates and return
        return keywords.distinct()
    }
    
    private fun saveConfiguration() {
        val keywordsText = keywordInput.text.toString().trim()
        val keywords = parseKeywords(keywordsText)
        val keywordsArray = org.json.JSONArray()
        keywords.forEach { keywordsArray.put(it) }
        
        val config = org.json.JSONObject().apply {
            // Save as array for backward compatibility, also save as string for old configs
            put("keywords", keywordsArray)
            put("keyword", keywords.firstOrNull() ?: "") // Keep for backward compatibility
            put("limit_mode", if (limitModeVideoRadio.isChecked) "video" else "time")
            put("max_users", maxUsersInput.text.toString())
            put("total_time", totalTimeInput.text.toString())
            put("min_watch_time", minWatchTimeInput.text.toString())
            put("max_watch_time", maxWatchTimeInput.text.toString())
            put("comment_content", commentContentInput.text.toString())
            put("like_probability", likeProbabilitySeekBar.progress)
            put("comment_probability", commentProbabilitySeekBar.progress)
            put("save_probability", saveProbabilitySeekBar.progress)
            
            // Save selected accounts
            val selectedAccountsArray = org.json.JSONArray()
            selectedAccounts.forEach { selectedAccountsArray.put(it) }
            put("selected_accounts", selectedAccountsArray)
        }
        
        configPreferences.edit()
            .putString("config", config.toString())
            .apply()
    }
    
    private fun loadSelectedAccountsFromConfig() {
        val configJson = configPreferences.getString("config", null) ?: return
        
        try {
            val config = org.json.JSONObject(configJson)
            val selectedAccountsArray = config.optJSONArray("selected_accounts")
            
            selectedAccounts.clear()
            if (selectedAccountsArray != null) {
                for (i in 0 until selectedAccountsArray.length()) {
                    selectedAccounts.add(selectedAccountsArray.getString(i))
                }
            }
            
            accountAdapter.notifyDataSetChanged()
            updateSelectedAccountsText()
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }
    
    private fun loadConfiguration() {
        val configJson = configPreferences.getString("config", null) ?: return
        
        try {
            val config = org.json.JSONObject(configJson)
            
            // Load keywords - support both new format (keywords array) and old format (keyword string)
            val keywordsArray = config.optJSONArray("keywords")
            if (keywordsArray != null && keywordsArray.length() > 0) {
                // New format: multiple keywords as array
                val keywords = mutableListOf<String>()
                for (i in 0 until keywordsArray.length()) {
                    keywords.add(keywordsArray.getString(i))
                }
                keywordInput.setText(keywords.joinToString("\n"))
            } else {
                // Old format: single keyword as string (backward compatibility)
                val keyword = config.optString("keyword", "funny")
                if (keyword.isNotEmpty()) {
                    keywordInput.setText(keyword)
                }
            }
            
            // Load limit mode
            val limitMode = config.optString("limit_mode", "video")
            if (limitMode == "video") {
                limitModeVideoRadio.isChecked = true
            } else {
                limitModeTimeRadio.isChecked = true
            }
            
            // Load counts and times
            val maxUsers = config.optString("max_users", "5")
            if (maxUsers.isNotEmpty()) {
                maxUsersInput.setText(maxUsers)
            }
            
            val totalTime = config.optString("total_time", "5")
            if (totalTime.isNotEmpty()) {
                totalTimeInput.setText(totalTime)
            }
            
            val minWatchTime = config.optString("min_watch_time", "5")
            if (minWatchTime.isNotEmpty()) {
                minWatchTimeInput.setText(minWatchTime)
            }
            
            val maxWatchTime = config.optString("max_watch_time", "15")
            if (maxWatchTime.isNotEmpty()) {
                maxWatchTimeInput.setText(maxWatchTime)
            }
            
            // Load comment content
            val commentContent = config.optString("comment_content", "Nice!\nLove this!\nAmazing!\nGreat!")
            if (commentContent.isNotEmpty()) {
                commentContentInput.setText(commentContent)
            }
            
            // Load probabilities
            likeProbabilitySeekBar.progress = config.optInt("like_probability", 25)
            commentProbabilitySeekBar.progress = config.optInt("comment_probability", 15)
            saveProbabilitySeekBar.progress = config.optInt("save_probability", 20)
            
            updateProbabilityTexts()
            updateLimitModeVisibility()
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }
}
