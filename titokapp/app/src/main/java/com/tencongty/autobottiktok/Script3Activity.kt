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

class Script3Activity : AppCompatActivity() {
    
    private lateinit var maxLiveStreamsInput: EditText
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
    private lateinit var likeProbabilityText: TextView
    private lateinit var commentProbabilityText: TextView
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
        setContentView(R.layout.activity_script3)
        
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
        configPreferences = getSharedPreferences("Script3Config", Context.MODE_PRIVATE)
        accountsSharedPreferences = getSharedPreferences("TikTokAccounts", Context.MODE_PRIVATE)
    }
    
    private fun initializeViews() {
        maxLiveStreamsInput = findViewById(R.id.maxLiveStreamsInput)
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
        likeProbabilityText = findViewById(R.id.likeProbabilityText)
        commentProbabilityText = findViewById(R.id.commentProbabilityText)
        startButton = findViewById(R.id.startButton)
        backButton = findViewById(R.id.backButton)
        recyclerViewAccounts = findViewById(R.id.recyclerViewAccounts)
        selectedAccountsText = findViewById(R.id.selectedAccountsText)
        
        // Setup accounts RecyclerView
        setupAccountsRecyclerView()
        loadAccounts()
        
        // Set default values
        maxLiveStreamsInput.setText("3")
        totalTimeInput.setText("5")
        minWatchTimeInput.setText("30")
        maxWatchTimeInput.setText("60")
        commentContentInput.setText("Nice stream!\nLove it!\nAmazing!\nGreat!")
        limitModeVideoRadio.isChecked = true
        likeProbabilitySeekBar.progress = 30
        commentProbabilitySeekBar.progress = 20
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
        
        maxLiveStreamsInput.addTextChangedListener(textWatcher)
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
    }

    private fun setupClickListeners() {
        startButton.setOnClickListener {
            if (validateInputs()) {
                saveConfiguration()
                Toast.makeText(this, "Script 3 configuration saved successfully", Toast.LENGTH_SHORT).show()
            }
        }

        backButton.setOnClickListener {
            finish()
        }
    }

    private fun validateInputs(): Boolean {
        val minWatchTime = minWatchTimeInput.text.toString().toIntOrNull()
        val maxWatchTime = maxWatchTimeInput.text.toString().toIntOrNull()
        
        if (minWatchTime == null || minWatchTime < 10) {
            Toast.makeText(this, "Minimum watch time must be >= 10 seconds", Toast.LENGTH_SHORT).show()
            return false
        }
        
        if (maxWatchTime == null || maxWatchTime < minWatchTime) {
            Toast.makeText(this, "Maximum watch time must be >= minimum watch time", Toast.LENGTH_SHORT).show()
            return false
        }
        
        if (maxWatchTime > 300) {
            Toast.makeText(this, "Maximum watch time must not exceed 300 seconds", Toast.LENGTH_SHORT).show()
            return false
        }
        
        if (limitModeVideoRadio.isChecked) {
            val maxLiveStreams = maxLiveStreamsInput.text.toString().toIntOrNull()
            if (maxLiveStreams == null || maxLiveStreams <= 0) {
                Toast.makeText(this, "Please enter a valid live stream count", Toast.LENGTH_SHORT).show()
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
    
    private fun saveConfiguration() {
        val config = org.json.JSONObject().apply {
            put("limit_mode", if (limitModeVideoRadio.isChecked) "video" else "time")
            put("max_live_streams", maxLiveStreamsInput.text.toString())
            put("total_time", totalTimeInput.text.toString())
            put("min_watch_time", minWatchTimeInput.text.toString())
            put("max_watch_time", maxWatchTimeInput.text.toString())
            put("comment_content", commentContentInput.text.toString())
            put("like_probability", likeProbabilitySeekBar.progress)
            put("comment_probability", commentProbabilitySeekBar.progress)
            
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
            
            // Load limit mode
            val limitMode = config.optString("limit_mode", "video")
            if (limitMode == "video") {
                limitModeVideoRadio.isChecked = true
            } else {
                limitModeTimeRadio.isChecked = true
            }
            
            // Load counts and times
            val maxLiveStreams = config.optString("max_live_streams", "3")
            if (maxLiveStreams.isNotEmpty()) {
                maxLiveStreamsInput.setText(maxLiveStreams)
            }
            
            val totalTime = config.optString("total_time", "5")
            if (totalTime.isNotEmpty()) {
                totalTimeInput.setText(totalTime)
            }
            
            val minWatchTime = config.optString("min_watch_time", "30")
            if (minWatchTime.isNotEmpty()) {
                minWatchTimeInput.setText(minWatchTime)
            }
            
            val maxWatchTime = config.optString("max_watch_time", "60")
            if (maxWatchTime.isNotEmpty()) {
                maxWatchTimeInput.setText(maxWatchTime)
            }
            
            // Load comment content
            val commentContent = config.optString("comment_content", "Nice stream!\nLove it!\nAmazing!\nGreat!")
            if (commentContent.isNotEmpty()) {
                commentContentInput.setText(commentContent)
            }
            
            // Load probabilities
            likeProbabilitySeekBar.progress = config.optInt("like_probability", 30)
            commentProbabilitySeekBar.progress = config.optInt("comment_probability", 20)
            
            updateProbabilityTexts()
            updateLimitModeVisibility()
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }
}
