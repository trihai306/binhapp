package com.tencongty.autobottiktok

import android.content.Context
import android.content.Intent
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

class Script1Activity : AppCompatActivity() {
    
    private lateinit var scrollCountInput: EditText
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
    private lateinit var configStatusText: TextView  // 🎯 Hiển thị trạng thái config
    private lateinit var recyclerViewAccounts: androidx.recyclerview.widget.RecyclerView
    private lateinit var selectedAccountsText: TextView
    private lateinit var accountAdapter: AccountCheckboxAdapter
    
    private lateinit var configPreferences: SharedPreferences
    private lateinit var accountsSharedPreferences: SharedPreferences
    private val accounts = mutableListOf<Account>()
    private val selectedAccounts = mutableSetOf<String>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_script1)
        
        setupToolbar()
        initializeSharedPreferences()
        initializeViews()
        setupSeekBars()
        setupClickListeners()
        loadConfiguration() // Load TRƯỚC để kiểm tra có config chưa
        
        // Load selected accounts after loading config
        loadSelectedAccountsFromConfig()
        
        // ⚠️ ONLY SET DEMO 100% IF NO CONFIG EXISTS (to avoid overwriting user config)
        if (configPreferences.getString("config", null) == null) {
            setDemoConfig100Percent()
        }
    }
    
    private fun setupToolbar() {
        val toolbar = findViewById<com.google.android.material.appbar.MaterialToolbar>(R.id.toolbar)
        toolbar?.setNavigationOnClickListener {
            finish()
        }
    }

    private fun initializeSharedPreferences() {
        configPreferences = getSharedPreferences("Script1Config", Context.MODE_PRIVATE)
        accountsSharedPreferences = getSharedPreferences("TikTokAccounts", Context.MODE_PRIVATE)
    }

    private fun initializeViews() {
        scrollCountInput = findViewById(R.id.scrollCountInput)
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
        
        // 🎯 Config status indicator - create TextView dynamically
        configStatusText = TextView(this).apply {
            textSize = 14f
            setPadding(32, 16, 32, 16)
            gravity = android.view.Gravity.CENTER
        }
        
        // Setup accounts RecyclerView
        setupAccountsRecyclerView()
        loadAccounts()
        
        // DON'T SET DEMO CONFIG HERE ANYMORE - will set after loading config (if not exists)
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
    
    /**
     * Set demo config 100% for all actions (ONLY call when no config exists)
     */
    private fun setDemoConfig100Percent() {
        // 🎯 DEMO CONFIG: Set 100% for all actions
        scrollCountInput.setText("5")  // 5 videos for quick demo
        totalTimeInput.setText("3")    // 3 minutes
        minWatchTimeInput.setText("3") // 3 seconds min watch
        maxWatchTimeInput.setText("8") // 8 seconds max watch
        
        // Rich comment list for demo
        commentContentInput.setText("Amazing! 🔥\nLove this! ❤️\nGreat content! 👍\nNice! 😍\nAwesome video! 🌟\nPerfect! ✨\nSo good! 💯")
        
        limitModeVideoRadio.isChecked = true
        
        // 🔥 100% ALL ACTIONS for demo
        likeProbabilitySeekBar.progress = 100
        commentProbabilitySeekBar.progress = 100
        saveProbabilitySeekBar.progress = 100
        
        updateProbabilityTexts()
        updateLimitModeVisibility()
        
        // 💾 SAVE DEMO CONFIG IMMEDIATELY (because programmatic set doesn't trigger saveConfiguration from listener)
        saveConfiguration()
        
        android.widget.Toast.makeText(this, "📋 Created demo config 100% for all actions", android.widget.Toast.LENGTH_SHORT).show()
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
        
        scrollCountInput.addTextChangedListener(textWatcher)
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
                Toast.makeText(this, "Script 1 configuration saved successfully", Toast.LENGTH_SHORT).show()
            }
        }

        backButton.setOnClickListener {
            finish()
        }
    }

    private fun validateInputs(): Boolean {
        val minWatchTime = minWatchTimeInput.text.toString().toIntOrNull()
        val maxWatchTime = maxWatchTimeInput.text.toString().toIntOrNull()
        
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
            val scrollCount = scrollCountInput.text.toString().toIntOrNull()
            if (scrollCount == null || scrollCount <= 0) {
                Toast.makeText(this, "Please enter a valid scroll count", Toast.LENGTH_SHORT).show()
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

    private fun startWorkflow() {
        val scrollCount = scrollCountInput.text.toString().toInt()
        val likeProbability = likeProbabilitySeekBar.progress / 100f
        val commentProbability = commentProbabilitySeekBar.progress / 100f
        val saveProbability = saveProbabilitySeekBar.progress / 100f

        // Configuration is already saved, just finish
        finish()

        Toast.makeText(this, "Script 1 configuration saved", Toast.LENGTH_SHORT).show()
    }
    
    private fun saveConfiguration() {
        val likeProb = likeProbabilitySeekBar.progress
        val commentProb = commentProbabilitySeekBar.progress
        val saveProb = saveProbabilitySeekBar.progress
        
        // Log để debug
        android.util.Log.d("Script1Activity", "💾 Saving probabilities: like=$likeProb%, comment=$commentProb%, save=$saveProb%")
        
        val config = org.json.JSONObject().apply {
            put("limit_mode", if (limitModeVideoRadio.isChecked) "video" else "time")
            put("scroll_count", scrollCountInput.text.toString())
            put("total_time", totalTimeInput.text.toString())
            put("min_watch_time", minWatchTimeInput.text.toString())
            put("max_watch_time", maxWatchTimeInput.text.toString())
            put("comment_content", commentContentInput.text.toString())
            put("like_probability", likeProb)  // ✅ Lưu giá trị từ SeekBar
            put("comment_probability", commentProb)  // ✅ Lưu giá trị từ SeekBar
            put("save_probability", saveProb)  // ✅ Lưu giá trị từ SeekBar
            
            // Save selected accounts
            val selectedAccountsArray = org.json.JSONArray()
            selectedAccounts.forEach { selectedAccountsArray.put(it) }
            put("selected_accounts", selectedAccountsArray)
        }
        
        val configJson = config.toString()
        android.util.Log.d("Script1Activity", "💾 Saved config JSON: $configJson")
        
        configPreferences.edit()
            .putString("config", configJson)
            .apply()
        
        android.util.Log.d("Script1Activity", "✅ Config đã được lưu vào SharedPreferences")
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
        val configJson = configPreferences.getString("config", null)
        
        if (configJson == null) {
            // 🎯 No config exists - show "Creating new" status
            updateConfigStatusIndicator(hasExistingConfig = false)
            return
        }
        
        // 🎯 Config exists - show "Editing saved" status
        updateConfigStatusIndicator(hasExistingConfig = true)
        
        try {
            val config = org.json.JSONObject(configJson)
            
            // Load limit mode
            val limitMode = config.optString("limit_mode", "video")
            if (limitMode == "video") {
                limitModeVideoRadio.isChecked = true
            } else {
                limitModeTimeRadio.isChecked = true
            }
            
            // Load counts and times
            val scrollCount = config.optString("scroll_count", "10")
            if (scrollCount.isNotEmpty()) {
                scrollCountInput.setText(scrollCount)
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
            
            // ✅ Load probabilities - ĐỌC ĐÚNG GIÁ TRỊ ĐÃ LƯU (không dùng giá trị mặc định)
            likeProbabilitySeekBar.progress = if (config.has("like_probability")) {
                config.getInt("like_probability")
            } else {
                android.util.Log.w("Script1Activity", "⚠️ Config không có 'like_probability', dùng giá trị mặc định 20")
                20
            }
            commentProbabilitySeekBar.progress = if (config.has("comment_probability")) {
                config.getInt("comment_probability")
            } else {
                android.util.Log.w("Script1Activity", "⚠️ Config không có 'comment_probability', dùng giá trị mặc định 10")
                10
            }
            saveProbabilitySeekBar.progress = if (config.has("save_probability")) {
                config.getInt("save_probability")
            } else {
                android.util.Log.w("Script1Activity", "⚠️ Config không có 'save_probability', dùng giá trị mặc định 15")
                15
            }
            
            // Log để debug
            android.util.Log.d("Script1Activity", "📋 Loaded probabilities: like=${likeProbabilitySeekBar.progress}%, comment=${commentProbabilitySeekBar.progress}%, save=${saveProbabilitySeekBar.progress}%")
            
            updateProbabilityTexts()
            updateLimitModeVisibility()
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }
    
    /**
     * 🎯 Update indicator to let user know if editing or creating new
     */
    private fun updateConfigStatusIndicator(hasExistingConfig: Boolean) {
        try {
            if (hasExistingConfig) {
                // Editing saved config
                configStatusText.text = "✏️ Editing saved configuration (DEMO: 100% mode)"
                configStatusText.setTextColor(getColor(android.R.color.holo_blue_dark))
                Toast.makeText(this, "Loading saved configuration...", Toast.LENGTH_SHORT).show()
            } else {
                // Creating new
                configStatusText.text = "🆕 Creating new configuration (DEMO: 100% mode)"
                configStatusText.setTextColor(getColor(android.R.color.holo_orange_dark))
            }
            configStatusText.visibility = android.view.View.VISIBLE
        } catch (e: Exception) {
            // Ignore if TextView not available
        }
    }
}

/**
 * Adapter for account checkbox list in script activities
 */
class AccountCheckboxAdapter(
    private val accounts: List<Account>,
    private val selectedAccounts: MutableSet<String>,
    private val onSelectionChanged: () -> Unit
) : androidx.recyclerview.widget.RecyclerView.Adapter<AccountCheckboxAdapter.ViewHolder>() {

    class ViewHolder(itemView: View) : androidx.recyclerview.widget.RecyclerView.ViewHolder(itemView) {
        val checkbox: android.widget.CheckBox = itemView.findViewById(R.id.checkboxAccount)
        val username: TextView = itemView.findViewById(R.id.accountUsername)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_account_checkbox, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val account = accounts[position]
        holder.username.text = account.username
        holder.checkbox.isChecked = selectedAccounts.contains(account.username)
        
        holder.checkbox.setOnCheckedChangeListener { _, isChecked ->
            if (isChecked) {
                selectedAccounts.add(account.username)
            } else {
                selectedAccounts.remove(account.username)
            }
            onSelectionChanged()
        }
    }

    override fun getItemCount() = accounts.size
}
